package com.tapmacro.editor;

import android.content.Context;
import android.content.SharedPreferences;

/** 마커 표시 옵션. 앱을 다시 켜도 유지된다. */
public final class OverlayPrefs {

    /** 실행 중 마커 표시 */
    public enum RunDisplay {
        /** 마커 안 보임 */
        HIDDEN,
        /** 지금 누르는 단계만 (기본) */
        CURRENT,
        /** 전체 보이고 지금 누르는 것만 강조 */
        ALL
    }

    private static final String PREFS = "overlay";

    public boolean orderLines = true;
    public boolean groupOverlaps = false;
    /** 선택한 단계와 앞뒤 2개씩만 보기 */
    public boolean nearSelectedOnly = false;
    public RunDisplay runDisplay = RunDisplay.CURRENT;
    /** 녹화 전달 모드: 손을 뗀 뒤 같은 터치를 앱에 다시 보냄 (끄면 기록만) */
    public boolean recordPassThrough = true;
    /** 녹화: 이 거리(dp)보다 적게 움직이면 탭, 많으면 스와이프 */
    public int recordTapSlopDp = 12;
    /** 툴바·마커·실행 중 조작 막대 진하기 (%). 끌거나 누르는 동안은 100%. */
    public int barOpacity = 60;
    /** 설정 창(상세·목록·표시 옵션) 진하기 (%) */
    public int panelOpacity = 85;
    public static final int MIN_OPACITY = 30;

    public float barAlpha() {
        return barOpacity / 100f;
    }

    public float panelAlpha() {
        return panelOpacity / 100f;
    }

    public static OverlayPrefs load(Context context) {
        SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        OverlayPrefs o = new OverlayPrefs();
        o.orderLines = p.getBoolean("orderLines", o.orderLines);
        o.groupOverlaps = p.getBoolean("groupOverlaps", o.groupOverlaps);
        o.nearSelectedOnly = p.getBoolean("nearSelectedOnly", o.nearSelectedOnly);
        o.recordPassThrough = p.getBoolean("recordPassThrough", o.recordPassThrough);
        o.recordTapSlopDp = Math.max(2, Math.min(64, p.getInt("recordTapSlopDp", o.recordTapSlopDp)));
        o.barOpacity = clampOpacity(p.getInt("barOpacity", o.barOpacity));
        o.panelOpacity = clampOpacity(p.getInt("panelOpacity", o.panelOpacity));
        try {
            o.runDisplay = RunDisplay.valueOf(p.getString("runDisplay", o.runDisplay.name()));
        } catch (IllegalArgumentException ignored) {
            // 기본값 유지
        }
        return o;
    }

    public void save(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("orderLines", orderLines)
                .putBoolean("groupOverlaps", groupOverlaps)
                .putBoolean("nearSelectedOnly", nearSelectedOnly)
                .putString("runDisplay", runDisplay.name())
                .putBoolean("recordPassThrough", recordPassThrough)
                .putInt("recordTapSlopDp", recordTapSlopDp)
                .putInt("barOpacity", barOpacity)
                .putInt("panelOpacity", panelOpacity)
                .apply();
    }

    static int clampOpacity(int v) {
        return Math.max(MIN_OPACITY, Math.min(100, v));
    }
}
