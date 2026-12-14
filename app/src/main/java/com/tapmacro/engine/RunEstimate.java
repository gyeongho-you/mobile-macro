package com.tapmacro.engine;

import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.StepType;

import java.util.List;

/**
 * 실행에 걸릴 시간 어림. 랜덤 값은 평균(절반)으로 본다.
 * 색 대기는 언제 맞을지 모르므로 0으로 세고 hasWait로 알린다 (표시할 때 "+").
 */
public final class RunEstimate {

    /** 한 바퀴 ms */
    public final long perLoopMs;
    /** 전체 ms. 무한 반복이고 시간 제한도 없으면 -1 */
    public final long totalMs;
    /** 색 대기가 있어서 실제로는 더 걸릴 수 있음 */
    public final boolean hasWait;

    private RunEstimate(long perLoopMs, long totalMs, boolean hasWait) {
        this.perLoopMs = perLoopMs;
        this.totalMs = totalMs;
        this.hasWait = hasWait;
    }

    public static RunEstimate of(List<Step> steps, RunOptions o) {
        int first = Math.max(0, o.start), last = Math.min(o.end, steps.size() - 1);
        long[] full = sum(steps, o, first, last);
        long loop = full[0];
        boolean wait = full[1] != 0;
        // "여기부터 실행": 첫 바퀴만 그 단계부터
        long firstLoop = o.firstStart > first && o.firstStart <= last ? sum(steps, o, o.firstStart, last)[0] : loop;
        long total;
        if (o.loopCount > 0) {
            long rest = o.loopCount - 1L;
            // 값이 아주 크면 곱셈이 넘쳐 음수가 되지 않게
            total = loop > 0 && rest > (Long.MAX_VALUE - firstLoop) / loop ? Long.MAX_VALUE : firstLoop + loop * rest;
        } else {
            total = o.timeLimitMs > 0 ? o.timeLimitMs : -1;
        }
        if (o.timeLimitMs > 0 && total > o.timeLimitMs) total = o.timeLimitMs;
        if (total == Long.MAX_VALUE) total = -1; // 표시할 수 없을 만큼 김
        return new RunEstimate(loop, total, wait);
    }

    /** {first~last 한 바퀴 ms, 색 대기 있음 1/0} */
    private static long[] sum(List<Step> steps, RunOptions o, int first, int last) {
        long loop = 0;
        boolean wait = false;
        for (int i = first; i <= last; i++) {
            Step s = steps.get(i);
            StepSettings st = s.settings;
            if (st == null) continue;
            if (!o.ignoreDelay) loop += st.delayMs + st.randomDelayMs / 2;
            if (s.type == StepType.WAIT_COLOR) {
                wait = true;
                continue;
            }
            int n = o.ignoreRepeat ? 1 : Math.max(1, st.repeatCount);
            long press = st.durationMs + st.randomDurationMs / 2;
            long gap = o.ignoreDelay ? 0 : st.repeatIntervalMs + st.randomDelayMs / 2;
            loop += n * press + (long) (n - 1) * gap;
        }
        return new long[]{loop, wait ? 1 : 0};
    }

    /** 1:05, 12:30, 1:02:03 */
    public static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        long h = s / 3600, m = (s / 60) % 60, sec = s % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec)
                : String.format(java.util.Locale.US, "%d:%02d", m, sec);
    }
}
