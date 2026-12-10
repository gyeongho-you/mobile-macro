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

    public static OverlayPrefs load(Context context) {
        SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        OverlayPrefs o = new OverlayPrefs();
        o.orderLines = p.getBoolean("orderLines", o.orderLines);
        o.groupOverlaps = p.getBoolean("groupOverlaps", o.groupOverlaps);
        o.nearSelectedOnly = p.getBoolean("nearSelectedOnly", o.nearSelectedOnly);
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
                .apply();
    }
}
