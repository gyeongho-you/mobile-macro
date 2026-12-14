package com.tapmacro;

import android.content.Context;
import android.view.WindowManager;
import android.widget.ImageView;

import com.tapmacro.editor.OverlayBar;
import com.tapmacro.editor.Overlays;

/**
 * 실행 중에 떠 있는 작은 조작 막대: [이동 손잡이] [일시정지/이어하기] [정지(빨강)] [5/10 단계 · 반복 2/3]
 * 맨 아래 얇은 진행 줄.
 * 실행을 시작할 때 매크로가 누르는 점에서 가장 먼 모서리·가장자리로 스스로 옮기고,
 * 끌어서 점 위에 놓으면 알리고 다시 먼 곳으로 밀어 낸다 (막대 밑의 점은 앱 대신 막대가 눌리므로).
 *
 * 이 창이 실행 중에만 화면 켜짐 유지(FLAG_KEEP_SCREEN_ON)와 밝기 최저(screenBrightness)를 건다.
 * 시스템 밝기 설정은 건드리지 않으므로, 일시정지·정지하면 원래 밝기로 바로 돌아온다.
 */
class ControlOverlay {

    interface Actions {
        void onPauseResume();

        void onStop();
    }

    /** 밝기 최저 값 (0은 일부 기기에서 화면이 완전히 꺼진 것처럼 보여서 살짝 띄움) */
    private static final float DIM_BRIGHTNESS = 0.01f;

