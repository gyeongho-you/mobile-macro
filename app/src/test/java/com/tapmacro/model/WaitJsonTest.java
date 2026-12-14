package com.tapmacro.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class WaitJsonTest {

    @Test
    public void waitStepRoundTrips() {
        Macro m = new Macro();
        Step tap = Step.tap(1, 2, new StepSettings());
        WaitCondition c = new WaitCondition();
        c.color = 0x12AB34;
        c.tolerance = 20;
        c.appear = false;
        c.timeoutMs = 5_000;
        c.onTimeout = WaitCondition.OnTimeout.GOTO;
        c.gotoStepId = tap.id;
        m.steps.add(tap);
        m.steps.add(Step.waitColor(10, 20, new StepSettings(), c));

        Macro back = MacroJson.fromJson(MacroJson.toJson(m), new StepSettings());
        Step w = back.steps.get(1);
        assertEquals(StepType.WAIT_COLOR, w.type);
        assertEquals(0x12AB34, w.wait.color);
        assertEquals(20, w.wait.tolerance);
        assertEquals(false, w.wait.appear);
        assertEquals(5_000, w.wait.timeoutMs);
        assertEquals(WaitCondition.OnTimeout.GOTO, w.wait.onTimeout);
        assertEquals(tap.id, w.wait.gotoStepId);
        assertNull(back.steps.get(0).wait);
    }

    @Test
    public void missingConditionIsFilledAndRangesClamped() {
        String json = "{\"schemaVersion\":1,\"steps\":[{\"type\":\"WAIT_COLOR\",\"x1\":5,\"y1\":5},"
                + "{\"type\":\"WAIT_COLOR\",\"wait\":{\"tolerance\":999,\"timeoutMs\":1,\"onTimeout\":\"GOTO\"}}]}";
        Macro m = MacroJson.fromJson(json, new StepSettings());
        assertNotNull(m.steps.get(0).wait);
        assertEquals(WaitCondition.DEFAULT_TIMEOUT_MS, m.steps.get(0).wait.timeoutMs);
        WaitCondition w = m.steps.get(1).wait;
        assertEquals(255, w.tolerance);
        assertEquals(WaitCondition.MIN_TIMEOUT_MS, w.timeoutMs);
        assertEquals(WaitCondition.OnTimeout.STOP, w.onTimeout); // 이동할 단계가 없으면 정지
    }

    @Test
    public void pointsAndMatchRoundTripAndOldFilesStillLoad() {
        Macro m = new Macro();
        WaitCondition c = new WaitCondition();
        c.points.add(new WaitPoint(30, 40, 0x00FF00, false));
        c.any = true;
        m.steps.add(Step.waitColor(10, 20, new StepSettings(), c));
        WaitCondition back = MacroJson.fromJson(MacroJson.toJson(m), new StepSettings()).steps.get(0).wait;
        assertEquals(1, back.points.size());
        assertEquals(30, back.points.get(0).x, 0.01);
        assertEquals(0x00FF00, back.points.get(0).color);
        assertEquals(false, back.points.get(0).appear);
        assertEquals(true, back.any);

        // 지점이 없는 옛 파일: 빈 목록, 그리고(모두)
        String old = "{\"schemaVersion\":1,\"steps\":[{\"type\":\"WAIT_COLOR\",\"x1\":5,\"y1\":5,"
                + "\"wait\":{\"color\":255}}]}";
        WaitCondition o = MacroJson.fromJson(old, new StepSettings()).steps.get(0).wait;
        assertNotNull(o.points);
        assertEquals(0, o.points.size());
        assertEquals(false, o.any);
    }

    @Test
    public void tooManyOrBrokenPointsAreTrimmed() {
        WaitCondition c = new WaitCondition();
        for (int i = 0; i < 20; i++) c.points.add(new WaitPoint(i, i, 0, true));
        c.points.add(1, null);
        c.points.add(2, new WaitPoint(Float.NaN, 0, 0, true));
        c.normalize();
        assertEquals(WaitCondition.MAX_POINTS - 1, c.points.size());
        for (WaitPoint p : c.points) assertNotNull(p);
    }
}
