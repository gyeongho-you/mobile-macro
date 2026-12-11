package com.tapmacro.editor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

import com.tapmacro.R;
import com.tapmacro.ScreenInfo;
import com.tapmacro.record.PathSimplifier;
import com.tapmacro.record.RecordedStroke;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * 녹화 모드: 화면 전체를 덮고 손가락 터치를 기록한다.
 *
 * 전달 모드(기본): 기록한 터치를 dispatchGesture로 앱에 다시 보낸다.
 *   다시 보낸 터치가 녹화 창에 막히지 않게, 그 터치가 시작되는 한 점(몇 픽셀)만 잠깐 비켜 준다.
 *   화면은 위·아래·왼쪽·오른쪽 창 4장과 구멍을 막는 작은 "마개" 창으로 덮고, 보낼 때만 마개를 통과로 바꾼다.
 *   (예전처럼 창 전체를 통과로 바꾸면 그동안 누른 터치가 녹화되지 않고 앱으로 바로 가서 단계가 빠졌다)
 *   - 손가락이 닿는 순간 구멍을 그 자리로 옮기기 시작한다. 창 변경이 반영되는 시간(REPLAY_DELAY_MS)이
 *     누르는 시간과 겹쳐서, 손을 뗀 뒤 기다리는 시간이 줄어든다. 누르고 있는 손가락은 처음 닿은 창이
 *     끝까지 받으므로 창을 옮겨도 끊기지 않는다.
 *   - 앞 터치가 전달되는 중에 뗀 터치는 줄을 세워 차례로 보낸다 (그 터치의 지연은 손가락 박자로 저장).
 *   - 실제 손가락이 화면에 닿으면 시스템이 보내던 터치를 취소한다. 그래서 손가락이 화면에 닿아 있는 동안은
 *     보내지 않고, 취소되면 손가락이 떨어진 뒤 다시 보낸다.
 *   - 구멍이 아직 반영되지 않아 보낸 터치가 녹화 창에 도로 들어오면(그 지점에 똑같이 찍힘) 기록하지 않고,
 *     반영 대기 시간을 늘려 다시 보낸다.
 *   한계: 앱 반응이 손을 뗀 뒤로 늦어지고, 길게 누르기·천천히 끌기는 누르는 동안 화면이 따라오지 않는다.
 * 기록만 모드: 앱에 전달하지 않고 기록만 한다 (창 하나).
 *
 * 정지 버튼은 별도 창(막대)이라 그 위의 터치는 기록되지 않는다. 두 손가락 이상 터치는 버린다.
 */
final class RecordSession {

    /** 창 변경(구멍 옮기기·마개 열기)이 시스템에 반영되기를 기다리는 시간 (처음 값) */
    private static final long REPLAY_DELAY_MS = 120;
    /** 보낸 터치가 녹화 창에 도로 들어올 때마다 대기를 이만큼 늘린다 (기기마다 반영 속도가 다르다) */
    private static final long REPLAY_DELAY_STEP_MS = 40;
    private static final long REPLAY_DELAY_MAX_MS = 400;
    /** 구멍 한 변 (px). 다시 보내는 터치는 정확히 한 점에 찍히므로 몇 픽셀이면 된다. */
    private static final int HOLE_PX = 3;
    /** 줄에 선 다음 터치가 열린 구멍에서 이만큼(dp) 안이면 구멍을 옮기지 않고 그 자리로 보낸다 (같은 버튼 연타) */
    private static final int NEAR_DP = 8;
    /** 한 터치를 보내 보는 최대 횟수 (취소·도로 들어옴 포함) */
    private static final int MAX_ATTEMPTS = 8;

    interface Host {
        /** 점들을 이은 경로로 제스처를 보낸다. 끝나면 done(끝까지 갔으면 true, 취소·실패면 false). */
        void replay(List<float[]> points, long durationMs, java.util.function.Consumer<Boolean> done);

        void onRecordingFinished(List<RecordedStroke> strokes, long startedAt);
    }

    private final Context context;
    private final WindowManager wm;
    private final Host host;
    private final boolean passThrough;
    private final int screenW, screenH;
    /** 녹화한 점을 그리는 화면 전체 창. 기록만 모드에서는 이 창이 터치도 받는다. */
    private final CaptureView capture;
    private final WindowManager.LayoutParams captureParams;
    /** 전달 모드에서 터치를 받는 창: 위·아래·왼쪽·오른쪽, 마개 */
    private final TouchPane[] panes = new TouchPane[5];
    private final WindowManager.LayoutParams[] paneParams = new WindowManager.LayoutParams[5];
    private static final int PLUG = 4;
    private final OverlayBar bar;
    private final TextView countText;

