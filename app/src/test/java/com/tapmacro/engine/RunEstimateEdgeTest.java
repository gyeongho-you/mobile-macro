package com.tapmacro.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.WaitCondition;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class RunEstimateEdgeTest {

    private static StepSettings s(int repeat, long delay, long interval, long dur) {
        StepSettings st = new StepSettings();
        st.repeatCount = repeat;
        st.delayMs = delay;
        st.repeatIntervalMs = interval;
        st.durationMs = dur;
        st.randomDelayMs = 0;
        st.randomDurationMs = 0;
        return st;
    }

    @Test
    public void colorWaitCountsOnlyItsDelayNotRepeats() {
        List<Step> steps = new ArrayList<>();
        StepSettings ws = s(5, 300, 1000, 1000);
        steps.add(Step.waitColor(1, 1, ws, new WaitCondition()));
        steps.get(0).settings.repeatCount = 5;
        steps.add(Step.tap(1, 1, s(1, 100, 0, 50)));
        RunEstimate e = RunEstimate.of(steps, RunOptions.all(2));
        assertEquals(300 + 150, e.perLoopMs);
        assertTrue(e.hasWait);
    }

    @Test
    public void ignoreRepeatAndIgnoreDelay() {
        List<Step> steps = new ArrayList<>();
        StepSettings st = s(4, 1000, 200, 50);
        st.randomDelayMs = 400;
        st.randomDurationMs = 20;
        steps.add(Step.tap(1, 1, st));
        RunOptions o = RunOptions.all(1);
        // 기본: 1000+200 + 4*60 + 3*(200+200)
        assertEquals(1200 + 240 + 1200, RunEstimate.of(steps, o).perLoopMs);
        o.ignoreRepeat = true;
        assertEquals(1200 + 60, RunEstimate.of(steps, o).perLoopMs);
        o.ignoreRepeat = false;
        o.ignoreDelay = true;
        assertEquals(240, RunEstimate.of(steps, o).perLoopMs);
    }

    @Test
    public void onlyCountsRunRange() {
        List<Step> steps = new ArrayList<>();
        steps.add(Step.tap(1, 1, s(1, 1000, 0, 0)));
        steps.add(Step.tap(1, 1, s(1, 200, 0, 50)));
        steps.add(Step.tap(1, 1, s(1, 5000, 0, 0)));
        RunOptions o = RunOptions.single(1, false, false);
        assertEquals(250, RunEstimate.of(steps, o).perLoopMs);
        // 끝이 목록보다 뒤여도 넘치지 않음
        o.end = 10;
        assertEquals(5250, RunEstimate.of(steps, o).perLoopMs);
    }

    @Test
    public void emptyListAndMissingSettings() {
        RunEstimate e = RunEstimate.of(new ArrayList<>(), RunOptions.all(0));
        assertEquals(0, e.perLoopMs);
        assertEquals(0, e.totalMs);
        List<Step> steps = new ArrayList<>();
        Step bad = Step.tap(1, 1, new StepSettings());
        bad.settings = null;
        steps.add(bad);
        assertEquals(0, RunEstimate.of(steps, RunOptions.all(1)).perLoopMs);
    }

    @Test
    public void finiteLoopsShorterThanLimitUseLoops() {
        List<Step> steps = new ArrayList<>();
        steps.add(Step.tap(1, 1, s(1, 1000, 0, 0)));
        RunOptions o = RunOptions.all(1);
        o.loopCount = 3;
        o.timeLimitMs = 60_000;
        assertEquals(3000, RunEstimate.of(steps, o).totalMs);
    }

    /**
     * "여기부터 실행"(firstStart)이면 첫 바퀴는 firstStart부터인데 어림은 구간 전체로 센다.
     * 마지막 단계부터 한 번 실행하면 실제로는 1초인데 예상 총 시간이 11초로 나온다.
     */
    @Test
    public void firstStartShortensFirstLoop() {
        List<Step> steps = new ArrayList<>();
        steps.add(Step.tap(1, 1, s(1, 10_000, 0, 0)));
        steps.add(Step.tap(1, 1, s(1, 1_000, 0, 0)));
        RunOptions o = RunOptions.all(2);
        o.firstStart = 1;
        assertEquals(1_000, RunEstimate.of(steps, o).totalMs);
        o.loopCount = 2;
        assertEquals(1_000 + 11_000, RunEstimate.of(steps, o).totalMs);
    }

    /**
     * 값이 모두 허용 상한(반복 999,999회, 간격 1시간)이면 회차 곱셈이 long을 넘쳐 음수가 된다.
     * 예상 총 시간이 0:00으로 보인다. 기대: 넘치지 않거나 "알 수 없음"(-1).
     */
    @Test
    public void hugeValuesDoNotOverflowToNegative() {
        List<Step> steps = new ArrayList<>();
        StepSettings st = s(StepSettings.MAX_REPEAT, StepSettings.MAX_WAIT_MS, StepSettings.MAX_WAIT_MS,
                StepSettings.MAX_DURATION_MS);
        st.randomDelayMs = StepSettings.MAX_WAIT_MS;
        st.randomDurationMs = StepSettings.MAX_DURATION_MS;
        for (int i = 0; i < 3; i++) steps.add(Step.tap(1, 1, st.copy()));
        RunOptions o = RunOptions.all(3);
        o.loopCount = 999_999;
        RunEstimate e = RunEstimate.of(steps, o);
        assertTrue(e.perLoopMs > 0);
        assertTrue("총 시간 " + e.totalMs, e.totalMs > 0 || e.totalMs == -1);
    }
}
