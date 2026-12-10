package com.tapmacro.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

public class MacroJsonTest {

    private final StepSettings defaults = new StepSettings();

    @Test
    public void roundTripKeepsEverything() {
        Macro m = new Macro();
        m.name = "테스트";
        m.screenWidth = 1080;
        m.screenHeight = 2400;
        m.rotation = 1;
        StepSettings s = new StepSettings();
        s.repeatCount = 3;
        s.randomDistancePx = 12.5f;
        m.steps.add(Step.tap(10, 20, s));
        m.steps.add(Step.swipe(1, 2, 3, 4, s));

        Macro back = MacroJson.fromJson(MacroJson.toJson(m), defaults);
        assertEquals("테스트", back.name);
        assertEquals(1080, back.screenWidth);
        assertEquals(1, back.rotation);
        assertEquals(2, back.steps.size());
        assertEquals(m.steps.get(0).id, back.steps.get(0).id);
        assertEquals(StepType.SWIPE, back.steps.get(1).type);
        assertEquals(4, back.steps.get(1).y2, 0);
        assertEquals(3, back.steps.get(0).settings.repeatCount);
        assertEquals(12.5f, back.steps.get(0).settings.randomDistancePx, 0);
    }

    @Test
    public void missingFieldsGetDefaults() {
        String json = "{\"steps\":[{\"type\":\"TAP\",\"x1\":5,\"y1\":6},"
                + "{\"type\":\"TAP\",\"settings\":{\"repeatCount\":4}}]}";
        Macro m = MacroJson.fromJson(json, defaults);
        Step a = m.steps.get(0);
        assertNotNull(a.id);
        assertNotNull(a.settings);
        assertEquals(defaults.durationMs, a.settings.durationMs);
        Step b = m.steps.get(1);
        assertEquals(4, b.settings.repeatCount);
        assertEquals(new StepSettings().durationMs, b.settings.durationMs);
        assertEquals(Macro.SCHEMA_VERSION, m.schemaVersion);
    }

    @Test
    public void outOfRangeValuesAreFixed() {
        String json = "{\"steps\":[{\"type\":\"TAP\",\"settings\":"
                + "{\"repeatCount\":0,\"durationMs\":0,\"delayMs\":-5,\"randomDistancePx\":-1}}]}";
        StepSettings s = MacroJson.fromJson(json, defaults).steps.get(0).settings;
        assertEquals(1, s.repeatCount);
        assertEquals(1, s.durationMs);
        assertEquals(0, s.delayMs);
        assertEquals(0, s.randomDistancePx, 0);
    }

    @Test
    public void rejectsNewerVersionAndUnknownStepType() {
        assertThrows(IllegalArgumentException.class,
                () -> MacroJson.fromJson("{\"schemaVersion\":99,\"steps\":[]}", defaults));
        assertThrows(IllegalArgumentException.class,
                () -> MacroJson.fromJson("{\"steps\":[{\"type\":\"WAIT\"}]}", defaults));
        assertThrows(IllegalArgumentException.class,
                () -> MacroJson.fromJson("not json", defaults));
    }

    @Test
    public void badSettingsJsonFallsBack() {
        StepSettings fallback = new StepSettings();
        fallback.repeatCount = 7;
        assertEquals(7, MacroJson.settingsFromJson("{oops", fallback).repeatCount);
        assertEquals(7, MacroJson.settingsFromJson(null, fallback).repeatCount);
    }
}
