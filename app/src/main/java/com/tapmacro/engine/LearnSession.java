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

    /** 단계 id → 기록 */
    public final Map<String, Entry> entries = new LinkedHashMap<>();
    /** 학습 대상 단계 수 (탭·스와이프 중 뒤에 색 대기가 아닌 단계) */
    public int candidateSteps;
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
        for (com.tapmacro.model.Step s : steps) {
            Entry e = entries.get(s.id);
            if (e != null && !e.colors.isEmpty() && s.type != com.tapmacro.model.StepType.WAIT_COLOR) {
                if (s.expect == null) s.expect = new com.tapmacro.model.StepExpect();
                boolean was = s.expect.ready(limit, macroArea);
                List<int[]> xs = new ArrayList<>(), ys = new ArrayList<>();
                for (int i = 0; i < e.colors.size(); i++) {
                    xs.add(e.xs);
                    ys.add(e.ys);
                }
                s.expect.learn(xs, ys, e.colors, limit, macroArea);
                if (!was && s.expect.ready(limit, macroArea)) newlyReady++;
            }
            if (s.expect != null && s.expect.ready(limit, macroArea)) ready++;
        }
        return new int[]{newlyReady, ready};
    }

    public int shots() {
        int n = 0;
        for (Entry e : entries.values()) n += e.colors.size();
        return n;
    }
}
