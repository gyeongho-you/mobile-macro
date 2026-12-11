package com.tapmacro;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class BarPlacerTest {

    @Test
    public void picksCornerFarFromPoints() {
        // 점이 왼쪽 위에 몰려 있으면 오른쪽 아래로
        List<float[]> pts = Arrays.asList(new float[]{50, 50}, new float[]{120, 80});
        int[] p = BarPlacer.best(pts, 1000, 2000, 200, 60, 10);
        assertArrayEquals(new int[]{790, 1930}, p);
    }

    @Test
    public void noPointsKeepsTopLeft() {
        int[] p = BarPlacer.best(new ArrayList<>(), 1000, 2000, 200, 60, 10);
        assertArrayEquals(new int[]{10, 10}, p);
    }

    @Test
    public void swipePathIsSampled() {
        List<Step> steps = new ArrayList<>();
        steps.add(Step.swipe(0, 0, 0, 1200, new StepSettings()));
        steps.add(Step.tap(5, 5, new StepSettings()));
        List<float[]> pts = BarPlacer.points(steps, 0, 1);
        assertEquals(14, pts.size());
        assertEquals(600f, pts.get(6)[1], 0.01f);
        // 구간 밖은 빼기
        assertEquals(1, BarPlacer.points(steps, 1, 1).size());
    }

    @Test
    public void coversDetectsPointUnderBar() {
        List<float[]> pts = Arrays.asList(new float[]{105, 30});
        assertTrue(BarPlacer.covers(pts, 100, 0, 200, 60, 0));
        assertFalse(BarPlacer.covers(pts, 400, 0, 200, 60, 20));
        assertTrue(BarPlacer.covers(pts, 120, 0, 200, 60, 20)); // 15px 옆 = 여유 안
    }
}
