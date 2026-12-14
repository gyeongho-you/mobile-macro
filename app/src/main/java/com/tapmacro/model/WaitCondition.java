package com.tapmacro.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 색 대기 단계의 조건. 첫 지점의 위치는 Step.x1, y1, 색·조건은 color·appear.
 * points에 지점을 더 넣으면 화면을 한 장만 찍어 모든 지점을 읽고,
 * any가 false면 모두 맞을 때(그리고), true면 하나라도 맞을 때(또는) 조건이 맞은 것으로 본다.
 */
public class WaitCondition {

    public enum OnTimeout {
        /** 매크로 정지 (기본) */
        STOP,
        /** 다음 단계로 */
        NEXT,
        /** gotoStepId 단계로 이동 */
        GOTO
    }

    public static final long DEFAULT_TIMEOUT_MS = 20_000;
    public static final long MIN_TIMEOUT_MS = 1_000;
    public static final long MAX_TIMEOUT_MS = 3_600_000;
    /** 첫 지점을 포함한 최대 지점 수 */
    public static final int MAX_POINTS = 8;

    /** 기다리는 색 (0xRRGGBB, 알파 무시) */
    public int color = 0xFFFFFF;
    /** 채널별 허용 차이 0~255 */
    public int tolerance = 16;
    /** true: 그 색이 될 때까지, false: 그 색이 아닐 때까지 */
    public boolean appear = true;
    public long timeoutMs = DEFAULT_TIMEOUT_MS;
    public OnTimeout onTimeout = OnTimeout.STOP;
    /** onTimeout == GOTO일 때 이동할 단계 id */
    public String gotoStepId;
    /** 추가 확인 지점 (첫 지점 제외). 옛 파일에는 없어서 null일 수 있다. */
    public List<WaitPoint> points = new ArrayList<>();
    /** false: 모든 지점이 맞을 때(그리고), true: 하나라도 맞을 때(또는) */
    public boolean any;

    public WaitCondition copy() {
        WaitCondition c = new WaitCondition();
        c.color = color;
        c.tolerance = tolerance;
        c.appear = appear;
        c.timeoutMs = timeoutMs;
        c.onTimeout = onTimeout;
        c.gotoStepId = gotoStepId;
        c.points = new ArrayList<>();
        if (points != null) for (WaitPoint p : points) if (p != null) c.points.add(p.copy());
        c.any = any;
        return c;
    }

    public void normalize() {
        color &= 0xFFFFFF;
        tolerance = Math.max(0, Math.min(255, tolerance));
        timeoutMs = Math.max(MIN_TIMEOUT_MS, Math.min(MAX_TIMEOUT_MS, timeoutMs));
        if (onTimeout == null) onTimeout = OnTimeout.STOP;
        if (onTimeout == OnTimeout.GOTO && (gotoStepId == null || gotoStepId.isEmpty())) onTimeout = OnTimeout.STOP;
        List<WaitPoint> clean = new ArrayList<>();
        if (points != null) {
            for (WaitPoint p : points) {
                if (p == null || !Float.isFinite(p.x) || !Float.isFinite(p.y)) continue;
                if (clean.size() >= MAX_POINTS - 1) break;
                p.x = Math.max(-100_000f, Math.min(100_000f, p.x));
                p.y = Math.max(-100_000f, Math.min(100_000f, p.y));
                p.color &= 0xFFFFFF;
                clean.add(p);
            }
        }
        points = clean;
    }

    /** 첫 지점 포함 지점 수 */
    public int pointCount() {
        return 1 + (points == null ? 0 : points.size());
    }

    /** 첫 지점 포함 i번째 지점의 x (첫 지점은 단계 위치) */
    public float pointX(int i, float firstX) {
        return i == 0 ? firstX : points.get(i - 1).x;
    }

    public float pointY(int i, float firstY) {
        return i == 0 ? firstY : points.get(i - 1).y;
    }

    public int pointColor(int i) {
        return i == 0 ? color : points.get(i - 1).color;
    }

    public boolean pointAppear(int i) {
        return i == 0 ? appear : points.get(i - 1).appear;
    }

    /** 한 장에서 읽은 색들(첫 지점부터 차례로)이 조건을 만족하는지 */
    public boolean satisfiedBy(int[] argb) {
        int n = pointCount();
        for (int i = 0; i < n; i++) {
            // 읽지 못한 지점은 맞지 않은 것으로 본다
            boolean ok = i < argb.length && matches(argb[i], pointColor(i), tolerance) == pointAppear(i);
            if (any && ok) return true;
            if (!any && !ok) return false;
        }
        return !any;
    }

    private static boolean matches(int argb, int color, int tolerance) {
        return Math.abs(((argb >> 16) & 0xFF) - ((color >> 16) & 0xFF)) <= tolerance
                && Math.abs(((argb >> 8) & 0xFF) - ((color >> 8) & 0xFF)) <= tolerance
                && Math.abs((argb & 0xFF) - (color & 0xFF)) <= tolerance;
    }

    /** 첫 지점 하나의 색이 조건을 만족하는지 */
    public boolean satisfiedBy(int argb) {
        return matches(argb, color, tolerance) == appear;
    }
}
