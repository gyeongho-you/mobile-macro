package com.tapmacro.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.tapmacro.model.ExpectPixel;
import com.tapmacro.model.Macro;
import com.tapmacro.model.RunSettings;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepExpect;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.WaitCondition;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

import org.junit.Before;
import org.junit.Test;

/** MacroRunner.verifyChecks()/verifyRetries() 카운터 경계 사례 */
public class VerifyStatsRedesignTest {

    private static final int WHITE = 0xFFFFFF, BLACK = 0x000000;

    private static final class Probe implements ScreenProbe {
        final Deque<Integer> script = new ArrayDeque<>();
        int defaultColor = WHITE;
        int samples;
        boolean fail;

        @Override
        public void sample(int[] xs, int[] ys, Callback cb) {
            samples++;
            if (fail) {
                cb.onError("x", false);
                return;
            }
            int c = script.isEmpty() ? defaultColor : script.poll();
            int[] out = new int[xs.length];
            for (int i = 0; i < out.length; i++) out[i] = 0xFF000000 | c;
            cb.onColors(out);
        }
    }

    private FakeClock clock;
    private FakeSink sink;
    private Probe probe;
    private MacroRunner runner;
    private final List<MacroRunner.EndReason> ends = new ArrayList<>();

    @Before
    public void setUp() {
        clock = new FakeClock();
        sink = new FakeSink(clock);
        probe = new Probe();
        runner = new MacroRunner(clock, sink, new GesturePlanner(new Random(1)));
        runner.setProbe(probe);
        runner.setRandom(new Random(2));
        runner.setListener(new MacroRunner.Listener() {
            @Override
            public void onFinished(MacroRunner.EndReason reason) {
                ends.add(reason);
            }
        });
    }

    private static StepSettings delay(long ms) {
        StepSettings s = new StepSettings();
        s.delayMs = ms;
        s.durationMs = 10;
        return s;
    }

    private static Step checked(float x, StepExpect.OnFail onFail) {
        Step s = Step.tap(x, x, delay(500));
        s.expect = new StepExpect();
        s.expect.pixels.add(ExpectPixel.manual(300, 300, WHITE));
        s.expect.onFail = onFail;
        return s;
    }

    private static RunOptions opts(int n, int loops, int mode) {
        RunOptions o = RunOptions.all(n);
        o.loopCount = loops;
        o.verifyMode = mode;
        return o;
    }

    private void runToEnd() {
        for (int i = 0; i < 2000 && ends.size() == 0; i++) {
            clock.advance(100);
            if (sink.pending != null) sink.complete();
        }
    }

    @Test
    public void countersStartAtZeroBeforeAnyRun() {
        assertEquals(0, runner.verifyChecks());
        assertEquals(0, runner.verifyRetries());
    }

    @Test
    public void learnModeNeverCountsChecks() {
        Macro m = new Macro();
        m.steps.add(checked(100, StepExpect.OnFail.RETRY));
        m.steps.add(Step.tap(900, 900, delay(500)));
        runner.start(m, opts(2, 3, RunSettings.VERIFY_LEARN));
        runToEnd();
        assertTrue(probe.samples > 0);
        assertEquals(0, runner.verifyChecks());
        assertEquals(0, runner.verifyRetries());
    }

    @Test
    public void offModeNeverCounts() {
        Macro m = new Macro();
        m.steps.add(checked(100, StepExpect.OnFail.RETRY));
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.defaultColor = BLACK;
        runner.start(m, opts(2, 2, RunSettings.VERIFY_OFF));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertEquals(0, probe.samples);
        assertEquals(0, runner.verifyChecks());
    }

