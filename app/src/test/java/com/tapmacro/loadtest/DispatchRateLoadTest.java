package com.tapmacro.loadtest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.tapmacro.engine.GestureBatch;
import com.tapmacro.engine.GesturePlanner;
import com.tapmacro.engine.MacroRunner;
import com.tapmacro.engine.RunOptions;
import com.tapmacro.model.Macro;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;

import org.junit.Test;

import java.util.Random;

/** (c) 빠른 연타의 최악 전송 빈도, 묶음 제약(20 stroke, 60초) */
public class DispatchRateLoadTest {

    private static final long MINUTE = 60_000;

    private static final class Result {
        long dispatches, strokes, posts, logs;
        int maxStrokes;
        long maxBatchMs, violations;
    }

    private static Result run(long intervalMs, long durationMs, long overheadMs, boolean batch, boolean ignoreDelay) {
        SimClock clock = new SimClock();
        SimSink sink = new SimSink(clock, overheadMs);
        MacroRunner runner = new MacroRunner(clock, sink, new GesturePlanner(new Random(11)));
        long[] logs = {0};
        runner.setListener(new MacroRunner.Listener() {
            @Override
            public void log(String message) {
                logs[0]++;
            }
        });
        StepSettings s = new StepSettings();
        s.repeatCount = Integer.MAX_VALUE;
        s.repeatIntervalMs = intervalMs;
        s.delayMs = 0;
        s.durationMs = durationMs;
        Macro m = new Macro();
        m.steps.add(Step.tap(540, 1200, s));
        RunOptions o = RunOptions.all(1);
        o.batchFastTaps = batch;
        o.ignoreDelay = ignoreDelay;
        runner.start(m, o);
        clock.advance(MINUTE);
        runner.stop();
        Result r = new Result();
        r.dispatches = sink.dispatches;
        r.strokes = sink.strokes;
        r.posts = clock.posts;
        r.logs = logs[0];
        r.maxStrokes = sink.maxStrokesInBatch;
        r.maxBatchMs = sink.maxBatchDurationMs;
        r.violations = sink.batchViolations;
        return r;
    }

    @Test
    public void worstCaseRates() {
        long[] intervals = {0, 1, 5, 10};
        long[] overheads = {0, 16}; // 0 = 이론상 최악, 16 = 완료 콜백이 한 프레임 늦게 온다고 가정
        for (long ov : overheads) {
            for (long iv : intervals) {
                for (boolean batch : new boolean[]{false, true}) {
                    Result r = run(iv, 1, ov, batch, false);
                    Report.line("dispatch", "interval=%dms dur=1ms overhead=%dms batch=%s -> dispatch/s=%.1f taps/s=%.1f wakeups/s=%.1f logLines/s=%.1f maxStrokes=%d",
                            iv, ov, batch, r.dispatches / 60.0, r.strokes / 60.0, r.posts / 60.0, r.logs / 60.0, r.maxStrokes);
                    assertEquals(0, r.violations);
                    assertTrue(r.maxStrokes <= GestureBatch.MAX_STROKES);
                    if (batch) assertTrue(r.dispatches * 20 >= r.strokes);
                }
            }
        }
        // 지연 무시 + 묶음
        Result r = run(0, 1, 0, true, true);
        Report.line("dispatch", "ignoreDelay batch overhead=0 -> dispatch/s=%.1f taps/s=%.1f", r.dispatches / 60.0, r.strokes / 60.0);
        assertEquals(0, r.violations);
    }

    @Test
    public void batchesRespectStrokeAndDurationLimits_randomized() {
        GesturePlanner planner = new GesturePlanner(new Random(99));
        Random rnd = new Random(5);
        long checked = 0, maxTotal = 0;
        int maxSize = 0;
        for (int i = 0; i < 20_000; i++) {
            StepSettings s = new StepSettings();
            s.durationMs = 1 + rnd.nextInt(rnd.nextBoolean() ? 100 : 70_000);
            s.randomDurationMs = rnd.nextBoolean() ? 0 : rnd.nextInt(5_000);
            s.repeatIntervalMs = rnd.nextInt(301);
            s.randomDelayMs = rnd.nextInt((int) (301 - s.repeatIntervalMs));
            s.randomDistancePx = rnd.nextInt(50);
            Step step = Step.tap(rnd.nextInt(1080), rnd.nextInt(2400), s);
            assertTrue(GesturePlanner.batchable(step));
            GestureBatch b = planner.planBatch(step, 1 + rnd.nextInt(100), rnd.nextBoolean(), 1080, 2400);
            assertTrue("batch invalid: " + b, SimSink.BatchChecks.valid(b));
            maxTotal = Math.max(maxTotal, b.totalDurationMs());
            maxSize = Math.max(maxSize, b.size());
            checked++;
        }
        Report.line("dispatch.batchLimits", "checked=%d maxStrokes=%d maxTotalMs=%d", checked, maxSize, maxTotal);
    }

    @Test
    public void batchableOverflowWithHugeInterval() {
        // 불러온 JSON에서만 가능한 값: 간격+랜덤 지연 합이 long을 넘침
        StepSettings s = new StepSettings();
        s.repeatIntervalMs = Long.MAX_VALUE;
        s.randomDelayMs = 1;
        Step step = Step.tap(10, 10, s);
        boolean batchable = GesturePlanner.batchable(step);
        Report.line("dispatch.batchableOverflow", "repeatIntervalMs=Long.MAX, randomDelayMs=1 -> batchable=%s", batchable);
        if (batchable) {
            GestureBatch b = new GesturePlanner(new Random(1)).planBatch(step, 20, false, 1080, 2400);
            Report.finding("dispatch.batchableOverflow",
                    "GesturePlanner.batchable overflows (interval+randomDelay wraps negative) -> treated as fast tap; batch=%s offsets=%s valid=%s",
                    b, b.startOffsetsMs, SimSink.BatchChecks.valid(b));
        }
    }
}
