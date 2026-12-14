package com.tapmacro.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MacroScalerTest {

    private static Macro macro(int w, int h) {
        Macro m = new Macro();
        m.screenWidth = w;
        m.screenHeight = h;
        StepSettings st = new StepSettings();
        st.randomDistancePx = 20;
        m.steps.add(Step.tap(540, 1200, st));
        m.steps.add(Step.swipe(100, 2000, 1000, 400, st));
        return m;
    }

    @Test
    public void scalesCoordinatesByEachAxis() {
        Macro m = macro(1080, 2400);
        assertTrue(MacroScaler.differs(m, 1440, 3200));
        MacroScaler.fit(m, 1440, 3200);
        Step tap = m.steps.get(0);
        assertEquals(720, tap.x1, 0.01);
        assertEquals(1600, tap.y1, 0.01);
        Step sw = m.steps.get(1);
        assertEquals(1333.33, sw.x2, 0.01);
        assertEquals(533.33, sw.y2, 0.01);
        assertEquals(26.67, tap.settings.randomDistancePx, 0.01);
        assertEquals(1440, m.screenWidth);
        assertFalse(MacroScaler.differs(m, 1440, 3200));
    }

    @Test
    public void landscapeMacroUsesTheRotatedScreen() {
        Macro m = macro(2400, 1080); // 가로 화면에서 만듦
        // 지금 폰이 세로로 들려 있어도 가로 기준(3200x1440)으로 맞춘다
        assertTrue(MacroScaler.differs(m, 1440, 3200));
        MacroScaler.fit(m, 1440, 3200);
        assertEquals(3200, m.screenWidth);
        assertEquals(1440, m.screenHeight);
        assertFalse(MacroScaler.differs(macro(2400, 1080), 1080, 2400)); // 같은 폰을 돌린 것
    }

    @Test
    public void unknownSizeIsLeftAlone() {
        Macro m = macro(0, 0);
        assertFalse(MacroScaler.differs(m, 1440, 3200));
        MacroScaler.fit(m, 1440, 3200);
        assertEquals(540, m.steps.get(0).x1, 0.01);
    }
}
