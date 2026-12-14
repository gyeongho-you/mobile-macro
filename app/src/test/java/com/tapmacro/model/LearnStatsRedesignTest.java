package com.tapmacro.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

/** LearnStats, RunSettings 학습 정보, MacroJson/MacroScaler 학습 정보 처리의 경계 사례 */
public class LearnStatsRedesignTest {

    private static ExpectPixel sure(float x, float y) {
        ExpectPixel p = ExpectPixel.learned(x, y, 0x123456);
        p.seen = 5;
        p.same = 5;
        return p;
    }

    private static Step tapWithSure(int n, float baseX) {
        Step s = Step.tap(1, 1, new StepSettings());
        s.expect = new StepExpect();
        for (int i = 0; i < n; i++) s.expect.pixels.add(sure(baseX + i, baseX + i));
        return s;
    }

    // ---- LearnStats ----

    @Test
    public void emptyMacroAndNullSteps() {
        Macro m = new Macro();
        LearnStats s = LearnStats.of(m);
        assertEquals(0, s.total);
        assertEquals(0, s.ready);
        assertEquals(0, s.recorded);
        assertEquals(0, s.excluded);
        assertEquals(0, s.confirmed);
        assertTrue(s.excludedAt.isEmpty());
        m.steps = null;
        assertEquals(0, LearnStats.of(m).total);
    }

    @Test
    public void onlyWaitColorStepsCountNothing() {
        Macro m = new Macro();
        for (int i = 0; i < 3; i++) {
            Step w = Step.waitColor(1, 1, new StepSettings(), new WaitCondition());
            w.expect = new StepExpect();
            w.expect.excluded = true; // 색 대기는 제외로도 세지 않는다
            m.steps.add(w);
        }
        LearnStats s = LearnStats.of(m);
        assertEquals(0, s.total);
        assertEquals(0, s.excluded);
        assertTrue(s.excludedAt.isEmpty());
    }

    @Test
    public void excludedAtKeepsOriginalIndicesAcrossWaitColor() {
        Macro m = new Macro();
        m.steps.add(Step.waitColor(1, 1, new StepSettings(), new WaitCondition())); // 0
        Step ex1 = tapWithSure(5, 0);
        ex1.expect.excluded = true;
        m.steps.add(ex1);                                                            // 1
        m.steps.add(Step.tap(1, 1, new StepSettings()));                             // 2
        Step ex2 = Step.swipe(1, 1, 50, 50, new StepSettings());
        ex2.expect = new StepExpect();
        ex2.expect.excluded = true;                                                  // 3 (점 없이 제외만)
        m.steps.add(ex2);
        LearnStats s = LearnStats.of(m);
        assertEquals(Arrays.asList(1, 3), s.excludedAt);
        assertEquals(2, s.excluded);
        assertEquals(1, s.total);
        assertEquals("제외 단계 점은 확정 수에 안 셈", 0, s.confirmed);
    }

    @Test
    public void allExcluded() {
        Macro m = new Macro();
        for (int i = 0; i < 4; i++) {
            Step st = tapWithSure(4, i * 10);
            st.expect.excluded = true;
            m.steps.add(st);
        }
        LearnStats s = LearnStats.of(m);
        assertEquals(0, s.total);
        assertEquals(0, s.ready);
        assertEquals(4, s.excluded);
        assertEquals(Arrays.asList(0, 1, 2, 3), s.excludedAt);
    }

    @Test
    public void macroAreaHidesPointsOutside() {
        Macro m = new Macro();
        Step st = Step.tap(1, 1, new StepSettings());
        st.expect = new StepExpect();
        // 범위 안 2개, 밖 5개
        st.expect.pixels.add(sure(10, 10));
        st.expect.pixels.add(sure(20, 20));
        for (int i = 0; i < 5; i++) st.expect.pixels.add(sure(500 + i, 500 + i));
        m.steps.add(st);
        m.run.learnArea = new LearnArea(0, 0, 100, 100);
        LearnStats s = LearnStats.of(m);
        assertEquals(2, s.confirmed);
        assertEquals("범위 안 확정이 3개 미만이면 준비 안 됨", 0, s.ready);
        assertEquals("점은 남아 있으니 기록은 있음", 1, s.recorded);
    }

