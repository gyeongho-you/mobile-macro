package com.tapmacro.editor;

import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/** 접근성 오버레이 창을 만들고 붙이는 도우미. */
public final class Overlays {

    private Overlays() {
    }

    /** 위치를 옮길 수 있는 작은 창 (툴바·패널). 기본은 포커스 없음 = 키보드 안 받음. */
    public static WindowManager.LayoutParams floating(int width, int height, boolean focusable) {
        int flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        if (!focusable) flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(width, height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        if (focusable) {
            p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        }
        return p;
    }

    /**
     * 화면 전체(상태바·내비게이션바·노치 포함)를 덮는 창. 마커 좌표 = dispatchGesture 좌표가 되게 한다.
     */
    public static WindowManager.LayoutParams fullScreen(int width, int height) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(width, height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        p.x = 0;
        p.y = 0;
        if (Build.VERSION.SDK_INT >= 30) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            p.setFitInsetsTypes(0);
        } else if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        return p;
    }

    /**
     * 창으로 붙어 있는지. addView 직후에는 isAttachedToWindow()가 다음 화면 갱신 전까지 false라서
     * (그 사이 다시 addView하면 튕기고, 터치 설정을 바꿔도 반영이 안 됨) 부모(창 루트)로 판단한다.
     * removeView하면 부모는 바로 null이 된다.
     */
    public static boolean isAdded(View view) {
        return view != null && view.getParent() != null;
    }

    public static void setTouchable(WindowManager wm, View view, WindowManager.LayoutParams p, boolean touchable) {
        int before = p.flags;
        if (touchable) p.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        else p.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        if (before != p.flags && isAdded(view)) wm.updateViewLayout(view, p);
    }

    public static void remove(WindowManager wm, View view) {
        if (!isAdded(view)) return;
        try {
            wm.removeView(view);
        } catch (IllegalArgumentException ignored) {
            // 이미 제거됨
        }
    }

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }
}
