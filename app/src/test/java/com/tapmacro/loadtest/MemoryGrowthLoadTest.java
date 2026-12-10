package com.tapmacro.loadtest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.tapmacro.RunLog;
import com.tapmacro.engine.GesturePlanner;
import com.tapmacro.engine.MacroRunner;
import com.tapmacro.engine.RunOptions;
import com.tapmacro.model.Macro;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.WaitCondition;

import org.junit.Test;

import java.util.Random;

/** (b) 긴 실행에서 메모리가 계속 늘지 않는지: 실행기 상태, 대기 예약, RunLog */
public class MemoryGrowthLoadTest {

    private static long usedHeapAfterGc() {
        Runtime rt = Runtime.getRuntime();
        for (int i = 0; i < 4; i++) {
            System.gc();
            try {
                Thread.sleep(30);
            } catch (InterruptedException ignored) {
            }
        }
        return rt.totalMemory() - rt.freeMemory();
    }

    private static long allocatedBytes() {
        return Report.allocatedBytes();
    }

    private static StepSettings fast() {
        StepSettings s = new StepSettings();
        s.delayMs = 0;
        s.repeatIntervalMs = 0;
        s.durationMs = 1;
        return s;
    }

    @Test
    public void longSessionDoesNotGrow() {
        RunLog log = RunLog.INSTANCE;
        log.clear();
        SimClock clock = new SimClock();
        SimSink sink = new SimSink(clock, 0);
        SimProbe probe = new SimProbe(clock, 0);
        probe.color = 0xFF0000; // 색 대기는 바로 맞음
        MacroRunner runner = new MacroRunner(clock, sink, new GesturePlanner(new Random(3)));
        runner.setProbe(probe);
        long[] logChars = {0};
        long[] logCalls = {0};
        runner.setListener(new MacroRunner.Listener() {
            @Override
            public void log(String message) {
                logCalls[0]++;
                logChars[0] += message.length();
                log.add(message); // 서비스와 같게 모든 로그를 RunLog에
            }
        });

        // 탭 8개 + 스와이프 1개 + 바로 맞는 색 대기 1개, 무한 반복
        Macro m = new Macro();
        for (int i = 0; i < 8; i++) m.steps.add(Step.tap(100 + i, 200, fast()));
        Step sw = Step.swipe(100, 100, 900, 900, fast());
        sw.settings.durationMs = 5;
        m.steps.add(sw);
        WaitCondition c = new WaitCondition();
        c.color = 0xFF0000;
        m.steps.add(Step.waitColor(50, 50, fast(), c));
        RunOptions o = RunOptions.all(m.steps.size());
        o.loopCount = 0;
        runner.start(m, o);

        // 워밍업: 1만 단계 정도
        while (sink.dispatches < 10_000) clock.advance(1_000);
        long heap1 = usedHeapAfterGc();
        long alloc0 = allocatedBytes();
        long d0 = sink.dispatches, l0 = logCalls[0];
        long t0 = System.nanoTime();
        // 본 측정: 50만 제스처 (약 5만 회 전체 반복)
        while (sink.dispatches < 510_000) clock.advance(10_000);
        long wallMs = (System.nanoTime() - t0) / 1_000_000;
        long allocPerGesture = (allocatedBytes() - alloc0) / (sink.dispatches - d0);
        long heap2 = usedHeapAfterGc();
        Report.line("memory.longSession",
                "gestures=%d probes=%d logCalls=%d (%.2f/gesture, avg %d chars) heapAfterWarmup=%dKB heapAfter500k=%dKB delta=%dKB maxPending=%d runLog=%d wall=%dms alloc/gesture=%dB",
                sink.dispatches, probe.sampledAt.size(), logCalls[0],
                (logCalls[0] - l0) / (double) (sink.dispatches - d0), logChars[0] / Math.max(1, logCalls[0]),
                heap1 / 1024, heap2 / 1024, (heap2 - heap1) / 1024, clock.maxRunnerPending, log.size(), wallMs,
                allocPerGesture);
        assertTrue(clock.maxRunnerPending <= 1);
        assertTrue(clock.systemPending() <= 1);
        assertEquals(RunLog.MAX_LINES, log.size());
        // probe.sampledAt 목록(테스트 쪽)이 ~5만 개 Long → 수 MB. 그 외 증가는 없어야 한다.
        long probeListBytes = probe.sampledAt.size() * 24L;
        assertTrue("heap grew " + (heap2 - heap1), heap2 - heap1 < probeListBytes + 8 * 1024 * 1024);
        runner.stop();
        assertEquals(0, clock.runnerPending());
        int dumpLen = log.dump().length();
        Report.line("memory.runLog", "lines=%d dumpChars=%d (~%dKB UTF-16)", log.size(), dumpLen, dumpLen * 2 / 1024);
        assertTrue(dumpLen < 200_000);
        log.clear();
    }

    @Test
    public void hundredThousandStepMacro() {
        StepSettings s = fast();
        long before = usedHeapAfterGc();
        Macro m = new Macro();
        for (int i = 0; i < 100_000; i++) m.steps.add(Step.tap(i % 1000, i % 2000, s));
        long built = usedHeapAfterGc();

        SimClock clock = new SimClock();
        SimSink sink = new SimSink(clock, 0);
        MacroRunner runner = new MacroRunner(clock, sink, new GesturePlanner(new Random(3)));
        long[] logs = {0};
        runner.setListener(new MacroRunner.Listener() {
            @Override
            public void log(String message) {
                logs[0]++;
            }
        });
        RunOptions o = RunOptions.all(m.steps.size());
        o.loopCount = 3;
        long t0 = System.nanoTime();
        runner.start(m, o);
        while (runner.isActive()) clock.advance(60_000);
        long wallMs = (System.nanoTime() - t0) / 1_000_000;
        long after = usedHeapAfterGc();
        Report.line("memory.100kSteps", "macroHeap=%dKB (%dB/step) gestures=%d logCalls=%d heapAfterRun-delta=%dKB wall=%dms",
                (built - before) / 1024, (built - before) / 100_000, sink.dispatches, logs[0],
                (after - built) / 1024, wallMs);
        assertEquals(300_000, sink.dispatches);
        assertEquals(0, clock.runnerPending());
        assertTrue(after - built < 8 * 1024 * 1024);

        // 끝난(IDLE) 실행기가 단계 목록을 계속 붙잡고 있는지
        m = null;
        long idleRunnerOnly = usedHeapAfterGc();
        runner.setListener(null);
        runner = null;
        long none = usedHeapAfterGc();
        Report.line("memory.idleRunnerRetains", "%dKB retained by finished MacroRunner (steps copy)",
                (idleRunnerOnly - none) / 1024);
        if (idleRunnerOnly - none > 1024 * 1024) {
            Report.finding("memory.idleRunnerRetains",
                    "MacroRunner.finish() does not clear 'steps' -> last macro stays in memory while service is alive");
        }
    }
}
