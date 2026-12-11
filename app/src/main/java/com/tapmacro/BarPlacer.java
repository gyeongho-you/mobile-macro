package com.tapmacro;

import com.tapmacro.model.Step;
import com.tapmacro.model.StepType;

import java.util.ArrayList;
import java.util.List;

/**
 * 실행 중 조작 막대를 매크로가 누르는 점에서 먼 곳에 놓는다.
 * 후보: 네 모서리와 네 가장자리 가운데. 막대 사각형과 가장 가까운 점 사이 거리가 가장 큰 후보를 고른다.
 * (매크로가 보낸 제스처는 그 자리 맨 위 창이 받으므로, 막대 밑에 점이 있으면 막대가 눌린다.)
 */
public final class BarPlacer {

    private BarPlacer() {
    }

    /** 스와이프 경로를 이만큼 나눠 점으로 본다 */
    private static final int SWIPE_SAMPLES = 12;

    /** 구간 안 단계들이 누르는 점 (탭·색 대기 점, 스와이프 경로) */
    public static List<float[]> points(List<Step> steps, int from, int to) {
        List<float[]> out = new ArrayList<>();
        for (int i = Math.max(0, from); i <= to && i < steps.size(); i++) {
            Step s = steps.get(i);
            if (s.type == StepType.SWIPE) {
                for (int k = 0; k <= SWIPE_SAMPLES; k++) {
                    float t = k / (float) SWIPE_SAMPLES;
                    out.add(new float[]{s.x1 + (s.x2 - s.x1) * t, s.y1 + (s.y2 - s.y1) * t});
                }
            } else {
                out.add(new float[]{s.x1, s.y1});
            }
        }
        return out;
    }

    /** 점과 사각형 사이 거리 (안에 있으면 0) */
    static double distance(float px, float py, int x, int y, int w, int h) {
        double dx = Math.max(Math.max(x - px, 0), px - (x + w));
        double dy = Math.max(Math.max(y - py, 0), py - (y + h));
        return Math.hypot(dx, dy);
    }

    /** 사각형과 가장 가까운 점까지 거리. 점이 없으면 무한. */
    static double clearance(List<float[]> points, int x, int y, int w, int h) {
        double min = Double.MAX_VALUE;
        for (float[] p : points) min = Math.min(min, distance(p[0], p[1], x, y, w, h));
        return min;
    }

    /** 막대가 점을 가리는지 (margin px 안에 점이 있으면 가림) */
    public static boolean covers(List<float[]> points, int x, int y, int w, int h, int margin) {
        return clearance(points, x, y, w, h) <= margin;
    }

    /**
     * 가장 먼 후보 위치 {x, y}. inset은 화면 가장자리에서 띄울 거리.
     * 같은 거리면 앞 후보(왼쪽 위부터)를 고른다.
     */
    public static int[] best(List<float[]> points, int screenW, int screenH, int w, int h, int inset) {
        int left = inset, right = Math.max(inset, screenW - w - inset);
        int top = inset, bottom = Math.max(inset, screenH - h - inset);
        int midX = Math.max(0, (screenW - w) / 2), midY = Math.max(0, (screenH - h) / 2);
        int[][] candidates = {
                {left, top}, {right, top}, {left, bottom}, {right, bottom},
                {midX, top}, {midX, bottom}, {left, midY}, {right, midY},
        };
        int[] best = candidates[0];
        double bestD = -1;
        for (int[] c : candidates) {
            double d = clearance(points, c[0], c[1], w, h);
            if (d > bestD) {
                bestD = d;
                best = c;
            }
        }
        return new int[]{best[0], best[1]};
    }
}