    private final List<RecordedStroke> strokes = new ArrayList<>();
    private final ArrayDeque<RecordedStroke> pending = new ArrayDeque<>();
    private RecordedStroke current;
    /** 지금 손가락 하나를 받고 있는 창. 다른 창에 손가락이 또 닿으면 멀티터치로 보고 버린다. */
    private View currentOwner;
    private boolean multiTouch;
    private long startedAt;
    private boolean active;

    // 구멍 상태
    private int holeX = Integer.MIN_VALUE, holeY = Integer.MIN_VALUE;
    private boolean plugOpen;
    /** 마지막 창 변경이 반영됐다고 보는 시각 */
    private long holeReadyAt;
    private boolean inFlight;
    private long replayDelayMs = REPLAY_DELAY_MS;
    /** 보내는 중인 터치가 녹화 창에 도로 들어왔음 (앱에 안 닿음) */
    private boolean echoed;
    /** 도로 들어온 터치의 나머지 이벤트를 버릴 창 */
    private View echoOwner;
    /** 보내는 동안 실제 손가락이 닿았음 (그래서 취소됐다면 횟수 제한에 세지 않는다: 손을 멈추면 결국 보내진다) */
    private boolean touchedWhileSending;
    /** 끝내 앱에 못 보낸 터치 수 */
    private int failed;
    private final Runnable pump = this::pump;

    RecordSession(Context themed, WindowManager wm, boolean passThrough, Host host) {
        this.context = themed;
        this.wm = wm;
        this.host = host;
        this.passThrough = passThrough;
        ScreenInfo screen = ScreenInfo.of(themed);
        screenW = screen.width;
        screenH = screen.height;
        capture = new CaptureView(themed);
        captureParams = Overlays.fullScreen(screenW, screenH);
        if (passThrough) {
            // 그리기만: 터치는 아래 창들이 받는다
            captureParams.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            for (int i = 0; i < panes.length; i++) {
                panes[i] = new TouchPane(themed);
                paneParams[i] = Overlays.fullScreen(screenW, screenH);
            }
            layoutHole(-HOLE_PX * 4, -HOLE_PX * 4); // 처음에는 화면 밖에 (마개도 닫힘)
        }
        bar = new OverlayBar(themed, wm, Overlays.dp(themed, 16), Overlays.dp(themed, 96));
        ImageView stop = bar.addButton(R.drawable.ic_stop, themed.getString(R.string.record_stop), v -> stop());
        bar.setDanger(stop);
        countText = bar.addText();
        countText.setVisibility(View.VISIBLE);
        updateCount();
    }

    void start() {
        active = true;
        startedAt = SystemClock.uptimeMillis();
        wm.addView(capture, captureParams);
        if (passThrough) {
            for (int i = 0; i < panes.length; i++) wm.addView(panes[i], paneParams[i]);
        }
        bar.show(); // 나중에 붙여서 녹화 창들보다 위
    }

    /** 정지하고 결과를 넘긴다 */
    void stop() {
        if (!active) return;
        finishWindows();
        host.onRecordingFinished(new ArrayList<>(strokes), startedAt);
    }

    /** 결과 없이 닫기 (편집기를 닫을 때) */
    void cancel() {
        if (!active) return;
        finishWindows();
    }

    private void finishWindows() {
        active = false;
        current = null;
        pending.clear();
        capture.removeCallbacks(pump);
        Overlays.remove(wm, capture);
        for (TouchPane pane : panes) Overlays.remove(wm, pane);
        bar.hide();
    }

    private void updateCount() {
        String text = context.getString(passThrough ? R.string.record_count_pass : R.string.record_count_only,
                strokes.size());
        if (failed > 0) text += context.getString(R.string.record_failed, failed);
        countText.setText(text);
    }

    // ---- 구멍 ----

    /** 구멍을 (cx, cy) 픽셀에 맞추고 마개는 닫는다 (창 위치만 계산, 붙어 있으면 반영) */
    private void layoutHole(int cx, int cy) {
        holeX = cx;
        holeY = cy;
        plugOpen = false;
        int hx = cx - HOLE_PX / 2, hy = cy - HOLE_PX / 2;
        int hx2 = hx + HOLE_PX, hy2 = hy + HOLE_PX;
        int top = clamp(hy, 0, screenH), bottom = clamp(hy2, 0, screenH);
        int left = clamp(hx, 0, screenW), right = clamp(hx2, 0, screenW);
        place(0, 0, 0, screenW, top);                         // 위
        place(1, 0, bottom, screenW, screenH - bottom);       // 아래
        place(2, 0, top, left, bottom - top);                 // 왼쪽
        place(3, right, top, screenW - right, bottom - top);  // 오른쪽
        place(PLUG, left, top, right - left, bottom - top);   // 마개
        WindowManager.LayoutParams plug = paneParams[PLUG];
        plug.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        for (int i = 0; i < panes.length; i++) {
            if (Overlays.isAdded(panes[i])) wm.updateViewLayout(panes[i], paneParams[i]);
        }
    }

