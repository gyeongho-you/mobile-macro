package com.tapmacro;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 실행 중에 떠 있는 작은 조작 막대: [이동 손잡이] [일시정지/이어하기] [정지].
 * TYPE_ACCESSIBILITY_OVERLAY라 다른 권한 없이 접근성 서비스에서 바로 띄울 수 있다.
 * 매크로 좌표를 가리면 손잡이를 끌어 옮긴다.
 */
class ControlOverlay {

    interface Actions {
        void onPauseResume();

        void onStop();
    }

    private final Context context;
    private final WindowManager wm;
    private final Actions actions;

    private LinearLayout bar;
    private TextView pauseButton;
    private WindowManager.LayoutParams params;

    ControlOverlay(Context context, Actions actions) {
        this.context = context;
        this.wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        this.actions = actions;
    }

    boolean isShown() {
        return bar != null;
    }

    void show(boolean paused) {
        if (bar == null) {
            bar = buildBar();
            params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP | Gravity.START;
            params.x = dp(16);
            params.y = dp(96);
            wm.addView(bar, params);
        }
        pauseButton.setText(paused ? "▶" : "❚❚");
    }

    void hide() {
        if (bar == null) return;
        try {
            wm.removeView(bar);
        } catch (IllegalArgumentException ignored) {
            // 이미 제거됨
        }
        bar = null;
        pauseButton = null;
    }

    @SuppressLint("ClickableViewAccessibility")
    private LinearLayout buildBar() {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xCC202020);
        bg.setCornerRadius(dp(20));
        layout.setBackground(bg);
        layout.setPadding(dp(4), dp(4), dp(4), dp(4));

        TextView handle = button("⠿");
        handle.setOnTouchListener(new DragListener());
        layout.addView(handle);

        pauseButton = button("❚❚");
        pauseButton.setOnClickListener(v -> actions.onPauseResume());
        layout.addView(pauseButton);

        TextView stop = button("■");
        stop.setTextColor(0xFFFF6B6B);
        stop.setOnClickListener(v -> actions.onStop());
        layout.addView(stop);
        return layout;
    }

    private TextView button(String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        tv.setGravity(Gravity.CENTER);
        tv.setMinWidth(dp(44));
        tv.setMinHeight(dp(44));
        return tv;
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, context.getResources().getDisplayMetrics()));
    }

    /** 손잡이를 끌면 막대 전체가 따라 움직인다. */
    private class DragListener implements View.OnTouchListener {
        private float downRawX, downRawY;
        private int startX, startY;

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            if (bar == null) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = e.getRawX();
                    downRawY = e.getRawY();
                    startX = params.x;
                    startY = params.y;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    params.x = startX + Math.round(e.getRawX() - downRawX);
                    params.y = startY + Math.round(e.getRawY() - downRawY);
                    wm.updateViewLayout(bar, params);
                    return true;
                default:
                    return true;
            }
        }
    }
}
