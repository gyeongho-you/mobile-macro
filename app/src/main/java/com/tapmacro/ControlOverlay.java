package com.tapmacro;

import android.content.Context;
import android.view.WindowManager;
import android.widget.ImageView;

import com.tapmacro.editor.OverlayBar;
import com.tapmacro.editor.OverlayPrefs;
import com.tapmacro.editor.Overlays;

/**
 * 실행 중에 떠 있는 작은 조작 막대: [이동 손잡이] [일시정지/이어하기] [정지(빨강)] [5/10 단계 · 반복 2/3]
 * 맨 아래 얇은 진행 줄. 진하기는 표시 옵션의 툴바 값을 따른다.
 * 매크로 좌표를 가리면 손잡이를 끌어 옮긴다.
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
    private android.widget.ProgressBar progressBar;
    private String lastProgress = "";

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
            pauseButton = bar.addButton(R.drawable.ic_pause, context.getString(R.string.bar_pause),
                    v -> actions.onPauseResume());
            ImageView stop = bar.addButton(R.drawable.ic_stop, context.getString(R.string.bar_stop),
                    v -> actions.onStop());
            bar.setDanger(stop);
            progressText = bar.addText();
            waitText = bar.addText();
            progressBar = bar.addProgress();
        }
        bar.setRestingAlpha(OverlayPrefs.load(context).barAlpha());
        WindowManager.LayoutParams p = bar.params;
        if (paused) {
            p.flags &= ~WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
            p.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        } else {
            p.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
            p.screenBrightness = dim ? DIM_BRIGHTNESS : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        }
        if (bar.isShown()) wm.updateViewLayout(bar.view, p);
        else bar.show();
        pauseButton.setImageResource(paused ? R.drawable.ic_play : R.drawable.ic_pause);
        String label = context.getString(paused ? R.string.bar_resume : R.string.bar_pause);
        pauseButton.setContentDescription(label);
    }

    void hide() {
        if (bar != null) bar.hide();
        lastProgress = "";
        if (progressText != null) progressText.setVisibility(android.view.View.GONE);
        if (progressBar != null) progressBar.setVisibility(android.view.View.GONE);
    }

    /**
     * 진행 표시. pos는 구간 안에서 1부터, loopCount 0은 무한.
     * 글자가 바뀔 때만 다시 그린다 (빠른 연타에서도 막대를 매번 그리지 않게).
     */
    void setProgress(int pos, int total, int loop, int loopCount) {
        if (progressText == null || total <= 0) return;
        String s;
        if (loopCount == 1) s = context.getString(R.string.run_progress, pos, total);
        else if (loopCount == 0) s = context.getString(R.string.run_progress_loop_inf, pos, total, loop);
        else s = context.getString(R.string.run_progress_loop, pos, total, loop, loopCount);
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