    private void place(int i, int x, int y, int w, int h) {
        WindowManager.LayoutParams p = paneParams[i];
        p.x = x;
        p.y = y;
        p.width = Math.max(0, w);
        p.height = Math.max(0, h);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** 구멍을 (cx, cy)로 옮기고 마개를 연다. 이미 그 상태면 아무것도 안 한다. */
    private void openHoleAt(int cx, int cy) {
        if (holeX == cx && holeY == cy && plugOpen) return;
        if (holeX != cx || holeY != cy) layoutHole(cx, cy);
        plugOpen = true;
        Overlays.setTouchable(wm, panes[PLUG], paneParams[PLUG], false);
        holeReadyAt = SystemClock.uptimeMillis() + replayDelayMs;
    }

    private void closePlug() {
        if (!plugOpen) return;
        plugOpen = false;
        Overlays.setTouchable(wm, panes[PLUG], paneParams[PLUG], true);
    }

    private static int px(float v) {
        return Math.round(v);
    }

    // ---- 기록 ----

    private void onStrokeFinished(RecordedStroke s) {
        strokes.add(s);
        updateCount();
        capture.invalidate();
        if (!passThrough) return;
        s.queued = inFlight || !pending.isEmpty();
        pending.add(s);
        pump();
    }

    /** 줄 맨 앞 터치를 보낼 수 있으면 보낸다 */
    private void pump() {
        capture.removeCallbacks(pump);
        if (!active || inFlight || pending.isEmpty()) return;
        // 실제 손가락이 화면에 있으면 보낸 터치가 바로 취소되므로, 떨어질 때까지 기다린다 (UP에서 다시 부름)
        if (fingerDown()) return;
        RecordedStroke s = pending.peek();
        if (!nearHole(s)) openHoleAt(px(s.startX()), px(s.startY()));
        else if (!plugOpen) openHoleAt(holeX, holeY);
        long wait = holeReadyAt - SystemClock.uptimeMillis();
        if (wait > 0) {
            capture.postDelayed(pump, wait);
            return;
        }
        pending.poll();
        send(s);
    }

    /** 이 터치를 지금 구멍 자리로 보내도 되는지 (구멍을 옮기면 반영을 또 기다려야 해서) */
    private boolean nearHole(RecordedStroke s) {
        if (holeX == Integer.MIN_VALUE) return false;
        float near = Overlays.dp(context, NEAR_DP);
        return Math.abs(s.startX() - holeX) <= near && Math.abs(s.startY() - holeY) <= near;
    }

    private boolean fingerDown() {
        return currentOwner != null || echoOwner != null || multiTouch;
    }

    private void send(RecordedStroke s) {
        inFlight = true;
        echoed = false;
        touchedWhileSending = false;
        s.attempts++;
        s.sentAt = SystemClock.uptimeMillis(); // 앱이 이 터치를 받기 시작하는 때 (다시 보내면 그 시각)
        List<float[]> simplified = PathSimplifier.simplify(s.points, Overlays.dp(context, 2));
        // 구멍 자리에서 시작하도록 경로 전체를 옮긴다 (가까운 연타는 구멍을 옮기지 않으므로 몇 픽셀 다를 수 있음).
        // 단계에 저장되는 좌표는 손가락이 누른 그대로다.
        float dx = holeX - s.startX(), dy = holeY - s.startY();
        List<float[]> path = new ArrayList<>(simplified.size());
        for (float[] q : simplified) path.add(new float[]{q[0] + dx, q[1] + dy});
        host.replay(path, Math.min(s.durationMs(), 60_000), completed -> {
            inFlight = false;
            if (!active) return;
            boolean delivered = completed && !echoed;
            if (!completed && touchedWhileSending) s.attempts--; // 손가락 때문에 취소된 것은 세지 않음
            if (echoed) {
                // 구멍이 아직 안 열려 녹화 창이 받았다: 기다리는 시간을 늘린다
                replayDelayMs = Math.min(REPLAY_DELAY_MAX_MS, replayDelayMs + REPLAY_DELAY_STEP_MS);
                holeReadyAt = SystemClock.uptimeMillis() + replayDelayMs;
            }
            if (!delivered && s.attempts < MAX_ATTEMPTS) {
                pending.addFirst(s); // 구멍은 열린 채로 두고 다시 보낸다
                pump();
                return;
            }
            if (!delivered) {
                failed++;
                updateCount();
            }
            s.releasedAt = SystemClock.uptimeMillis();
            // 다음 터치가 가까우면 구멍을 연 채로 바로 보낸다. 아니면 막는다.
            RecordedStroke next = pending.peek();
            if (next == null || !nearHole(next)) closePlug();
            pump();
        });
    }

    /** 손가락이 닿았을 때: 앞에 보낼 것이 없으면 구멍을 미리 이 자리로 옮겨 둔다 */
    private void prepareHole(float x, float y) {
        if (!passThrough || inFlight || !pending.isEmpty()) return;
        openHoleAt(px(x), px(y));
    }

    /** 녹화 창들이 받은 터치를 처리한다 */
    private void handleTouch(View owner, MotionEvent e) {
        if (owner == echoOwner) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                echoOwner = null;
                pump();
            }
            return;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (inFlight && Math.abs(px(e.getRawX()) - holeX) <= HOLE_PX
                        && Math.abs(px(e.getRawY()) - holeY) <= HOLE_PX) {
                    // 방금 보낸 터치가 구멍이 열리기 전에 녹화 창으로 들어왔다 → 기록하지 않음
                    echoed = true;
                    echoOwner = owner;
                    return;
                }
                if (inFlight) touchedWhileSending = true;
                if (current != null || multiTouch) {
                    // 다른 창에서 손가락이 하나 더 닿음 → 멀티터치, 둘 다 버린다
                    current = null;
                    multiTouch = true;
                    capture.invalidate();
                    return;
                }
                current = new RecordedStroke();
                currentOwner = owner;
                current.downTime = e.getEventTime();
                current.points.add(new float[]{e.getRawX(), e.getRawY()});
                prepareHole(e.getRawX(), e.getRawY());
                return;
            case MotionEvent.ACTION_POINTER_DOWN:
                current = null; // 멀티터치는 기록하지 않음
                multiTouch = true;
                capture.invalidate();
                return;
            case MotionEvent.ACTION_MOVE:
                if (current == null || owner != currentOwner) return;
                float dx = e.getRawX() - e.getX(), dy = e.getRawY() - e.getY();
                for (int h = 0; h < e.getHistorySize(); h++) {
                    current.points.add(new float[]{e.getHistoricalX(h) + dx, e.getHistoricalY(h) + dy});
                }
                current.points.add(new float[]{e.getRawX(), e.getRawY()});
                capture.invalidate();
                return;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (owner == currentOwner) currentOwner = null;
                if (current == null || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    current = null;
                    if (currentOwner == null) multiTouch = false;
                    capture.invalidate();
                    pump(); // 손가락이 떨어졌으니 기다리던 전달을 보낸다
                    return;
                }
                current.points.add(new float[]{e.getRawX(), e.getRawY()});
                current.upTime = e.getEventTime();
                RecordedStroke done = current;
                current = null;
                multiTouch = false;
                onStrokeFinished(done);
                return;
            default:
        }
    }

    /** 전달 모드에서 터치를 받는 투명 창 (그리지 않음) */
    @SuppressLint("ViewConstructor")
    private final class TouchPane extends View {
        TouchPane(Context c) {
            super(c);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            handleTouch(this, e);
            return true;
        }
    }

    /** 터치를 받는 투명 화면. 기록한 위치에 작은 점과 번호를 보여 준다. */
    @SuppressLint("ViewConstructor")
    private final class CaptureView extends View {
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trail = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] offset = new int[2];

        CaptureView(Context c) {
            super(c);
            setBackgroundColor(0x14000000); // 녹화 중임을 알 수 있게 아주 살짝 어둡게
            dot.setColor(0xCCD32F2F);
            trail.setColor(0x99D32F2F);
            trail.setStyle(Paint.Style.STROKE);
            trail.setStrokeWidth(Overlays.dp(c, 3));
            label.setColor(0xFFFFFFFF);
            label.setTextAlign(Paint.Align.CENTER);
            label.setTextSize(Overlays.dp(c, 11));
            label.setFakeBoldText(true);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            handleTouch(this, e); // 기록만 모드에서만 이 창이 터치를 받는다
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            getLocationOnScreen(offset);
            canvas.save();
            canvas.translate(-offset[0], -offset[1]);
            float r = Overlays.dp(getContext(), 10);
            for (int i = 0; i < strokes.size(); i++) {
                RecordedStroke s = strokes.get(i);
                if (s.points.size() > 1 && s.maxDistanceFromStart() > Overlays.dp(getContext(), 8)) {
                    canvas.drawLine(s.startX(), s.startY(), s.endX(), s.endY(), trail);
                }
                canvas.drawCircle(s.startX(), s.startY(), r, dot);
                canvas.drawText(String.valueOf(i + 1), s.startX(),
                        s.startY() - (label.descent() + label.ascent()) / 2f, label);
            }
            if (current != null && current.points.size() > 1) {
                float[] prev = current.points.get(0);
                for (float[] p : current.points) {
                    canvas.drawLine(prev[0], prev[1], p[0], p[1], trail);
                    prev = p;
                }
            }
            canvas.restore();
        }
    }
}
