package com.tapmacro.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.tapmacro.model.Macro;
import com.tapmacro.model.RunSettings;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.Before;
import org.junit.Test;

/** 0.3.16 심층 리뷰 수정: 늦게 온 학습 결과, 일시정지 중 끝난 제스처의 찍기 예약 */
public class MacroRunnerReviewFixTest {

    /** 결과를 바로 돌려주지 않고 쥐고 있는 화면 읽기 */
    private static final class HeldProbe implements ScreenProbe {
        final List<Callback> held = new ArrayList<>();
        final List<int[]> xsList = new ArrayList<>();
        final List<Long> sampledAt = new ArrayList<>();
        final FakeClock clock;
        boolean immediate;
        final List<Long> warmedAt = new ArrayList<>();

        HeldProbe(FakeClock clock) {
            this.clock = clock;
        }

        @Override
        public void sample(int[] xs, int[] ys, Callback cb) {
            sampledAt.add(clock.now());
            xsList.add(xs);
            if (immediate) cb.onColors(colors(xs.length));
            else held.add(cb);
        }

        @Override
        public void warmUp() {
            warmedAt.add(clock.now());
        }

        static int[] colors(int n) {
            int[] out = new int[n];
            for (int i = 0; i < n; i++) out[i] = 0xFF123456;
            return out;
        }
    }

    private FakeClock clock;
    private FakeSink sink;
    private HeldProbe probe;
    private MacroRunner runner;
    private final List<MacroRunner.EndReason> ends = new ArrayList<>();

    @Before
    public void setUp() {
        clock = new FakeClock();
        sink = new FakeSink(clock);
        probe = new HeldProbe(clock);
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

    @Test
    public void learnShotArrivingAfterFinishIsStillRecorded() {
        Macro m = new Macro();
        m.steps.add(Step.tap(100, 100, delay(500)));
        m.steps.add(Step.tap(900, 1900, delay(500)));
        RunOptions o = RunOptions.all(2);
        o.loopCount = 1;
        o.verifyMode = RunSettings.VERIFY_LEARN;
        runner.start(m, o);
        for (int i = 0; i < 100 && ends.isEmpty(); i++) {
            clock.advance(20);
            if (sink.pending != null) sink.complete();
        }
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertEquals("1번 뒤 화면을 찍으러 갔다", 1, probe.held.size());
        LearnSession s = runner.takeLearnSession();
        assertNotNull(s);
        assertEquals(0, s.shots());
        // 실행이 끝난 뒤에 결과가 온다
        probe.held.get(0).onColors(HeldProbe.colors(probe.xsList.get(0).length));
        assertEquals(1, s.shots());
        assertEquals(1, s.recordedSteps());
    }

    @Test
    public void gestureFinishingWhilePausedKeepsShotSpacing() {
        probe.immediate = true;
        Macro m = new Macro();
        m.steps.add(Step.tap(100, 100, delay(600)));
        m.steps.add(Step.tap(900, 1900, delay(600)));
        RunOptions o = RunOptions.all(2);
        o.loopCount = 1;
        o.verifyMode = RunSettings.VERIFY_LEARN;
        runner.start(m, o);
        for (int i = 0; i < 1000 && sink.pending == null; i++) clock.advance(10);
        assertNotNull("1번 제스처를 보내는 중 sent=" + sink.sent.size() + " at=" + clock.now(), sink.pending);
        runner.pause();
        sink.complete(); // 일시정지 중에 제스처가 끝남
        clock.advance(100);
        runner.resume();
        clock.advance(0);
        assertTrue("이어하자마자 찍지 않는다", probe.sampledAt.isEmpty());
        long resumedAt = clock.now();
        clock.advance(700);
        assertEquals(1, probe.sampledAt.size());
        assertTrue("다음 단계 직전에 찍는다", probe.sampledAt.get(0) - resumedAt >= 400);
    }

    @Test
    public void captureIsWarmedUpShortlyBeforeEachShot() {
        probe.immediate = true;
        Macro m = new Macro();
        m.steps.add(Step.tap(100, 100, delay(600)));
        m.steps.add(Step.tap(900, 1900, delay(600)));
        RunOptions o = RunOptions.all(2);
        o.loopCount = 1;
        o.verifyMode = RunSettings.VERIFY_LEARN;
        runner.start(m, o);
        for (int i = 0; i < 300 && ends.isEmpty(); i++) {
            clock.advance(10);
            if (sink.pending != null) sink.complete();
        }
        assertEquals(1, probe.sampledAt.size());
        assertEquals("찍기마다 한 번 미리 알림", 1, probe.warmedAt.size());
        long lead = probe.sampledAt.get(0) - probe.warmedAt.get(0);
        assertTrue("찍기 약 0.1초 전에 알림: " + lead, lead >= 80 && lead <= MacroRunner.WARM_UP_LEAD_MS);
    }
}
