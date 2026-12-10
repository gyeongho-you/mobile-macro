package com.tapmacro.loadtest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.tapmacro.engine.GesturePlanner;
import com.tapmacro.engine.MacroRunner;
import com.tapmacro.engine.RunOptions;
import com.tapmacro.model.Macro;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.WaitCondition;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** (a) 예약(깨어남) 횟수: 무한 반복 탭, 1시간 색 대기, 정지·일시정지 뒤 */
public class SchedulerWakeupLoadTest {

    private static final long HOUR = 3_600_000;

    private SimClock clock;
    private SimSink sink;
    private SimProbe probe;
    private MacroRunner runner;
    private final List<MacroRunner.EndReason> ends = new ArrayList<>();
    private long logLines;

    private void setUp(long gestureOverheadMs, long probeLatencyMs) {
        clock = new SimClock();
        sink = new SimSink(clock, gestureOverheadMs);
        probe = new SimProbe(clock, probeLatencyMs);
        runner = new MacroRunner(clock, sink, new GesturePlanner(new Random(7)));
        runner.setProbe(probe);
        runner.setListener(new MacroRunner.Listener() {
            @Override
            public void onFinished(MacroRunner.EndReason reason) {
                ends.add(reason);
            }

            @Override
            public void log(String message) {
                logLines++;
            }
        });
    }

    private static StepSettings settings(int repeat, long interval, long delay, long duration) {
        StepSettings s = new StepSettings();
        s.repeatCount = repeat;
        s.repeatIntervalMs = interval;
        s.delayMs = delay;
        s.durationMs = duration;
        return s;
    }

    @Test
    public void infiniteLoopTapEverySecond_oneHour() {
        setUp(0, 0);
        Macro m = new Macro();
        m.steps.add(Step.tap(500, 500, settings(1, 0, 1000, 50)));
        RunOptions o = RunOptions.all(1);
        o.loopCount = 0;
        runner.start(m, o);
        clock.advance(HOUR);
        double perHour = clock.posts;
        Report.line("wakeup.loopDelay1s", "posts/h=%d gestures/h=%d logLines/h=%d maxPending=%d",
                clock.posts, sink.dispatches, logLines, clock.maxRunnerPending);
        // 탭 하나에 예약 하나: 1시간 = 3600000/(1000+50) ≈ 3429
        assertTrue(perHour <= 3_500);
        assertEquals(clock.posts, sink.dispatches, 1.0);
        assertTrue(clock.maxRunnerPending <= 1);
        runner.stop();
        assertEquals(0, clock.runnerPending());
    }

    @Test
    public void repeatIntervalOneSecondWithTimeLimit_oneHour() {
        setUp(0, 0);
        Macro m = new Macro();
        m.steps.add(Step.tap(500, 500, settings(Integer.MAX_VALUE, 1000, 0, 50)));
        RunOptions o = RunOptions.all(1);
        o.timeLimitMs = HOUR;
        runner.start(m, o);
        clock.advance(HOUR + 10_000);
        Report.line("wakeup.repeat1sLimit1h", "posts=%d gestures=%d end=%s logLines=%d",
                clock.posts, sink.dispatches, ends, logLines);
        assertEquals(List.of(MacroRunner.EndReason.TIME_LIMIT), ends);
        // 시간 제한 때문에 추가로 깨어나는 횟수는 거의 없어야 함
        assertTrue(clock.posts <= sink.dispatches + 2);
        assertEquals(0, clock.runnerPending());
    }

    @Test
    public void colorWaitNeverMatching_oneHour_backsOff() {
        for (long latency : new long[]{0, 120}) {
            ends.clear();
            setUp(0, latency);
            WaitCondition c = new WaitCondition();
            c.color = 0xFF0000;
            c.tolerance = 0;
            c.timeoutMs = WaitCondition.MAX_TIMEOUT_MS; // 1시간
            Macro m = new Macro();
            m.steps.add(Step.waitColor(100, 100, settings(1, 0, 0, 1), c));
            runner.start(m, RunOptions.all(1));
            clock.advance(HOUR + 10_000);

            long p1 = probe.countBetween(0, 30_000);
            long p2 = probe.countBetween(30_000, 300_000);
            long p3 = probe.countBetween(300_000, HOUR + 1);
            // 단계별 실제 간격 (요청 시각 차)
            long[] gaps = gapStats(probe.sampledAt);
            Report.line("wakeup.colorWait1h(latency=" + latency + ")",
                    "probes total=%d [0-30s]=%d [30s-5m]=%d [5m-1h]=%d runnerPosts=%d end=%s minGap=%d maxGap=%d",
                    probe.sampledAt.size(), p1, p2, p3, clock.posts, ends, gaps[0], gaps[1]);
            assertEquals(List.of(MacroRunner.EndReason.WAIT_TIMEOUT), ends);
            // 지연이 0이면 333ms 간격 → 30초에 91번, 1초 → 270번, 2.5초 → 1320번 근처
            long step1 = 333 + latency, step2 = 1000 + latency, step3 = 2500 + latency;
            assertTrue("phase1 " + p1, Math.abs(p1 - (30_000 / step1 + 1)) <= 2);
            assertTrue("phase2 " + p2, Math.abs(p2 - 270_000 / step2) <= 2);
            assertTrue("phase3 " + p3, Math.abs(p3 - 3_300_000 / step3) <= 3);
            assertTrue(probe.sampledAt.size() < 1_800);
            assertEquals(0, clock.runnerPending());
            assertEquals(0, clock.systemPending());
        }
    }