    @Test
    public void stepAreaOverridesMacroArea() {
        Macro m = new Macro();
        Step st = Step.tap(1, 1, new StepSettings());
        st.expect = new StepExpect();
        for (int i = 0; i < 4; i++) st.expect.pixels.add(sure(500 + i, 500 + i));
        st.expect.area = new LearnArea(400, 400, 600, 600);
        m.steps.add(st);
        m.run.learnArea = new LearnArea(0, 0, 100, 100); // 매크로 범위 밖이지만 단계 범위 안
        LearnStats s = LearnStats.of(m);
        assertEquals(4, s.confirmed);
        assertEquals(1, s.ready);
    }

    @Test
    public void manualPointsOutsideAreaStillMakeReadyButNotConfirmed() {
        Macro m = new Macro();
        Step st = Step.tap(1, 1, new StepSettings());
        st.expect = new StepExpect();
        st.expect.pixels.add(ExpectPixel.manual(900, 900, 0));
        m.steps.add(st);
        m.run.learnArea = new LearnArea(0, 0, 100, 100);
        LearnStats s = LearnStats.of(m);
        assertEquals(1, s.ready);
        assertEquals(0, s.confirmed);
    }

    @Test
    public void learnPixelsLimitCapsConfirmedPerStepAndUnconfirmedIgnored() {
        Macro m = new Macro();
        m.steps.add(tapWithSure(StepExpect.MAX_LEARN_PIXELS, 0));
        Step mixed = tapWithSure(2, 1000);
        // 미확정 점: 덜 믿을 만해서 뒤로 밀리고 확정 수에도 없음
        ExpectPixel weak = ExpectPixel.learned(2000, 2000, 0);
        weak.seen = 2;
        weak.same = 2;
        mixed.expect.pixels.add(weak);
        m.steps.add(mixed);
        m.run.learnPixels = StepExpect.MIN_LEARN_PIXELS;
        LearnStats s = LearnStats.of(m);
        assertEquals(StepExpect.MIN_LEARN_PIXELS + 2, s.confirmed);
        assertEquals(1, s.ready);
        m.run.learnPixels = StepExpect.MAX_LEARN_PIXELS;
        assertEquals(StepExpect.MAX_LEARN_PIXELS + 2, LearnStats.of(m).confirmed);
    }

    @Test
    public void expectWithEmptyPixelsListIsNotRecorded() {
        Macro m = new Macro();
        Step st = Step.tap(1, 1, new StepSettings());
        st.expect = new StepExpect();
        m.steps.add(st);
        LearnStats s = LearnStats.of(m);
        assertEquals(1, s.total);
        assertEquals(0, s.recorded);
        assertEquals(0, s.ready);
    }

    /**
     * 버그 후보: "기록 있음"(recorded)은 학습 점이 하나라도 있는 단계를 세야 하는데,
     * 부분 학습 범위만 정해 둔(점이 없는) 단계도 StepExpect.isEmpty()가 false라 기록 있음으로 센다.
     * 공유 파일은 범위를 남기고 점만 지우므로, 가져온 매크로가 학습한 적이 없는데도 "기록 있음 N단계"로 보인다.
     */
    @Test
    public void areaOnlyStepIsNotRecorded() {
        Macro m = new Macro();
        Step st = Step.tap(1, 1, new StepSettings());
        st.expect = new StepExpect();
        st.expect.area = new LearnArea(0, 0, 200, 200);
        m.steps.add(st);
        Macro imported = MacroJson.fromJson(MacroJson.toShareJson(m), new StepSettings());
        assertTrue(imported.steps.get(0).expect.pixels.isEmpty());
        assertEquals("점이 하나도 없으면 기록 없음", 0, LearnStats.of(imported).recorded);
    }

    @Test
    public void manyStepsCountLinearly() {
        Macro m = new Macro();
        for (int i = 0; i < 500; i++) m.steps.add(tapWithSure(3, 0));
        LearnStats s = LearnStats.of(m);
        assertEquals(500, s.total);
        assertEquals(500, s.ready);
        assertEquals(1500, s.confirmed);
    }

    // ---- RunSettings ----

