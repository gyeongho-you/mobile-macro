package com.tapmacro.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.tapmacro.model.ExpectPixel;
import com.tapmacro.model.Macro;
import com.tapmacro.model.RunSettings;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepExpect;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.WaitCondition;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.Before;
import org.junit.Test;

public class MacroRunnerVerifyTest {

    private static final class FakeProbe implements ScreenProbe {
        int color = 0x000000;
        final List<Long> sampledAt = new ArrayList<>();
        final List<Integer> pointCounts = new ArrayList<>();
        private final FakeClock clock;

        FakeProbe(FakeClock clock) {
            this.clock = clock;
        }

        @Override
        public void sample(int[] xs, int[] ys, Callback cb) {
            sampledAt.add(clock.now());
            pointCounts.add(xs.length);
            int[] out = new int[xs.length];
            for (int i = 0; i < out.length; i++) out[i] = 0xFF000000 | color;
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

    private static RunOptions opts(int n, int loops, int mode) {
        RunOptions o = RunOptions.all(n);
        o.loopCount = loops;
        o.verifyMode = mode;
        return o;
    }

    /** 끝날 때까지 제스처를 완료시키며 시간을 흘린다 */
    private void runToEnd() {
        for (int i = 0; i < 200 && ends.isEmpty(); i++) {
            clock.advance(100);
            if (sink.pending != null) sink.complete();
        }
    }

    @Test
    public void learningRecordsBetweenStepsWithoutDelayingTaps() {
        Macro m = new Macro();
        m.steps.add(Step.tap(100, 100, delay(500)));
        m.steps.add(Step.tap(900, 1900, delay(500)));
        runner.start(m, opts(2, 3, RunSettings.VERIFY_LEARN));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertEquals(6, sink.sent.size());
        LearnSession s = runner.takeLearnSession();
        assertNotNull(s);
        assertEquals(2, s.candidateSteps);
        assertEquals(2, s.recordedSteps());
        // 1→2 세 번, 2→1 두 번 (마지막 단계 뒤는 실행이 끝나서 없음)
        assertEquals(5, s.shots());
        LearnSession.Entry e = s.entries.get(m.steps.get(0).id);
        assertEquals(StepExpect.DEFAULT_LEARN_PIXELS, e.xs.length);
        for (int i = 0; i < e.xs.length; i++) {
            long dx = e.xs[i] - 100, dy = e.ys[i] - 100;
            assertTrue("마커 근처는 뽑지 않음", dx * dx + dy * dy >= 56L * 56);
        }
        // 같은 위치를 매번 읽어 쌓는다
        int[] newly = s.applyTo(m.steps, s.learnPixels, s.learnArea);
        assertEquals(1, newly[0]);
        assertEquals(1, newly[1]); // 2번 단계는 2번만 봐서 아직 미확정
        assertTrue(m.steps.get(0).expect.ready(12, null));
        assertNull(runner.takeLearnSession());
    }

    @Test
    public void learnPointCountFollowsSetting() {
        Macro m = new Macro();
        m.steps.add(Step.tap(100, 100, delay(500)));
        m.steps.add(Step.tap(900, 1900, delay(500)));
        RunOptions o = opts(2, 1, RunSettings.VERIFY_LEARN);
        o.learnPixels = 30;
        runner.start(m, o);
        runToEnd();
        LearnSession s = runner.takeLearnSession();
        assertEquals(30, s.entries.get(m.steps.get(0).id).xs.length);
        assertEquals(30, s.learnPixels);
    }

    @Test
    public void learnPointsStayInsideArea() {
        Macro m = new Macro();
        Step first = Step.tap(100, 100, delay(500));
        m.steps.add(first);
        Step second = Step.tap(900, 1900, delay(500));
        second.expect = new StepExpect();
        second.expect.area = new com.tapmacro.model.LearnArea(600, 1000, 700, 1100);
        m.steps.add(second);
        RunOptions o = opts(2, 2, RunSettings.VERIFY_LEARN);
        o.learnArea = new com.tapmacro.model.LearnArea(200, 200, 400, 400);
        runner.start(m, o);
        runToEnd();
        LearnSession s = runner.takeLearnSession();
        LearnSession.Entry a = s.entries.get(first.id), b = s.entries.get(second.id);
        for (int i = 0; i < a.xs.length; i++) {
            assertTrue(a.xs[i] >= 200 && a.xs[i] <= 400 && a.ys[i] >= 200 && a.ys[i] <= 400);
        }
        for (int i = 0; i < b.xs.length; i++) {
            assertTrue(b.xs[i] >= 600 && b.xs[i] <= 700 && b.ys[i] >= 1000 && b.ys[i] <= 1100);
        }
    }

    @Test
    public void noShotBeforeColorWaitOrWhenGapIsTooShort() {
        Macro m = new Macro();
        m.steps.add(Step.tap(100, 100, delay(500)));
        WaitCondition w = new WaitCondition();
        w.color = 0x000000;
        w.timeoutMs = 5000;
        m.steps.add(Step.waitColor(500, 500, delay(0), w));
        m.steps.add(Step.tap(100, 100, delay(50)));
        m.steps.add(Step.tap(100, 100, delay(0)));
        runner.start(m, opts(4, 1, RunSettings.VERIFY_LEARN));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertEquals(1, probe.sampledAt.size()); // 색 대기의 검사 한 번뿐
        LearnSession s = runner.takeLearnSession();
        assertTrue(s.isEmpty());
    }

    @Test
    public void checkFailureRetriesPreviousStepThenStops() {
        Macro m = new Macro();
        Step first = Step.tap(100, 100, delay(500));
        first.expect = new StepExpect();
        first.expect.pixels.add(ExpectPixel.manual(300, 300, 0xFFFFFF));
        m.steps.add(first);
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.color = 0x000000; // 기대와 다름
        runner.start(m, opts(2, 1, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.VERIFY_FAILED, ends.get(0));
        // 처음 1번 + 다시 3번, 2번 단계는 한 번도 못 감
        assertEquals(1 + StepExpect.MAX_RETRIES, sink.sent.size());
        for (PlannedGesture g : sink.sent) assertEquals(100, g.x1, 0.5);
        // 🎓 학습 창의 "지난 검사": 검사 4번, 다시 실행 3번 (4번째는 정지)
        assertEquals(1 + StepExpect.MAX_RETRIES, runner.verifyChecks());
        assertEquals(StepExpect.MAX_RETRIES, runner.verifyRetries());
    }

    @Test
    public void checkPassContinuesAndSkipsUnreadySteps() {
        Macro m = new Macro();
        Step first = Step.tap(100, 100, delay(500));
        first.expect = new StepExpect();
        first.expect.pixels.add(ExpectPixel.manual(300, 300, 0xFFFFFF));
        m.steps.add(first);
        m.steps.add(Step.tap(900, 900, delay(500)));
        m.steps.add(Step.tap(500, 500, delay(500)));
        probe.color = 0xFFFFFF;
        runner.start(m, opts(3, 1, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertEquals(3, sink.sent.size());
        assertEquals(1, probe.sampledAt.size()); // 기대값이 있는 1번 뒤만
        assertEquals(1, (int) probe.pointCounts.get(0));
        assertEquals(1, runner.verifyChecks());
        assertEquals(0, runner.verifyRetries());
    }

    @Test
    public void gotoOnFail() {
        Macro m = new Macro();
        m.steps.add(Step.tap(10, 10, delay(500)));
        Step second = Step.tap(100, 100, delay(500));
        second.expect = new StepExpect();
        second.expect.pixels.add(ExpectPixel.manual(300, 300, 0xFFFFFF));
        second.expect.onFail = StepExpect.OnFail.GOTO;
        second.expect.gotoStepId = m.steps.get(0).id;
        m.steps.add(second);
        m.steps.add(Step.tap(900, 900, delay(500)));
        runner.start(m, opts(3, 1, RunSettings.VERIFY_CHECK));
        clock.advance(500);
        sink.complete(); // 1번
        clock.advance(500);
        sink.complete(); // 2번
        clock.advance(1000); // 검사 실패 → 1번으로 (1번 앞 대기 0.5초 뒤 다시)
        assertEquals(10, sink.sent.get(2).x1, 0.5);
    }
}
