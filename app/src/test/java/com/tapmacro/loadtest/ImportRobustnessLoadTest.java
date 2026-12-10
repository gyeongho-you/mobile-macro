package com.tapmacro.loadtest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.tapmacro.engine.GesturePlanner;
import com.tapmacro.engine.MacroRunner;
import com.tapmacro.engine.PlannedGesture;
import com.tapmacro.engine.RunOptions;
import com.tapmacro.model.Macro;
import com.tapmacro.model.MacroJson;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** (d) 믿을 수 없는 JSON 가져오기: 크기·시간·힙, 값 바로잡기, 예외 종류 */
public class ImportRobustnessLoadTest {

    private static final int FILE_CAP = 5_000_000; // MainActivity.importFrom 상한

    private static long allocatedBytes() {
        return Report.allocatedBytes();
    }

    private static String stepJson(int i) {
        return "{\"id\":\"s" + i + "\",\"type\":\"TAP\",\"x1\":" + (i % 1080) + ",\"y1\":" + (i % 2400)
                + ",\"settings\":{\"repeatCount\":1,\"delayMs\":0,\"durationMs\":1}}";
    }

    /** 5MB 상한에 맞춰 단계를 최대한 많이 넣은 파일 */
    private static String bigFile(int[] stepCountOut) {
        StringBuilder sb = new StringBuilder(FILE_CAP);
        sb.append("{\"schemaVersion\":1,\"name\":\"big\",\"steps\":[");
        int i = 0;
        while (true) {
            String s = stepJson(i);
            if (sb.length() + s.length() + 3 > FILE_CAP) break;
            if (i > 0) sb.append(',');
            sb.append(s);
            i++;
        }
        sb.append("]}");
        stepCountOut[0] = i;
        return sb.toString();
    }

    @Test
    public void fiveMegabyteFile_rejectedOverStepCap() {
        int[] n = {0};
        String json = bigFile(n);
        // 단계 상한(Macro.MAX_STEPS)을 넘는 파일은 파싱 직후 거부된다
        long t0 = System.nanoTime();
        try {
            MacroJson.fromJson(json, new StepSettings());
            org.junit.Assert.fail("단계 상한을 넘는 파일을 받아들임");
        } catch (IllegalArgumentException expected) {
            Report.line("import.5MB", "rejected steps=%d in %dms", n[0], (System.nanoTime() - t0) / 1_000_000);
        }
    }

    @Test
    public void maxStepsFile_parseTimeAndHeap() {
        int[] n = {0};
        String json = bigFile(n);
        // 상한 안쪽 크기로 잘라 측정 (앞에서 MAX_STEPS개만)
        Macro full = new Macro();
        json = trimToMaxSteps(json);
        n[0] = Macro.MAX_STEPS;
        // 첫 실행(클래스 로딩·JIT) 제외하고 3번 측정
        MacroJson.fromJson(json, new StepSettings());
        long best = Long.MAX_VALUE, alloc = 0;
        Macro m = null;
        for (int k = 0; k < 3; k++) {
            long a0 = allocatedBytes();
            long t0 = System.nanoTime();
            m = MacroJson.fromJson(json, new StepSettings());
            best = Math.min(best, (System.nanoTime() - t0) / 1_000_000);
            alloc = allocatedBytes() - a0;
        }
        Runtime rt = Runtime.getRuntime();
        System.gc();
        long retained0 = rt.totalMemory() - rt.freeMemory();
        Macro keep = m;
        m = null;
        // toJson(저장 시)도 측정
        long a0 = allocatedBytes();
        long t0 = System.nanoTime();
        String out = MacroJson.toJson(keep);
        long saveMs = (System.nanoTime() - t0) / 1_000_000;
        long saveAlloc = allocatedBytes() - a0;
        Report.line("import.5MB", "bytes=%d steps=%d parse=%dms(desktop JIT) alloc=%dMB savedJson=%dKB toJson=%dms alloc=%dMB heapNow=%dMB",
                json.getBytes(StandardCharsets.UTF_8).length, keep.steps.size(), best, alloc >> 20,
                out.length() / 1024, saveMs, saveAlloc >> 20, retained0 >> 20);
        assertEquals(n[0], keep.steps.size());
        if (out.length() > FILE_CAP) {
            Report.finding("import.5MB",
                    "pretty-printed export is %d bytes > 5MB cap -> app's own export of this macro cannot be re-imported",
                    out.length());
        }
    }

