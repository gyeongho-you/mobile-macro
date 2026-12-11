package com.tapmacro;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * 터치 테스트: 화면 전체가 터치판이 된다. 어디가 눌렸는지 점으로 남기고, 지금까지 몇 번 눌렸는지,
 * 마지막 간격·누른 시간을 보여 준다. 매크로·녹화가 터치를 빠뜨리지 않는지(연타가 씹히는지) 확인하는 용도.
 * 손가락 하나하나(멀티터치 포함)를 한 번으로 센다.
 */
public class TouchTestActivity extends AppCompatActivity {

    private Board board;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        board = new Board(this);
        root.addView(board, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        int pad = dp(8);
        buttons.setPadding(pad, pad, pad, pad);
        buttons.addView(button(R.string.touch_test_reset, v -> board.reset()));
        buttons.addView(button(R.string.touch_test_exit, v -> finish()));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        root.addView(buttons, bp);
        setContentView(root);
        hideSystemBars();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    /** 상태바·내비게이션바를 숨겨 화면 전체를 쓴다 (가장자리에서 밀면 잠깐 나타남) */
    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
        if (Build.VERSION.SDK_INT >= 28) {
            getWindow().getAttributes().layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
    }

    private Button button(int text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setMaxLines(1);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(8));
        b.setLayoutParams(lp);
        return b;
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    /** 터치판 */
    private static final class Board extends View {
        /** 화면에 남기는 점 개수 (오래된 것부터 지움). 숫자는 계속 센다. */
        private static final int MAX_DOTS = 400;

        private final List<float[]> dots = new ArrayList<>();
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint last = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cross = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;
        private int count;
        private long lastDownAt = -1;
        private long lastInterval = -1;
        private long lastPress = -1;
        /** 손가락별 누른 시각 (pointer id → 시각) */
        private final android.util.SparseArray<Long> downAt = new android.util.SparseArray<>();

        Board(Context c) {
            super(c);
            density = c.getResources().getDisplayMetrics().density;
            setBackgroundColor(0xFF101418);
            dot.setColor(0x6642A5F5);
            last.setColor(0xFFFFCA28);
            last.setStyle(Paint.Style.STROKE);
            last.setStrokeWidth(3 * density);
            cross.setColor(0x99FFCA28);
            cross.setStrokeWidth(1);
            big.setColor(Color.WHITE);
            big.setTextAlign(Paint.Align.CENTER);
            big.setTextSize(56 * density);
            big.setFakeBoldText(true);
            small.setColor(0xCCFFFFFF);
            small.setTextAlign(Paint.Align.CENTER);
            small.setTextSize(15 * density);
        }

        void reset() {
            dots.clear();
            downAt.clear();
            count = 0;
            lastDownAt = -1;
            lastInterval = -1;
            lastPress = -1;
            invalidate();
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int action = e.getActionMasked();
            int i = e.getActionIndex();
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_POINTER_DOWN: {
                    long t = SystemClock.uptimeMillis();
                    count++;
                    if (lastDownAt >= 0) lastInterval = t - lastDownAt;
                    lastDownAt = t;
                    downAt.put(e.getPointerId(i), e.getEventTime());
                    dots.add(new float[]{e.getX(i), e.getY(i)});
                    if (dots.size() > MAX_DOTS) dots.remove(0);
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_POINTER_UP: {
                    Long d = downAt.get(e.getPointerId(i));
                    if (d != null) lastPress = e.getEventTime() - d;
                    downAt.remove(e.getPointerId(i));
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    downAt.clear();
                    return true;
                default:
                    return true;
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float r = 14 * density;
            for (float[] p : dots) canvas.drawCircle(p[0], p[1], r, dot);
            if (!dots.isEmpty()) {
                float[] p = dots.get(dots.size() - 1);
                canvas.drawLine(0, p[1], getWidth(), p[1], cross);
                canvas.drawLine(p[0], 0, p[0], getHeight(), cross);
                canvas.drawCircle(p[0], p[1], r + 4 * density, last);
            }
            float cx = getWidth() / 2f;
            float y = getHeight() * 0.18f;
            Context c = getContext();
            canvas.drawText(c.getString(R.string.touch_test_count, count), cx, y, big);
            y += 30 * density;
            if (dots.isEmpty()) {
                canvas.drawText(c.getString(R.string.touch_test_hint), cx, y, small);
                canvas.drawText(c.getString(R.string.touch_test_hint2), cx, y + 22 * density, small);
                return;
            }
            float[] p = dots.get(dots.size() - 1);
            canvas.drawText(c.getString(R.string.touch_test_position, Math.round(p[0]), Math.round(p[1])), cx, y, small);
            y += 22 * density;
            String interval = lastInterval >= 0 ? c.getString(R.string.touch_test_ms, lastInterval) : "-";
            String press = lastPress >= 0 ? c.getString(R.string.touch_test_ms, lastPress) : "-";
            canvas.drawText(c.getString(R.string.touch_test_timing, interval, press), cx, y, small);
        }
    }
}
