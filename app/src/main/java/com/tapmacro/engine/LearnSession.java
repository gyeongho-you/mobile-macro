package com.tapmacro.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 학습 실행 한 번에서 모은 화면 기록. 실행이 끝나면 적용할지 물어보고, 적용하면 단계 기대값에 더한다.
 * 단계마다 읽을 위치는 실행 동안 고정 (같은 위치를 여러 번 봐야 흔들리는 픽셀을 거를 수 있다).
 */
public class LearnSession {

    public static class Entry {
        public final int[] xs;
        public final int[] ys;
        public final List<int[]> colors = new ArrayList<>();

        Entry(int[] xs, int[] ys) {
            this.xs = xs;
            this.ys = ys;
        }
    }

    /** applyTo() 뒤: 학습 때 화면이 자주 달랐던 단계 위치 (제외를 권함) */
    public final List<Integer> unstableSteps = new ArrayList<>();

    /** 단계 id → 기록 */
    public final Map<String, Entry> entries = new LinkedHashMap<>();
    /** 학습 대상 단계 수 (탭·스와이프 중 뒤에 색 대기가 아닌 단계) */
    public int candidateSteps;
    /**
     * 건너뛴 횟수 (실행 로그용, 회차마다 셈): 다음 단계까지 너무 짧음 / 앞 찍기 중·시스템 제한 /
     * 화면 읽기 실패 / 마커·실행 막대를 피하면 학습할 자리가 없음
     */
    public int skippedShortGap, skippedBusy, failed, noRoom;
    /** 단계당 기록 장수 상한. 다수결은 이보다 훨씬 전에 정해지고, 무한 반복으로 끝없이 쌓이지 않게. */
    public static final int MAX_SHOTS_PER_STEP = 50;
    /** 이 실행의 단계당 학습 점 수 */
    public int learnPixels = com.tapmacro.model.StepExpect.DEFAULT_LEARN_PIXELS;
    /** 이 실행의 매크로 전체 학습 범위 (null = 화면 전체) */
    public com.tapmacro.model.LearnArea learnArea;

    public boolean isEmpty() {
        for (Entry e : entries.values()) if (!e.colors.isEmpty()) return false;
        return true;
    }

    /** 한 번 이상 찍힌 단계 수 */
    public int recordedSteps() {
        int n = 0;
        for (Entry e : entries.values()) if (!e.colors.isEmpty()) n++;
        return n;
    }

    /**
     * 기록을 단계 기대값에 더한다 (덮어쓰지 않고 쌓음). 단계는 id로 찾는다.
     *
     * @return {새로 검사 가능해진 단계 수, 검사 가능한 단계 수}
     */
    public int[] applyTo(java.util.List<com.tapmacro.model.Step> steps, int limit,
                         com.tapmacro.model.LearnArea macroArea) {
        int newlyReady = 0, ready = 0;
        unstableSteps.clear();
        for (int idx = 0; idx < steps.size(); idx++) {
            com.tapmacro.model.Step s = steps.get(idx);
            Entry e = entries.get(s.id);
            if (com.tapmacro.model.StepExpect.isExcluded(s)) continue; // 실행 뒤에 제외했으면 더하지 않음
            if (e != null && !e.colors.isEmpty() && s.type != com.tapmacro.model.StepType.WAIT_COLOR) {
                if (s.expect == null) s.expect = new com.tapmacro.model.StepExpect();
                boolean was = s.expect.ready(limit, macroArea);
                List<int[]> xs = new ArrayList<>(), ys = new ArrayList<>();
                for (int i = 0; i < e.colors.size(); i++) {
                    xs.add(e.xs);
                    ys.add(e.ys);
                }
                s.expect.learn(xs, ys, e.colors, limit, macroArea);
                // 배운 뒤 기준으로 장마다 평소 화면이었는지 센다 (타이밍이 들쭉날쭉한 단계 찾기)
                for (int[] c : e.colors) s.expect.countShot(e.xs, e.ys, c);
                if (!was && s.expect.ready(limit, macroArea)) newlyReady++;
                if (s.expect.unstable()) unstableSteps.add(idx);
            }
            if (s.expect != null && s.expect.ready(limit, macroArea)) ready++;
        }
        return new int[]{newlyReady, ready};
    }

    /** 실행 로그용 한 줄 요약 */
    public String summary() {
        return "대상 " + candidateSteps + "단계 중 " + recordedSteps() + "단계 기록, " + shots() + "장"
                + ", 건너뛴 횟수: 간격 짧음 " + skippedShortGap + ", 찍는 중·제한 " + skippedBusy
                + ", 읽기 실패 " + failed + ", 자리 없음 " + noRoom;
    }

    public int shots() {
        int n = 0;
        for (Entry e : entries.values()) n += e.colors.size();
        return n;
    }
}
