package com.tapmacro.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.Arrays;

import org.junit.Test;

public class LearnStatsTest {

    private static ExpectPixel confirmed(int i, int color) {
        ExpectPixel p = ExpectPixel.learned(i, i, color);
        p.seen = 5;
        p.same = 5;
        return p;
    }

    private static Step tapWith(int confirmedPoints, int unconfirmed) {
        Step s = Step.tap(1, 1, new StepSettings());
        s.expect = new StepExpect();
        for (int i = 0; i < confirmedPoints; i++) s.expect.pixels.add(confirmed(i, 0));
        for (int i = 0; i < unconfirmed; i++) {
            ExpectPixel p = ExpectPixel.learned(100 + i, 100 + i, 0);
            p.seen = 1;
            p.same = 1;
            s.expect.pixels.add(p);
        }
        return s;
    }

    @Test
    public void countsReadyRecordedExcludedAndConfirmed() {
        Macro m = new Macro();
        m.steps.add(tapWith(5, 2));                       // 준비됨, 확정 5
        m.steps.add(tapWith(2, 0));                       // 기록 있음, 준비 안 됨 (확정 2)
        m.steps.add(Step.tap(1, 1, new StepSettings()));  // 기록 없음
        Step ex = tapWith(6, 0);
        ex.expect.excluded = true;                        // 제외: 셈에서 빠짐
        m.steps.add(ex);
        m.steps.add(Step.waitColor(1, 1, new StepSettings(), new WaitCondition())); // 색 대기: 셈에서 빠짐
        Step manual = Step.tap(1, 1, new StepSettings());
        manual.expect = new StepExpect();
        manual.expect.pixels.add(ExpectPixel.manual(5, 5, 0)); // 직접 넣은 점: 준비됨, 확정 수에는 안 셈
        m.steps.add(manual);

        LearnStats s = LearnStats.of(m);
        assertEquals(4, s.total);
        assertEquals(2, s.ready);
        assertEquals(3, s.recorded);
        assertEquals(1, s.excluded);
        assertEquals(Arrays.asList(3), s.excludedAt);
        assertEquals(5 + 2, s.confirmed);
    }

    @Test
    public void confirmedFollowsPointsPerStep() {
        Macro m = new Macro();
        m.steps.add(tapWith(20, 0));
        m.run.learnPixels = 12;
        assertEquals("단계당 학습 점 수만큼만 씀", 12, LearnStats.of(m).confirmed);
    }

    @Test
    public void toleratesNulls() {
        assertEquals(0, LearnStats.of(null).total);
        Macro m = new Macro();
        m.run = null;
        m.steps.add(tapWith(4, 0));
        assertEquals(1, LearnStats.of(m).ready);
    }

    @Test
    public void learnInfoIsSavedButNotShared() {
        Macro m = new Macro();
        m.steps.add(tapWith(4, 0));
        m.run.learnApplied = 7;
        m.run.lastLearnedAt = 1234L;
        m.run.lastCheckAt = 5678L;
        m.run.lastCheckRetries = 2;
        m.run.lastCheckFailed = true;

        Macro saved = MacroJson.fromJson(MacroJson.toJson(m), new StepSettings());
        assertEquals(7, saved.run.learnApplied);
        assertEquals(1234L, saved.run.lastLearnedAt);
        assertEquals(5678L, saved.run.lastCheckAt);
        assertEquals(2, saved.run.lastCheckRetries);

        Macro shared = MacroJson.fromJson(MacroJson.toShareJson(m), new StepSettings());
        assertEquals(0, shared.run.learnApplied);
        assertEquals(0L, shared.run.lastLearnedAt);
        assertEquals(0L, shared.run.lastCheckAt);
        assertEquals(0, shared.run.lastCheckRetries);
        assertFalse(shared.run.lastCheckFailed);
        assertEquals("원본은 그대로", 7, m.run.learnApplied);
    }

    @Test
    public void fitToScreenClearsLearnInfo() {
        Macro m = new Macro();
        m.steps.add(tapWith(4, 0));
        m.run.learnApplied = 3;
        m.run.lastCheckAt = 99L;
        MacroScaler.dropLearning(m);
        assertEquals(0, m.run.learnApplied);
        assertEquals(0L, m.run.lastCheckAt);
    }

    @Test
    public void copyKeepsAndNormalizeClampsLearnInfo() {
        RunSettings r = new RunSettings();
        r.learnApplied = 4;
        r.lastLearnedAt = 10L;
        assertEquals(4, r.copy().learnApplied);
        assertEquals(10L, r.copy().lastLearnedAt);
        RunSettings ui = new RunSettings();
        ui.loopCount = 5;
        assertEquals("첫 화면 값을 합쳐도 학습 정보는 남음", 4, r.withUiFrom(ui).learnApplied);
        r.learnApplied = -3;
        r.lastCheckRetries = -1;
        r.normalize();
        assertEquals(0, r.learnApplied);
        assertEquals(0, r.lastCheckRetries);
    }
}
