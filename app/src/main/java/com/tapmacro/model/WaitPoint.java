package com.tapmacro.model;

/** 색 대기의 추가 확인 지점. 첫 지점은 Step.x1, y1과 WaitCondition의 color·appear. */
public class WaitPoint {
    public float x;
    public float y;
    /** 0xRRGGBB */
    public int color;
    /** true: 이 색이면 맞음, false: 이 색이 아니면 맞음 */
    public boolean appear = true;

    public WaitPoint() {
        // Gson용
    }

    public WaitPoint(float x, float y, int color, boolean appear) {
        this.x = x;
        this.y = y;
        this.color = color & 0xFFFFFF;
        this.appear = appear;
    }

    public WaitPoint copy() {
        return new WaitPoint(x, y, color, appear);
    }
}
