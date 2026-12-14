package com.tapmacro.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StepExpectExcludeTest {

    private static StepExpect learned(int n, int color) {
        StepExpect e = new StepExpect();
        for (int i = 0; i < n; i++) {
            ExpectPixel p = ExpectPixel.learned(i, i, color);
            p.seen = 5;
            p.same = 5;
            e.pixels.add(p);
        }
        return e;
    }

    @Test
    public void excludedAloneIsNotEmptyAndSurvivesCopyAndShare() {
        Step s = Step.tap(1, 1, new StepSettings());
        s.expect = learned(4, 0);
        s.expect.excluded = true;
        s.expect.shots = 9;
        s.expect.oddShots = 3;
        assertTrue(StepExpect.isExcluded(s));
        assertTrue(s.expect.copy().excluded);
        Macro m = new Macro();
        m.steps.add(s);
        Macro shared = MacroJson.fromJson(MacroJson.toShareJson(m), new StepSettings());
        Step back = shared.steps.get(0);
        assertNotNull("학습 점이 없어도 제외 표시는 남음", back.expect);
        assertTrue(back.expect.excluded);
        assertTrue(back.expect.pixels.isEmpty());
        assertEquals(0, back.expect.shots);
        assertEquals(0, back.expect.oddShots);
    }

    @Test
    public void countShotFindsOddScreens() {
        StepExpect e = learned(4, 0x000000);
        int[] xs = {0, 1, 2, 3}, ys = {0, 1, 2, 3};
        for (int i = 0; i < 4; i++) e.countShot(xs, ys, new int[]{0, 0, 0, 0});
        e.countShot(xs, ys, new int[]{0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0}); // 3/4 다름
        assertEquals(5, e.shots);
        assertEquals(1, e.oddShots);
        assertTrue("5장 중 1장(20%)", e.unstable());
        for (int i = 0; i < 5; i++) e.countShot(xs, ys, new int[]{0, 0, 0, 0});
        assertFalse("10장 중 1장(10%)", e.unstable());
    }

    @Test
    public void countShotNeedsThreeLearnedPoints() {
        StepExpect e = learned(2, 0);
        e.pixels.add(ExpectPixel.manual(9, 9, 0));
        e.countShot(new int[]{0, 1, 9}, new int[]{0, 1, 9}, new int[]{1, 1, 1});
        assertEquals(0, e.shots);
    }

    @Test
    public void resetLearnedClearsShotCounts() {
        StepExpect e = learned(4, 0);
        e.shots = 10;
        e.oddShots = 5;
        e.resetLearned();
        assertEquals(0, e.shots);
        assertEquals(0, e.oddShots);
    }

    @Test
    public void normalizeClampsCounts() {
        StepExpect e = new StepExpect();
        e.shots = -3;
        e.oddShots = 7;
        e.normalize();
        assertEquals(0, e.shots);
        assertEquals(0, e.oddShots);
    }
}
