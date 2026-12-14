package com.tapmacro.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 기대 화면·학습 설정의 저장·공유 경계 상황 */
public class MacroJsonExpectTest {

    private final StepSettings defaults = new StepSettings();

    private static String q(String s) {
        return s.replace('\'', '"');
    }

    @Test
    public void shareJsonKeepsGotoTargetAndAreaOnlyStep() {
        Macro m = new Macro();
        Step a = Step.tap(10, 20, defaults);
        Step b = Step.tap(30, 40, defaults);
        b.expect = new StepExpect();
        b.expect.pixels.add(ExpectPixel.manual(1, 1, 0));
        b.expect.onFail = StepExpect.OnFail.GOTO;
        b.expect.gotoStepId = a.id;
        Step c = Step.tap(50, 60, defaults);
        c.expect = new StepExpect();
        c.expect.area = new LearnArea(0, 0, 300, 300); // 픽셀 없이 범위만
        m.steps.add(a);
        m.steps.add(b);
        m.steps.add(c);
        m.run.verifyMode = RunSettings.VERIFY_LEARN;
        m.run.learnPixels = 30;

        Macro shared = MacroJson.fromJson(MacroJson.toShareJson(m), defaults);
        assertEquals(StepExpect.OnFail.GOTO, shared.steps.get(1).expect.onFail);
        assertEquals(a.id, shared.steps.get(1).expect.gotoStepId);
        assertTrue(shared.steps.get(1).expect.pixels.isEmpty());
        assertNotNull(shared.steps.get(2).expect);
        assertEquals(300, shared.steps.get(2).expect.area.right, 0);
        assertEquals(RunSettings.VERIFY_OFF, shared.run.verifyMode);
        assertEquals(30, shared.run.learnPixels); // 점 수는 설정이라 남김
        // 원본은 그대로
        assertEquals(1, b.expect.pixels.size());
        assertEquals(RunSettings.VERIFY_LEARN, m.run.verifyMode);
    }

    @Test
    public void shareJsonContainsNoPixelData() {
        Macro m = new Macro();
        Step a = Step.tap(10, 20, defaults);
        a.expect = new StepExpect();
        a.expect.pixels.add(ExpectPixel.learned(123, 456, 0xABCDEF));
        a.expect.onFail = StepExpect.OnFail.STOP;
        m.steps.add(a);
        String json = MacroJson.toShareJson(m);
        assertFalse(json, json.contains("altColor"));
        assertFalse(json, json.contains(String.valueOf(0xABCDEF)));
    }

    @Test
    public void shareJsonSurvivesNullsInMacro() {
        Macro m = new Macro();
        m.steps.add(Step.tap(1, 1, defaults));
        m.steps.add(null);
        m.run = null;
        Macro shared = MacroJson.fromJson(MacroJson.toShareJson(m), defaults);
        assertEquals(1, shared.steps.size());
        assertNull(m.run);
        assertEquals(2, m.steps.size());
    }

    @Test
    public void stripLearningToleratesNulls() {
        MacroJson.stripLearning(null);
        Macro m = new Macro();
        m.steps = null;
        m.run = null;
        MacroJson.stripLearning(m);
        Macro m2 = new Macro();
        Step s = Step.tap(1, 1, defaults);
        s.expect = new StepExpect();
        s.expect.pixels = null;
        s.expect.onFail = StepExpect.OnFail.IGNORE;
        m2.steps.add(s);
        m2.steps.add(null);
        MacroJson.stripLearning(m2);
        assertNotNull(s.expect);
        assertEquals(StepExpect.OnFail.IGNORE, s.expect.onFail);
    }

    @Test
    public void oldFileWithoutExpectFieldsLoadsCleanly() {
        String json = q("{'steps':[{'type':'TAP','x1':5,'y1':6},{'type':'SWIPE','x1':1,'y1':2,'x2':3,'y2':4}],"
                + "'run':{'loopCount':2}}");
        Macro m = MacroJson.fromJson(json, defaults);
        assertNull(m.steps.get(0).expect);
        assertNull(m.steps.get(1).expect);
        assertEquals(RunSettings.VERIFY_OFF, m.run.verifyMode);
        assertEquals(StepExpect.DEFAULT_LEARN_PIXELS, m.run.learnPixels);
        assertNull(m.run.learnArea);
        // 다시 저장하고 읽어도 같은 상태
        Macro back = MacroJson.fromJson(MacroJson.toJson(m), defaults);
        assertNull(back.steps.get(0).expect);
        assertEquals(StepExpect.DEFAULT_LEARN_PIXELS, back.run.learnPixels);
    }

