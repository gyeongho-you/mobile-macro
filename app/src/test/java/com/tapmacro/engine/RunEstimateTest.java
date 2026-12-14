package com.tapmacro.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.WaitCondition;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class RunEstimateTest {

    private static StepSettings s(int repeat, long delay, long interval, long dur, long rndDelay) {
        StepSettings st = new StepSettings();
        st.repeatCount = repeat;
        st.delayMs = delay;
        st.repeatIntervalMs = interval;
        st.durationMs = dur;
        st.randomDelayMs = rndDelay;
        st.randomDurationMs = 0;
        return st;
    }

    @Test
    public void sumsDelaysPressesAndGapsTimesLoops() {
        List<Step> steps = new ArrayList<>();
        steps.add(Step.tap(1, 1, s(3, 1000, 200, 50, 0)));   // 1000 + 3*50 + 2*200 = 1550
        steps.add(Step.tap(1, 1, s(1, 500, 0, 100, 400)));   // 500+200 + 100 = 800
        RunOptions o = RunOptions.all(2);
        o.loopCount = 4;
        RunEstimate e = RunEstimate.of(steps, o);
        assertEquals(2350, e.perLoopMs);
        assertEquals(9400, e.totalMs);
        assertFalse(e.hasWait);
    }

    @Test
    public void infiniteUsesTimeLimitOrUnknown() {
        List<Step> steps = new ArrayList<>();
        steps.add(Step.tap(1, 1, s(1, 1000, 0, 0, 0)));
        steps.add(Step.waitColor(1, 1, s(1, 0, 0, 0, 0), new WaitCondition()));
        RunOptions o = RunOptions.all(2);
        o.loopCount = 0;
        RunEstimate e = RunEstimate.of(steps, o);
        assertEquals(-1, e.totalMs);
        assertTrue(e.hasWait);
        o.timeLimitMs = 60_000;
        assertEquals(60_000, RunEstimate.of(steps, o).totalMs);
        o.loopCount = 1_000_000;
        assertEquals(60_000, RunEstimate.of(steps, o).totalMs); // 제한이 더 짧으면 제한
    }

    @Test
    public void clockFormat() {
        assertEquals("0:05", RunEstimate.clock(5_400));
        assertEquals("12:30", RunEstimate.clock(750_000));
        assertEquals("1:02:03", RunEstimate.clock(3_723_000));
    }
}
