package com.tapmacro.model;

import java.util.ArrayList;
import java.util.List;

/** 매크로의 학습 상태 요약 (첫 화면 학습 칸, 🎓 학습 창). 색 대기 단계는 셈에서 뺀다. */
public final class LearnStats {
    /** 학습·검사 대상 단계 수 (제외 단계 빼고) */
    public int total;
    /** 검사할 수 있는 단계 수 */
    public int ready;
    /** 기록이 하나라도 있는 단계 수 */
    public int recorded;
    /** 제외한 단계 수 */
    public int excluded;
    /** 검사에 쓰는 확정된 학습 점 수 (모든 단계 합) */
    public int confirmed;
    /** 제외한 단계 위치 (0부터) */
    public final List<Integer> excludedAt = new ArrayList<>();

    public static LearnStats of(Macro m) {
        LearnStats s = new LearnStats();
        if (m == null || m.steps == null) return s;
        RunSettings run = m.run != null ? m.run : new RunSettings();
        for (int i = 0; i < m.steps.size(); i++) {
            Step st = m.steps.get(i);
            if (st.type == StepType.WAIT_COLOR) continue;
            if (StepExpect.isExcluded(st)) {
                s.excluded++;
                s.excludedAt.add(i);
                continue;
            }
            s.total++;
            if (st.expect == null) continue;
            if (st.expect.ready(run.learnPixels, run.learnArea)) s.ready++;
            // 부분 범위나 제외 표시만 있는 단계는 기록으로 세지 않는다 (점이 있어야 기록)
            if (st.expect.pixels != null && !st.expect.pixels.isEmpty()) s.recorded++;
            for (ExpectPixel p : st.expect.checkable(run.learnPixels, run.learnArea)) {
                if (!p.manual) s.confirmed++;
            }
        }
        return s;
    }
}
