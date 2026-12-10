package com.tapmacro.record;

import java.util.ArrayList;
import java.util.List;

/** 녹화한 손가락 한 번 (내림 → 이동 → 뗌). 좌표는 화면 좌표, 시간은 ms. */
public final class RecordedStroke {
    /** {x, y} 점들. 첫 점이 내린 위치, 마지막 점이 뗀 위치. */
    public final List<float[]> points = new ArrayList<>();
    public long downTime;
    public long upTime;
    /**
     * 다음 터치까지의 지연을 재는 기준 시각. 기본은 뗀 시각(upTime).
     * 전달 모드에서는 재전송한 제스처가 끝난 시각으로 바꾼다 (실행할 때도 제스처가 끝난 뒤 지연이 시작되므로).
     */
    public long releasedAt;

    public long delayReference() {
        return releasedAt > 0 ? releasedAt : upTime;
    }

    public float startX() {
        return points.get(0)[0];
    }

    public float startY() {
        return points.get(0)[1];
    }

    public float endX() {
        return points.get(points.size() - 1)[0];
    }

    public float endY() {
        return points.get(points.size() - 1)[1];
    }

    public long durationMs() {
        return Math.max(1, upTime - downTime);
    }

    /** 내린 위치에서 가장 멀리 간 거리 */
    public float maxDistanceFromStart() {
        float max = 0, sx = startX(), sy = startY();
        for (float[] p : points) max = Math.max(max, (float) Math.hypot(p[0] - sx, p[1] - sy));
        return max;
    }
}
