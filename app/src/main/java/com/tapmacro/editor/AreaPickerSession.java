package com.tapmacro.editor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.android.material.button.MaterialButton;
import com.tapmacro.R;
import com.tapmacro.ScreenInfo;
import com.tapmacro.model.LearnArea;

/**
 * 학습 범위 고르기. 화면 전체를 덮는 창에 사각형을 그린다 (아래 앱 화면이 그대로 보임).
 * 빈 곳을 끌면 새로 그리고, 안쪽을 끌면 옮기고, 모서리를 끌면 크기를 바꾼다.
 */
final class AreaPickerSession {

    interface Result {
        /** area가 null이면 화면 전체 */
        void picked(LearnArea area);

        void cancelled();
    }

    private final WindowManager wm;
    private final FrameLayout root;
    private final AreaView area;
    private final Result result;
    private boolean done;

    AreaPickerSession(Context themed, WindowManager wm, LearnArea initial, String title, Result result) {
        this.wm = wm;
        this.result = result;
        ScreenInfo screen = ScreenInfo.of(themed);
        root = new FrameLayout(themed);
        area = new AreaView(themed, screen.width, screen.height);
        if (initial != null) area.rect.set(initial.left, initial.top, initial.right, initial.bottom);
        else area.rect.set(0, 0, screen.width, screen.height);
        root.addView(area, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout bar = new LinearLayout(themed);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Overlays.dp(themed, 12);
        bar.setPadding(pad, pad, pad, pad);
        bar.setBackgroundResource(R.drawable.bg_badge);
        bar.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xE0202020));

        TextView hint = new TextView(themed);
        hint.setText(title);
        hint.setTextColor(0xFFFFFFFF);
        hint.setGravity(Gravity.CENTER);
        bar.addView(hint);

        // 버튼 3개는 세로로 쌓는다 (좁은 화면·큰 글꼴에서 글자가 잘리지 않게)
        LinearLayout buttons = new LinearLayout(themed);
        buttons.setOrientation(LinearLayout.VERTICAL);
        buttons.addView(button(themed, R.string.area_ok, v -> finish(true)));
        buttons.addView(button(themed, R.string.area_full, v -> {
            area.rect.set(0, 0, screen.width, screen.height);
            area.invalidate();
        }));
        buttons.addView(button(themed, R.string.cancel, v -> finish(false)));
        bar.addView(buttons);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        lp.bottomMargin = Overlays.dp(themed, 72);
        root.addView(bar, lp);
    }

    private static View button(Context c, int text, View.OnClickListener l) {
        MaterialButton b = new MaterialButton(c, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setText(text);
        b.setMaxLines(1);
        b.setTextColor(0xFFFFFFFF);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Overlays.dp(c, 2);
        b.setLayoutParams(lp);
        return b;
    }

    void show() {
        ScreenInfo screen = ScreenInfo.of(root.getContext());
        wm.addView(root, Overlays.fullScreen(screen.width, screen.height));
    }

    /** 편집기가 닫힐 때: 결과 없이 창만 치운다 */
    void dismiss() {
        done = true;
        Overlays.remove(wm, root);
    }

    private void finish(boolean ok) {
        if (done) return;
        done = true;
        Overlays.remove(wm, root);
        if (!ok) {
            result.cancelled();
            return;
        }
        RectF r = area.rect;
        boolean full = r.left <= 0 && r.top <= 0 && r.right >= area.screenW && r.bottom >= area.screenH;
        result.picked(full ? null : LearnArea.clean(new LearnArea(r.left, r.top, r.right, r.bottom)));
    }

    /** 사각형 그리기·옮기기·크기 바꾸기 */
    private static final class AreaView extends View {
        final RectF rect = new RectF();
        final int screenW, screenH;
        private final Paint dim = new Paint(), stroke = new Paint(Paint.ANTI_ALIAS_FLAG), handle = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float handleR, grab;
        /** 0 없음, 1 새로 그림, 2 옮김, 3~6 모서리(왼위, 오위, 왼아래, 오아래) */
        private int mode;
        private float downX, downY;
        private final RectF start = new RectF();

        AreaView(Context c, int screenW, int screenH) {
            super(c);
            this.screenW = screenW;
            this.screenH = screenH;
            dim.setColor(0x99000000);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(Overlays.dp(c, 2));
            stroke.setColor(0xFF4FC3F7);
            handle.setColor(0xFF4FC3F7);
            handleR = Overlays.dp(c, 9);
            grab = Overlays.dp(c, 36);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            canvas.drawRect(0, 0, w, rect.top, dim);
            canvas.drawRect(0, rect.bottom, w, h, dim);
            canvas.drawRect(0, rect.top, rect.left, rect.bottom, dim);
            canvas.drawRect(rect.right, rect.top, w, rect.bottom, dim);
            canvas.drawRect(rect, stroke);
            canvas.drawCircle(rect.left, rect.top, handleR, handle);
            canvas.drawCircle(rect.right, rect.top, handleR, handle);
            canvas.drawCircle(rect.left, rect.bottom, handleR, handle);
            canvas.drawCircle(rect.right, rect.bottom, handleR, handle);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float x = clampX(e.getX()), y = clampY(e.getY());
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = x;
                    downY = y;
                    start.set(rect);
                    mode = corner(x, y);
                    if (mode == 0) mode = rect.contains(x, y) ? 2 : 1;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (mode == 1) {
                        rect.set(Math.min(downX, x), Math.min(downY, y), Math.max(downX, x), Math.max(downY, y));
                    } else if (mode == 2) {
                        float dx = Math.max(-start.left, Math.min(screenW - start.right, x - downX));
                        float dy = Math.max(-start.top, Math.min(screenH - start.bottom, y - downY));
                        rect.set(start.left + dx, start.top + dy, start.right + dx, start.bottom + dy);
                    } else if (mode >= 3) {
                        float l = start.left, t = start.top, r = start.right, b = start.bottom;
                        if (mode == 3 || mode == 5) l = x;
                        else r = x;
                        if (mode == 3 || mode == 4) t = y;
                        else b = y;
                        rect.set(Math.min(l, r), Math.min(t, b), Math.max(l, r), Math.max(t, b));
                    }
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    // 너무 작게 그렸으면(그냥 톡 누름) 이전 사각형으로
                    if (rect.width() < LearnArea.MIN_SIZE || rect.height() < LearnArea.MIN_SIZE) rect.set(start);
                    mode = 0;
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }

        private int corner(float x, float y) {
            if (near(x, y, rect.left, rect.top)) return 3;
            if (near(x, y, rect.right, rect.top)) return 4;
            if (near(x, y, rect.left, rect.bottom)) return 5;
            if (near(x, y, rect.right, rect.bottom)) return 6;
            return 0;
        }

        private boolean near(float x, float y, float px, float py) {
            return Math.abs(x - px) <= grab && Math.abs(y - py) <= grab;
        }

        private float clampX(float x) {
            return Math.max(0, Math.min(screenW, x));
        }

        private float clampY(float y) {
            return Math.max(0, Math.min(screenH, y));
        }
    }
}
