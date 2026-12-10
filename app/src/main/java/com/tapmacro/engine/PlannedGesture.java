package com.tapmacro.engine;

/** 랜덤 값을 모두 적용한, 실제로 보낼 제스처 하나. */
public final class PlannedGesture {
    public final boolean swipe;
    public final float x1, y1, x2, y2;
    public final long durationMs;

    public PlannedGesture(boolean swipe, float x1, float y1, float x2, float y2, long durationMs) {
        this.swipe = swipe;
        this.x1 = x1;
        this.y1 = y1;
        this.x2 = x2;
        this.y2 = y2;
        this.durationMs = durationMs;
    }

    @Override
    public String toString() {
        return swipe
                ? String.format("swipe (%.0f,%.0f)->(%.0f,%.0f) %dms", x1, y1, x2, y2, durationMs)
                : String.format("tap (%.0f,%.0f) %dms", x1, y1, durationMs);
    }
}
