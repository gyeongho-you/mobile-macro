package com.tapmacro.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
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
    public void rejectsOtherAppsJsonInsteadOfReadingEmptyMacro() {
        // 다른 오토클릭커의 규칙 파일 모양: 오류 없이 빈 매크로가 되어 현재 매크로를 지우면 안 된다
        assertThrows(IllegalArgumentException.class, () -> MacroJson.fromJson(
                "{\"Schema\":3,\"appVersion\":62,\"configList\":[{\"name\":\"Rule 3\",\"config\":\"[]\"}],\"type\":0}",
                defaults));
        assertThrows(IllegalArgumentException.class, () -> MacroJson.fromJson("{}", defaults));
        assertThrows(IllegalArgumentException.class, () -> MacroJson.fromJson("[]", defaults));
        assertThrows(IllegalArgumentException.class, () -> MacroJson.fromJson("{\"steps\":5}", defaults));
    }

    @Test
    public void badSettingsJsonFallsBack() {
        StepSettings fallback = new StepSettings();
        fallback.repeatCount = 7;
        assertEquals(7, MacroJson.settingsFromJson("{oops", fallback).repeatCount);
        assertEquals(7, MacroJson.settingsFromJson(null, fallback).repeatCount);
    }

    @Test
    public void clampsHugeAndBrokenValues() {
        String json = ("{'steps':[{'type':'TAP','x1':NaN,'y1':1e30,'settings':{"
                + "'repeatCount':2147483647,'repeatIntervalMs':9223372036854775807,"
                + "'delayMs':9223372036854775807,'randomDelayMs':9223372036854775807,"
                + "'durationMs':9223372036854775807,'randomDistancePx':1e30}}],"
                + "'run':{'loopCount':-3,'timeLimitMin':99999999}}").replace('\'', '"');
        Macro m = MacroJson.fromJson(json, new StepSettings());
        Step s = m.steps.get(0);
        assertEquals(0f, s.x1, 0f);
        assertEquals(100_000f, s.y1, 0f);
        assertEquals(StepSettings.MAX_REPEAT, s.settings.repeatCount);
        assertEquals(StepSettings.MAX_WAIT_MS, s.settings.repeatIntervalMs);
        assertEquals(StepSettings.MAX_WAIT_MS, s.settings.delayMs);
        assertEquals(StepSettings.MAX_WAIT_MS, s.settings.randomDelayMs);
        assertEquals(StepSettings.MAX_DURATION_MS, s.settings.durationMs);
        assertEquals(StepSettings.MAX_DISTANCE_PX, s.settings.randomDistancePx, 0f);
        assertEquals(0, m.run.loopCount);
        assertEquals(9_999, m.run.timeLimitMin);
        // 저장도 문제없어야 한다 (NaN이 남아 있으면 Gson이 예외)
        assertNotNull(MacroJson.toJson(m));
    }

    @Test
    public void rejectsTooManySteps() {
        StringBuilder b = new StringBuilder("{'steps':[");
        for (int i = 0; i <= Macro.MAX_STEPS; i++) {
            if (i > 0) b.append(',');
            b.append("{'type':'TAP','x1':1,'y1':1}");
        }
        b.append("]}");
        String json = b.toString().replace('\'', '"');
        assertThrows(IllegalArgumentException.class, () -> MacroJson.fromJson(json, new StepSettings()));
    }

    @Test
    public void oldFileWithoutRunSettingsGetsDefaults() {
        Macro m = MacroJson.fromJson("{\"steps\":[]}", new StepSettings());
        assertNotNull(m.run);
        assertEquals(1, m.run.loopCount);
    }

    @Test
    public void oldFileUsesGivenRunDefaults() {
        RunSettings prev = new RunSettings();
        prev.loopCount = 0;
        prev.dimScreen = true;
        Macro m = MacroJson.fromJson("{\"steps\":[]}", new StepSettings(), prev);
        assertEquals(0, m.run.loopCount);
        assertEquals(true, m.run.dimScreen);
        // 파일에 실행 설정이 있으면 그것을 쓴다
        Macro withRun = MacroJson.fromJson("{\"steps\":[],\"run\":{\"loopCount\":3}}", new StepSettings(), prev);
        assertEquals(3, withRun.run.loopCount);
        assertEquals(false, withRun.run.dimScreen);
    }

    @Test
    public void runSettingsRoundTrip() {
        Macro m = new Macro();
        m.name = "일일 퀘스트";
        m.run.loopCount = 0;
        m.run.timeLimitMin = 30;
        m.run.dimScreen = true;
        Macro back = MacroJson.fromJson(MacroJson.toJson(m), new StepSettings());
        assertEquals("일일 퀘스트", back.name);
        assertEquals(0, back.run.loopCount);
        assertEquals(30, back.run.timeLimitMin);
        assertEquals(true, back.run.dimScreen);
    }

    @Test
    public void shareJsonDropsLearningButKeepsOriginal() {
        Macro m = new Macro();
        StepSettings s = new StepSettings();
        Step a = Step.tap(10, 20, s);
        a.expect = new StepExpect();
        a.expect.pixels.add(ExpectPixel.learned(100, 200, 0x123456));
        a.expect.pixels.add(ExpectPixel.manual(300, 400, 0x654321));
        a.expect.area = new LearnArea(0, 0, 500, 500);
        Step b = Step.tap(30, 40, s);
        b.expect = new StepExpect();
        b.expect.pixels.add(ExpectPixel.learned(5, 5, 0xffffff));
        Step c = Step.tap(50, 60, s);
        c.expect = new StepExpect();
        c.expect.pixels.add(ExpectPixel.manual(7, 7, 0));
        c.expect.onFail = StepExpect.OnFail.STOP;
        m.steps.add(a);
        m.steps.add(b);
        m.steps.add(c);
        m.run.verifyMode = RunSettings.VERIFY_CHECK;
        m.run.learnArea = new LearnArea(0, 100, 1000, 2000);

        Macro shared = MacroJson.fromJson(MacroJson.toShareJson(m), defaults);
        assertTrue(shared.steps.get(0).expect.pixels.isEmpty());
        assertNotNull(shared.steps.get(0).expect.area); // 범위는 설정이라 남김
        assertNull(shared.steps.get(1).expect); // 픽셀만 있던 단계는 통째로 빠짐
        assertTrue(shared.steps.get(2).expect.pixels.isEmpty());
        assertEquals(StepExpect.OnFail.STOP, shared.steps.get(2).expect.onFail);
        assertEquals(RunSettings.VERIFY_OFF, shared.run.verifyMode);
        assertNotNull(shared.run.learnArea);

        // 내 폰의 원본은 그대로
        assertEquals(2, a.expect.pixels.size());
        assertEquals(1, b.expect.pixels.size());
        assertEquals(RunSettings.VERIFY_CHECK, m.run.verifyMode);
    }

    @Test
    public void stripLearningCleansOldExportedFile() {
        Macro m = new Macro();
        Step a = Step.tap(10, 20, new StepSettings());
        a.expect = new StepExpect();
        a.expect.pixels.add(ExpectPixel.learned(1, 2, 3));
        m.steps.add(a);
        m.run.verifyMode = RunSettings.VERIFY_LEARN;
        Macro back = MacroJson.fromJson(MacroJson.toJson(m), defaults);
        assertNotNull(back.steps.get(0).expect);
        MacroJson.stripLearning(back);
        assertNull(back.steps.get(0).expect);
        assertEquals(RunSettings.VERIFY_OFF, back.run.verifyMode);
    }
}
