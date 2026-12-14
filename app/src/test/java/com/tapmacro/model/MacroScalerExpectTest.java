package com.tapmacro.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 화면 맞추기: 기대 픽셀·학습 범위·색 대기 추가 지점도 같이 옮긴다 */
public class MacroScalerExpectTest {

    private static Macro macro() {
        Macro m = new Macro();
        m.screenWidth = 1000;
        m.screenHeight = 2000;
        return m;
    }

    @Test
    public void scalesExpectPixelsAreasAndWaitPoints() {
        Macro m = macro();
        Step a = Step.tap(100, 200, new StepSettings());
        a.expect = new StepExpect();
        a.expect.pixels.add(ExpectPixel.learned(500, 1000, 0x123456));
        a.expect.pixels.add(ExpectPixel.manual(10, 20, 0));
        a.expect.area = new LearnArea(100, 200, 300, 400);
        m.steps.add(a);
        WaitCondition w = new WaitCondition();
        w.points.add(new WaitPoint(400, 800, 0, true));
        m.steps.add(Step.waitColor(50, 60, new StepSettings(), w));
        m.run.learnArea = new LearnArea(0, 100, 1000, 1900);

        MacroScaler.fit(m, 1500, 3000);

        assertEquals(750, a.expect.pixels.get(0).x, 0.01);
        assertEquals(1500, a.expect.pixels.get(0).y, 0.01);
        assertEquals(0x123456, a.expect.pixels.get(0).color); // 색은 그대로
        assertEquals(15, a.expect.pixels.get(1).x, 0.01);
        assertEquals(30, a.expect.pixels.get(1).y, 0.01);
        assertEquals(150, a.expect.area.left, 0.01);
        assertEquals(600, a.expect.area.bottom, 0.01);
        WaitPoint p = m.steps.get(1).wait.points.get(0);
        assertEquals(600, p.x, 0.01);
        assertEquals(1200, p.y, 0.01);
        assertEquals(75, m.steps.get(1).x1, 0.01);
        assertEquals(150, m.run.learnArea.top, 0.01);
        assertEquals(1500, m.run.learnArea.right, 0.01);
        assertEquals(2850, m.run.learnArea.bottom, 0.01);
    }

    @Test
    public void scaledPixelStillMatchesLearnPositionAfterRounding() {
        Macro m = macro();
        Step a = Step.tap(100, 200, new StepSettings());
        a.expect = new StepExpect();
        a.expect.pixels.add(ExpectPixel.learned(333, 777, 0));
        m.steps.add(a);
        MacroScaler.fit(m, 1080, 2160);
        ExpectPixel p = a.expect.pixels.get(0);
        // 학습 위치는 반올림한 정수 좌표로 다시 읽으므로 같은 점으로 찾아야 한다
        assertTrue(a.expect.find(Math.round(p.x), Math.round(p.y)) == p);
    }

    @Test
    public void toleratesMissingExpectPartsAndRunArea() {
        Macro m = macro();
        Step a = Step.tap(100, 200, new StepSettings());
        a.expect = new StepExpect();
        a.expect.pixels = null;
        m.steps.add(a);
        Step b = Step.swipe(1, 2, 3, 4, new StepSettings());
        b.wait = new WaitCondition();
        b.wait.points = null;
        m.steps.add(b);
        m.run.learnArea = null;
        MacroScaler.fit(m, 500, 1000);
        assertNull(m.run.learnArea);
        assertEquals(50, a.x1, 0.01);
    }

    @Test
    public void landscapeMacroScalesAreasWithRotatedScreen() {
        Macro m = new Macro();
        m.screenWidth = 2000;
        m.screenHeight = 1000;
        Step a = Step.tap(100, 100, new StepSettings());
        a.expect = new StepExpect();
        a.expect.area = new LearnArea(0, 0, 2000, 1000);
        m.steps.add(a);
        MacroScaler.fit(m, 1500, 3000); // 세로로 든 폰: 가로 3000x1500으로 맞춤
        assertEquals(3000, a.expect.area.right, 0.01);
        assertEquals(1500, a.expect.area.bottom, 0.01);
    }

    @Test
    public void roundTripAfterScalingKeepsAreaValid() {
        Macro m = macro();
        Step a = Step.tap(100, 200, new StepSettings());
        a.expect = new StepExpect();
        a.expect.area = new LearnArea(100, 100, 140, 140);
        a.expect.pixels.add(ExpectPixel.manual(120, 120, 0));
        m.steps.add(a);
        MacroScaler.fit(m, 500, 1000); // 범위가 20x20으로 줄어듦 (최소 16 이상)
        Macro back = MacroJson.fromJson(MacroJson.toJson(m), new StepSettings());
        LearnArea area = back.steps.get(0).expect.area;
        assertEquals(50, area.left, 0.01);
        assertEquals(70, area.right, 0.01);
    }
}
