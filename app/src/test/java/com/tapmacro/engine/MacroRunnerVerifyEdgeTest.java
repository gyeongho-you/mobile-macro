package com.tapmacro.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.tapmacro.model.ExpectPixel;
import com.tapmacro.model.Macro;
import com.tapmacro.model.RunSettings;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepExpect;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.WaitCondition;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/** 학습·검사 모드 경계 상황: 정지·일시정지·회차 넘김·이동·늦게 온 콜백 */
public class MacroRunnerVerifyEdgeTest {

    private static final int WHITE = 0xFFFFFF, BLACK = 0x000000;

    /**
     * 검사 결과를 차례로 정해 둘 수 있는 화면 읽기.
     * script가 비면 defaultColor. async면 콜백을 보관했다가 테스트가 deliver()로 보낸다.
     */
    private static final class ScriptProbe implements ScreenProbe {
        final Deque<Integer> script = new ArrayDeque<>();
        int defaultColor = WHITE;
        boolean async;
        final List<Long> sampledAt = new ArrayList<>();
        final List<Integer> pointCounts = new ArrayList<>();
        Callback pending;
        int[] pendingXs;
        private final FakeClock clock;

        ScriptProbe(FakeClock clock) {
            this.clock = clock;
        }

        @Override
        public void sample(int[] xs, int[] ys, Callback cb) {
            sampledAt.add(clock.now());
            pointCounts.add(xs.length);
            if (async) {
                pending = cb;
                pendingXs = xs;
                return;
            }
            cb.onColors(fill(xs.length, script.isEmpty() ? defaultColor : script.poll()));
        }

        void deliver(int color) {
            Callback cb = pending;
            pending = null;
            cb.onColors(fill(pendingXs.length, color));
        }

        static int[] fill(int n, int color) {
            int[] out = new int[n];
            for (int i = 0; i < n; i++) out[i] = 0xFF000000 | color;
            return out;
        }
    }

    private FakeClock clock;
    private FakeSink sink;
    private ScriptProbe probe;
    private MacroRunner runner;
    private final List<MacroRunner.EndReason> ends = new ArrayList<>();
    private final List<Integer> loops = new ArrayList<>();
    /** 1번 단계를 보낼 때의 회차 번호 */
    private final List<Integer> aLoops = new ArrayList<>();

    @Before
    public void setUp() {
        clock = new FakeClock();
        sink = new FakeSink(clock);
        probe = new ScriptProbe(clock);
        runner = newRunner(sink, probe);
    }

    private MacroRunner newRunner(FakeSink s, ScreenProbe p) {
        MacroRunner r = new MacroRunner(clock, s, new GesturePlanner(new Random(1)));
        r.setProbe(p);
        r.setRandom(new Random(2));
        r.setListener(new MacroRunner.Listener() {
            @Override
            public void onFinished(MacroRunner.EndReason reason) {
                ends.add(reason);
            }

            @Override
            public void onLoop(int loop, int loopCount) {
                loops.add(loop);
            }

            @Override
            public void onGesture(int stepIndex, int repeat, int repeatCount, PlannedGesture gesture) {
                if (stepIndex == 0) aLoops.add(loops.isEmpty() ? 1 : loops.get(loops.size() - 1));
            }
        });
        return r;
    }

    private static StepSettings delay(long ms) {
        StepSettings s = new StepSettings();
        s.delayMs = ms;
        s.durationMs = 10;
        return s;
    }

    /** 직접 넣은 흰 점 하나를 기대하는 탭 */
    private static Step checkedTap(float x, float y, long delayMs, StepExpect.OnFail onFail) {
        Step s = Step.tap(x, y, delay(delayMs));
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
        for (int i = 0; i < 2000 && ends.isEmpty(); i++) {
            clock.advance(100);
            if (sink.pending != null) sink.complete();
        }
    }

    /** 1ms 단위로 흘리며 보낸 제스처를 바로 완료시킨다 */
    private void runFine(int maxMs) {
        for (int i = 0; i < maxMs && ends.isEmpty(); i++) {
            if (sink.pending != null) sink.complete();
            clock.advance(1);
        }
    }

    // ---- 제외한 단계 ----