    @Test
    public void loopsAccumulateChecksAcrossLoops() {
        Macro m = new Macro();
        m.steps.add(checked(100, StepExpect.OnFail.RETRY));
        m.steps.add(Step.tap(900, 900, delay(500)));
        runner.start(m, opts(2, 4, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertEquals(4, runner.verifyChecks());
        assertEquals(0, runner.verifyRetries());
    }

    @Test
    public void retriesRecoverThenContinue() {
        Macro m = new Macro();
        m.steps.add(checked(100, StepExpect.OnFail.RETRY));
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.script.add(BLACK);
        probe.script.add(BLACK); // 두 번 틀리고 세 번째 맞음
        runner.start(m, opts(2, 1, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertEquals(3, runner.verifyChecks());
        assertEquals(2, runner.verifyRetries());
    }

    @Test
    public void ignoreCountsCheckButNotRetry() {
        Macro m = new Macro();
        m.steps.add(checked(100, StepExpect.OnFail.IGNORE));
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.defaultColor = BLACK;
        runner.start(m, opts(2, 3, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertEquals(3, runner.verifyChecks());
        assertEquals(0, runner.verifyRetries());
    }

    @Test
    public void stopOnFailCountsCheckNoRetry() {
        Macro m = new Macro();
        m.steps.add(checked(100, StepExpect.OnFail.STOP));
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.defaultColor = BLACK;
        runner.start(m, opts(2, 1, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.VERIFY_FAILED, ends.get(0));
        assertEquals(1, runner.verifyChecks());
        assertEquals(0, runner.verifyRetries());
    }

    @Test
    public void gotoCountsAsRetryAndStopsAfterMax() {
        Macro m = new Macro();
        m.steps.add(Step.tap(10, 10, delay(500)));
        Step second = checked(100, StepExpect.OnFail.GOTO);
        second.expect.gotoStepId = m.steps.get(0).id;
        m.steps.add(second);
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.defaultColor = BLACK;
        runner.start(m, opts(3, 1, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.VERIFY_FAILED, ends.get(0));
        assertEquals(1 + StepExpect.MAX_RETRIES, runner.verifyChecks());
        assertEquals(StepExpect.MAX_RETRIES, runner.verifyRetries());
    }

    @Test
    public void gotoOutsideRangeStopsWithoutRetry() {
        Macro m = new Macro();
        m.steps.add(Step.tap(10, 10, delay(500)));
        Step second = checked(100, StepExpect.OnFail.GOTO);
        second.expect.gotoStepId = "no-such-step";
        m.steps.add(second);
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.defaultColor = BLACK;
        runner.start(m, opts(3, 1, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.VERIFY_FAILED, ends.get(0));
        assertEquals(1, runner.verifyChecks());
        assertEquals(0, runner.verifyRetries());
    }

    @Test
    public void lastStepCheckWrapsToNextLoopAndRetries() {
        // 마지막 단계 뒤 검사 (다음 회차 1번으로 넘어가는 사이)
        Macro m = new Macro();
        m.steps.add(Step.tap(10, 10, delay(500)));
        m.steps.add(checked(100, StepExpect.OnFail.RETRY));
        probe.script.add(BLACK);
        runner.start(m, opts(2, 2, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        // 1회차 끝(틀림→다시) + 다시 한 것(맞음) ; 2회차 끝은 실행이 끝나 찍지 않음
        assertEquals(1, runner.verifyRetries());
        assertTrue(runner.verifyChecks() >= 2);
    }

    @Test
    public void excludedAndWaitColorStepsAreNeverChecked() {
        Macro m = new Macro();
        Step ex = checked(100, StepExpect.OnFail.RETRY);
        ex.expect.excluded = true;
        m.steps.add(ex);
        WaitCondition w = new WaitCondition();
        w.color = WHITE;
        w.timeoutMs = 5000;
        Step wc = Step.waitColor(500, 500, delay(0), w);
        wc.expect = new StepExpect();
        wc.expect.pixels.add(ExpectPixel.manual(300, 300, BLACK));
        m.steps.add(wc);
        m.steps.add(Step.tap(900, 900, delay(500)));
        runner.start(m, opts(3, 1, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertEquals(0, runner.verifyChecks());
        assertEquals(0, runner.verifyRetries());
    }

    @Test
    public void probeErrorDoesNotCountAsCheck() {
        Macro m = new Macro();
        m.steps.add(checked(100, StepExpect.OnFail.RETRY));
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.fail = true;
        runner.start(m, opts(2, 2, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertTrue(probe.samples > 0);
        assertEquals(0, runner.verifyChecks());
    }

    @Test
    public void countersSurviveFinishAndResetOnNextStart() {
        Macro m = new Macro();
        m.steps.add(checked(100, StepExpect.OnFail.RETRY));
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.defaultColor = BLACK;
        runner.start(m, opts(2, 1, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.VERIFY_FAILED, ends.get(0));
        int checks = runner.verifyChecks();
        assertEquals(StepExpect.MAX_RETRIES, runner.verifyRetries());
        assertEquals("끝난 뒤에도 읽을 수 있음", checks, runner.verifyChecks());

        ends.clear();
        probe.defaultColor = WHITE;
        runner.start(m, opts(2, 1, RunSettings.VERIFY_CHECK));
        assertEquals("새로 시작하면 0", 0, runner.verifyChecks());
        assertEquals(0, runner.verifyRetries());
        runToEnd();
        assertEquals(1, runner.verifyChecks());
        assertEquals(0, runner.verifyRetries());
    }

    @Test
    public void stopMidRunKeepsCountsSoFar() {
        Macro m = new Macro();
        m.steps.add(checked(100, StepExpect.OnFail.RETRY));
        m.steps.add(Step.tap(900, 900, delay(500)));
        runner.start(m, opts(2, 0, RunSettings.VERIFY_CHECK)); // 무한 반복
        for (int i = 0; i < 100; i++) {
            clock.advance(100);
            if (sink.pending != null) sink.complete();
        }
        runner.stop();
        assertEquals(MacroRunner.EndReason.STOPPED, ends.get(0));
        int n = runner.verifyChecks();
        assertTrue(n > 1);
        clock.advance(10_000);
        assertEquals("정지 뒤 늦은 작업이 세지 않음", n, runner.verifyChecks());
    }

    @Test
    public void startInLearnModeAfterCheckResetsCounters() {
        Macro m = new Macro();
        m.steps.add(checked(100, StepExpect.OnFail.RETRY));
        m.steps.add(Step.tap(900, 900, delay(500)));
        runner.start(m, opts(2, 2, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertTrue(runner.verifyChecks() > 0);
        ends.clear();
        runner.start(m, opts(2, 1, RunSettings.VERIFY_LEARN));
        runToEnd();
        assertEquals(0, runner.verifyChecks());
    }
}
