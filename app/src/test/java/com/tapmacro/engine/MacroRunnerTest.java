package com.tapmacro.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.tapmacro.model.Macro;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class MacroRunnerTest {

    private FakeClock clock;
    private FakeSink sink;
    private MacroRunner runner;
    private final List<MacroRunner.EndReason> ends = new ArrayList<>();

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
        });
    }

    private static StepSettings settings(int repeat, long interval, long delay) {
        StepSettings s = new StepSettings();
        s.repeatCount = repeat;
        s.repeatIntervalMs = interval;
        s.delayMs = delay;
        s.durationMs = 10;
        return s;
    }

    private static Macro macro(Step... steps) {
        Macro m = new Macro();
        for (Step s : steps) m.steps.add(s);
        return m;
    }

    @Test
    public void runsStepsInOrderWithDelaysAndRepeats() {
        Macro m = macro(Step.tap(10, 10, settings(2, 50, 100)), Step.tap(20, 20, settings(1, 0, 30)));
        assertTrue(runner.start(m, RunOptions.all(2)));

        clock.advance(99);
        assertEquals(0, sink.sent.size());
        clock.advance(1);
        assertEquals(1, sink.sent.size()); // t=100: 1번 단계 첫 탭
        sink.complete();

        clock.advance(50);
        assertEquals(2, sink.sent.size()); // t=150: 반복 간격 뒤 두 번째 탭
        sink.complete();

        clock.advance(30);
        assertEquals(3, sink.sent.size()); // t=180: 2번 단계
        assertEquals(20, sink.sent.get(2).x1, 0);
        sink.complete();

        assertEquals(MacroRunner.State.IDLE, runner.getState());
        assertEquals(List.of(MacroRunner.EndReason.COMPLETED), ends);
        assertEquals(List.of(100L, 150L, 180L), sink.sentAt);
    }

    @Test
    public void zeroDelayIsReallyZero() {
        Macro m = macro(Step.tap(1, 1, settings(3, 0, 0)));
        runner.start(m, RunOptions.all(1));
        for (int i = 0; i < 3; i++) {
            clock.advance(0);
            sink.complete();
        }
        assertEquals(List.of(0L, 0L, 0L), sink.sentAt);
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
    }

    @Test
    public void cancelRetriesSameGestureWithoutCounting() {
        StepSettings s = settings(2, 0, 0);
        s.randomDistancePx = 50;
        Macro m = macro(Step.tap(500, 500, s));
        runner.start(m, RunOptions.all(1));
        clock.advance(0);
        PlannedGesture first = sink.sent.get(0);
        sink.cancel();

        clock.advance(MacroRunner.RETRY_DELAY_MS);
        assertEquals(2, sink.sent.size());
        assertSame("같은 랜덤 값으로 재시도", first, sink.sent.get(1));
        sink.complete();

        clock.advance(0);
        sink.complete();
        assertEquals(3, sink.sent.size()); // 재시도 1회 + 반복 2회
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
    }

    @Test
    public void tooManyConsecutiveCancelsStops() {
        runner.start(macro(Step.tap(1, 1, settings(1, 0, 0))), RunOptions.all(1));
        clock.advance(0);
        for (int i = 0; i < MacroRunner.MAX_CONSECUTIVE_CANCELS; i++) {
            sink.cancel();
            clock.advance(MacroRunner.RETRY_DELAY_MS);
        }
        sink.cancel();
        assertEquals(List.of(MacroRunner.EndReason.TOO_MANY_CANCELS), ends);
        assertEquals(0, clock.pending());
    }

    @Test
    public void dispatchFailureStops() {
        sink.failDispatch = true;
        runner.start(macro(Step.tap(1, 1, settings(1, 0, 0))), RunOptions.all(1));
        clock.advance(0);
        assertEquals(List.of(MacroRunner.EndReason.DISPATCH_FAILED), ends);
    }

    @Test
    public void rangeRunAndTestOptions() {
        Macro m = macro(
                Step.tap(1, 1, settings(1, 0, 0)),
                Step.tap(2, 2, settings(5, 1000, 1000)),
                Step.tap(3, 3, settings(1, 0, 0)));
        runner.start(m, RunOptions.single(1, true, true));
        clock.advance(0);
        assertEquals(1, sink.sent.size());
        assertEquals(2, sink.sent.get(0).x1, 0);
        sink.complete();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertEquals(1, sink.sent.size());
    }

    @Test
    public void invalidRangeIsRejected() {
        Macro m = macro(Step.tap(1, 1, settings(1, 0, 0)));
        RunOptions o = RunOptions.all(1);
        o.end = 3;
        assertFalse(runner.start(m, o));
        assertEquals(MacroRunner.State.IDLE, runner.getState());
    }

    @Test
    public void pauseDuringWaitKeepsRemainingTime() {
        runner.start(macro(Step.tap(1, 1, settings(1, 0, 1000))), RunOptions.all(1));
        clock.advance(300);
        runner.pause();
        clock.advance(10_000);
        assertEquals(0, sink.sent.size());

        runner.resume();
        clock.advance(699);
        assertEquals(0, sink.sent.size());
        clock.advance(1);
        assertEquals(1, sink.sent.size()); // 남은 700ms 뒤
    }

    @Test
    public void pauseDuringGestureTakesEffectAfterCallback() {
        runner.start(macro(Step.tap(1, 1, settings(2, 200, 0))), RunOptions.all(1));
        clock.advance(0);
        runner.pause();
        sink.complete(); // 보낸 제스처는 끝까지 감
        clock.advance(5000);
        assertEquals(1, sink.sent.size());

        runner.resume();
        clock.advance(200);
        assertEquals(2, sink.sent.size());
    }

    @Test
    public void stopIgnoresLateCallbackAndClearsSchedule() {
        runner.start(macro(Step.tap(1, 1, settings(3, 100, 0))), RunOptions.all(1));
        clock.advance(0);
        GestureSink.Result late = sink.pending;
        sink.pending = null;
        runner.stop();
        late.onCompleted(); // 정지 뒤 늦게 온 콜백
        clock.advance(10_000);
        assertEquals(1, sink.sent.size());
        assertEquals(List.of(MacroRunner.EndReason.STOPPED), ends);
        assertNull(sink.pending);
    }
}
