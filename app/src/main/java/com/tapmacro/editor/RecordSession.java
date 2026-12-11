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

import java.util.ArrayList;
import java.util.List;

/**
 * 녹화 모드: 화면 전체에 투명 창을 덮고 손가락 터치를 기록한다.
 *
 * 전달 모드(기본): 손을 뗀 뒤 창을 잠깐 FLAG_NOT_TOUCHABLE로 바꾸고 같은 제스처를 dispatchGesture로 다시 보낸다.
 *   창이 그대로면 재전송한 제스처가 이 창으로 들어와 아래 앱에 닿지 않는다. 끝나면 다시 터치를 받는다.
 *   한계: 앱 반응이 손을 뗀 뒤로 늦어지고, 길게 누르기·천천히 끌기는 누르는 동안 화면이 따라오지 않는다.
 * 기록만 모드: 앱에 전달하지 않고 기록만 한다.
 *
 * 정지 버튼은 별도 창(막대)이라 그 위의 터치는 기록되지 않는다. 두 손가락 이상 터치는 버린다.
 */
final class RecordSession {

    /** 터치 통과로 바꾼 뒤 제스처를 다시 보내기까지 기다리는 시간 */
    private static final long REPLAY_DELAY_MS = 120;

    interface Host {
        /** 점들을 이은 경로로 제스처를 보낸다. 끝나면(완료·취소·실패) done. */
        void replay(List<float[]> points, long durationMs, Runnable done);

        void onRecordingFinished(List<RecordedStroke> strokes, long startedAt);
    }

    private final Context context;
    private final WindowManager wm;
    private final Host host;
    private final boolean passThrough;
    private final CaptureView capture;
    private final WindowManager.LayoutParams captureParams;
    private final OverlayBar bar;
    private final TextView countText;

    private final List<RecordedStroke> strokes = new ArrayList<>();
    private RecordedStroke current;
    private long startedAt;
    private boolean replaying;
    private boolean active;

    RecordSession(Context themed, WindowManager wm, boolean passThrough, Host host) {
        this.context = themed;
        this.wm = wm;
        this.host = host;
        this.passThrough = passThrough;
        ScreenInfo screen = ScreenInfo.of(themed);
        capture = new CaptureView(themed);
        captureParams = Overlays.fullScreen(screen.width, screen.height);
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
        bar.show(); // 나중에 붙여서 캡처 창보다 위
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
        Overlays.remove(wm, capture);
        bar.hide();
    }

    private void updateCount() {
        countText.setText(context.getString(passThrough ? R.string.record_count_pass : R.string.record_count_only,
                strokes.size()));
    }

    private void onStrokeFinished(RecordedStroke s) {
        strokes.add(s);
        updateCount();
        capture.invalidate();
        if (!passThrough) return;
        // 전달 모드: 터치를 잠깐 통과시키고 같은 제스처를 다시 보낸다
        replaying = true;
        Overlays.setTouchable(wm, capture, captureParams, false);
        List<float[]> path = PathSimplifier.simplify(s.points, Overlays.dp(context, 2));
        // 창 플래그 변경은 시스템에 비동기로 반영된다. 바로 보내면 다시 보낸 제스처가 아직 이 창으로 들어와
        // 앱에 닿지 않는다 (기기에서 "녹화 중 터치가 안 됨"). 반영될 시간을 조금 준 뒤 보낸다.
        capture.postDelayed(() -> {
            if (!active) {
                replaying = false;
                return;
            }
            s.sentAt = SystemClock.uptimeMillis(); // 앱이 이 터치를 받기 시작하는 때
            host.replay(path, Math.min(s.durationMs(), 60_000), () -> {
            s.releasedAt = SystemClock.uptimeMillis();
            replaying = false;
            if (active) Overlays.setTouchable(wm, capture, captureParams, true);
            });
        }, REPLAY_DELAY_MS);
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
            if (replaying) return true;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    current = new RecordedStroke();
                    current.downTime = e.getEventTime();
                    current.points.add(new float[]{e.getRawX(), e.getRawY()});
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    current = null; // 멀티터치는 기록하지 않음
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (current == null) return true;
                    float dx = e.getRawX() - e.getX(), dy = e.getRawY() - e.getY();
                    for (int h = 0; h < e.getHistorySize(); h++) {
                        current.points.add(new float[]{e.getHistoricalX(h) + dx, e.getHistoricalY(h) + dy});
                    }
                    current.points.add(new float[]{e.getRawX(), e.getRawY()});
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    if (current == null) return true;
                    current.points.add(new float[]{e.getRawX(), e.getRawY()});
                    current.upTime = e.getEventTime();
                    RecordedStroke done = current;
                    current = null;
                    onStrokeFinished(done);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    current = null;
                    invalidate();
                    return true;
                default:
                    return true;
            }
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
