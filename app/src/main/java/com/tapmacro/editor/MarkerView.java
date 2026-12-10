package com.tapmacro.editor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.core.content.ContextCompat;

import com.tapmacro.R;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepType;

import java.util.ArrayList;
import java.util.List;

/**
 * 모든 마커를 화면 전체 크기 View 하나에 직접 그린다 (마커마다 View를 만들지 않음).
 * 마커: 동그라미 + 가운데 단계 번호. 스와이프는 시작점(번호) → 끝점(속 빈 동그라미 + 번호) 화살표.
 *
 * 편집 중: 마커를 끌어 옮기고, 짧게 누르면 선택, 길게 누르면 상세 설정.
 * 실행 중: 터치는 받지 않고(창이 FLAG_NOT_TOUCHABLE) 지금 단계만 강조한다.
 */
@SuppressLint("ViewConstructor")
public class MarkerView extends View {

    public interface Callback {
        void onMarkerTap(int index);

        void onMarkerLongPress(int index);

        /** 끌어서 옮기기가 끝났을 때 (저장용) */
        void onMarkerMoved(int index);

        /** 빈 곳을 눌렀을 때 */
        void onEmptyTap();
    }

    private final Callback callback;
    private final OverlayPrefs prefs;
    private List<Step> steps = new ArrayList<>();
    private int selected = -1;
    private int highlight = -1;
    private boolean running;
    private int screenW, screenH;

    // 편집 중 계산해 두는 값
    private boolean[] visible = new boolean[0];
    private List<MarkerLayout.Group> groups = new ArrayList<>();

    private final float radius;
    private final float touchRadius;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orderLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint contrast = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waitRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** 색 대기 마커 바탕색 (호박색) */
    private final int colorWait = 0xFFB26A00;
    private final Path arrow = new Path();
    private final int colorPrimary, colorOnPrimary, colorSelectedRing, colorRun, colorOnRun, colorEndFill;

    // 터치 상태
    private final int[] offset = new int[2];
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final int touchSlop;
    private MarkerLayout.Hit down;
    private float downX, downY;
    private boolean dragging, longPressed;
    private final Runnable longPress = this::fireLongPress;

    private void fireLongPress() {
        if (down != null && !dragging) {
            longPressed = true;
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            callback.onMarkerLongPress(down.index);
        }
    }

    public MarkerView(Context context, OverlayPrefs prefs, Callback callback) {
        super(context);
        this.prefs = prefs;
        this.callback = callback;
        radius = getResources().getDimension(R.dimen.marker_radius);
        touchRadius = radius * 1.5f; // 손가락이 조금 빗나가도 잡히게
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        colorPrimary = ContextCompat.getColor(context, R.color.overlay_active);
        colorOnPrimary = 0xFFFFFFFF;
        colorSelectedRing = 0xFFFFFFFF;
        colorRun = 0xFF1E7A3C;
        colorOnRun = 0xFFFFFFFF;
        colorEndFill = 0xCCFFFFFF;

        ring.setStyle(Paint.Style.STROKE);
        text.setColor(colorOnPrimary);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextSize(getResources().getDimension(R.dimen.marker_text));
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(dp(3));
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setColor(colorPrimary);
        orderLine.setStyle(Paint.Style.STROKE);
        orderLine.setStrokeWidth(dp(1.5f));
        orderLine.setColor(0xB3FFFFFF);
        orderLine.setPathEffect(new DashPathEffect(new float[]{dp(6), dp(4)}, 0));
        badge.setColor(0xFF1C1C21);
        badgeText.setColor(0xFFFFFFFF);
        badgeText.setTextAlign(Paint.Align.CENTER);
        badgeText.setTypeface(Typeface.DEFAULT_BOLD);
        badgeText.setTextSize(sp(10));
        waitRing.setStyle(Paint.Style.STROKE);
        waitRing.setStrokeWidth(dp(5));
        contrast.setStyle(Paint.Style.STROKE);
        contrast.setStrokeWidth(dp(1.5f));
        contrast.setColor(0x80000000); // 밝은 화면 위에서도 마커 가장자리가 보이게
    }

