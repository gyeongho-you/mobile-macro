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
import android.os.Looper;

import com.tapmacro.ScreenInfo;
import com.tapmacro.engine.ScreenProbe;

import java.nio.ByteBuffer;

/**
 * Android 7~10 (API 24~29): MediaProjection으로 화면을 받는다.
 * - 화면을 1/4 크기로 받아 비용을 줄이고, 좌표는 배율로 바꾼다.
 * - 평소에는 VirtualDisplay의 surface를 떼어 두고(setSurface(null)) 검사할 때만 붙인다.
 * - Image의 plane 버퍼에서 필요한 점의 바이트만 읽는다 (Bitmap을 만들지 않음).
 * 사용자 동의(ProjectionPermissionActivity)와 포그라운드 서비스(ProjectionService)를 거쳐 start()된다.
 */
public final class ProjectionProbe implements ScreenProbe {

    private static final int SCALE = 4;
    private static final long FRAME_TIMEOUT_MS = 1500;

    private static ProjectionProbe active;

    private final Handler main = new Handler(Looper.getMainLooper());
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private boolean busy;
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
        int w = Math.max(1, screen.width / SCALE), h = Math.max(1, screen.height / SCALE);
        int dpi = Math.max(1, context.getResources().getDisplayMetrics().densityDpi / SCALE);
        p.projection = mp;
        p.perf = com.tapmacro.PerfMonitor.get(context);
        p.reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2);
        p.display = mp.createVirtualDisplay("tapmacro-probe", w, h, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, null, null, null);
        mp.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                if (active == p) release();
            }
        }, p.main);
        active = p;
    }

    static void release() {
        ProjectionProbe p = active;
        active = null;
        if (p == null) return;
        // 검사 도중 정지하면 예약된 시간 초과가 해제된 화면을 건드리지 않게 먼저 지운다
        p.main.removeCallbacksAndMessages(null);
        if (p.reader != null) p.reader.setOnImageAvailableListener(null, null);
        if (p.display != null) p.display.release();
        if (p.reader != null) p.reader.close();
        if (p.projection != null) p.projection.stop();
        p.display = null;
        p.reader = null;
        p.projection = null;
        p.busy = false;
    }

    @Override
    public void sample(int[] xs, int[] ys, Callback cb) {
        if (active != this) {
            cb.onError("화면 캡처가 해제됨", true);
            return;
        }
        if (busy) {
            cb.onError("이전 검사 진행 중", false);
            return;
        }
        busy = true;
        final long requested = System.nanoTime();
        final boolean[] done = {false};
        Runnable timeout = () -> {
            if (done[0] || active != this) return;
            done[0] = true;
            detach();
            cb.onError("화면을 받지 못함", false);
        };
        reader.setOnImageAvailableListener(r -> {
            if (active != this) return;
            Image image = r.acquireLatestImage();
            if (image == null || done[0]) {
                if (image != null) image.close();
                return;
            }
            done[0] = true;
            main.removeCallbacks(timeout);
            int[] out;
            long received = System.nanoTime();
            try {
                out = read(image, xs, ys);
            } finally {
                image.close();
                detach();
            }
            // 여기는 복사 없이 필요한 점만 읽는다 (복사 0)
            if (perf != null) perf.recordProbe((received - requested) / 1e6, (System.nanoTime() - received) / 1e6, 0);
            cb.onColors(out);
        }, main);
        display.setSurface(reader.getSurface());
        main.postDelayed(timeout, FRAME_TIMEOUT_MS);
    }

    private void detach() {
        busy = false;
        if (active != this) return; // 이미 해제됨
        if (display != null) display.setSurface(null);
        if (reader != null) reader.setOnImageAvailableListener(null, null);
    }

    private static int[] read(Image image, int[] xs, int[] ys) {
        Image.Plane plane = image.getPlanes()[0];
        ByteBuffer buf = plane.getBuffer();
        int pixelStride = plane.getPixelStride(), rowStride = plane.getRowStride();
        int w = image.getWidth(), h = image.getHeight();
        int[] out = new int[xs.length];
        for (int i = 0; i < xs.length; i++) {
            int x = Math.max(0, Math.min(w - 1, xs[i] / SCALE));
            int y = Math.max(0, Math.min(h - 1, ys[i] / SCALE));
            int off = y * rowStride + x * pixelStride;
            int r = buf.get(off) & 0xFF, g = buf.get(off + 1) & 0xFF, b = buf.get(off + 2) & 0xFF;
            out[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
        }
        return out;
    }
}
