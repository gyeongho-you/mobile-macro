package com.tapmacro.model;

/**
 * 단계를 마친 뒤 화면에서 기대하는 픽셀 하나.
 * 학습으로 모은 것은 본 횟수(seen)와 같은 색이 나온 횟수(same)를 쌓아, 늘 같은 색인 픽셀만 검사에 쓴다.
 * 두 번째로 많이 나온 색(alt)도 세어서, 처음 학습이 잘못된 화면이었어도 다수인 색으로 바뀐다.
 */
public class ExpectPixel {
    public float x;
    public float y;
    /** 기대 색 0xRRGGBB (가장 많이 나온 색) */
    public int color;
    public int seen;
    public int same;
    /** 다른 후보 색과 그 표 (다수결용) */
    public int altColor;
    public int altCount;
    /** 직접 넣은 픽셀: 학습·초기화로 바뀌지 않고 늘 검사에 쓴다 */
    public boolean manual;

    public ExpectPixel() {
        // Gson용
    }

    public static ExpectPixel learned(float x, float y, int color) {
        ExpectPixel p = new ExpectPixel();
        p.x = x;
        p.y = y;
        p.color = color & 0xFFFFFF;
        p.seen = 1;
        p.same = 1;
        return p;
    }

    public static ExpectPixel manual(float x, float y, int color) {
        ExpectPixel p = learned(x, y, color);
        p.manual = true;
        return p;
    }

    public ExpectPixel copy() {
        ExpectPixel p = new ExpectPixel();
        p.x = x;
        p.y = y;
        p.color = color;
        p.seen = seen;
        p.same = same;
        p.altColor = altColor;
        p.altCount = altCount;
        p.manual = manual;
        return p;
    }
}