    @Test
    public void excludedStepIsNotCheckedOrLearned() {
        Macro m = new Macro();
        Step a = checkedTap(100, 100, 500, StepExpect.OnFail.STOP);
        a.expect.excluded = true;
        m.steps.add(a);
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.defaultColor = BLACK; // 검사했다면 STOP
        runner.start(m, opts(2, 1, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertTrue(probe.sampledAt.isEmpty());

        ends.clear();
        runner.start(m, opts(2, 1, RunSettings.VERIFY_LEARN));
        runToEnd();
        LearnSession s = runner.takeLearnSession();
        assertEquals("제외한 단계는 학습 대상도 아님", 0, s.candidateSteps);
        assertTrue(probe.sampledAt.isEmpty());
    }

    // ---- 끔 모드 ----

    @Test
    public void offModeNeverTakesShotsAndKeepsPlainTiming() {
        Macro m = new Macro();
        Step a = checkedTap(100, 100, 500, StepExpect.OnFail.STOP);
        Step b = checkedTap(900, 900, 300, StepExpect.OnFail.STOP);
        m.steps.add(a);
        m.steps.add(b);
        RunOptions o = opts(2, 3, RunSettings.VERIFY_OFF);
        o.learnArea = new com.tapmacro.model.LearnArea(0, 0, 500, 500);
        probe.defaultColor = BLACK; // 검사를 했다면 STOP으로 끝났을 화면
        runner.start(m, o);
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertTrue("끔 모드에서는 화면을 찍지 않음", probe.sampledAt.isEmpty());
        assertNull(runner.takeLearnSession());
        assertEquals(6, sink.sent.size());

        // 기대값이 없는 같은 매크로와 박자가 같아야 한다
        Macro plain = new Macro();
        plain.steps.add(Step.tap(100, 100, delay(500)));
        plain.steps.add(Step.tap(900, 900, delay(300)));
        List<Long> firstTiming = new ArrayList<>(sink.sentAt);
        clock = new FakeClock();
        sink = new FakeSink(clock);
        ends.clear();
        MacroRunner r2 = newRunner(sink, null);
        r2.start(plain, opts(2, 3, RunSettings.VERIFY_OFF));
        runToEnd();
        assertEquals(firstTiming, sink.sentAt);
    }

    // ---- 검사: 실패 시 동작 ----

    @Test
    public void stopOnFailEndsImmediately() {
        Macro m = new Macro();
        m.steps.add(checkedTap(100, 100, 500, StepExpect.OnFail.STOP));
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.defaultColor = BLACK;
        runner.start(m, opts(2, 5, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.VERIFY_FAILED, ends.get(0));
        assertEquals(1, sink.sent.size());
    }

    @Test
    public void ignoreOnFailNeverStops() {
        Macro m = new Macro();
        m.steps.add(checkedTap(100, 100, 500, StepExpect.OnFail.IGNORE));
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.defaultColor = BLACK;
        runner.start(m, opts(2, 6, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertEquals(12, sink.sent.size());
        // 1번 뒤는 매 바퀴 6번, 2번(기대값 없음) 뒤는 안 찍음
        assertEquals(6, probe.sampledAt.size());
    }

    @Test
    public void gotoDeletedStepStops() {
        Macro m = new Macro();
        Step a = checkedTap(100, 100, 500, StepExpect.OnFail.GOTO);
        a.expect.gotoStepId = "지워진-단계";
        m.steps.add(a);
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.defaultColor = BLACK;
        runner.start(m, opts(2, 1, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.VERIFY_FAILED, ends.get(0));
        assertEquals(1, sink.sent.size());
    }

    @Test
    public void gotoStepOutsideRunRangeStops() {
        Macro m = new Macro();
        m.steps.add(Step.tap(10, 10, delay(500)));
        Step b = checkedTap(100, 100, 500, StepExpect.OnFail.GOTO);
        b.expect.gotoStepId = m.steps.get(0).id; // 구간(1~2) 밖
        m.steps.add(b);
        m.steps.add(Step.tap(900, 900, delay(500)));
        RunOptions o = opts(3, 1, RunSettings.VERIFY_CHECK);
        o.start = 1;
        probe.defaultColor = BLACK;
        runner.start(m, o);
        runToEnd();
        assertEquals(MacroRunner.EndReason.VERIFY_FAILED, ends.get(0));
        assertEquals(1, sink.sent.size());
    }

    @Test
    public void gotoAlsoStopsAfterMaxRetries() {
        Macro m = new Macro();
        m.steps.add(Step.tap(10, 10, delay(500)));
        Step b = checkedTap(100, 100, 500, StepExpect.OnFail.GOTO);
        b.expect.gotoStepId = m.steps.get(0).id;
        m.steps.add(b);
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.defaultColor = BLACK;
        runner.start(m, opts(3, 0, RunSettings.VERIFY_CHECK)); // 무한 반복이어도
        runToEnd();
        assertEquals(MacroRunner.EndReason.VERIFY_FAILED, ends.get(0));
        // (1번, 2번) × (처음 + 다시 3번), 3번 단계는 못 감
        assertEquals(2 * (1 + StepExpect.MAX_RETRIES), sink.sent.size());
        for (PlannedGesture g : sink.sent) assertTrue(g.x1 < 500);
    }

    @Test
    public void retryCounterResetsWhenStepPassesSoAlternatingFailuresNeverStop() {
        Macro m = new Macro();
        m.steps.add(checkedTap(100, 100, 500, StepExpect.OnFail.RETRY));
        m.steps.add(Step.tap(900, 900, delay(500)));
        // 매 바퀴 세 번 틀리고 네 번째에 맞음: 연속 3번 다시 하기까지는 허용
        for (int i = 0; i < 40; i++) {
            probe.script.add(i % 4 == 3 ? WHITE : BLACK);
        }
        runner.start(m, opts(2, 10, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        // 1번 단계: 바퀴마다 4번, 2번 단계: 바퀴마다 1번
        assertEquals(10 * 5, sink.sent.size());
    }

    @Test
    public void checkModeDoesNotChangeStoredPixels() {
        Macro m = new Macro();
        Step a = Step.tap(100, 100, delay(500));
        a.expect = new StepExpect();
        for (int i = 0; i < 4; i++) {
            ExpectPixel p = ExpectPixel.learned(400 + i * 10, 400, WHITE);
            p.seen = 5;
            p.same = 5;
            a.expect.pixels.add(p);
        }
        m.steps.add(a);
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.defaultColor = BLACK;
        a.expect.onFail = StepExpect.OnFail.IGNORE;
        runner.start(m, opts(2, 3, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(3, probe.sampledAt.size());
        for (ExpectPixel p : a.expect.pixels) {
            assertEquals(5, p.seen);
            assertEquals(5, p.same);
            assertEquals(WHITE, p.color);
        }
    }

    @Test
    public void checkSkipsStepWithOnlyTwoConfirmedLearnedPixels() {
        Macro m = new Macro();
        Step a = Step.tap(100, 100, delay(500));
        a.expect = new StepExpect();
        for (int i = 0; i < 2; i++) {
            ExpectPixel p = ExpectPixel.learned(400 + i * 10, 400, WHITE);
            p.seen = 5;
            p.same = 5;
            a.expect.pixels.add(p);
        }
        a.expect.onFail = StepExpect.OnFail.STOP;
        m.steps.add(a);
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.defaultColor = BLACK;
        runner.start(m, opts(2, 1, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertTrue(probe.sampledAt.isEmpty());
    }

    // ---- 회차 넘김 ----

    /**
     * 마지막 단계의 검사는 다음 회차 첫 단계로 넘어간 뒤(회차 수를 이미 센 뒤) 찍힌다.
     * 여기서 "다시 실행"하면 마지막 단계를 다시 하고 또 회차를 세서, 한 회차가 통째로 빠진다.
     * 기대: 2회 실행이면 A,B,(B 다시),A,B — 실제: A,B,B 후 COMPLETED.
     */
    @Test
    public void retryOfLastStepAcrossLoopBoundaryDoesNotEatALoop() {
        Macro m = new Macro();
        m.steps.add(Step.tap(10, 10, delay(500)));
        m.steps.add(checkedTap(100, 100, 500, StepExpect.OnFail.RETRY));
        probe.script.add(BLACK); // 첫 검사(1회차 끝의 B)만 틀림
        runner.start(m, opts(2, 2, RunSettings.VERIFY_CHECK));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        float[] xs = new float[sink.sent.size()];
        for (int i = 0; i < xs.length; i++) xs[i] = sink.sent.get(i).x1;
        assertEquals("A,B,B(다시),A,B", 5, sink.sent.size());
        assertEquals(10, xs[3], 0.5);
    }

    /** 위와 같은 원인: 회차 알림이 두 번 올라가 진행 표시가 실제보다 앞선다 */
    @Test
    public void retryOfLastStepInInfiniteLoopDoesNotSkipLoopNumber() {
        Macro m = new Macro();
        m.steps.add(Step.tap(10, 10, delay(500)));
        m.steps.add(checkedTap(100, 100, 500, StepExpect.OnFail.RETRY));
        probe.script.add(BLACK);
        runner.start(m, opts(2, 0, RunSettings.VERIFY_CHECK));
        for (int i = 0; i < 40; i++) {
            clock.advance(100);
            if (sink.pending != null) sink.complete();
        }
        runner.stop();
        // 회차 번호는 빠짐없이 1,2,3... 차례로
        for (int i = 0; i < loops.size(); i++) assertEquals(i + 1, (int) loops.get(i));
        // 1번 단계(A)를 보낼 때마다 그때 회차 번호가 "지금까지 보낸 A 수"와 같아야 한다
        assertTrue(aLoops.size() >= 2);
        for (int i = 0; i < aLoops.size(); i++) assertEquals("A #" + (i + 1), i + 1, (int) aLoops.get(i));
    }

    // ---- 정지·일시정지 중 찍기 ----

    @Test
    public void stopWhileVerifyShotInFlightIgnoresLateResult() {
        probe.async = true;
        Macro m = new Macro();
        m.steps.add(checkedTap(100, 100, 500, StepExpect.OnFail.RETRY));
        m.steps.add(Step.tap(900, 900, delay(500)));
        runner.start(m, opts(2, 1, RunSettings.VERIFY_CHECK));
        clock.advance(500);
        sink.complete();
        clock.advance(470); // 찍기 시작 (다음 단계 40ms 전)
        assertEquals(1, probe.sampledAt.size());
        runner.stop();
        probe.deliver(BLACK); // 늦게 온 실패
        clock.advance(5000);
        assertEquals(1, sink.sent.size());
        assertEquals(1, ends.size());
        assertEquals(MacroRunner.EndReason.STOPPED, ends.get(0));
        assertEquals(MacroRunner.State.IDLE, runner.getState());
    }

    @Test
    public void failResultArrivingWhilePausedRetriesOnlyAfterResume() {
        probe.async = true;
        Macro m = new Macro();
        m.steps.add(checkedTap(100, 100, 500, StepExpect.OnFail.RETRY));
        m.steps.add(Step.tap(900, 900, delay(500)));
        runner.start(m, opts(2, 1, RunSettings.VERIFY_CHECK));
        clock.advance(500);
        sink.complete();
        clock.advance(470);
        runner.pause();
        probe.deliver(BLACK);
        assertEquals(MacroRunner.State.PAUSED, runner.getState());
        clock.advance(10_000);
        assertEquals("일시정지 중에는 보내지 않음", 1, sink.sent.size());
        runner.resume();
        clock.advance(500);
        assertEquals(2, sink.sent.size());
        assertEquals(100, sink.sent.get(1).x1, 0.5); // 1번 단계 다시
    }

    @Test
    public void stopResultArrivingWhilePausedEndsRun() {
        probe.async = true;
        Macro m = new Macro();
        m.steps.add(checkedTap(100, 100, 500, StepExpect.OnFail.STOP));
        m.steps.add(Step.tap(900, 900, delay(500)));
        runner.start(m, opts(2, 1, RunSettings.VERIFY_CHECK));
        clock.advance(500);
        sink.complete();
        clock.advance(470);
        runner.pause();
        probe.deliver(BLACK);
        // 멈춘 동안에는 판정을 미뤘다가 이어하기 때 판정한다
        assertTrue(ends.isEmpty());
        assertEquals(MacroRunner.State.PAUSED, runner.getState());
        runner.resume();
        assertEquals(MacroRunner.EndReason.VERIFY_FAILED, ends.get(0));
        clock.advance(5000);
        assertEquals(1, sink.sent.size());
    }

    /**
     * 단계를 마친 뒤 다음 단계를 기다리는 중에 일시정지하면 pause()의 cancelAll()이
     * 예약해 둔 검사 찍기까지 지우고, 이어하기는 다음 단계만 다시 예약한다.
     * 그래서 일시정지 한 번으로 그 단계 검사가 조용히 빠진다 (틀린 화면인데도 다음 단계로 감).
     */
    @Test
    public void pauseDuringGapDoesNotSkipVerification() {
        Macro m = new Macro();
        m.steps.add(checkedTap(100, 100, 500, StepExpect.OnFail.STOP));
        m.steps.add(Step.tap(900, 900, delay(500)));
        probe.defaultColor = BLACK;
        runner.start(m, opts(2, 1, RunSettings.VERIFY_CHECK));
        clock.advance(500);
        sink.complete();
        clock.advance(200); // 찍기(460ms 뒤) 전
        runner.pause();
        clock.advance(3000);
        runner.resume();
        runToEnd();
        assertEquals(MacroRunner.EndReason.VERIFY_FAILED, ends.get(0));
    }

    // ---- 늦게 온 콜백 ----

    @Test
    public void jumpToIgnoresCompletionOfAbandonedGesture() {
        probe.async = true;
        Macro m = new Macro();
        m.steps.add(checkedTap(100, 100, 500, StepExpect.OnFail.RETRY));
        m.steps.add(Step.tap(900, 900, delay(100))); // 찍기는 다음 단계 40ms 전
        m.steps.add(Step.tap(500, 500, delay(100)));
        runner.start(m, opts(3, 1, RunSettings.VERIFY_CHECK));
        clock.advance(500);
        sink.complete(); // 1번 끝
        clock.advance(60); // 찍기 시작
        assertEquals(1, probe.sampledAt.size());
        clock.advance(40); // 2번 차례지만 검사 결과를 기다리며 붙잡아 둠
        assertEquals("결과 전에는 다음 단계를 보내지 않음", 1, sink.sent.size());
        probe.deliver(BLACK); // 1번 실패 → 1번부터 다시 (2번은 한 번도 안 눌림)
        assertEquals(0, runner.getCurrentIndex());
        clock.advance(500);
        assertEquals(2, sink.sent.size());
        assertEquals(100, sink.sent.get(1).x1, 0.5);
        // 나머지는 정상: 이번엔 맞음
        sink.complete();
        clock.advance(60);
        probe.deliver(WHITE);
        for (int i = 0; i < 20 && ends.isEmpty(); i++) {
            clock.advance(100);
            if (sink.pending != null) sink.complete();
        }
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        assertEquals("1,1(다시),2,3", 4, sink.sent.size());
    }

    @Test
    public void heldStepIsReleasedIfResultNeverComes() {
        probe.async = true;
        Macro m = new Macro();
        m.steps.add(checkedTap(100, 100, 500, StepExpect.OnFail.RETRY));
        m.steps.add(Step.tap(900, 900, delay(100)));
        runner.start(m, opts(2, 1, RunSettings.VERIFY_CHECK));
        clock.advance(500);
        sink.complete();
        clock.advance(100);
        assertEquals(1, sink.sent.size());
        clock.advance(MacroRunner.HOLD_TIMEOUT_MS);
        assertEquals("결과가 안 와도 영영 멈추지 않음", 2, sink.sent.size());
    }

    @Test
    public void learnModeDoesNotHoldNextStep() {
        probe.async = true;
        Macro m = new Macro();
        m.steps.add(Step.tap(100, 100, delay(0)));
        m.steps.add(Step.tap(900, 900, delay(100)));
        runner.start(m, opts(2, 1, RunSettings.VERIFY_LEARN));
        clock.advance(0);
        sink.complete();
        clock.advance(100);
        assertEquals("학습 모드는 결과를 기다리지 않음", 2, sink.sent.size());
    }

    // ---- 학습 ----

    @Test
    public void learnGapBoundaryIs80ms() {
        Macro m = new Macro();
        m.steps.add(Step.tap(100, 100, delay(0)));
        m.steps.add(Step.tap(900, 1900, delay(80))); // 80ms: 찍음
        m.steps.add(Step.tap(100, 1900, delay(79))); // 79ms: 안 찍음
        runner.start(m, opts(3, 1, RunSettings.VERIFY_LEARN));
        runFine(3000);
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        LearnSession s = runner.takeLearnSession();
        assertEquals(2, s.candidateSteps);
        assertEquals(1, s.shots());
        assertEquals(1, s.skippedShortGap);
        assertEquals(0, s.skippedBusy);
        assertTrue(s.entries.containsKey(m.steps.get(0).id));
    }

    @Test
    public void learnSkipsShotWithinSystemShotGap() {
        Macro m = new Macro();
        m.steps.add(Step.tap(100, 100, delay(200)));
        m.steps.add(Step.tap(900, 1900, delay(200)));
        m.steps.add(Step.tap(100, 1900, delay(200)));
        runner.start(m, opts(3, 1, RunSettings.VERIFY_LEARN));
        runFine(3000);
        LearnSession s = runner.takeLearnSession();
        assertEquals(1, s.shots());
        assertEquals(1, s.skippedBusy);
        assertEquals(0, s.skippedShortGap);
        String summary = s.summary();
        assertTrue(summary, summary.contains("대상 2단계"));
        assertTrue(summary, summary.contains("1단계 기록, 1장"));
        assertTrue(summary, summary.contains("찍는 중·제한 1"));
    }

    @Test
    public void learnWithIgnoreDelayCountsEveryTransitionAsShortGap() {
        Macro m = new Macro();
        m.steps.add(Step.tap(100, 100, delay(500)));
        m.steps.add(Step.tap(900, 1900, delay(500)));
        RunOptions o = opts(2, 3, RunSettings.VERIFY_LEARN);
        o.ignoreDelay = true;
        runner.start(m, o);
        runFine(3000);
        LearnSession s = runner.takeLearnSession();
        assertTrue(s.isEmpty());
        assertTrue(probe.sampledAt.isEmpty());
        // 1→2 세 번, 2→1 두 번
        assertEquals(5, s.skippedShortGap);
    }

    @Test
    public void learnCandidatesExcludeColorWaitNeighboursIncludingWrap() {
        Macro m = new Macro();
        WaitCondition w = new WaitCondition();
        w.color = WHITE;
        w.timeoutMs = 5000;
        m.steps.add(Step.waitColor(500, 500, delay(0), w));
        m.steps.add(Step.tap(100, 100, delay(500)));
        m.steps.add(Step.tap(900, 1900, delay(500)));
        runner.start(m, opts(3, 2, RunSettings.VERIFY_LEARN));
        runToEnd();
        assertEquals(MacroRunner.EndReason.COMPLETED, ends.get(0));
        LearnSession s = runner.takeLearnSession();
        // 1(대기)→2 안 됨, 2→3 됨, 3→1(대기) 안 됨
        assertEquals(1, s.candidateSteps);
        assertEquals(1, s.recordedSteps());
        assertEquals(2, s.shots());
        assertTrue(s.entries.containsKey(m.steps.get(1).id));
    }

    @Test
    public void stopDuringLearningKeepsWhatWasRecorded() {
        Macro m = new Macro();
        m.steps.add(Step.tap(100, 100, delay(500)));
        m.steps.add(Step.tap(900, 1900, delay(500)));
        runner.start(m, opts(2, 0, RunSettings.VERIFY_LEARN));
        for (int i = 0; i < 30; i++) {
            clock.advance(100);
            if (sink.pending != null) sink.complete();
        }
        runner.stop();
        LearnSession s = runner.takeLearnSession();
        assertTrue(s.shots() > 0);
        int shots = s.shots();
        clock.advance(10_000);
        assertEquals(shots, s.shots());
    }
}
