package com.tapmacro.capture;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.view.Display;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import com.tapmacro.engine.ScreenProbe;

/**
 * Android 11+ (API 30): 접근성 서비스의 takeScreenshot으로 검사할 때만 한 장 받는다.
 * 동의 창·포그라운드 서비스가 필요 없다. 시스템이 호출 간격을 약 333ms 이상으로 제한한다.
 * 다 쓴 HardwareBuffer와 Bitmap은 바로 해제한다.
 * 화면 복사(수십 ms)는 별도 스레드에서 하고 결과만 메인 스레드로 넘긴다. 그래야 그 사이 예정된 탭이 늦게 나가지 않는다.
 */
@RequiresApi(30)
public final class ScreenshotProbe implements ScreenProbe {

    private final AccessibilityService service;
    /** 화면 복사·픽셀 읽기 전용 스레드 (앱 전체에서 하나) */
    private static final java.util.concurrent.Executor WORKER =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "screen-probe");
                t.setDaemon(true);
                return t;
            });
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());

    public ScreenshotProbe(AccessibilityService service) {
        this.service = service;
    }

    @Override
    public void sample(int[] xs, int[] ys, Callback cb) {
        final long requested = System.nanoTime();
        service.takeScreenshot(Display.DEFAULT_DISPLAY, WORKER,
                new AccessibilityService.TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(@NonNull AccessibilityService.ScreenshotResult result) {
                        long received = System.nanoTime();
                        long copied = received;
                        long copyBytes = 0;
                        HardwareBuffer buffer = result.getHardwareBuffer();
                        int[] colors = null;
                        String error = null;
                        try {
                            Bitmap hw = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                            if (hw == null) {
                                MAIN.post(() -> cb.onError("화면 이미지를 만들 수 없음", false));
                                return;
                            }
                            // HARDWARE 비트맵은 픽셀을 직접 못 읽어서 소프트웨어 비트맵으로 복사
                            Bitmap sw = hw.copy(Bitmap.Config.ARGB_8888, false);
                            hw.recycle();
                            copied = System.nanoTime();
                            if (sw != null) copyBytes = sw.getAllocationByteCount();
                            if (sw == null) {
                                MAIN.post(() -> cb.onError("화면 이미지 복사 실패", false));
                                return;
                            }
                            int[] out = new int[xs.length];
                            for (int i = 0; i < xs.length; i++) {
                                int x = Math.max(0, Math.min(sw.getWidth() - 1, xs[i]));
                                int y = Math.max(0, Math.min(sw.getHeight() - 1, ys[i]));
                                out[i] = sw.getPixel(x, y);
                            }
                            sw.recycle();
                            colors = out;
                        } catch (RuntimeException | OutOfMemoryError e) {
                            // 메모리 부족·잘못된 버퍼: 서비스가 죽지 않게 이번 검사만 실패로 넘긴다
                            error = String.valueOf(e.getMessage());
                        } finally {
                            buffer.close();
                        }
                        double captureMs = (received - requested) / 1e6, copyMs = (copied - received) / 1e6;
                        long bytes = copyBytes;
                        int[] got = colors;
                        String err = error;
                        MAIN.post(() -> {
                            // 성능 기록이 켜져 있을 때만 쌓인다
                            com.tapmacro.PerfMonitor.get(service).recordProbe(captureMs, copyMs, bytes);
                            if (got != null) cb.onColors(got);
                            else if (err != null) cb.onError(err, false);
                        });
                    }

                    @Override
                    public void onFailure(int errorCode) {
                        boolean fatal = errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS
                                || errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY;
                        MAIN.post(() -> cb.onError(describe(errorCode), fatal));
                    }
                });
    }

    private static String describe(int code) {
        switch (code) {
            case AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT:
                return "호출 간격이 너무 짧음";
            case AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW:
                return "보안 화면 (캡처 금지 앱)";
            case AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS:
                return "화면 캡처 권한 없음";
            default:
                return "오류 " + code;
        }
    }
}
