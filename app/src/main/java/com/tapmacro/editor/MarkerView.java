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
 * 마커: 속이 비치는 동그라미 + 가운데 십자(= 실제로 누르는 점) + 오른쪽 위 번호 꼬리표.
 * 스와이프는 시작점 → 끝점(속 빈 동그라미) 화살표.
 * 실행 중: 지금 단계는 초록 + 크게 + 숨 쉬듯 깜빡임, 끝난 단계는 흐리게 (전체 보기일 때).
 *
 * 편집 중: 마커를 끌어 옮기고, 짧게 누르면 선택(선택한 것을 다시 누르면 설정), 길게 누르면 상세 설정.
 * 고정 선택 중에는 그 단계만 잡히고 나머지는 흐리게 잠긴다.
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

        /** 마커를 잡았을 때 true, 놓았을 때 false (잠깐 진하게) */
        default void onMarkerTouch(boolean touching) {
        }

        /** 끌기를 시작했을 때 (마커 옆 툴을 잠깐 숨김) */
        default void onDragStart() {
        }
    }

    private final Callback callback;
    private final OverlayPrefs prefs;
    private List<Step> steps = new ArrayList<>();
    private int selected = -1;
    /** 고정 선택: 이 단계만 고치고 옮길 수 있다 (나머지는 흐리게 잠김). -1이면 없음. */
    private int pinned = -1;
    private boolean hideOthers;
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
    private final Paint cross = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** 실행 중 색 대기 지점을 투명하게 뚫는 붓 (화면 캡처에 마커 색이 섞이지 않게) */
    private final Paint hole = new Paint(Paint.ANTI_ALIAS_FLAG);
    {
        hole.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR));
    }
    private final Paint crossShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tag = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tagText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.RectF tagRect = new android.graphics.RectF();
    /** 끝난 단계 진하기 */
    private static final float DONE_ALPHA = 0.35f;
    /** 고정 선택 중 잠긴 단계 진하기 */
    private static final float LOCKED_ALPHA = 0.3f;
    private static final int COLOR_PINNED = 0xFFF57C00;
    /** 깜빡임: 한 주기를 PULSE_STEPS번에 나눠 PULSE_TICK_MS마다 다시 그린다 (매 프레임 그리지 않아 가볍다) */
    private static final int PULSE_STEPS = 10;
    private static final long PULSE_TICK_MS = 150;
    /** 보이는 마커가 이보다 많으면 깜빡이지 않는다 (한 번 그리는 비용이 커서) */
    private static final int PULSE_MAX_VISIBLE = 200;
    private int pulsePhase;
    private boolean pulsing;
    private final Runnable pulseTick = new Runnable() {
        @Override
        public void run() {
            if (!pulsing || highlight < 0 || !isAttachedToWindow() || !pulseWorthIt()) return;
            pulsePhase = (pulsePhase + 1) % PULSE_STEPS;
            invalidate();
            handler.postDelayed(this, PULSE_TICK_MS);
        }
    };
    /** 번호 문자열 캐시 (그릴 때마다 만들지 않게) */
    private String[] labels = new String[0];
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
        cross.setStyle(Paint.Style.STROKE);
        cross.setStrokeWidth(dp(1.5f));
        cross.setStrokeCap(Paint.Cap.ROUND);
        cross.setColor(0xFFFFFFFF);
        crossShadow.setStyle(Paint.Style.STROKE);
        crossShadow.setStrokeWidth(dp(3.5f));
        crossShadow.setStrokeCap(Paint.Cap.ROUND);
        crossShadow.setColor(0x99000000);
        tagText.setColor(0xFFFFFFFF);
        tagText.setTextAlign(Paint.Align.CENTER);
        tagText.setTypeface(Typeface.DEFAULT_BOLD);
        tagText.setTextSize(sp(11));
    }

    /** 진하기(setAlpha)를 줄 때 화면 크기 임시 레이어를 만들지 않게 한다 (메모리·그리기 비용) */
    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    /** 마커가 안 보이거나(숨김) 너무 많으면 깜빡임을 건너뛴다 */
    private boolean pulseWorthIt() {
        if (prefs.runDisplay == OverlayPrefs.RunDisplay.HIDDEN) return false;
        if (prefs.runDisplay == OverlayPrefs.RunDisplay.CURRENT) return true; // 하나만 그림
        return steps.size() <= PULSE_MAX_VISIBLE;
    }

    /** 실행 중(일시정지 아님)에만 지금 단계를 깜빡인다. 화면이 꺼지면 실행이 일시정지되어 같이 멈춘다. */
    public void setPulsing(boolean on) {
        if (pulsing == on) return;
        pulsing = on;
        handler.removeCallbacks(pulseTick);
        pulsePhase = 0;
        if (on) handler.postDelayed(pulseTick, PULSE_TICK_MS);
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        handler.removeCallbacks(pulseTick);
        handler.removeCallbacks(longPress);
    }

    private String label(int index) {
        if (index >= labels.length) {
            String[] grown = new String[Math.max(index + 1, labels.length * 2)];
            System.arraycopy(labels, 0, grown, 0, labels.length);
            labels = grown;
        }
        if (labels[index] == null) labels[index] = String.valueOf(index + 1);
        return labels[index];
    }

    /** 실행 중 끝난 단계인지 (전체 보기에서 흐리게) */
    private boolean done(int index) {
        return running && highlight >= 0 && index < highlight;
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

    public void setPinned(int index) {
        pinned = index;
        relayout();
    }

    /** 고정 선택 중 이 단계가 잠겼는지 */
    private boolean locked(int index) {
        return pinned >= 0 && index != pinned && !running;
    }

    public float touchRadius() {
        return touchRadius;
    }

    /** 마커 숨기기: 고정한 단계(편집 중)와 지금 실행 중인 단계만 그리고 잡는다 */
    public void setHideOthers(boolean hide) {
        if (hideOthers == hide) return;
        hideOthers = hide;
        relayout();
    }

    public void setRunning(boolean running) {
        this.running = running;
        if (!running) {
            highlight = -1;
            setPulsing(false);
        }
        relayout();
    }

    /** 실행 중 지금 단계. 보이는 집합이 바뀌는 경우(현재 단계만 모드)만 다시 계산한다. */
    public void setHighlight(int index) {
        if (highlight == index) return;
        highlight = index;
        if (pulsing) {
            handler.removeCallbacks(pulseTick);
            pulsePhase = 0;
            handler.postDelayed(pulseTick, PULSE_TICK_MS);
        }
        if (prefs.runDisplay == OverlayPrefs.RunDisplay.CURRENT || hideOthers) relayout();
        else invalidate();
    }

    /** 단계·옵션이 바뀌었을 때 보이는 마커와 묶음을 다시 계산한다. */
    public void relayout() {
        visible = MarkerLayout.visible(steps.size(), selected, highlight, running, prefs);
        if (hideOthers) {
            int keep = !prefs.hiddenKeepActive ? -1 : running ? highlight : pinned;
            boolean[] only = new boolean[steps.size()];
            if (keep >= 0 && keep < only.length) only[keep] = true;
            visible = only;
        }
        groups = MarkerLayout.group(steps, visible, prefs.groupOverlaps && !running, radius * 1.2f);
        invalidate();
    }

    // ---- 그리기 ----

    @Override
    protected void onDraw(Canvas canvas) {
        getLocationOnScreen(offset);
        // 실행 중 색 대기는 마커까지 함께 찍힌 화면에서 색을 읽는다. 확인 지점에 구멍을 뚫으려면 따로 그린 뒤 합친다.
        boolean punch = running && hasWaitStep();
        int layer = punch ? canvas.saveLayer(null, null) : canvas.save();
        canvas.translate(-offset[0], -offset[1]); // 이후 좌표는 모두 화면 좌표

        if (prefs.orderLines && !running) drawOrderLines(canvas);

        // 스와이프 선과 끝점
        for (int i = 0; i < steps.size(); i++) {
            if (!visible[i]) continue;
            Step s = steps.get(i);
            if (s.type != StepType.SWIPE) continue;
            drawSwipe(canvas, s, i);
        }
        // 색 대기의 추가 확인 지점: 첫 지점에서 가는 선 + 기다리는 색 작은 고리
        for (int i = 0; i < steps.size(); i++) {
            if (!visible[i]) continue;
            Step s = steps.get(i);
            if (s.type != StepType.WAIT_COLOR || s.wait == null || s.wait.points == null) continue;
            boolean faded = done(i) && i != highlight;
            for (com.tapmacro.model.WaitPoint p : s.wait.points) drawWaitPoint(canvas, s, p, faded);
        }
        // 시작점(번호) 동그라미
        for (MarkerLayout.Group g : groups) {
            int first = g.members.get(0);
            boolean isSel = g.members.contains(selected);
            boolean isRun = g.members.contains(highlight);
            Step firstStep = steps.get(first);
            if (firstStep.type == StepType.WAIT_COLOR && firstStep.wait != null && !(done(first) && !isRun)) {
                // 색 대기: 바깥에 기다리는 색 고리 (검은 테두리로 어떤 배경에서도 보이게)
                float rr = radius + dp(5);
                waitRing.setColor(0xFF000000 | firstStep.wait.color);
                canvas.drawCircle(g.x, g.y, rr, waitRing);
                canvas.drawCircle(g.x, g.y, rr + dp(2.5f), contrast);
                canvas.drawCircle(g.x, g.y, rr - dp(2.5f), contrast);
            }
            boolean isPinned = g.members.contains(pinned) && !running;
            int base = isPinned ? COLOR_PINNED : firstStep.type == StepType.WAIT_COLOR ? colorWait : colorPrimary;
            drawCircle(canvas, g.x, g.y, label(isPinned ? pinned : first), isSel || isPinned, isRun, false,
                    base, (done(first) && !isRun) || (!isPinned && locked(first)));
            if (g.members.size() > 1) drawBadge(canvas, g.x, g.y, "+" + (g.members.size() - 1));
        }
        if (punch) {
            // 색을 확인하는 점 둘레만 비워 둔다 (보이든 안 보이든 모든 색 대기 단계)
            float hr = dp(HOLE_DP);
            for (Step s : steps) {
                if (s.type != StepType.WAIT_COLOR) continue;
                canvas.drawCircle(s.x1, s.y1, hr, hole);
                if (s.wait != null && s.wait.points != null) {
                    for (com.tapmacro.model.WaitPoint p : s.wait.points) canvas.drawCircle(p.x, p.y, hr, hole);
                }
            }
        }
        canvas.restoreToCount(layer);
    }

    private void drawWaitPoint(Canvas canvas, Step s, com.tapmacro.model.WaitPoint p, boolean faded) {
        float a = faded ? DONE_ALPHA : 1f;
        float rr = radius * 0.55f;
        contrast.setAlpha(Math.round(0x80 * a));
        canvas.drawLine(s.x1, s.y1, p.x, p.y, contrast);
        waitRing.setColor(withAlpha(0xFF000000 | p.color, a));
        canvas.drawCircle(p.x, p.y, rr, waitRing);
        canvas.drawCircle(p.x, p.y, rr + dp(2.5f), contrast);
        canvas.drawCircle(p.x, p.y, rr - dp(2.5f), contrast);
        if (!p.appear) {
            // 사라질 때까지: 사선 하나
            canvas.drawLine(p.x - rr * 0.7f, p.y + rr * 0.7f, p.x + rr * 0.7f, p.y - rr * 0.7f, contrast);
        }
        contrast.setAlpha(0x80);
    }

    /** 색 확인 지점 둘레에 비워 두는 반지름 */
    static final float HOLE_DP = 6f;

    private boolean hasWaitStep() {
        for (Step s : steps) if (s.type == StepType.WAIT_COLOR) return true;
        return false;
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
        boolean isLocked = locked(index);
        boolean faded = (done(index) && !isRun) || isLocked;
        int swipeColor = index == pinned && !running ? COLOR_PINNED : colorPrimary;
        line.setColor(withAlpha(isRun ? colorRun : swipeColor, isLocked ? LOCKED_ALPHA : faded ? DONE_ALPHA : 1f));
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
        drawCircle(canvas, s.x2, s.y2, label(index), index == selected || (index == pinned && !running), isRun, true,
                swipeColor, faded);
    }

    private void drawCircle(Canvas canvas, float x, float y, String label,
                            boolean isSelected, boolean isRun, boolean hollow, int baseColor, boolean faded) {
        int main = isRun ? colorRun : baseColor;
        float a = faded ? DONE_ALPHA : 1f;
        float r = isSelected ? radius * 1.15f : radius;
        if (isRun) {
            // 지금 단계: 크게 + 숨 쉬듯 (0 → 1 → 0)
            float t = pulsing ? (float) Math.sin(Math.PI * pulsePhase / PULSE_STEPS) : 0f;
            r = radius * (1.25f + 0.12f * t);
            ring.setColor(withAlpha(colorRun, 0.5f * (1f - t)));
            ring.setStrokeWidth(dp(3));
            canvas.drawCircle(x, y, r + dp(4) + dp(6) * t, ring);
        }
        if (hollow) {
            fill.setColor(withAlpha(colorEndFill, a * 0.6f));
            canvas.drawCircle(x, y, r * 0.85f, fill);
            ring.setColor(withAlpha(main, a));
            ring.setStrokeWidth(dp(3));
            canvas.drawCircle(x, y, r * 0.85f, ring);
        } else {
            // 속이 비치는 동그라미: 밑의 버튼 글자가 보이게
            fill.setColor(withAlpha(main, a * 0.35f));
            canvas.drawCircle(x, y, r, fill);
            ring.setColor(withAlpha(main, a));
            ring.setStrokeWidth(dp(3));
            canvas.drawCircle(x, y, r - dp(1.5f), ring);
            contrast.setAlpha(Math.round(0x80 * a));
            canvas.drawCircle(x, y, r + dp(0.75f), contrast);
            contrast.setAlpha(0x80);
        }
        if (isSelected) {
            ring.setColor(colorSelectedRing);
            ring.setStrokeWidth(dp(2.5f));
            canvas.drawCircle(x, y, r + dp(2), ring);
            ring.setColor(main);
            ring.setStrokeWidth(dp(2));
            canvas.drawCircle(x, y, r + dp(4.5f), ring);
        }
        // 가운데 십자 = 실제로 누르는 점
        float c = r * 0.35f;
        crossShadow.setAlpha(Math.round(0x99 * a));
        cross.setAlpha(Math.round(0xFF * a));
        canvas.drawLine(x - c, y, x + c, y, crossShadow);
        canvas.drawLine(x, y - c, x, y + c, crossShadow);
        canvas.drawLine(x - c, y, x + c, y, cross);
        canvas.drawLine(x, y - c, x, y + c, cross);
        // 오른쪽 위 번호 꼬리표 (버튼 글자를 덜 가림)
        float tw = tagText.measureText(label) + dp(8);
        float th = dp(16);
        float tx = x + r * 0.55f, ty = y - r * 0.55f - th;
        tagRect.set(tx, ty, tx + Math.max(th, tw), ty + th);
        tag.setColor(withAlpha(main, a));
        canvas.drawRoundRect(tagRect, th / 2, th / 2, tag);
        tagText.setAlpha(Math.round(0xFF * a));
        canvas.drawText(label, tagRect.centerX(),
                tagRect.centerY() - (tagText.descent() + tagText.ascent()) / 2f, tagText);
    }

    private static int withAlpha(int color, float a) {
        int base = (color >>> 24) & 0xFF;
        return (Math.round(base * Math.max(0f, Math.min(1f, a))) << 24) | (color & 0xFFFFFF);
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
                if (down != null && pinned >= 0 && down.index != pinned) {
                    // 고정 선택 중: 묶음 안에 고정 단계가 있으면 그것을 잡고, 아니면 무시 (잠김)
                    down = pinnedHit(x, y);
                }
                downX = x;
                downY = y;
                dragging = false;
                longPressed = false;
                if (down != null) {
                    handler.postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                    callback.onMarkerTouch(true);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (down == null || longPressed) return true;
                if (!dragging && Math.hypot(x - downX, y - downY) > touchSlop) {
                    dragging = true;
                    handler.removeCallbacks(longPress);
                    callback.onDragStart();
                }
                if (dragging) moveTo(down, x, y);
                return true;
            case MotionEvent.ACTION_UP:
                handler.removeCallbacks(longPress);
                if (down != null) callback.onMarkerTouch(false);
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
                if (down != null) callback.onMarkerTouch(false);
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

    /** 고정 단계의 시작점·끝점 중 손가락에 닿는 것 */
    private MarkerLayout.Hit pinnedHit(float x, float y) {
        if (pinned < 0 || pinned >= steps.size()) return null;
        Step s = steps.get(pinned);
        if (s.type == StepType.SWIPE && Math.hypot(x - s.x2, y - s.y2) <= touchRadius) {
            return new MarkerLayout.Hit(pinned, true);
        }
        if (Math.hypot(x - s.x1, y - s.y1) <= touchRadius) return new MarkerLayout.Hit(pinned, false);
        return null;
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
