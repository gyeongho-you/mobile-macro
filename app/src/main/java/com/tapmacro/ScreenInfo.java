package com.tapmacro;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.util.DisplayMetrics;
import android.view.Display;

/**
 * 실제 화면 크기와 회전.
 * dispatchGesture는 상태바·내비게이션바를 포함한 화면 전체 좌표를 쓰므로,
 * 앱 창 크기(getResources().getDisplayMetrics())가 아니라 실제 크기를 써야 한다.
 */
public final class ScreenInfo {
    public final int width;
    public final int height;
    public final int rotation;

    private ScreenInfo(int width, int height, int rotation) {
        this.width = width;
        this.height = height;
        this.rotation = rotation;
    }

    @SuppressWarnings("deprecation") // getRealMetrics: API 24~35 모두에서 동작
    public static ScreenInfo of(Context context) {
        DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        Display display = dm.getDisplay(Display.DEFAULT_DISPLAY);
        DisplayMetrics metrics = new DisplayMetrics();
        display.getRealMetrics(metrics);
        return new ScreenInfo(metrics.widthPixels, metrics.heightPixels, display.getRotation());
    }
}
