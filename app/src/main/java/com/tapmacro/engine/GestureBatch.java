package com.tapmacro.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * 빠른 연타 묶음: 같은 단계의 탭 여러 번을 GestureDescription 하나에 stroke 여러 개로 보낸다.
 * stroke는 겹치지 않고 순서대로 (startOffsetsMs[i] 에 시작). 전체 길이 60초, stroke 20개 이내.
 */
public final class GestureBatch {
    /** GestureDescription.getMaxStrokeCount() */
    public static final int MAX_STROKES = 20;

    public final List<PlannedGesture> gestures = new ArrayList<>();
    public final List<Long> startOffsetsMs = new ArrayList<>();

    public int size() {
        return gestures.size();
    }

    /** 마지막 stroke가 끝나는 시각 (묶음 시작 기준) */
    public long totalDurationMs() {
        int n = gestures.size();
        return n == 0 ? 0 : startOffsetsMs.get(n - 1) + gestures.get(n - 1).durationMs;
    }

    @Override
    public String toString() {
        return "batch x" + size() + " " + totalDurationMs() + "ms";
    }
}
