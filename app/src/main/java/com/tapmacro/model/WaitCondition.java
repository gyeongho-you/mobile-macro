package com.tapmacro.model;

/**
 * 색 대기 단계의 조건. 위치는 Step.x1, y1.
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

    public WaitCondition copy() {
        WaitCondition c = new WaitCondition();
        c.color = color;
        c.tolerance = tolerance;
        c.appear = appear;
        c.timeoutMs = timeoutMs;
        c.onTimeout = onTimeout;
        c.gotoStepId = gotoStepId;
        return c;
    }

    public void normalize() {
        color &= 0xFFFFFF;
        tolerance = Math.max(0, Math.min(255, tolerance));
        timeoutMs = Math.max(MIN_TIMEOUT_MS, Math.min(MAX_TIMEOUT_MS, timeoutMs));
        if (onTimeout == null) onTimeout = OnTimeout.STOP;
        if (onTimeout == OnTimeout.GOTO && (gotoStepId == null || gotoStepId.isEmpty())) onTimeout = OnTimeout.STOP;
    }

    /** 읽은 색이 조건을 만족하는지 */
    public boolean satisfiedBy(int argb) {
        boolean same = Math.abs(((argb >> 16) & 0xFF) - ((color >> 16) & 0xFF)) <= tolerance
                && Math.abs(((argb >> 8) & 0xFF) - ((color >> 8) & 0xFF)) <= tolerance
                && Math.abs((argb & 0xFF) - (color & 0xFF)) <= tolerance;
        return appear == same;
    }
}
