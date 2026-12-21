package com.tapmacro.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.tapmacro.model.Macro;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.WaitCondition;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 4단계: 색 대기 */
public class MacroRunnerWaitTest {

    /** 테스트가 화면 색을 정하고, 요청이 오면 바로 돌려준다. */
    private static final class FakeProbe implements ScreenProbe {
        int color = 0x000000;
        /** 지점별 색 (null이면 모든 지점이 color) */
        int[] colors;
        boolean fatal;
        final List<Integer> pointCounts = new ArrayList<>();
        final List<Long> sampledAt = new ArrayList<>();
        private final FakeClock clock;

        FakeProbe(FakeClock clock) {
            this.clock = clock;
        }

        @Override
        public void sample(int[] xs, int[] ys, Callback cb) {
            sampledAt.add(clock.now());
            pointCounts.add(xs.length);
            if (fatal) {
                cb.onError("권한 없음", true);
                return;
            }
            int[] out = new int[xs.length];
            for (int i = 0; i < out.length; i++) {
                out[i] = 0xFF000000 | (colors != null && i < colors.length ? colors[i] : color);
            }
            cb.onColors(out);
        }
    }

    private FakeClock clock;
    private FakeSink sink;
    private FakeProbe probe;
    private MacroRunner runner;
    private final List<MacroRunner.EndReason> ends = new ArrayList<>();

    @Before
    public void setUp() {
        clock = new FakeClock();
        sink = new FakeSink(clock);
        probe = new FakeProbe(clock);
        runner = new MacroRunner(clock, sink, new GesturePlanner(new Random(1)));
        runner.setProbe(probe);
        runner.setListener(new MacroRunner.Listener() {
            @Override
            public void onFinished(MacroRunner.EndReason reason) {
                ends.add(reason);
            }
        });
    }

    private static StepSettings noDelay() {
        StepSettings s = new StepSettings();
        s.delayMs = 0;
        s.durationMs = 10;
        return s;
    }

    private static Step waitFor(int color, long timeoutMs, WaitCondition.OnTimeout onTimeout) {
        WaitCondition c = new WaitCondition();
        c.color = color;
        c.tolerance = 10;
        c.timeoutMs = timeoutMs;
        c.onTimeout = onTimeout;
        return Step.waitColor(50, 50, noDelay(), c);
    }

    @Test
    public void conditionMatchesWithinTolerance() {
        WaitCondition c = new WaitCondition();
        c.color = 0x808080;
        c.tolerance = 10;
        assertTrue(c.satisfiedBy(0xFF8A8076));
        assertFalse(c.satisfiedBy(0xFF8B8080));
        c.appear = false;
        assertTrue(c.satisfiedBy(0xFFFFFFFF));
    }

    @Test
    public void waitsUntilColorAppearsThenContinues() {
        Macro m = new Macro();
        m.steps.add(waitFor(0xFF0000, 20_000, WaitCondition.OnTimeout.STOP));
        m.steps.add(Step.tap(10, 10, noDelay()));
        runner.start(m, RunOptions.all(2));
        clock.advance(0);
        assertEquals(1, probe.sampledAt.size());
        clock.advance(333 * 3);
        assertEquals(4, probe.sampledAt.size());
        assertEquals(0, sink.sent.size());
        probe.color = 0xFF0000;
        clock.advance(333);
        assertEquals(1, sink.sent.size());
        sink.complete();
        assertEquals(List.of(MacroRunner.EndReason.COMPLETED), ends);
    }

    @Test
    public void recordingModeChecksMuchMoreOften() {
        runner.setShotGapMs(MacroRunner.FAST_SHOT_GAP_MS);
        Macro m = new Macro();
        m.steps.add(waitFor(0xFF0000, 20_000, WaitCondition.OnTimeout.STOP));
        m.steps.add(Step.tap(10, 10, noDelay()));
        runner.start(m, RunOptions.all(2));
        clock.advance(0);
        clock.advance(330);
        assertEquals("녹화면 약 33ms마다 확인", 11, probe.sampledAt.size());
        probe.color = 0xFF0000;
        clock.advance(MacroRunner.FAST_SHOT_GAP_MS);
        assertEquals("색이 바뀌고 한 간격 안에 반응", 1, sink.sent.size());
    }