    @Test
    public void clearLearnStatsKeepsOtherSettings() {
        RunSettings r = new RunSettings();
        r.loopCount = 7;
        r.verifyMode = RunSettings.VERIFY_CHECK;
        r.learnPixels = 20;
        r.learnArea = new LearnArea(0, 0, 100, 100);
        r.learnApplied = 3;
        r.lastLearnedAt = 1;
        r.lastCheckAt = 2;
        r.lastCheckRetries = 4;
        r.lastCheckFailed = true;
        r.clearLearnStats();
        assertEquals(0, r.learnApplied);
        assertEquals(0L, r.lastLearnedAt);
        assertEquals(0L, r.lastCheckAt);
        assertEquals(0, r.lastCheckRetries);
        assertFalse(r.lastCheckFailed);
        assertEquals(7, r.loopCount);
        assertEquals(RunSettings.VERIFY_CHECK, r.verifyMode);
        assertEquals(20, r.learnPixels);
        assertNotNull(r.learnArea);
    }

    @Test
    public void copyIsDeepAndCarriesAllStats() {
        RunSettings r = new RunSettings();
        r.lastCheckAt = Long.MAX_VALUE;
        r.lastCheckFailed = true;
        r.lastCheckRetries = Integer.MAX_VALUE;
        r.learnArea = new LearnArea(0, 0, 100, 100);
        RunSettings c = r.copy();
        assertEquals(Long.MAX_VALUE, c.lastCheckAt);
        assertTrue(c.lastCheckFailed);
        assertEquals(Integer.MAX_VALUE, c.lastCheckRetries);
        c.learnArea.left = 50;
        assertEquals(0, r.learnArea.left, 0);
        c.clearLearnStats();
        assertTrue("사본을 비워도 원본은 그대로", r.lastCheckFailed);
    }

    @Test
    public void withUiFromNeverTakesStatsFromUi() {
        RunSettings base = new RunSettings();
        base.learnApplied = 2;
        base.lastCheckFailed = true;
        base.lastCheckRetries = 5;
        RunSettings ui = new RunSettings();
        ui.learnApplied = 99;
        ui.lastCheckFailed = false;
        ui.lastCheckRetries = 0;
        ui.lastCheckAt = 12345;
        ui.verifyMode = RunSettings.VERIFY_LEARN;
        RunSettings r = base.withUiFrom(ui);
        assertEquals(2, r.learnApplied);
        assertTrue(r.lastCheckFailed);
        assertEquals(5, r.lastCheckRetries);
        assertEquals(0L, r.lastCheckAt);
        assertEquals(RunSettings.VERIFY_LEARN, r.verifyMode);
    }

    @Test
    public void normalizeClampsNegativeTimes() {
        RunSettings r = new RunSettings();
        r.lastLearnedAt = -5;
        r.lastCheckAt = Long.MIN_VALUE;
        r.learnApplied = Integer.MIN_VALUE;
        r.normalize();
        assertEquals(0L, r.lastLearnedAt);
        assertEquals(0L, r.lastCheckAt);
        assertEquals(0, r.learnApplied);
    }

    // ---- MacroJson ----

    @Test
    public void oldJsonWithoutStatsReadsZeros() {
        String json = "{\"name\":\"a\",\"steps\":[],\"run\":{\"loopCount\":3,\"verifyMode\":2}}";
        Macro m = MacroJson.fromJson(json, new StepSettings());
        assertEquals(3, m.run.loopCount);
        assertEquals(0, m.run.learnApplied);
        assertEquals(0L, m.run.lastLearnedAt);
        assertEquals(0L, m.run.lastCheckAt);
        assertEquals(0, m.run.lastCheckRetries);
        assertFalse(m.run.lastCheckFailed);
    }

    @Test
    public void jsonWithoutRunUsesDefaultsCopyWithItsStats() {
        RunSettings defaults = new RunSettings();
        defaults.learnApplied = 0;
        Macro m = MacroJson.fromJson("{\"steps\":[]}", new StepSettings(), defaults);
        assertNotNull(m.run);
        assertEquals(0, m.run.learnApplied);
    }

    @Test
    public void corruptStatsInJsonAreClamped() {
        String json = "{\"steps\":[],\"run\":{\"learnApplied\":-4,\"lastLearnedAt\":-1,"
                + "\"lastCheckAt\":-9,\"lastCheckRetries\":-2,\"lastCheckFailed\":true}}";
        Macro m = MacroJson.fromJson(json, new StepSettings());
        assertEquals(0, m.run.learnApplied);
        assertEquals(0L, m.run.lastLearnedAt);
        assertEquals(0L, m.run.lastCheckAt);
        assertEquals(0, m.run.lastCheckRetries);
        assertTrue(m.run.lastCheckFailed);
    }