    private final Context context;
    private final WindowManager wm;
    private final Actions actions;
    private OverlayBar bar;
    private ImageView pauseButton;
    private android.widget.TextView waitText;
    private android.widget.TextView progressText;
    /** 실행된 시간 / 총 시간 */
    private android.widget.TextView timeText;
    private final android.os.Handler clockHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private java.util.function.LongSupplier elapsed;
    private com.tapmacro.engine.RunEstimate estimate;
    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            updateTime();
            clockHandler.postDelayed(this, 1000);
        }
    };
    private android.widget.ProgressBar progressBar;
    private String lastProgress = "";
    /** 피할 점들. 새로 실행할 때 정해 주면 다음 show에서 자리를 잡는다. */
    private java.util.List<float[]> avoid = new java.util.ArrayList<>();
    private boolean placePending;

    void setAvoidPoints(java.util.List<float[]> points) {
        avoid = points;
        placePending = true;
    }

    ControlOverlay(Context context, Actions actions) {
        this.context = context;
        this.wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        this.actions = actions;
    }

    /**
     * @param paused 일시정지 중이면 화면 켜짐 유지·밝기 최저를 풀고 ▶ 버튼을 보인다
     * @param dim    실행 중 밝기 최저
     */
    void show(boolean paused, boolean dim) {
        if (bar == null) {
            bar = new OverlayBar(context, wm, Overlays.dp(context, 16), Overlays.dp(context, 96));
            bar.setOnMoved(this::onMoved);
            pauseButton = bar.addButton(R.drawable.ic_pause, context.getString(R.string.bar_pause),
                    v -> actions.onPauseResume());
            ImageView stop = bar.addButton(R.drawable.ic_stop, context.getString(R.string.bar_stop),
                    v -> actions.onStop());
            bar.setDanger(stop);
            progressText = bar.addText();
            timeText = bar.addText();
            waitText = bar.addText();
            progressBar = bar.addProgress();
        }
        WindowManager.LayoutParams p = bar.params;
        if (paused) {
            p.flags &= ~WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
            p.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        } else {
            p.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
            p.screenBrightness = dim ? DIM_BRIGHTNESS : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        }
        if (placePending) {
            placePending = false;
            place();
        }
        if (bar.isShown()) wm.updateViewLayout(bar.view, p);
        else bar.show();
        pauseButton.setImageResource(paused ? R.drawable.ic_play : R.drawable.ic_pause);
        String label = context.getString(paused ? R.string.bar_resume : R.string.bar_pause);
        pauseButton.setContentDescription(label);
    }

    /**
     * 점에서 가장 먼 후보 자리로.
     * 실행이 시작되면 막대 오른쪽에 단계·반복·대기 글자가 붙어 막대가 넓어진다. 지금(글자 없는) 크기로 자리를 잡으면
     * 넓어진 막대가 누르는 점을 덮을 수 있어서, 글자가 가장 길게 붙은 크기로 재서 자리를 잡는다.
     */
    private void place() {
        int[] wh = largestSize();
        ScreenInfo screen = ScreenInfo.of(context);
        int[] xy = BarPlacer.best(avoid, screen.width, screen.height, wh[0], wh[1], Overlays.dp(context, 8));
        bar.params.x = xy[0];
        bar.params.y = xy[1];
    }

    /** 진행·대기 글자가 가장 길게 붙었을 때의 막대 크기 {w, h} */
    private int[] largestSize() {
        CharSequence p = progressText.getText(), wt = waitText.getText(), tt = timeText.getText();
        int pv = progressText.getVisibility(), wv = waitText.getVisibility(), bv = progressBar.getVisibility();
        int tv = timeText.getVisibility();
        progressText.setText(context.getString(R.string.verify_learn_short) + " · "
                + context.getString(R.string.run_progress_loop, 9999, 9999, 9999, 9999));
        waitText.setText(context.getString(R.string.wait_remaining, 3600));
        timeText.setText(context.getString(R.string.run_time_total_wait, "99:59:59", "99:59:59"));
        timeText.setVisibility(android.view.View.VISIBLE);
        progressText.setVisibility(android.view.View.VISIBLE);
        waitText.setVisibility(android.view.View.VISIBLE);
        progressBar.setVisibility(android.view.View.VISIBLE);
        bar.view.measure(android.view.View.MeasureSpec.UNSPECIFIED, android.view.View.MeasureSpec.UNSPECIFIED);
        int[] wh = {bar.view.getMeasuredWidth(), bar.view.getMeasuredHeight()};
        progressText.setText(p);
        waitText.setText(wt);
        timeText.setText(tt);
        timeText.setVisibility(tv);
        progressText.setVisibility(pv);
        waitText.setVisibility(wv);
        progressBar.setVisibility(bv);
        return wh;
    }

    /** 끌어서 놓았을 때: 점을 가리면 다시 먼 곳으로 (글자가 길어져도 안 덮게 가장 넓은 크기로 본다) */
    private void onMoved() {
        if (bar == null || avoid.isEmpty()) return;
        int[] wh = largestSize();
        int w = wh[0], h = wh[1];
        if (!BarPlacer.covers(avoid, bar.params.x, bar.params.y, w, h, Overlays.dp(context, 4))) return;
        place();
        if (bar.isShown()) wm.updateViewLayout(bar.view, bar.params);
        android.widget.Toast.makeText(context, R.string.control_bar_covers, android.widget.Toast.LENGTH_SHORT).show();
    }

    /** 실행 시작: 총 시간 어림과 실행된 시간을 읽을 곳. 1초마다 갱신한다. */
    void startClock(com.tapmacro.engine.RunEstimate e, java.util.function.LongSupplier elapsedMs) {
        estimate = e;
        elapsed = elapsedMs;
        clockHandler.removeCallbacks(clockTick);
        clockHandler.post(clockTick);
    }

    private void updateTime() {
        if (timeText == null || elapsed == null) return;
        String done = com.tapmacro.engine.RunEstimate.clock(elapsed.getAsLong());
        String s;
        if (estimate == null || estimate.totalMs < 0) s = done;
        else {
            String all = com.tapmacro.engine.RunEstimate.clock(estimate.totalMs);
            s = context.getString(estimate.hasWait ? R.string.run_time_total_wait : R.string.run_time_total, done, all);
        }
        timeText.setText(s);
        timeText.setVisibility(android.view.View.VISIBLE);
    }

    void hide() {
        if (bar != null) bar.hide();
        clockHandler.removeCallbacks(clockTick);
        elapsed = null;
        if (timeText != null) timeText.setVisibility(android.view.View.GONE);
        lastProgress = "";
        if (progressText != null) progressText.setVisibility(android.view.View.GONE);
        if (progressBar != null) progressBar.setVisibility(android.view.View.GONE);
    }

    /**
     * 진행 표시. pos는 구간 안에서 1부터, loopCount 0은 무한.
     * 글자가 바뀔 때만 다시 그린다 (빠른 연타에서도 막대를 매번 그리지 않게).
     */
    /** 실행 막대 진행 글자 앞에 붙는 말 ("학습 · " 등). 없으면 "". */
    private String modePrefix = "";

    void setModeLabel(String label) {
        modePrefix = label == null || label.isEmpty() ? "" : label + " · ";
        lastProgress = null;
    }

    void setProgress(int pos, int total, int loop, int loopCount) {
        if (progressText == null || total <= 0) return;
        String s;
        if (loopCount == 1) s = context.getString(R.string.run_progress, pos, total);
        else if (loopCount == 0) s = context.getString(R.string.run_progress_loop_inf, pos, total, loop);
        else s = context.getString(R.string.run_progress_loop, pos, total, loop, loopCount);
        s = modePrefix + s;
        if (s.equals(lastProgress)) return;
        lastProgress = s;
        progressText.setText(s);
        progressText.setVisibility(android.view.View.VISIBLE);
        long done = loopCount > 0 ? (long) (loop - 1) * total + pos : pos;
        long all = loopCount > 0 ? (long) loopCount * total : total;
        progressBar.setProgress((int) (1000 * done / Math.max(1, all)));
        progressBar.setVisibility(android.view.View.VISIBLE);
    }

    /** 색 대기 남은 시간. 음수면 숨김. */
    void setWaitRemaining(long remainingMs) {
        if (waitText == null) return;
        if (remainingMs < 0) {
            waitText.setVisibility(android.view.View.GONE);
            return;
        }
        waitText.setText(context.getString(R.string.wait_remaining, (remainingMs + 999) / 1000));
        waitText.setVisibility(android.view.View.VISIBLE);
    }
}
