package com.tapmacro;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.WaitCondition;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** 막대 자리 찾기 경계 상황 */
public class BarPlacerEdgeTest {

    private static void assertOnScreen(int[] p, int screenW, int screenH, int w, int h) {
        String msg = "x=" + p[0] + " y=" + p[1] + " (화면 " + screenW + "x" + screenH + ", 막대 " + w + "x" + h + ")";
        assertTrue(msg, p[0] >= 0 && p[0] + w <= screenW);
        assertTrue(msg, p[1] >= 0 && p[1] + h <= screenH);
    }

    @Test
    public void pointOnBarEdgeIsCovered() {
        List<float[]> left = Arrays.asList(new float[]{100, 30});
        assertTrue(BarPlacer.covers(left, 100, 0, 200, 60, 0));
        List<float[]> right = Arrays.asList(new float[]{300, 60});
        assertTrue(BarPlacer.covers(right, 100, 0, 200, 60, 0)); // 오른쪽 아래 꼭짓점
        // 여유 경계: 정확히 margin만큼 떨어지면 가림
        List<float[]> near = Arrays.asList(new float[]{310, 30});
        assertTrue(BarPlacer.covers(near, 100, 0, 200, 60, 10));
        assertFalse(BarPlacer.covers(near, 100, 0, 200, 60, 9));
        // 대각선 거리
        assertEquals(5.0, BarPlacer.distance(303, 64, 100, 0, 200, 60), 1e-9);
    }

    @Test
    public void emptyPointsAlwaysFit() {
        assertTrue(BarPlacer.fits(new ArrayList<>(), 100, 100, 50, 50, 8));
        assertFalse(BarPlacer.covers(new ArrayList<>(), 0, 0, 100, 100, 1000));
    }

    @Test
    public void pointsListRangeIsClamped() {
        List<Step> steps = new ArrayList<>();
        steps.add(Step.tap(1, 2, new StepSettings()));
        steps.add(Step.waitColor(3, 4, new StepSettings(), new WaitCondition()));
        assertEquals(2, BarPlacer.points(steps, -5, 99).size());
        assertEquals(0, BarPlacer.points(steps, 1, 0).size());
        assertEquals(0, BarPlacer.points(new ArrayList<>(), 0, 0).size());
        assertEquals(3, BarPlacer.points(steps, 1, 1).get(0)[0], 0);
    }

    @Test
    public void picksOppositeEdgeCentres() {
        // 위·아래 가장자리 전체에 점: 왼쪽/오른쪽 가운데가 남는다
        List<float[]> pts = new ArrayList<>();
        for (int x = 0; x <= 1000; x += 20) {
            pts.add(new float[]{x, 5});
            pts.add(new float[]{x, 1995});
        }
        pts.add(new float[]{10, 1000}); // 왼쪽 가운데도 막힘
        int[] p = BarPlacer.best(pts, 1000, 2000, 200, 60, 10);
        assertArrayEquals(new int[]{790, 970}, p);
    }

    @Test
    public void gridFallbackStaysOnScreen() {
        Random r = new Random(7);
        for (int round = 0; round < 200; round++) {
            int sw = 200 + r.nextInt(2000), sh = 200 + r.nextInt(3000);
            int w = 20 + r.nextInt(sw - 40), h = 20 + r.nextInt(Math.min(300, sh - 40));
            int inset = r.nextInt(30);
            if (w + 2 * inset > sw || h + 2 * inset > sh) continue;
            List<float[]> pts = new ArrayList<>();
            int n = r.nextInt(300);
            for (int i = 0; i < n; i++) pts.add(new float[]{r.nextInt(sw), r.nextInt(sh)});
            int[] p = BarPlacer.best(pts, sw, sh, w, h, inset);
            assertOnScreen(p, sw, sh, w, h);
            assertTrue(p[0] >= inset && p[1] >= inset);
            // fits()는 best() 자리에서 점을 덮지 않을 때만 true
            assertEquals(!BarPlacer.covers(pts, p[0], p[1], w, h, inset),
                    BarPlacer.fits(pts, sw, sh, w, h, inset));
        }
    }

    @Test
    public void tinyScreenBarExactlyScreenSizeWithoutInset() {
        int[] p = BarPlacer.best(Arrays.asList(new float[]{5, 5}), 50, 50, 50, 50, 0);
        assertArrayEquals(new int[]{0, 0}, p);
        assertFalse(BarPlacer.fits(Arrays.asList(new float[]{5, 5}), 50, 50, 50, 50, 0));
    }

    /**
     * 막대는 화면에 들어가지만 inset 두 배를 더하면 안 들어갈 때, 오른쪽·아래 후보가
     * max(inset, 화면-막대-inset) = inset이 되어 막대가 화면 오른쪽/아래로 삐져나간다.
     * (0..화면-막대 사이 자리가 있는데도). 창 관리자가 화면 안으로 밀어 넣으면 계산한 자리와 달라진다.
     */
    @Test
    public void barThatFitsButNotWithInsetStaysOnScreen() {
        // 막대 995px, 화면 1000px, inset 10: 0~5 사이에 놓을 수 있다
        List<float[]> pts = Arrays.asList(new float[]{500, 30});
        int[] p = BarPlacer.best(pts, 1000, 2000, 995, 60, 10);
        assertOnScreen(p, 1000, 2000, 995, 60);
    }

    @Test
    public void insetLargerThanScreenStillReturnsOnScreen() {
        int[] p = BarPlacer.best(new ArrayList<>(), 100, 100, 50, 50, 500);
        assertOnScreen(p, 100, 100, 50, 50);
    }

    @Test
    public void barLargerThanScreenDoesNotCrash() {
        List<float[]> pts = Arrays.asList(new float[]{50, 50});
        int[] p = BarPlacer.best(pts, 100, 100, 300, 300, 8);
        assertEquals(2, p.length);
        assertFalse(BarPlacer.fits(pts, 100, 100, 300, 300, 8));
    }

    @Test
    public void swipeEndpointsBothIncluded() {
        List<Step> steps = new ArrayList<>();
        steps.add(Step.swipe(10, 20, 110, 220, new StepSettings()));
        List<float[]> pts = BarPlacer.points(steps, 0, 0);
        assertEquals(10, pts.get(0)[0], 0);
        assertEquals(20, pts.get(0)[1], 0);
        assertEquals(110, pts.get(pts.size() - 1)[0], 0.001);
        assertEquals(220, pts.get(pts.size() - 1)[1], 0.001);
    }
}
