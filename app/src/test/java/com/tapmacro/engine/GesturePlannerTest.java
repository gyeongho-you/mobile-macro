package com.tapmacro.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;

import org.junit.Test;

import java.util.Random;

public class GesturePlannerTest {

    private final GesturePlanner planner = new GesturePlanner(new Random(42));

    @Test
    public void noRandomKeepsExactValues() {
        StepSettings s = new StepSettings();
        s.durationMs = 80;
        PlannedGesture g = planner.plan(Step.tap(100, 200, s), 1000, 2000);
        assertEquals(100, g.x1, 0);
        assertEquals(200, g.y1, 0);
        assertEquals(80, g.durationMs);
    }

    @Test
    public void durationIsAtLeastOneAndAtMostMax() {
        StepSettings s = new StepSettings();
        s.durationMs = 0; // normalize 전 값이 들어와도
        assertEquals(1, planner.plan(Step.tap(1, 1, s), 10, 10).durationMs);

        s.durationMs = 59_000;
        s.randomDurationMs = 5_000;
        for (int i = 0; i < 200; i++) {
            assertTrue(planner.plan(Step.tap(1, 1, s), 10, 10).durationMs <= GesturePlanner.MAX_GESTURE_DURATION_MS);
        }
    }

    @Test
    public void randomValuesOnlyAdd() {
        StepSettings s = new StepSettings();
        s.delayMs = 100;
        s.randomDelayMs = 50;
        s.durationMs = 30;
        s.randomDurationMs = 20;
        Step step = Step.tap(500, 500, s);
        boolean sawMax = false;
        for (int i = 0; i < 2000; i++) {
            long d = planner.delayBefore(step);
            assertTrue(d >= 100 && d <= 150);
            if (d == 150) sawMax = true;
            long dur = planner.plan(step, 1000, 1000).durationMs;
            assertTrue(dur >= 30 && dur <= 50);
        }
        assertTrue("상한값도 나와야 함", sawMax);
    }

    @Test
    public void randomDistanceStaysInCircleAndIsUniform() {
        StepSettings s = new StepSettings();
        s.randomDistancePx = 100;
        Step step = Step.tap(500, 500, s);
        int inner = 0;
        int n = 20_000;
        for (int i = 0; i < n; i++) {
            PlannedGesture g = planner.plan(step, 1000, 1000);
            double r = Math.hypot(g.x1 - 500, g.y1 - 500);
            assertTrue(r <= 100.001);
            if (r <= 50) inner++;
        }
        // 균일하면 반지름 절반 안쪽은 면적 1/4. sqrt를 안 쓰면 1/2 근처가 나온다
        double ratio = inner / (double) n;
        assertTrue("inner ratio " + ratio, ratio > 0.22 && ratio < 0.28);
    }

    @Test
    public void swipeMovesBothPointsTogether() {
        StepSettings s = new StepSettings();
        s.randomDistancePx = 30;
        Step step = Step.swipe(200, 300, 600, 900, s);
        for (int i = 0; i < 100; i++) {
            PlannedGesture g = planner.plan(step, 1000, 2000);
            assertEquals(g.x1 - 200, g.x2 - 600, 0.01);
            assertEquals(g.y1 - 300, g.y2 - 900, 0.01);
        }
    }

    @Test
    public void coordinatesAreClampedToScreen() {
        StepSettings s = new StepSettings();
        s.randomDistancePx = 50;
        Step step = Step.tap(0, 999, s);
        for (int i = 0; i < 500; i++) {
            PlannedGesture g = planner.plan(step, 1000, 1000);
            assertTrue(g.x1 >= 0 && g.x1 <= 999);
            assertTrue(g.y1 >= 0 && g.y1 <= 999);
        }
    }
}
