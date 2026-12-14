package com.tapmacro.model;

/** 학습 범위 사각형 (화면 좌표 px). 학습 점은 이 안에서만 뽑고, 밖에 있는 학습 점은 쓰지 않는다. */
public class LearnArea {
    public float left;
    public float top;
    public float right;
    public float bottom;

    /** 이보다 작은 범위는 저장하지 않는다 (px) */
    public static final float MIN_SIZE = 16;

    public LearnArea() {
        // Gson용
    }

    public LearnArea(float left, float top, float right, float bottom) {
        this.left = Math.min(left, right);
        this.top = Math.min(top, bottom);
        this.right = Math.max(left, right);
        this.bottom = Math.max(top, bottom);
    }

    public LearnArea copy() {
        return new LearnArea(left, top, right, bottom);
    }

    public boolean contains(float x, float y) {
        return x >= left && x <= right && y >= top && y <= bottom;
    }

    public void scale(float sx, float sy) {
        left *= sx;
        right *= sx;
        top *= sy;
        bottom *= sy;
    }

    /** 잘못된 값이면 null (= 화면 전체) */
    public static LearnArea clean(LearnArea a) {
        if (a == null || !Float.isFinite(a.left) || !Float.isFinite(a.top)
                || !Float.isFinite(a.right) || !Float.isFinite(a.bottom)) return null;
        LearnArea c = new LearnArea(a.left, a.top, a.right, a.bottom);
        if (c.right - c.left < MIN_SIZE || c.bottom - c.top < MIN_SIZE) return null;
        return c;
    }
}