    public void setScreenSize(int w, int h) {
        screenW = w;
        screenH = h;
    }

    public void setSteps(List<Step> steps) {
        this.steps = steps;
        relayout();
    }

    public void setSelected(int index) {
        selected = index;
        relayout();
    }

    public int getSelected() {
        return selected;
    }

    public void setRunning(boolean running) {
        this.running = running;
        if (!running) highlight = -1;
        relayout();
    }

    /** 실행 중 지금 단계. 보이는 집합이 바뀌는 경우(현재 단계만 모드)만 다시 계산한다. */
    public void setHighlight(int index) {
        if (highlight == index) return;
        highlight = index;
        if (prefs.runDisplay == OverlayPrefs.RunDisplay.CURRENT) relayout();
        else invalidate();
    }

    /** 단계·옵션이 바뀌었을 때 보이는 마커와 묶음을 다시 계산한다. */
    public void relayout() {
        visible = MarkerLayout.visible(steps.size(), selected, highlight, running, prefs);
        groups = MarkerLayout.group(steps, visible, prefs.groupOverlaps && !running, radius * 1.2f);
        invalidate();
    }

    // ---- 그리기 ----

    @Override
    protected void onDraw(Canvas canvas) {
        getLocationOnScreen(offset);
        canvas.save();
        canvas.translate(-offset[0], -offset[1]); // 이후 좌표는 모두 화면 좌표

        if (prefs.orderLines && !running) drawOrderLines(canvas);

        // 스와이프 선과 끝점
        for (int i = 0; i < steps.size(); i++) {
            if (!visible[i]) continue;
            Step s = steps.get(i);
            if (s.type != StepType.SWIPE) continue;
            drawSwipe(canvas, s, i);
        }
        // 시작점(번호) 동그라미
        for (MarkerLayout.Group g : groups) {
            int first = g.members.get(0);
            boolean isSel = g.members.contains(selected);
            boolean isRun = g.members.contains(highlight);
            Step firstStep = steps.get(first);
            if (firstStep.type == StepType.WAIT_COLOR && firstStep.wait != null) {
                // 색 대기: 바깥에 기다리는 색 고리 (검은 테두리로 어떤 배경에서도 보이게)
                float rr = radius + dp(5);
                waitRing.setColor(0xFF000000 | firstStep.wait.color);
                canvas.drawCircle(g.x, g.y, rr, waitRing);
                canvas.drawCircle(g.x, g.y, rr + dp(2.5f), contrast);
                canvas.drawCircle(g.x, g.y, rr - dp(2.5f), contrast);
            }
            drawCircle(canvas, g.x, g.y, String.valueOf(first + 1), isSel, isRun, false,
                    firstStep.type == StepType.WAIT_COLOR ? colorWait : colorPrimary);
            if (g.members.size() > 1) drawBadge(canvas, g.x, g.y, "+" + (g.members.size() - 1));
        }
        canvas.restore();
    }

    private void drawOrderLines(Canvas canvas) {
        Step prev = null;
        for (int i = 0; i < steps.size(); i++) {
            if (!visible[i]) {
                prev = null;
                continue;
            }
            Step s = steps.get(i);
            if (prev != null) {
                float fx = prev.type == StepType.SWIPE ? prev.x2 : prev.x1;
                float fy = prev.type == StepType.SWIPE ? prev.y2 : prev.y1;
                canvas.drawLine(fx, fy, s.x1, s.y1, orderLine);
            }
            prev = s;
        }
    }

    private void drawSwipe(Canvas canvas, Step s, int index) {
        boolean isRun = index == highlight;
        line.setColor(isRun ? colorRun : colorPrimary);
        canvas.drawLine(s.x1, s.y1, s.x2, s.y2, line);
        // 끝점 앞의 화살촉
        double angle = Math.atan2(s.y2 - s.y1, s.x2 - s.x1);
        float tipX = (float) (s.x2 - Math.cos(angle) * radius);
        float tipY = (float) (s.y2 - Math.sin(angle) * radius);
        float wing = dp(9);
        arrow.reset();
        arrow.moveTo(tipX, tipY);
        arrow.lineTo((float) (tipX - Math.cos(angle - 0.5) * wing), (float) (tipY - Math.sin(angle - 0.5) * wing));
        arrow.moveTo(tipX, tipY);
        arrow.lineTo((float) (tipX - Math.cos(angle + 0.5) * wing), (float) (tipY - Math.sin(angle + 0.5) * wing));
        canvas.drawPath(arrow, line);
        drawCircle(canvas, s.x2, s.y2, String.valueOf(index + 1), index == selected, isRun, true, colorPrimary);
    }

