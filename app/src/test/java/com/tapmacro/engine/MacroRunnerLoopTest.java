package com.tapmacro.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.tapmacro.model.Macro;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 3단계: 전체 반복, 시간 제한, 빠른 연타 묶음 */
public class MacroRunnerLoopTest {

    private FakeClock clock;
    private FakeSink sink;
    private MacroRunner runner;
    private final List<MacroRunner.EndReason> ends = new ArrayList<>();
    private final List<Integer> loops = new ArrayList<>();

    @Before
    public void setUp() {
        clock = new FakeClock();
        sink = new FakeSink(clock);
        runner = new MacroRunner(clock, sink, new GesturePlanner(new Random(1)));
        runner.setListener(new MacroRunner.Listener() {
            @Override
            public void onFinished(MacroRunner.EndReason reason) {
                ends.add(reason);
            }

            @Override
            public void onLoop(int loop, int loopCount) {
                loops.add(loop);
            }
        });
    }

    private static Macro macro(int repeat, long interval, long delay) {
        StepSettings s = new StepSettings();
        s.repeatCount = repeat;
        s.repeatIntervalMs = interval;
        s.delayMs = delay;
        s.durationMs = 10;
        Macro m = new Macro();
        m.steps.add(Step.tap(10, 10, s));
        return m;
    }

    @Test
    public void loopsWholeRangeNTimes() {
        RunOptions o = RunOptions.all(1);
        o.loopCount = 3;
        assertTrue(runner.start(macro(1, 0, 100), o));
        for (int i = 0; i < 3; i++) {
            clock.advance(100);
            sink.complete();
        }
        assertEquals(3, sink.sent.size());
        assertEquals(List.of(MacroRunner.EndReason.COMPLETED), ends);
        assertEquals(List.of(1, 2, 3), loops);
    }

    @Test
    public void infiniteLoopRunsUntilStopped() {
        RunOptions o = RunOptions.all(1);
        o.loopCount = 0;
        runner.start(macro(1, 0, 50), o);
        for (int i = 0; i < 25; i++) {
            clock.advance(50);
            sink.complete();
        }
        assertEquals(25, sink.sent.size());
        assertTrue(ends.isEmpty());
        runner.stop();
        assertEquals(List.of(MacroRunner.EndReason.STOPPED), ends);
    }

    @Test
    public void timeLimitEndsDuringWait() {
        RunOptions o = RunOptions.all(1);
        o.loopCount = 0;
        o.timeLimitMs = 250;
        runner.start(macro(1, 0, 100), o);
        clock.advance(100);
        sink.complete(); // t=100
        clock.advance(100);
        sink.complete(); // t=200
        clock.advance(49);
        assertTrue(ends.isEmpty());
        clock.advance(1); // t=250: 대기 중에 제한 도달
        assertEquals(List.of(MacroRunner.EndReason.TIME_LIMIT), ends);
        assertEquals(2, sink.sent.size());
        assertEquals(0, clock.pending());
    }

    @Test
    public void pausedTimeIsNotCounted() {
        RunOptions o = RunOptions.all(1);
        o.loopCount = 0;
        o.timeLimitMs = 150;
        runner.start(macro(1, 0, 100), o);
        clock.advance(50);
        runner.pause();
        clock.advance(10_000);
        runner.resume();
        clock.advance(50); // 실행 시간 100
        assertEquals(1, sink.sent.size());
        sink.complete();
        clock.advance(49);
        assertTrue(ends.isEmpty());
        clock.advance(1);
        assertEquals(List.of(MacroRunner.EndReason.TIME_LIMIT), ends);
    }

    @Test
    public void fastTapsAreBatchedUpTo20() {
        RunOptions o = RunOptions.all(1);
        o.batchFastTaps = true;
        runner.start(macro(25, 30, 0), o);
        clock.advance(0);
        assertEquals(1, sink.batches.size());
        GestureBatch b = sink.batches.get(0);
        assertEquals(20, b.size());
        // stroke가 겹치지 않음: 시작 = 이전 시작 + 10ms 누름 + 30ms 간격
        assertEquals(Long.valueOf(40), b.startOffsetsMs.get(1));
        sink.complete();
        clock.advance(30);
        assertEquals(2, sink.batches.size());
        assertEquals(5, sink.batches.get(1).size());
        sink.complete();
        assertEquals(List.of(MacroRunner.EndReason.COMPLETED), ends);
        assertEquals(0, sink.sent.size());
    }

    @Test
    public void slowRepeatsAreNotBatched() {
        RunOptions o = RunOptions.all(1);
        o.batchFastTaps = true;
        runner.start(macro(3, 1000, 0), o);
        clock.advance(0);
        assertEquals(0, sink.batches.size());
        assertEquals(1, sink.sent.size());
    }

    @Test
    public void cancelledBatchIsRetriedWhole() {
        RunOptions o = RunOptions.all(1);
        o.batchFastTaps = true;
        runner.start(macro(5, 10, 0), o);
        clock.advance(0);
        GestureBatch first = sink.batches.get(0);
        sink.cancel();
        clock.advance(MacroRunner.RETRY_DELAY_MS);
        assertEquals(2, sink.batches.size());
        assertEquals(first, sink.batches.get(1));
        sink.complete();
        assertEquals(List.of(MacroRunner.EndReason.COMPLETED), ends);
        assertNull(sink.pending);
    }
}
