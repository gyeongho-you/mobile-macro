package com.tapmacro.record;

import java.util.ArrayList;
import java.util.List;

/** Ramer–Douglas–Peucker: 모양을 유지하면서 점 수를 줄인다 (녹화한 스와이프 재전송용). */
public final class PathSimplifier {

    private PathSimplifier() {
    }

    /**
     * @param epsilon 이 거리(px)보다 덜 벗어난 점은 버린다
     * @return 첫 점과 마지막 점은 항상 포함
     */
    public static List<float[]> simplify(List<float[]> points, float epsilon) {
        if (points.size() <= 2) return new ArrayList<>(points);
        boolean[] keep = new boolean[points.size()];
        keep[0] = true;
        keep[points.size() - 1] = true;
        mark(points, 0, points.size() - 1, epsilon, keep);
        List<float[]> out = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) if (keep[i]) out.add(points.get(i));
        return out;
    }

    private static void mark(List<float[]> pts, int first, int last, float eps, boolean[] keep) {
        // 재귀 대신 스택: 점이 아주 많아도 스택 넘침 없음
        java.util.ArrayDeque<int[]> stack = new java.util.ArrayDeque<>();
        stack.push(new int[]{first, last});
        while (!stack.isEmpty()) {
            int[] r = stack.pop();
            int a = r[0], b = r[1];
            if (b - a < 2) continue;
            float maxD = -1;
            int idx = -1;
            for (int i = a + 1; i < b; i++) {
                float d = distanceToSegment(pts.get(i), pts.get(a), pts.get(b));
                if (d > maxD) {
                    maxD = d;
                    idx = i;
                }
            }
            if (maxD > eps) {
                keep[idx] = true;
                stack.push(new int[]{a, idx});
                stack.push(new int[]{idx, b});
            }
        }
    }

    static float distanceToSegment(float[] p, float[] a, float[] b) {
        float dx = b[0] - a[0], dy = b[1] - a[1];
        float len2 = dx * dx + dy * dy;
        if (len2 == 0) return (float) Math.hypot(p[0] - a[0], p[1] - a[1]);
        float t = Math.max(0, Math.min(1, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dy) / len2));
        return (float) Math.hypot(p[0] - (a[0] + t * dx), p[1] - (a[1] + t * dy));
    }
}