    @Test
    public void severalPointsAreReadFromOneShotAndCombined() {
        Step w = waitFor(0xFF0000, 20_000, WaitCondition.OnTimeout.STOP);
        w.wait.points.add(new com.tapmacro.model.WaitPoint(70, 80, 0x00FF00, true));
        w.wait.points.add(new com.tapmacro.model.WaitPoint(90, 99, 0x0000FF, true));
        Macro m = new Macro();
        m.steps.add(w);
        m.steps.add(Step.tap(10, 10, noDelay()));
        runner.start(m, RunOptions.all(2));
        probe.colors = new int[]{0xFF0000, 0x00FF00, 0x000000}; // 3번만 안 맞음
        clock.advance(0);
        clock.advance(333);
        assertEquals(0, sink.sent.size()); // 그리고: 아직
        probe.colors = new int[]{0xFF0000, 0x00FF00, 0x0000FF};
        clock.advance(333);
        assertEquals(1, sink.sent.size());
        // 검사마다 화면은 한 번, 세 지점을 함께 읽는다
        for (int n : probe.pointCounts) assertEquals(3, n);
        assertEquals(probe.pointCounts.size(), probe.sampledAt.size());
    }

    @Test
    public void anyPointIsEnoughWithOr() {
        Step w = waitFor(0xFF0000, 20_000, WaitCondition.OnTimeout.STOP);
        w.wait.points.add(new com.tapmacro.model.WaitPoint(70, 80, 0x00FF00, true));
        w.wait.any = true;
        Macro m = new Macro();
        m.steps.add(w);
        m.steps.add(Step.tap(10, 10, noDelay()));
        probe.colors = new int[]{0x000000, 0x00FF00}; // 2번만 맞음
        runner.start(m, RunOptions.all(2));
        clock.advance(0);
        assertEquals(1, sink.sent.size());
    }

    @Test
    public void pollIntervalBacksOff() {
        assertEquals(333, ScreenProbe.pollInterval(0));
        assertEquals(1_000, ScreenProbe.pollInterval(30_000));
        assertEquals(2_500, ScreenProbe.pollInterval(300_000));
    }

    @Test
    public void timeoutStopsByDefault() {
        Macro m = new Macro();
        m.steps.add(waitFor(0xFF0000, 1_000, WaitCondition.OnTimeout.STOP));
        runner.start(m, RunOptions.all(1));
        clock.advance(999);
        assertTrue(ends.isEmpty());
        clock.advance(1);
        assertEquals(List.of(MacroRunner.EndReason.WAIT_TIMEOUT), ends);
    }

    @Test
    public void timeoutCanGoToNextStep() {
        Macro m = new Macro();
        m.steps.add(waitFor(0xFF0000, 1_000, WaitCondition.OnTimeout.NEXT));
        m.steps.add(Step.tap(10, 10, noDelay()));
        runner.start(m, RunOptions.all(2));
        clock.advance(1_000);
        assertEquals(1, sink.sent.size());
    }

    @Test
    public void timeoutCanJumpToStepById() {
        Macro m = new Macro();
        Step first = Step.tap(10, 10, noDelay());
        Step w = waitFor(0xFF0000, 1_000, WaitCondition.OnTimeout.GOTO);
        w.wait.gotoStepId = first.id;
        m.steps.add(first);
        m.steps.add(w);
        runner.start(m, RunOptions.all(2));
        clock.advance(0);
        sink.complete(); // 1번 탭 → 2번 대기
        clock.advance(1_000); // 시간 초과 → 1번으로
        assertEquals(2, sink.sent.size());
        runner.stop();
    }

    @Test
    public void pausedTimeDoesNotCountTowardTimeout() {
        Macro m = new Macro();
        m.steps.add(waitFor(0xFF0000, 1_000, WaitCondition.OnTimeout.STOP));
        runner.start(m, RunOptions.all(1));
        clock.advance(500);
        runner.pause();
        clock.advance(60_000);
        runner.resume();
        clock.advance(400);
        assertTrue(ends.isEmpty());
        clock.advance(200);
        assertEquals(List.of(MacroRunner.EndReason.WAIT_TIMEOUT), ends);
    }

    @Test
    public void fatalProbeErrorStops() {
        probe.fatal = true;
        Macro m = new Macro();
        m.steps.add(waitFor(0xFF0000, 1_000, WaitCondition.OnTimeout.STOP));
        runner.start(m, RunOptions.all(1));
        clock.advance(0);
        assertEquals(List.of(MacroRunner.EndReason.PROBE_FAILED), ends);
    }
}
