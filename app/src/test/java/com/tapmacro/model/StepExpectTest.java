package com.tapmacro.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class StepExpectTest {

    private static int learnOnce(StepExpect e, int[] xs, int[] ys, int[] colors) {
        return e.learn(Collections.singletonList(xs), Collections.singletonList(ys), Collections.singletonList(colors), 12, null);
    }

    @Test
    public void learningAccumulatesInsteadOfOverwriting() {
        StepExpect e = new StepExpect();
        int[] xs = {10, 20, 30}, ys = {1, 2, 3};
        learnOnce(e, xs, ys, new int[]{0xFF0000, 0x00FF00, 0x0000FF});
        assertFalse(e.ready(12, null));
        learnOnce(e, xs, ys, new int[]{0xFF0000, 0x00FF00, 0x0000FF});
        int newly = learnOnce(e, xs, ys, new int[]{0xFF0000, 0x00FF00, 0x0000FF});
        assertEquals(3, newly);
        assertTrue(e.ready(12, null));
        assertEquals(3, e.pixels.size());
        assertEquals(3, e.pixels.get(0).seen);
    }

    @Test
    public void flickeringPixelIsDropped() {
        StepExpect e = new StepExpect();
        int[] xs = {5}, ys = {5};
        learnOnce(e, xs, ys, new int[]{0x000000});
        learnOnce(e, xs, ys, new int[]{0xFFFFFF});
        learnOnce(e, xs, ys, new int[]{0x808080});
        assertTrue(e.pixels.isEmpty());
    }

    @Test
    public void majorityColorWinsWhenFirstRunWasWrong() {
        ExpectPixel p = ExpectPixel.learned(1, 1, 0x000000); // 처음 학습은 클릭이 씹힌 화면
        for (int i = 0; i < 6; i++) StepExpect.observe(p, 0xFFFFFF);
        assertEquals(0xFFFFFF, p.color);
        assertEquals(6, p.same);
        assertEquals(7, p.seen);
        assertTrue(StepExpect.confirmed(p));
    }

    @Test
    public void manualPixelsSurviveLearningAndReset() {
        StepExpect e = new StepExpect();
        e.pixels.add(ExpectPixel.manual(10, 10, 0x123456));
        learnOnce(e, new int[]{10}, new int[]{10}, new int[]{0xFFFFFF});
        assertEquals(0x123456, e.pixels.get(0).color);
        assertEquals(1, e.pixels.get(0).seen);
        learnOnce(e, new int[]{50}, new int[]{50}, new int[]{0xFFFFFF});
        e.resetLearned();
        assertEquals(1, e.pixels.size());
        assertTrue(e.pixels.get(0).manual);
        assertTrue(e.ready(12, null));
    }

    @Test
    public void passRules() {
        List<ExpectPixel> checked = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            ExpectPixel p = ExpectPixel.learned(i, i, 0x000000);
            p.seen = p.same = 3;
            checked.add(p);
        }
        int b = 0xFF000000, w = 0xFFFFFFFF;
        assertTrue(StepExpect.passes(checked, new int[]{b, b, b, w})); // 3/4 = 75%
        assertFalse(StepExpect.passes(checked, new int[]{b, b, w, w}));
        checked.add(ExpectPixel.manual(9, 9, 0xFF0000));
        assertFalse(StepExpect.passes(checked, new int[]{b, b, b, b, b})); // 직접 넣은 픽셀은 꼭 맞아야
        assertTrue(StepExpect.passes(checked, new int[]{b, b, b, b, 0xFFFF0000}));
    }

    @Test
    public void lowerLimitKeepsMostReliablePoints() {
        StepExpect e = new StepExpect();
        int[] xs = {1, 2, 3, 4, 5}, ys = {1, 2, 3, 4, 5};
        for (int k = 0; k < 4; k++) {
            int[] c = {0, 0, 0, 0, k % 2 == 0 ? 0 : 0xFFFFFF}; // 5번째 점은 흔들림
            learnOnce(e, xs, ys, c);
        }
        assertEquals(4, e.activeLearned(4, null).size());
        for (ExpectPixel p : e.activeLearned(4, null)) assertTrue(p.x < 5);
        assertTrue(e.ready(4, null));
        assertEquals(4, e.checkable(4, null).size());
        // 줄인 설정으로 학습을 적용해도 안 쓰는 점은 지우지 않는다 (설정을 되돌리면 다시 쓰임)
        e.learn(Collections.singletonList(new int[]{1}), Collections.singletonList(new int[]{1}),
                Collections.singletonList(new int[]{0}), 3, null);
        assertEquals(3, e.activeLearned(3, null).size());
        assertEquals(4, e.learnedCount());
        assertEquals(4, e.activeLearned(4, null).size());
    }

    @Test
    public void areaLimitsLearnedPointsButNotManual() {
        StepExpect e = new StepExpect();
        int[] xs = {10, 20, 30, 500}, ys = {10, 20, 30, 500};
        for (int k = 0; k < 3; k++) learnOnce(e, xs, ys, new int[]{0, 0, 0, 0});
        e.pixels.add(ExpectPixel.manual(900, 900, 0));
        LearnArea macroArea = new LearnArea(0, 0, 100, 100);
        assertEquals(3, e.activeLearned(12, macroArea).size());
        assertEquals(4, e.checkable(12, macroArea).size()); // 범위 밖이어도 직접 넣은 점은 씀
        // 이 단계만의 부분 범위가 매크로 범위보다 우선
        e.area = new LearnArea(400, 400, 600, 600);
        assertEquals(1, e.activeLearned(12, macroArea).size());
        // 학습을 적용해도 범위 밖 학습 점은 남겨 둔다 (범위를 되돌리면 다시 쓰임)
        e.learn(Collections.singletonList(new int[]{500}), Collections.singletonList(new int[]{500}),
                Collections.singletonList(new int[]{0}), 12, macroArea);
        assertEquals(4, e.learnedCount());
        assertEquals(1, e.activeLearned(12, macroArea).size());
        assertEquals(1, e.manualCount());
    }

    @Test
    public void tinyOrBrokenAreaBecomesFullScreen() {
        assertNull(LearnArea.clean(new LearnArea(0, 0, 5, 5)));
        assertNull(LearnArea.clean(new LearnArea(0, 0, Float.NaN, 100)));
        LearnArea a = LearnArea.clean(new LearnArea(100, 200, 10, 20));
        assertEquals(10, a.left, 0);
        assertEquals(200, a.bottom, 0);
    }

    @Test
    public void oldRunSettingsGetDefaultPointCount() {
        RunSettings r = new RunSettings();
        r.learnPixels = 0;
        r.normalize();
        assertEquals(StepExpect.DEFAULT_LEARN_PIXELS, r.learnPixels);
        r.learnPixels = 500;
        r.normalize();
        assertEquals(StepExpect.MAX_LEARN_PIXELS, r.learnPixels);
    }

    @Test
    public void emptyExpectIsDroppedOnNormalize() {
        Step s = Step.tap(1, 1, new StepSettings());
        s.expect = new StepExpect();
        s.normalize(new StepSettings());
        assertNull(s.expect);
    }
}