    private void drawCircle(Canvas canvas, float x, float y, String label,
                            boolean isSelected, boolean isRun, boolean hollow, int baseColor) {
        int main = isRun ? colorRun : baseColor;
        float r = isSelected ? radius * 1.15f : radius;
        if (hollow) {
            fill.setColor(colorEndFill);
            canvas.drawCircle(x, y, r * 0.85f, fill);
            ring.setColor(main);
            ring.setStrokeWidth(dp(3));
            canvas.drawCircle(x, y, r * 0.85f, ring);
            text.setColor(main);
        } else {
            fill.setColor(main);
            canvas.drawCircle(x, y, r, fill);
            canvas.drawCircle(x, y, r + dp(0.75f), contrast);
            text.setColor(isRun ? colorOnRun : colorOnPrimary);
        }
        if (isSelected) {
            ring.setColor(colorSelectedRing);
            ring.setStrokeWidth(dp(2.5f));
            canvas.drawCircle(x, y, r + dp(2), ring);
            ring.setColor(main);
            ring.setStrokeWidth(dp(2));
            canvas.drawCircle(x, y, r + dp(4.5f), ring);
        }
        // 세 자리 번호도 동그라미 안에 들어가게 글자 크기를 줄인다
        float base = getResources().getDimension(R.dimen.marker_text);
        text.setTextSize(label.length() >= 3 ? base * 0.78f : base);
        float ty = y - (text.descent() + text.ascent()) / 2f;
        canvas.drawText(label, x, ty, text);
    }

    private void drawBadge(Canvas canvas, float x, float y, String label) {
        float bx = x + radius * 0.85f, by = y - radius * 0.85f;
        float br = dp(9);
        canvas.drawCircle(bx, by, br, badge);
        canvas.drawText(label, bx, by - (badgeText.descent() + badgeText.ascent()) / 2f, badgeText);
    }

    // ---- 터치 (편집 중) ----

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getRawX(), y = e.getRawY(); // 화면 좌표
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                down = MarkerLayout.hitTest(steps, visible, groups, x, y, touchRadius);
                downX = x;
                downY = y;
                dragging = false;
                longPressed = false;
                if (down != null) handler.postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (down == null || longPressed) return true;
                if (!dragging && Math.hypot(x - downX, y - downY) > touchSlop) {
                    dragging = true;
                    handler.removeCallbacks(longPress);
                    if (selected != down.index) setSelected(down.index);
                }
                if (dragging) moveTo(down, x, y);
                return true;
            case MotionEvent.ACTION_UP:
                handler.removeCallbacks(longPress);
                if (down == null) {
                    callback.onEmptyTap();
                } else if (dragging) {
                    relayout();
                    callback.onMarkerMoved(down.index);
                } else if (!longPressed) {
                    callback.onMarkerTap(down.index);
                }
                down = null;
                return true;
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPress);
                if (dragging && down != null) {
                    relayout();
                    callback.onMarkerMoved(down.index);
                }
                down = null;
                return true;
            default:
                return true;
        }
    }

    private void moveTo(MarkerLayout.Hit hit, float x, float y) {
        Step s = steps.get(hit.index);
        float cx = clamp(x, 0, Math.max(0, screenW - 1));
        float cy = clamp(y, 0, Math.max(0, screenH - 1));
        if (hit.end) {
            s.x2 = cx;
            s.y2 = cy;
        } else if (s.type == StepType.SWIPE) {
            s.x1 = cx;
            s.y1 = cy;
        } else {
            s.x1 = s.x2 = cx;
            s.y1 = s.y2 = cy;
        }
        relayout();
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private float sp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics());
    }
}