    @Test
    public void afterStopNothingIsScheduled() {
        setUp(0, 100);
        WaitCondition c = new WaitCondition();
        c.color = 0xFF0000;
        c.timeoutMs = WaitCondition.MAX_TIMEOUT_MS;
        Macro m = new Macro();
        m.steps.add(Step.tap(10, 10, settings(1, 0, 0, 30)));
        m.steps.add(Step.waitColor(100, 100, settings(1, 0, 0, 1), c));
        RunOptions o = RunOptions.all(2);
        o.loopCount = 0;

        // 1) 색 검사 결과를 기다리는 중에 정지 → 늦게 온 결과는 무시
        runner.start(m, o);
        clock.advance(30 + 50); // 탭 끝 → 대기 시작 → 검사 요청 (결과는 100ms 뒤)
        assertTrue(probe.sampledAt.size() >= 1);
        runner.stop();
        long posts = clock.posts, probes = probe.sampledAt.size(), disp = sink.dispatches;
        clock.advance(HOUR);
        Report.line("wakeup.afterStop(probeInFlight)", "postsAfter=%d probesAfter=%d dispatchesAfter=%d",
                clock.posts - posts, probe.sampledAt.size() - probes, sink.dispatches - disp);
        assertEquals(posts, clock.posts);
        assertEquals(probes, probe.sampledAt.size());
        assertEquals(disp, sink.dispatches);
        assertEquals(0, clock.runnerPending());
        assertEquals(0, clock.systemPending());

        // 2) 제스처 진행 중에 정지 → 늦게 온 완료 콜백 무시
        runner.start(m, o);
        clock.advance(10);
        assertTrue(sink.hasPending());
        runner.stop();
        posts = clock.posts;
        clock.advance(HOUR);
        assertEquals(posts, clock.posts);
        assertEquals(0, clock.runnerPending());
    }

    @Test
    public void afterPauseNothingIsScheduled() {
        setUp(0, 100);
        WaitCondition c = new WaitCondition();
        c.color = 0xFF0000;
        c.timeoutMs = WaitCondition.MAX_TIMEOUT_MS;
        Macro m = new Macro();
        m.steps.add(Step.tap(10, 10, settings(1, 0, 0, 30)));
        m.steps.add(Step.waitColor(100, 100, settings(1, 0, 0, 1), c));
        RunOptions o = RunOptions.all(2);
        o.loopCount = 0;

        // 검사 결과 대기 중 일시정지: 결과가 와도 새 예약 없이 보관만
        runner.start(m, o);
        clock.advance(30 + 50);
        runner.pause();
        long posts = clock.posts, probes = probe.sampledAt.size();
        clock.advance(HOUR);
        Report.line("wakeup.afterPause(probeInFlight)", "postsAfter=%d probesAfter=%d pending=%d",
                clock.posts - posts, probe.sampledAt.size() - probes, clock.runnerPending());
        assertEquals(posts, clock.posts);
        assertEquals(probes, probe.sampledAt.size());
        assertEquals(0, clock.runnerPending());
        // 이어하면 다시 검사
        runner.resume();
        clock.advance(1_000);
        assertTrue(probe.sampledAt.size() > probes);

        // 제스처 진행 중 일시정지
        runner.stop();
        runner.start(m, o);
        clock.advance(10);
        assertTrue(sink.hasPending());
        runner.pause();
        posts = clock.posts;
        clock.advance(HOUR);
        assertEquals(posts, clock.posts);
        assertEquals(0, clock.runnerPending());
        assertFalse(sink.hasPending());
        runner.stop();
    }

    private static long[] gapStats(List<Long> at) {
        long min = Long.MAX_VALUE, max = 0;
        for (int i = 1; i < at.size(); i++) {
            long g = at.get(i) - at.get(i - 1);
            min = Math.min(min, g);
            max = Math.max(max, g);
        }
        return new long[]{min, max};
    }
}
