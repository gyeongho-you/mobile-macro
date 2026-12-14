package com.tapmacro.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.tapmacro.model.ExpectPixel;
import com.tapmacro.model.LearnArea;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepExpect;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.WaitCondition;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class LearnSessionTest {

    private static LearnSession.Entry entry(LearnSession s, String id, int[] xs, int[] ys, int shots, int color) {
        LearnSession.Entry e = new LearnSession.Entry(xs, ys);
        for (int i = 0; i < shots; i++) {
            int[] c = new int[xs.length];
            java.util.Arrays.fill(c, color);
            e.colors.add(c);
        }
        s.entries.put(id, e);
        return e;
    }

    @Test
    public void emptyCountsAndSummary() {
        LearnSession s = new LearnSession();
        assertTrue(s.isEmpty());
        assertEquals(0, s.recordedSteps());
        assertEquals(0, s.shots());
        entry(s, "a", new int[]{1}, new int[]{1}, 0, 0); // 위치만 정하고 못 찍음
        assertTrue(s.isEmpty());
        assertEquals(0, s.recordedSteps());
        assertEquals("대상 0단계 중 0단계 기록, 0장, 건너뛴 횟수: 간격 짧음 0, 찍는 중·제한 0, 읽기 실패 0, 자리 없음 0", s.summary());
    }

    @Test
    public void countersAndSummary() {
        LearnSession s = new LearnSession();
        s.candidateSteps = 3;
        s.skippedShortGap = 4;
        s.skippedBusy = 5;
        s.failed = 6;
        entry(s, "a", new int[]{1, 2}, new int[]{1, 2}, 3, 0);
        entry(s, "b", new int[]{1}, new int[]{1}, 2, 0);
        entry(s, "c", new int[]{1}, new int[]{1}, 0, 0);
        assertFalse(s.isEmpty());
        assertEquals(2, s.recordedSteps());
        assertEquals(5, s.shots());
        assertEquals("대상 3단계 중 2단계 기록, 5장, 건너뛴 횟수: 간격 짧음 4, 찍는 중·제한 5, 읽기 실패 6, 자리 없음 0", s.summary());
    }

    @Test
    public void applyToSkipsDeletedAndColorWaitSteps() {
        List<Step> steps = new ArrayList<>();
        Step tap = Step.tap(10, 10, new StepSettings());
        Step wait = Step.waitColor(20, 20, new StepSettings(), new WaitCondition());
        steps.add(tap);
        steps.add(wait);
        LearnSession s = new LearnSession();
        int[] xs = {100, 200, 300}, ys = {100, 200, 300};
        entry(s, tap.id, xs, ys, 3, 0x112233);
        entry(s, wait.id, xs, ys, 3, 0x112233);
        entry(s, "지워진 단계", xs, ys, 3, 0x112233);
        int[] r = s.applyTo(steps, 12, null);
        assertEquals(1, r[0]);
        assertEquals(1, r[1]);
        assertNull(wait.expect);
        assertEquals(3, tap.expect.learnedCount());
        assertTrue(tap.expect.ready(12, null));
    }

    @Test
    public void applyToCountsAlreadyReadyStepsButNotAsNew() {
        List<Step> steps = new ArrayList<>();
        Step a = Step.tap(10, 10, new StepSettings());
        a.expect = new StepExpect();
        a.expect.pixels.add(ExpectPixel.manual(1, 1, 0)); // 이미 검사 가능
        Step b = Step.tap(20, 20, new StepSettings());
        steps.add(a);
        steps.add(b);
        LearnSession s = new LearnSession();
        entry(s, a.id, new int[]{100, 200, 300}, new int[]{100, 200, 300}, 3, 0);
        entry(s, b.id, new int[]{100, 200}, new int[]{100, 200}, 3, 0); // 2점뿐: 검사 불가
        int[] r = s.applyTo(steps, 12, null);
        assertEquals(0, r[0]);
        assertEquals(1, r[1]);
        assertEquals(1, a.expect.manualCount());
        assertEquals(2, b.expect.learnedCount());
    }

    @Test
    public void applyToRespectsAreaAndLimit() {
        List<Step> steps = new ArrayList<>();
        Step a = Step.tap(10, 10, new StepSettings());
        steps.add(a);
        LearnSession s = new LearnSession();
        int[] xs = {10, 20, 30, 40, 500}, ys = {10, 20, 30, 40, 500};
        entry(s, a.id, xs, ys, 3, 0);
        int[] r = s.applyTo(steps, 3, new LearnArea(0, 0, 100, 100));
        assertEquals(1, r[0]);
        // 쓰는 점은 범위 안 3개, 범위 밖·넘친 점도 지우지 않고 남김
        assertEquals(3, a.expect.activeLearned(3, new LearnArea(0, 0, 100, 100)).size());
        for (ExpectPixel p : a.expect.activeLearned(3, new LearnArea(0, 0, 100, 100))) assertTrue(p.x <= 100);
        assertEquals(5, a.expect.learnedCount());
    }

    @Test
    public void applySkipsExcludedAndReportsUnstable() {
        List<Step> steps = new ArrayList<>();
        Step a = Step.tap(10, 10, new StepSettings());
        Step b = Step.tap(20, 20, new StepSettings());
        b.expect = new com.tapmacro.model.StepExpect();
        b.expect.excluded = true;
        steps.add(a);
        steps.add(b);
        LearnSession s = new LearnSession();
        int[] xs = {100, 200, 300, 400}, ys = {1, 2, 3, 4};
        LearnSession.Entry e = entry(s, a.id, xs, ys, 4, 0);
        e.colors.add(new int[]{0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF}); // 한 장은 다른 화면
        entry(s, b.id, xs, ys, 5, 0);
        s.applyTo(steps, 12, null);
        assertEquals(5, a.expect.shots);
        assertEquals(1, a.expect.oddShots);
        assertEquals(java.util.Collections.singletonList(0), s.unstableSteps);
        assertTrue("제외한 단계에는 더하지 않음", b.expect.pixels.isEmpty());
    }

    @Test
    public void applyingTwiceAccumulates() {
        List<Step> steps = new ArrayList<>();
        Step a = Step.tap(10, 10, new StepSettings());
        steps.add(a);
        LearnSession s1 = new LearnSession();
        entry(s1, a.id, new int[]{100, 200, 300}, new int[]{1, 2, 3}, 2, 0);
        int[] r1 = s1.applyTo(steps, 12, null);
        assertEquals(0, r1[0]); // 2번만 봄
        LearnSession s2 = new LearnSession();
        entry(s2, a.id, new int[]{100, 200, 300}, new int[]{1, 2, 3}, 1, 0);
        int[] r2 = s2.applyTo(steps, 12, null);
        assertEquals(1, r2[0]);
        assertEquals(3, a.expect.pixels.get(0).seen);
    }
}
