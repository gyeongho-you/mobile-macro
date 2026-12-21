package com.tapmacro.capture;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import com.tapmacro.ScreenInfo;
import com.tapmacro.engine.ScreenProbe;

import java.nio.ByteBuffer;

/**
 * 화면 녹화(MediaProjection)로 화면을 받는다. "화면 녹화"·"앱 하나만 녹화" 방식과 Android 10 이하에서 쓴다.
 * - 화면과 같은 해상도로 받는다: 줄여 받으면 이웃 픽셀이 섞여서 고른 픽셀의 색이 달라진다.
 * - 녹화 허락은 실행 내내 유지하지만, 화면을 받는 연결(surface)은 필요할 때만 붙인다:
 *   검사·찍기 요청(또는 곧 찍는다는 warmUp)이 오면 붙이고, IDLE_DETACH_MS 동안 요청이 없으면 뗀다.
 *   떼어 두면 시스템이 녹화용 화면을 그리지 않아 배터리를 아낀다.
 * - 붙어 있는 동안은 최신 화면 한 장을 들고 있다가 필요한 점의 바이트만 읽는다 (Bitmap을 만들지 않음).
 *   다시 붙이면 예전 화면은 버리고 새 화면이 올 때까지 기다린다.
 * 사용자 동의(ProjectionPermissionActivity)와 포그라운드 서비스(ProjectionService)를 거쳐 start()된다.
 */
public final class ProjectionProbe implements ScreenProbe {

    private static final long FIRST_FRAME_TIMEOUT_MS = 1500;
    /** 마지막 요청 뒤 이만큼 요청이 없으면 화면 받기를 뗀다 (색 대기의 0.25초 간격 검사는 붙인 채로) */
    static final long IDLE_DETACH_MS = 400;

    private static ProjectionProbe active;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();
    private HandlerThread thread;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    /** 가장 최근에 받은 화면 (lock으로 보호) */
    private Image latest;
    /** 첫 화면을 기다리는 검사 */
    private Runnable waiting;
    /** 화면을 받는 중 (메인 스레드에서만 바꾼다) */
    private volatile boolean attached;
    /** 마지막으로 붙인 때 (System.nanoTime). 그 전에 그려진 화면은 버린다. */
    private volatile long attachedAtNanos;
    private final Runnable idleDetach = this::detachIfIdle;
    private com.tapmacro.PerfMonitor perf;

    /** 지금 쓸 수 있는 캡처. 동의 전·해제 후에는 null. */
    public static ProjectionProbe active() {
        return active;
    }