    @Test
    public void bigTimestampsRoundTripExactly() {
        Macro m = new Macro();
        m.run.lastLearnedAt = 1765700000123L;
        m.run.lastCheckAt = Long.MAX_VALUE - 1;
        Macro r = MacroJson.fromJson(MacroJson.toJson(m), new StepSettings());
        assertEquals(1765700000123L, r.run.lastLearnedAt);
        assertEquals(Long.MAX_VALUE - 1, r.run.lastCheckAt);
    }

    @Test
    public void shareJsonStripsStatsKeepsExcludedAndArea() {
        Macro m = new Macro();
        Step st = tapWithSure(4, 0);
        st.expect.excluded = true;
        m.steps.add(st);
        Step withArea = Step.tap(2, 2, new StepSettings());
        withArea.expect = new StepExpect();
        withArea.expect.area = new LearnArea(0, 0, 200, 200);
        m.steps.add(withArea);
        m.run.learnApplied = 5;
        m.run.lastCheckFailed = true;
        m.run.verifyMode = RunSettings.VERIFY_CHECK;
        String share = MacroJson.toShareJson(m);
        assertFalse(share.contains("lastCheckFailed\":true"));
        Macro r = MacroJson.fromJson(share, new StepSettings());
        assertEquals(0, r.run.learnApplied);
        assertFalse(r.run.lastCheckFailed);
        assertEquals(RunSettings.VERIFY_OFF, r.run.verifyMode);
        assertTrue(r.steps.get(0).expect.excluded);
        assertTrue(r.steps.get(0).expect.pixels.isEmpty());
        assertNotNull(r.steps.get(1).expect.area);
        assertEquals("원본은 그대로", 4, m.steps.get(0).expect.pixels.size());
        assertTrue(m.run.lastCheckFailed);
    }

    @Test
    public void stripLearningToleratesNullRunAndNullSteps() {
        Macro m = new Macro();
        m.run = null;
        m.steps = null;
        MacroJson.stripLearning(m); // 예외 없음
        MacroJson.stripLearning(null);
        Macro m2 = new Macro();
        m2.steps.add(null);
        MacroJson.stripLearning(m2);
    }

    @Test
    public void stripLearningRemovesExpectWhenNothingLeft() {
        Macro m = new Macro();
        m.steps.add(tapWithSure(4, 0));
        MacroJson.stripLearning(m);
        assertNull(m.steps.get(0).expect);
    }

    // ---- MacroScaler ----

    @Test
    public void dropLearningClearsStatsAndKeepsLearnMode() {
        Macro m = new Macro();
        m.steps.add(tapWithSure(4, 0));
        m.run.verifyMode = RunSettings.VERIFY_LEARN;
        m.run.lastCheckFailed = true;
        m.run.lastLearnedAt = 77;
        MacroScaler.dropLearning(m);
        assertEquals(RunSettings.VERIFY_LEARN, m.run.verifyMode);
        assertFalse(m.run.lastCheckFailed);
        assertEquals(0L, m.run.lastLearnedAt);
        assertTrue(m.steps.get(0).expect.pixels.isEmpty());
        assertEquals(0, LearnStats.of(m).ready);
    }

    @Test
    public void dropLearningToleratesNullRun() {
        Macro m = new Macro();
        m.run = null;
        m.steps.add(tapWithSure(4, 0));
        MacroScaler.dropLearning(m);
        assertTrue(m.steps.get(0).expect.pixels.isEmpty());
    }

    @Test
    public void fitThenDropLeavesNoStats() {
        Macro m = new Macro();
        m.screenWidth = 1080;
        m.screenHeight = 2400;
        m.steps.add(tapWithSure(4, 100));
        m.run.learnApplied = 3;
        m.run.lastCheckAt = 99;
        MacroScaler.fit(m, 720, 1600);
        MacroScaler.dropLearning(m);
        assertEquals(0, m.run.learnApplied);
        assertEquals(0L, m.run.lastCheckAt);
        assertEquals(Collections.emptyList(), m.steps.get(0).expect.pixels);
    }
}