    @Test
    public void hostileValues_whatIsClamped() {
        String json = "{\"schemaVersion\":-5,\"name\":null,\"screenWidth\":-1,\"steps\":["
                + "{\"type\":\"TAP\",\"x1\":NaN,\"y1\":Infinity,\"settings\":{"
                + "\"repeatCount\":2147483647,\"repeatIntervalMs\":9223372036854775807,\"delayMs\":9223372036854775807,"
                + "\"randomDelayMs\":9223372036854775807,\"durationMs\":9223372036854775807,"
                + "\"randomDurationMs\":9223372036854775807,\"randomDistancePx\":1e30}},"
                + "{\"type\":\"SWIPE\",\"x1\":-1e30,\"y1\":1e30,\"x2\":-Infinity,\"y2\":3.4e38,\"settings\":{"
                + "\"repeatCount\":-7,\"repeatIntervalMs\":-1,\"delayMs\":-1,\"durationMs\":-1}},"
                + "{\"type\":\"WAIT_COLOR\",\"x1\":5,\"y1\":5,\"wait\":{\"color\":-1,\"tolerance\":99999,"
                + "\"timeoutMs\":9223372036854775807,\"onTimeout\":\"GOTO\",\"gotoStepId\":\"nope\"}},"
                + "{\"type\":\"TAP\",\"id\":\"dup\"},{\"type\":\"TAP\",\"id\":\"dup\"},null"
                + "]}";
        Macro m = MacroJson.fromJson(json, new StepSettings());
        Step a = m.steps.get(0), b = m.steps.get(1), w = m.steps.get(2);
        Report.line("import.hostile", "steps=%d schemaVersion=%d name='%s'", m.steps.size(), m.schemaVersion, m.name);
        Report.line("import.hostile", "TAP x1=%s y1=%s repeat=%d interval=%d delay=%d rndDelay=%d dur=%d rndDur=%d rndDist=%s",
                a.x1, a.y1, a.settings.repeatCount, a.settings.repeatIntervalMs, a.settings.delayMs,
                a.settings.randomDelayMs, a.settings.durationMs, a.settings.randomDurationMs, a.settings.randomDistancePx);
        Report.line("import.hostile", "SWIPE x1=%s y1=%s x2=%s y2=%s repeat=%d interval=%d delay=%d dur=%d",
                b.x1, b.y1, b.x2, b.y2, b.settings.repeatCount, b.settings.repeatIntervalMs, b.settings.delayMs,
                b.settings.durationMs);
        Report.line("import.hostile", "WAIT color=%06X tol=%d timeout=%d onTimeout=%s", w.wait.color, w.wait.tolerance,
                w.wait.timeoutMs, w.wait.onTimeout);
        Report.line("import.hostile", "duplicate ids kept: %s %s", m.steps.get(3).id, m.steps.get(4).id);

        // 바로잡히는 것
        assertEquals(1, b.settings.repeatCount);
        assertEquals(0, b.settings.delayMs);
        assertEquals(1, b.settings.durationMs);
        assertEquals(255, w.wait.tolerance);
        assertEquals(3_600_000, w.wait.timeoutMs);

        // 계획 단계에서의 결과 (실제로 보낼 값)
        GesturePlanner p = new GesturePlanner(new Random(1));
        PlannedGesture ga = p.plan(a, 1080, 2400);
        PlannedGesture gb = p.plan(b, 1080, 2400);
        Report.line("import.hostile", "planned TAP=%s (x1 NaN? %s) SWIPE=%s", ga, Float.isNaN(ga.x1), gb);
        if (Float.isNaN(ga.x1)) {
            Report.finding("import.hostile", "NaN coordinate survives normalize() and GesturePlanner.clamp -> Path.moveTo(NaN) on device");
        }
        long minDelay = Long.MAX_VALUE, maxDelay = Long.MIN_VALUE;
        for (int i = 0; i < 1000; i++) {
            long d = p.delayBefore(a);
            minDelay = Math.min(minDelay, d);
            maxDelay = Math.max(maxDelay, d);
        }
        Report.line("import.hostile", "delayBefore(delay=MAX, rndDelay=MAX) range [%d, %d]", minDelay, maxDelay);
        if (minDelay < 0) {
            Report.finding("import.hostile", "delayBefore overflows to negative (delayMs + randomUpTo(Long.MAX)) -> no wait at all");
        }

        // 저장(toJson)이 NaN/Infinity에서 어떻게 되는지 (가져오기 직후 flush)
        try {
            MacroJson.toJson(m);
            Report.line("import.hostile", "toJson ok");
        } catch (RuntimeException e) {
            Report.finding("import.hostile", "toJson throws %s: %s -> import shows failure toast (caught as IllegalArgumentException? %s)",
                    e.getClass().getSimpleName(), e.getMessage(), e instanceof IllegalArgumentException);
        }
    }

    /** 단계 전 지연이 Long.MAX_VALUE인 매크로를 실행하면 HandlerScheduler에서 now+delay가 넘친다 */
    @Test
    public void hugeDelay_runnerDoesNotBusyLoop() {
        for (long delay : new long[]{Long.MAX_VALUE, Long.MAX_VALUE / 2, 365L * 24 * 3_600_000}) {
            StepSettings s = new StepSettings();
            s.delayMs = delay;
            s.durationMs = 10;
            Macro m = new Macro();
            m.steps.add(Step.tap(10, 10, s));
            SimClock clock = new SimClock();
            clock.advance(5_000_000); // 기기 uptime 흉내 (0이 아니어야 넘침이 생김)
            SimSink sink = new SimSink(clock, 0);
            MacroRunner runner = new MacroRunner(clock, sink, new GesturePlanner(new Random(1)));
            runner.start(m, RunOptions.all(1));
            boolean settled = clock.advance(1_000, 100_000);
            Report.line("import.hugeDelay", "delayMs=%d -> posts in 1s=%d overflowPosts=%d busyLoop=%s dispatches=%d",
                    delay, clock.posts, clock.overflowPosts, !settled, sink.dispatches);
            if (!settled) {
                Report.finding("import.hugeDelay",
                        "delayMs=%d: MacroRunner.schedule + HandlerScheduler.post overflow (uptime+delay<0) -> re-posts immediately forever = main-thread busy loop",
                        delay);
            }
            runner.stop();
        }
    }