    @SuppressLint("WrongConstant") // ImageReader는 PixelFormat.RGBA_8888을 받는다
    static void start(Context context, MediaProjection mp) {
        release();
        ProjectionProbe p = new ProjectionProbe();
        ScreenInfo screen = ScreenInfo.of(context);
        int w = Math.max(1, screen.width), h = Math.max(1, screen.height);
        int dpi = Math.max(1, context.getResources().getDisplayMetrics().densityDpi);
        p.projection = mp;
        p.perf = com.tapmacro.PerfMonitor.get(context);
        p.thread = new HandlerThread("tapmacro-capture");
        p.thread.start();
        Handler bg = new Handler(p.thread.getLooper());
        // 들고 있는 한 장 + 새로 받는 장 + 여유
        p.reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3);
        p.reader.setOnImageAvailableListener(r -> p.onFrame(r), bg);
        // Android 14부터는 화면을 만들기 전에 콜백을 등록해야 한다
        mp.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                if (active == p) release();
            }
        }, p.main);
        // 처음에는 떼어 둔다: 첫 검사·찍기 때 붙인다
        p.display = mp.createVirtualDisplay("tapmacro-probe", w, h, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, null, null, null);
        active = p;
    }

    static void release() {
        ProjectionProbe p = active;
        active = null;
        if (p == null) return;
        p.main.removeCallbacksAndMessages(null);
        p.waiting = null;
        if (p.reader != null) p.reader.setOnImageAvailableListener(null, null);
        if (p.display != null) p.display.release();
        synchronized (p.lock) {
            if (p.latest != null) p.latest.close();
            p.latest = null;
            if (p.reader != null) p.reader.close();
            p.reader = null;
        }
        if (p.projection != null) p.projection.stop();
        if (p.thread != null) p.thread.quitSafely();
        p.display = null;
        p.projection = null;
        p.thread = null;
    }

    /** 캡처 스레드: 새 화면이 오면 최신 한 장만 남긴다 */
    private void onFrame(ImageReader r) {
        boolean first;
        synchronized (lock) {
            if (reader != r) return;
            Image img;
            try {
                img = r.acquireLatestImage();
            } catch (IllegalStateException e) {
                return; // 장을 다 쓰고 있음: 다음 화면에서
            }
            if (img == null) return;
            long ts = img.getTimestamp();
            if (!attached || (ts > 0 && ts < attachedAtNanos)) {
                img.close(); // 떼기 전에 그려진 화면
                return;
            }
            first = latest == null;
            if (latest != null) latest.close();
            latest = img;
        }
        if (first) {
            main.post(() -> {
                Runnable w = waiting;
                waiting = null;
                if (w != null) w.run();
            });
        }
    }

    /** 곧 찍는다: 미리 붙여 두면 찍을 때 새 화면이 이미 와 있다 */
    @Override
    public void warmUp() {
        if (active != this) return;
        attach();
    }

    private void attach() {
        main.removeCallbacks(idleDetach);
        main.postDelayed(idleDetach, IDLE_DETACH_MS);
        if (attached) return;
        synchronized (lock) {
            if (latest != null) latest.close();
            latest = null;
        }
        attachedAtNanos = System.nanoTime();
        attached = true;
        if (display != null && reader != null) display.setSurface(reader.getSurface());
    }

    private void detachIfIdle() {
        if (active != this || !attached) return;
        if (waiting != null) {
            // 첫 화면을 기다리는 중이면 조금 더 둔다
            main.postDelayed(idleDetach, IDLE_DETACH_MS);
            return;
        }
        attached = false;
        if (display != null) display.setSurface(null);
        synchronized (lock) {
            if (latest != null) latest.close();
            latest = null;
        }
    }

    @Override
    public void sample(int[] xs, int[] ys, Callback cb) {
        if (active != this) {
            cb.onError("화면 캡처가 해제됨", true);
            return;
        }
        attach();
        long start = System.nanoTime();
        int[] out = readLatest(xs, ys);
        if (out != null) {
            if (perf != null) perf.recordProbe(0, (System.nanoTime() - start) / 1e6, 0);
            cb.onColors(out);
            return;
        }
        // 아직 첫 화면이 안 왔다: 올 때까지 기다린다
        if (waiting != null) {
            cb.onError("이전 검사 진행 중", false);
            return;
        }
        final boolean[] done = {false};
        Runnable timeout = () -> {
            if (done[0]) return;
            done[0] = true;
            waiting = null;
            cb.onError("화면을 받지 못함", false);
        };
        waiting = () -> {
            if (done[0] || active != this) return;
            done[0] = true;
            main.removeCallbacks(timeout);
            int[] got = readLatest(xs, ys);
            if (perf != null) perf.recordProbe((System.nanoTime() - start) / 1e6, 0, 0);
            if (got != null) cb.onColors(got);
            else cb.onError("화면을 받지 못함", false);
        };
        main.postDelayed(timeout, FIRST_FRAME_TIMEOUT_MS);
    }

    private int[] readLatest(int[] xs, int[] ys) {
        synchronized (lock) {
            if (latest == null) return null;
            try {
                return read(latest, xs, ys);
            } catch (IllegalStateException e) {
                return null; // 이미 닫힌 화면
            }
        }
    }

    private static int[] read(Image image, int[] xs, int[] ys) {
        Image.Plane plane = image.getPlanes()[0];
        ByteBuffer buf = plane.getBuffer();
        int pixelStride = plane.getPixelStride(), rowStride = plane.getRowStride();
        int w = image.getWidth(), h = image.getHeight();
        int[] out = new int[xs.length];
        for (int i = 0; i < xs.length; i++) {
            int x = Math.max(0, Math.min(w - 1, xs[i]));
            int y = Math.max(0, Math.min(h - 1, ys[i]));
            int off = y * rowStride + x * pixelStride;
            int r = buf.get(off) & 0xFF, g = buf.get(off + 1) & 0xFF, b = buf.get(off + 2) & 0xFF;
            out[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
        }
        return out;
    }
}