    @Test
    public void expectRoundTripKeepsCounters() {
        Macro m = new Macro();
        Step a = Step.tap(10, 20, defaults);
        a.expect = new StepExpect();
        ExpectPixel p = ExpectPixel.learned(100.5f, 200, 0x123456);
        p.seen = 7;
        p.same = 6;
        p.altColor = 0x654321;
        p.altCount = 1;
        a.expect.pixels.add(p);
        a.expect.pixels.add(ExpectPixel.manual(5, 5, 0xFFFFFF));
        a.expect.area = new LearnArea(0, 0, 500, 600);
        m.steps.add(a);
        m.run.verifyMode = RunSettings.VERIFY_CHECK;
        m.run.learnArea = new LearnArea(10, 10, 1000, 1000);
        Macro back = MacroJson.fromJson(MacroJson.toJson(m), defaults);
        StepExpect e = back.steps.get(0).expect;
        assertEquals(2, e.pixels.size());
        ExpectPixel bp = e.pixels.get(0);
        assertEquals(100.5f, bp.x, 0);
        assertEquals(7, bp.seen);
        assertEquals(6, bp.same);
        assertEquals(0x654321, bp.altColor);
        assertEquals(1, bp.altCount);
        assertTrue(e.pixels.get(1).manual);
        assertEquals(600, e.area.bottom, 0);
        assertEquals(RunSettings.VERIFY_CHECK, back.run.verifyMode);
        assertEquals(1000, back.run.learnArea.right, 0);
    }

    @Test
    public void brokenExpectValuesAreCleaned() {
        String json = q("{'steps':[{'type':'TAP','x1':1,'y1':1,'expect':{"
                + "'pixels':[{'x':NaN,'y':1,'color':1},{'x':1,'y':Infinity,'color':1},null,"
                + "{'x':2,'y':2,'color':-1,'seen':-5,'same':99,'manual':true}],"
                + "'onFail':'EXPLODE','area':{'left':0,'top':0,'right':5,'bottom':5}}}],"
                + "'run':{'verifyMode':7,'learnPixels':1,'learnArea':{'left':NaN,'top':0,'right':10,'bottom':10}}}");
        Macro m = MacroJson.fromJson(json, defaults);
        StepExpect e = m.steps.get(0).expect;
        assertNotNull(e);
        assertEquals(1, e.pixels.size());
        ExpectPixel p = e.pixels.get(0);
        assertEquals(0xFFFFFF, p.color);
        assertEquals(0, p.seen);
        assertEquals(0, p.same);
        assertEquals(StepExpect.OnFail.RETRY, e.onFail); // 모르는 이름
        assertNull(e.area); // 너무 작은 범위
        assertEquals(RunSettings.VERIFY_OFF, m.run.verifyMode);
        assertEquals(StepExpect.MIN_LEARN_PIXELS, m.run.learnPixels);
        assertNull(m.run.learnArea);
        assertNotNull(MacroJson.toJson(m));
    }

    @Test
    public void expectOnColorWaitStepIsDropped() {
        String json = q("{'steps':[{'type':'WAIT_COLOR','x1':1,'y1':1,'expect':{"
                + "'pixels':[{'x':2,'y':2,'color':1,'manual':true}]}}]}");
        Macro m = MacroJson.fromJson(json, defaults);
        assertNull(m.steps.get(0).expect);
        assertNotNull(m.steps.get(0).wait);
    }

    @Test
    public void tooManyPixelsAreCappedOnLoad() {
        StringBuilder b = new StringBuilder("{'steps':[{'type':'TAP','x1':1,'y1':1,'expect':{'pixels':[");
        for (int i = 0; i < 200; i++) {
            if (i > 0) b.append(',');
            b.append("{'x':").append(i).append(",'y':1,'color':1,'manual':").append(i % 2 == 0).append('}');
        }
        b.append("]}}]}");
        Macro m = MacroJson.fromJson(q(b.toString()), defaults);
        StepExpect e = m.steps.get(0).expect;
        assertEquals(StepExpect.MAX_MANUAL_PIXELS, e.manualCount());
        assertEquals(StepExpect.MAX_LEARN_PIXELS, e.learnedCount());
    }

    @Test
    public void gotoWithoutTargetAndNoPixelsBecomesNoExpect() {
        String json = q("{'steps':[{'type':'TAP','x1':1,'y1':1,'expect':{'onFail':'GOTO'}}]}");
        Macro m = MacroJson.fromJson(json, defaults);
        assertNull(m.steps.get(0).expect);
    }
}