    @Test
    public void malformedInputs_onlyIllegalArgumentException() {
        StringBuilder deep = new StringBuilder("{\"steps\":[],\"junk\":");
        for (int i = 0; i < 100_000; i++) deep.append('[');
        for (int i = 0; i < 100_000; i++) deep.append(']');
        deep.append('}');
        StringBuilder deepObj = new StringBuilder("{\"steps\":[],\"junk\":");
        for (int i = 0; i < 50_000; i++) deepObj.append("{\"a\":");
        deepObj.append("1");
        for (int i = 0; i < 50_000; i++) deepObj.append('}');
        deepObj.append('}');
        StringBuilder bigName = new StringBuilder("{\"name\":\"");
        for (int i = 0; i < 4_900_000; i++) bigName.append('x');
        bigName.append("\",\"steps\":[]}");

        String[][] cases = {
                {"deepArray100k", deep.toString()},
                {"deepObject50k", deepObj.toString()},
                {"name4.9MB", bigName.toString()},
                {"repeatCount1e20", "{\"steps\":[{\"type\":\"TAP\",\"settings\":{\"repeatCount\":1e20}}]}"},
                {"repeatCount2.5", "{\"steps\":[{\"type\":\"TAP\",\"settings\":{\"repeatCount\":2.5}}]}"},
                {"delayString", "{\"steps\":[{\"type\":\"TAP\",\"settings\":{\"delayMs\":\"abc\"}}]}"},
                {"x1String", "{\"steps\":[{\"type\":\"TAP\",\"x1\":\"abc\"}]}"},
                {"stepNumber", "{\"steps\":[1,2]}"},
                {"settingsArray", "{\"steps\":[{\"type\":\"TAP\",\"settings\":[]}]}"},
                {"typeNumber", "{\"steps\":[{\"type\":5}]}"},
                {"typeUnknown", "{\"steps\":[{\"type\":\"LONG_PRESS\"}]}"},
                {"stepsObject", "{\"steps\":{}}"},
                {"emptyStepObj", "{\"steps\":[{}]}"},
                {"waitBadEnum", "{\"steps\":[{\"type\":\"WAIT_COLOR\",\"wait\":{\"onTimeout\":\"BOGUS\"}}]}"},
                {"truncated", "{\"steps\":[{\"type\":\"TAP\""},
                {"trailingGarbage", "{\"steps\":[]} xyz"},
                {"topArray", "[1,2,3]"},
                {"empty", ""},
                {"schemaHuge", "{\"schemaVersion\":99,\"steps\":[]}"},
                {"nullSteps", "{\"steps\":null}"},
                {"bom", "﻿{\"steps\":[]}"},
        };
        List<String> unexpected = new ArrayList<>();
        for (String[] c : cases) {
            long t0 = System.nanoTime();
            String outcome;
            try {
                Macro m = MacroJson.fromJson(c[1], new StepSettings());
                outcome = "OK steps=" + m.steps.size()
                        + (m.steps.isEmpty() ? "" : " first.type=" + m.steps.get(0).type
                        + (m.steps.get(0).wait != null ? " onTimeout=" + m.steps.get(0).wait.onTimeout : ""));
            } catch (IllegalArgumentException e) {
                String msg = String.valueOf(e.getMessage());
                outcome = "IAE: " + (msg.length() > 90 ? msg.substring(0, 90) + "…" : msg);
            } catch (Throwable t) { // MainActivity.importFrom은 IOException|IllegalArgumentException만 잡음 → 앱 종료
                outcome = "UNCAUGHT " + t.getClass().getName() + ": " + t.getMessage();
                unexpected.add(c[0] + " -> " + t.getClass().getSimpleName());
            }
            Report.line("import.malformed", "%-16s %4dms %s", c[0], (System.nanoTime() - t0) / 1_000_000, outcome);
        }
        if (!unexpected.isEmpty()) {
            Report.finding("import.malformed", "exceptions escaping MainActivity.importFrom catch: %s", unexpected);
            fail("uncaught exception types: " + unexpected);
        }
    }

    private static String trimToMaxSteps(String json) {
        com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
        com.google.gson.JsonArray steps = o.getAsJsonArray("steps");
        com.google.gson.JsonArray cut = new com.google.gson.JsonArray();
        for (int i = 0; i < Macro.MAX_STEPS && i < steps.size(); i++) cut.add(steps.get(i));
        o.add("steps", cut);
        return o.toString();
    }
}
