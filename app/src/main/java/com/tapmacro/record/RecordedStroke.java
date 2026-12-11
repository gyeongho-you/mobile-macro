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

    /**
     * 전달 모드에서 이 터치를 앱에 다시 보낸 시각. 앱(게임)은 손가락을 내린 때가 아니라 이때 터치를 받는다.
     */
    public long sentAt;

    /**
     * 전달 모드에서 앞 터치들이 아직 앱에 전달되는 중이라 줄을 서서 기다렸는지.
     * 이때 앱이 받은 시각은 줄 때문에 밀린 것이라, 지연은 손가락 박자(앞 터치를 뗀 뒤 → 이 터치를 내림)로 잰다.
     */
    public boolean queued;

    /** 전달 모드에서 앱에 보내 본 횟수 (취소되면 다시 보낸다) */
    public int attempts;

    public long delayReference() {
        return releasedAt > 0 ? releasedAt : upTime;
    }

    /**
     * 앞 단계에서 이 단계까지의 지연을 잴 때 이 터치가 "시작된" 시각.
     * 전달 모드면 앱이 실제로 받은 시각(sentAt), 아니면 손가락을 내린 시각.
     * 실행할 때도 지연이 끝나면 바로 보내므로, 녹화 때 앱이 겪은 간격과 같아진다.
     */
    public long startReference() {
        return sentAt > 0 ? sentAt : downTime;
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
