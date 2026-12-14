package com.tapmacro.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 기대 화면 판정·학습의 경계값 */
public class StepExpectEdgeTest {

    private static ExpectPixel learned(float x, float y, int color, int seen, int same) {
        ExpectPixel p = ExpectPixel.learned(x, y, color);
        p.seen = seen;
        p.same = same;
        return p;
    }

    private static int learnOnce(StepExpect e, int[] xs, int[] ys, int[] colors, int limit, LearnArea area) {
        return e.learn(Collections.singletonList(xs), Collections.singletonList(ys),
                Collections.singletonList(colors), limit, area);
    }

    // ---- 색 비교 ----

    @Test
    public void toleranceIsInclusive24PerChannel() {
        int base = 0x808080;
        assertTrue(StepExpect.close(base, 0x989898, StepExpect.TOLERANCE)); // +24 모두
        assertTrue(StepExpect.close(base, 0x686868, StepExpect.TOLERANCE)); // -24 모두
        assertFalse(StepExpect.close(base, 0x998080, StepExpect.TOLERANCE)); // R +25
        assertFalse(StepExpect.close(base, 0x809980, StepExpect.TOLERANCE)); // G +25
        assertFalse(StepExpect.close(base, 0x808099, StepExpect.TOLERANCE)); // B +25
        // 알파는 보지 않는다
        assertTrue(StepExpect.close(0xFF808080, 0x00808080, 0));
    }

    // ---- 확정·버림 경계 ----

    @Test
    public void confirmNeedsThreeSightingsAnd85Percent() {
        assertFalse(StepExpect.confirmed(learned(0, 0, 0, 2, 2)));
        assertTrue(StepExpect.confirmed(learned(0, 0, 0, 3, 3)));
        assertTrue(StepExpect.confirmed(learned(0, 0, 0, 20, 17))); // 85% 정확히
        assertFalse(StepExpect.confirmed(learned(0, 0, 0, 20, 16))); // 80%
        assertFalse(StepExpect.confirmed(learned(0, 0, 0, 3, 2)));
        // 직접 넣은 점은 본 횟수와 상관없이 확정
        ExpectPixel m = ExpectPixel.manual(0, 0, 0);
        m.seen = 0;
        m.same = 0;
        assertTrue(StepExpect.confirmed(m));
    }

    @Test
    public void dropBoundaryIs60PercentAfterThreeSightings() {
        StepExpect e = new StepExpect();
        e.pixels.add(learned(1, 1, 0, 5, 3)); // 60%: 남김
        e.pixels.add(learned(2, 2, 0, 5, 2)); // 40%: 버림
        e.pixels.add(learned(3, 3, 0, 2, 0)); // 2번만 봄: 아직 판단 안 함
        e.pixels.add(learned(4, 4, 0, 10, 5)); // 50%: 버림
        e.learn(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), 64, null);
        assertEquals(2, e.pixels.size());
        assertTrue(e.find(1, 1) != null);
        assertTrue(e.find(3, 3) != null);
    }

    // ---- 통과 경계 ----

    @Test
    public void passThresholdIs75PercentInclusive() {
        List<ExpectPixel> checked = new ArrayList<>();
        for (int i = 0; i < 20; i++) checked.add(learned(i, i, 0x000000, 3, 3));
        int[] argb = new int[20];
        for (int i = 0; i < 20; i++) argb[i] = i < 15 ? 0xFF000000 : 0xFFFFFFFF;
        assertTrue("15/20 = 75%", StepExpect.passes(checked, argb));
        argb[14] = 0xFFFFFFFF;
        assertFalse("14/20 = 70%", StepExpect.passes(checked, argb));
    }

    @Test
    public void missingReadingsCountAsMismatch() {
        List<ExpectPixel> checked = new ArrayList<>();
        for (int i = 0; i < 4; i++) checked.add(learned(i, i, 0x000000, 3, 3));
        assertTrue(StepExpect.passes(checked, new int[]{0, 0, 0}));  // 3/4
        assertFalse(StepExpect.passes(checked, new int[]{0, 0}));    // 2/4
        assertFalse(StepExpect.passes(checked, new int[0]));
        List<ExpectPixel> manual = new ArrayList<>();
        manual.add(ExpectPixel.manual(1, 1, 0));
        assertFalse(StepExpect.passes(manual, new int[0]));
        assertTrue("검사할 점이 없으면 통과", StepExpect.passes(new ArrayList<>(), new int[0]));
    }

    @Test
    public void manualOnlyStepNeedsAllManualToMatch() {
        List<ExpectPixel> checked = new ArrayList<>();
        checked.add(ExpectPixel.manual(1, 1, 0xFF0000));
        checked.add(ExpectPixel.manual(2, 2, 0x00FF00));
        assertTrue(StepExpect.passes(checked, new int[]{0xFFFF0000, 0xFF00FF00}));
        assertFalse(StepExpect.passes(checked, new int[]{0xFFFF0000, 0xFF000000}));
    }

    // ---- 검사 가능 ----

    @Test
    public void readyNeedsThreeConfirmedWithinLimitAndArea() {
        StepExpect e = new StepExpect();
        e.pixels.add(learned(10, 10, 0, 5, 5));
        e.pixels.add(learned(20, 20, 0, 5, 5));
        assertFalse(e.ready(12, null));
        e.pixels.add(learned(30, 30, 0, 5, 5));
        assertTrue(e.ready(12, null));
        assertFalse("점 수 제한 2개면 확정 2개뿐", e.ready(2, null));
        assertFalse("범위 밖 점은 안 셈", e.ready(12, new LearnArea(0, 0, 25, 25)));
        // 범위 경계는 포함
        assertTrue(e.ready(12, new LearnArea(10, 10, 30, 30)));
        e.pixels.add(ExpectPixel.manual(5000, 5000, 0));
        assertTrue("직접 넣은 점 하나면 범위와 상관없이 검사", e.ready(1, new LearnArea(0, 0, 20, 20)));
    }

    @Test
    public void checkableOrderIsManualThenConfirmedLearned() {
        StepExpect e = new StepExpect();
        e.pixels.add(learned(10, 10, 0, 5, 5));
        e.pixels.add(learned(20, 20, 0, 1, 1)); // 미확정
        e.pixels.add(ExpectPixel.manual(99, 99, 0));
        List<ExpectPixel> c = e.checkable(12, null);
        assertEquals(2, c.size());
        assertTrue(c.get(0).manual);
        assertEquals(10, c.get(1).x, 0);
    }

    // ---- 학습 ----

    @Test
    public void newPixelsAreCappedAtLimitAndMaxLearn() {
        StepExpect e = new StepExpect();
        int n = 100;
        int[] xs = new int[n], ys = new int[n], cs = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = i;
            ys[i] = i;
        }
        learnOnce(e, xs, ys, cs, StepExpect.MAX_LEARN_PIXELS, null);
        assertEquals(StepExpect.MAX_LEARN_PIXELS, e.learnedCount());
        learnOnce(e, xs, ys, cs, 12, null);
        // 점 수를 줄여도 지우지 않고 상한까지 남긴다. 쓰는 것은 12개.
        assertEquals(StepExpect.MAX_LEARN_PIXELS, e.learnedCount());
        assertEquals(12, e.activeLearned(12, null).size());
    }

    @Test
    public void overCapDropsUnusedLeastReliableFirst() {
        StepExpect e = new StepExpect();
        int n = StepExpect.MAX_LEARN_PIXELS;
        int[] xs = new int[n], ys = new int[n], cs = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = i;
            ys[i] = i;
        }
        for (int k = 0; k < 3; k++) learnOnce(e, xs, ys, cs, n, null); // 64개 모두 확정
        // 새 위치 10개: 상한을 넘으니 안 쓰는 점 중 덜 믿을 만한(새) 것부터 정리
        int[] nx = new int[10], ny = new int[10];
        for (int i = 0; i < 10; i++) {
            nx[i] = 1000 + i;
            ny[i] = 1000 + i;
        }
        learnOnce(e, nx, ny, new int[10], 12, null);
        assertEquals(StepExpect.MAX_LEARN_PIXELS, e.learnedCount());
        assertEquals(12, e.checkable(12, null).size()); // 확정 점이 먼저 쓰임
    }

    @Test
    public void learnReadsOnlyAsManyAsColorsGiven() {
        StepExpect e = new StepExpect();
        learnOnce(e, new int[]{1, 2, 3}, new int[]{1, 2, 3}, new int[]{0, 0}, 12, null);
        assertEquals(2, e.learnedCount());
    }

    @Test
    public void learnReturnsOnlyNewlyConfirmedCount() {
        StepExpect e = new StepExpect();
        int[] xs = {1, 2, 3, 4}, ys = {1, 2, 3, 4}, c = {0, 0, 0, 0};
        assertEquals(0, learnOnce(e, xs, ys, c, 12, null));
        assertEquals(0, learnOnce(e, xs, ys, c, 12, null));
        assertEquals(4, learnOnce(e, xs, ys, c, 12, null));
        assertEquals(0, learnOnce(e, xs, ys, c, 12, null));
    }

    @Test
    public void manualPixelAtSamePositionBlocksDuplicateLearnedPixel() {
        StepExpect e = new StepExpect();
        e.pixels.add(ExpectPixel.manual(10, 10, 0xFFFFFF));
        for (int k = 0; k < 5; k++) learnOnce(e, new int[]{10}, new int[]{10}, new int[]{0}, 12, null);
        assertEquals(1, e.pixels.size());
        assertEquals(0, e.learnedCount());
        assertEquals(0xFFFFFF, e.pixels.get(0).color);
    }

    @Test
    public void fractionalPositionMatchesRoundedLearnPosition() {
        StepExpect e = new StepExpect();
        e.pixels.add(learned(10.4f, 19.6f, 0, 2, 2)); // 화면 맞추기 뒤에는 소수 좌표
        learnOnce(e, new int[]{10}, new int[]{20}, new int[]{0}, 12, null);
        assertEquals(1, e.pixels.size());
        assertEquals(3, e.pixels.get(0).seen);
    }

    @Test
    public void observeMajorityWithThreeColours() {
        ExpectPixel p = ExpectPixel.learned(0, 0, 0x000000);
        StepExpect.observe(p, 0xFF0000); // 후보 빨강 1
        assertEquals(0xFF0000, p.altColor);
        assertEquals(1, p.altCount);
        StepExpect.observe(p, 0x00FF00); // 셋째 색: 후보 표 하나 깎임
        assertEquals(0, p.altCount);
        StepExpect.observe(p, 0x00FF00); // 새 후보 초록
        assertEquals(0x00FF00, p.altColor);
        assertEquals(1, p.altCount);
        assertEquals(0x000000, p.color);
        assertEquals(4, p.seen);
        assertEquals(1, p.same);
        assertTrue(p.same <= p.seen && p.altCount <= p.seen);
        // 알파는 버림
        StepExpect.observe(p, 0xFF000000);
        assertEquals(2, p.same);
    }

    @Test
    public void observeKeepsCountersWithinSeen() {
        ExpectPixel p = ExpectPixel.learned(0, 0, 0x000000);
        int[] seq = {0xFFFFFF, 0xFFFFFF, 0, 0x808080, 0xFFFFFF, 0, 0, 0x123456, 0xFFFFFF, 0xFFFFFF};
        for (int c : seq) {
            StepExpect.observe(p, c);
            assertTrue(p.same >= 0 && p.same <= p.seen);
            assertTrue(p.altCount >= 0 && p.altCount <= p.seen);
            assertTrue(p.same >= p.altCount);
        }
        assertEquals(11, p.seen);
    }

    // ---- 정리 ----

    @Test
    public void normalizeCapsManualAt24AndLearnedAt64() {
        StepExpect e = new StepExpect();
        for (int i = 0; i < 30; i++) e.pixels.add(ExpectPixel.manual(i, 0, 0));
        for (int i = 0; i < 70; i++) e.pixels.add(ExpectPixel.learned(i, 1, 0));
        e.normalize();
        assertEquals(StepExpect.MAX_MANUAL_PIXELS, e.manualCount());
        assertEquals(StepExpect.MAX_LEARN_PIXELS, e.learnedCount());
        assertEquals(StepExpect.MAX_PIXELS, e.pixels.size());
    }

    @Test
    public void normalizeFixesBrokenPixels() {
        StepExpect e = new StepExpect();
        e.pixels.add(null);
        e.pixels.add(ExpectPixel.learned(Float.NaN, 1, 0));
        e.pixels.add(ExpectPixel.learned(1, Float.POSITIVE_INFINITY, 0));
        ExpectPixel odd = ExpectPixel.learned(5, 5, 0);
        odd.color = 0xAB123456;
        odd.seen = -4;
        odd.same = 9;
        odd.altCount = 7;
        e.pixels.add(odd);
        ExpectPixel over = ExpectPixel.learned(6, 6, 0);
        over.seen = 3;
        over.same = 10;
        e.pixels.add(over);
        e.onFail = null;
        e.normalize();
        assertEquals(2, e.pixels.size());
        assertEquals(0x123456, odd.color);
        assertEquals(0, odd.seen);
        assertEquals(0, odd.same);
        assertEquals(0, odd.altCount);
        assertEquals(3, over.same);
        assertEquals(StepExpect.OnFail.RETRY, e.onFail);
    }

    @Test
    public void normalizeGotoWithoutTargetFallsBackToRetry() {
        StepExpect e = new StepExpect();
        e.onFail = StepExpect.OnFail.GOTO;
        e.gotoStepId = "";
        e.normalize();
        assertEquals(StepExpect.OnFail.RETRY, e.onFail);
        e.onFail = StepExpect.OnFail.GOTO;
        e.gotoStepId = "abc";
        e.normalize();
        assertEquals(StepExpect.OnFail.GOTO, e.onFail);
    }

    @Test
    public void normalizeHandlesNullPixelList() {
        StepExpect e = new StepExpect();
        e.pixels = null;
        e.normalize();
        assertTrue(e.pixels.isEmpty());
        assertTrue(e.isEmpty());
    }

    @Test
    public void copyIsDeep() {
        StepExpect e = new StepExpect();
        e.pixels.add(ExpectPixel.learned(1, 2, 3));
        e.area = new LearnArea(0, 0, 100, 100);
        e.onFail = StepExpect.OnFail.GOTO;
        e.gotoStepId = "x";
        StepExpect c = e.copy();
        assertNotSame(e.pixels.get(0), c.pixels.get(0));
        assertNotSame(e.area, c.area);
        c.pixels.get(0).seen = 99;
        c.area.left = 50;
        assertEquals(1, e.pixels.get(0).seen);
        assertEquals(0, e.area.left, 0);
        assertEquals("x", c.gotoStepId);
    }

    @Test
    public void areaForFallsBackToMacroArea() {
        LearnArea macro = new LearnArea(0, 0, 100, 100);
        assertEquals(macro, StepExpect.areaFor(null, macro));
        assertNull(StepExpect.areaFor(null, null));
        StepExpect e = new StepExpect();
        assertEquals(macro, StepExpect.areaFor(e, macro));
        e.area = new LearnArea(5, 5, 50, 50);
        assertEquals(e.area, StepExpect.areaFor(e, macro));
    }

    @Test
    public void learnedByQualityPrefersRatioThenSightings() {
        StepExpect e = new StepExpect();
        e.pixels.add(learned(1, 1, 0, 10, 9));  // 0.9
        e.pixels.add(learned(2, 2, 0, 4, 4));   // 1.0, 4번
        e.pixels.add(learned(3, 3, 0, 8, 8));   // 1.0, 8번
        e.pixels.add(ExpectPixel.manual(4, 4, 0));
        List<ExpectPixel> q = e.learnedByQuality();
        assertEquals(3, q.size());
        assertEquals(3, q.get(0).x, 0);
        assertEquals(2, q.get(1).x, 0);
        assertEquals(1, q.get(2).x, 0);
    }
}
