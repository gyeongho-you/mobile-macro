package com.tapmacro.editor;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/** 편집기 표시·툴바 옵션. 앱을 다시 켜도 유지된다. */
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

    /** 편집 중 무엇이 터치를 받는지 */
    public enum TouchMode {
        /** 마커만 (기본): 화면 전체가 막히고 마커만 잡힌다 */
        MARKERS,
        /** 화면만: 마커는 보이기만 하고 아래 앱을 조작한다 */
        SCREEN;

        TouchMode next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    private static final String PREFS = "overlay";

    public boolean orderLines = true;
    public boolean groupOverlaps = false;
    /** 마커 숨기기 중에도 고정한 단계·실행 중인 단계는 보이기 */
    public boolean hiddenKeepActive = true;
    /** 선택한 단계와 앞뒤 2개씩만 보기 */
    public boolean nearSelectedOnly = false;
    public RunDisplay runDisplay = RunDisplay.CURRENT;
    /** 녹화 전달 모드: 손을 뗀 뒤 같은 터치를 앱에 다시 보냄 (끄면 기록만) */
    public boolean recordPassThrough = true;
    /** 녹화: 이 거리(dp)보다 적게 움직이면 탭, 많으면 스와이프 */
    public int recordTapSlopDp = 12;
    public TouchMode touchMode = TouchMode.MARKERS;
    /** 마커 진하기 (%). 잡고 있는 동안은 100%. */
    public int markerOpacity = 80;
    public static final int MIN_MARKER_OPACITY = 20;
    /** 툴바 투명도 (%). 평소에도 적용되고 눌린다. */
    public int toolbarClear = 0;
    /** 단계 목록 투명도 (%). 뒤의 마커가 비쳐 보이게. */
    public int listClear = 30;
    public static final int MAX_CLEAR = 80;
    /** "툴바 투명하게"(눌리지 않음)일 때 진하기 상한 */
    static final float GHOST_ALPHA = 0.25f;
    /** 툴바에 보일 버튼 (순서대로). ▶ 실행과 ⋯ 메뉴는 항상 맨 뒤에 붙는다. */
    public List<ToolbarItem> toolbar = ToolbarItem.defaults();

    public float markerAlpha() {
        return markerOpacity / 100f;
    }

    public float toolbarAlpha() {
        return 1f - toolbarClear / 100f;
    }

    public float listAlpha() {
        return 1f - listClear / 100f;
    }

    /** 툴바 투명하게: 평소보다 더 흐리게 (평소가 이미 더 흐리면 그대로) */
    public float ghostAlpha() {
        return Math.min(toolbarAlpha(), GHOST_ALPHA);
    }

    public static OverlayPrefs load(Context context) {
        SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        OverlayPrefs o = new OverlayPrefs();
        o.orderLines = p.getBoolean("orderLines", o.orderLines);
        o.groupOverlaps = p.getBoolean("groupOverlaps", o.groupOverlaps);
        o.hiddenKeepActive = p.getBoolean("hiddenKeepActive", o.hiddenKeepActive);
        o.nearSelectedOnly = p.getBoolean("nearSelectedOnly", o.nearSelectedOnly);
        o.recordPassThrough = p.getBoolean("recordPassThrough", o.recordPassThrough);
        o.recordTapSlopDp = Math.max(2, Math.min(64, p.getInt("recordTapSlopDp", o.recordTapSlopDp)));
        o.markerOpacity = clampMarker(p.getInt("markerOpacity", o.markerOpacity));
        o.toolbarClear = clampClear(p.getInt("toolbarClear", o.toolbarClear));
        o.listClear = clampClear(p.getInt("listClear", o.listClear));
        try {
            o.runDisplay = RunDisplay.valueOf(p.getString("runDisplay", o.runDisplay.name()));
        } catch (IllegalArgumentException ignored) {
            // 기본값 유지
        }
        try {
            o.touchMode = TouchMode.valueOf(p.getString("touchMode", o.touchMode.name()));
        } catch (IllegalArgumentException ignored) {
            // 기본값 유지 (없어진 "둘 다" 모드도 여기서 마커만으로)
        }
        String bar = p.getString("toolbar", null);
        if (bar != null) o.toolbar = ToolbarItem.parse(bar);
        // 0.3.5: 물방울(툴바 투명하게)을 기본 툴바에서 뺐다. 이전에 저장된 툴바에서도 한 번만 뺀다
        // (⋯ 메뉴에는 남고, 툴바 꾸미기에서 다시 넣을 수 있음)
        if (p.getInt("toolbarVersion", 1) < 2) {
            o.toolbar.remove(ToolbarItem.GHOST);
            p.edit().putInt("toolbarVersion", 2).putString("toolbar", ToolbarItem.join(o.toolbar)).apply();
        }
        return o;
    }

    public void save(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("orderLines", orderLines)
                .putBoolean("groupOverlaps", groupOverlaps)
                .putBoolean("hiddenKeepActive", hiddenKeepActive)
                .putBoolean("nearSelectedOnly", nearSelectedOnly)
                .putString("runDisplay", runDisplay.name())
                .putBoolean("recordPassThrough", recordPassThrough)
                .putInt("recordTapSlopDp", recordTapSlopDp)
                .putString("touchMode", touchMode.name())
                .putInt("markerOpacity", markerOpacity)
                .putInt("toolbarClear", toolbarClear)
                .putInt("listClear", listClear)
                .putString("toolbar", ToolbarItem.join(toolbar))
                .apply();
    }

    static int clampMarker(int v) {
        return Math.max(MIN_MARKER_OPACITY, Math.min(100, v));
    }

    static int clampClear(int v) {
        return Math.max(0, Math.min(MAX_CLEAR, v));
    }

    /** 툴바에 넣을 수 있는 버튼. 이름(문자열)으로 저장한다. */
    public enum ToolbarItem {
        ADD_TAP, ADD_SWIPE, ADD_WAIT, RECORD, UNDO, REDO, DELETE, TOUCH_MODE, GHOST,
        HIDE_MARKERS, LIST, DISPLAY, SAVE, DEFAULTS, CLEAR_ALL, CLOSE;

        /** 기본 툴바 */
        static List<ToolbarItem> defaults() {
            List<ToolbarItem> l = new ArrayList<>();
            l.add(ADD_TAP);
            l.add(ADD_SWIPE);
            l.add(ADD_WAIT);
            l.add(RECORD);
            l.add(UNDO);
            l.add(DELETE);
            l.add(TOUCH_MODE);
            return l;
        }

        static List<ToolbarItem> parse(String s) {
            List<ToolbarItem> l = new ArrayList<>();
            if (s.isEmpty()) return l;
            for (String part : s.split(",")) {
                try {
                    ToolbarItem t = valueOf(part.trim());
                    if (!l.contains(t)) l.add(t);
                } catch (IllegalArgumentException ignored) {
                    // 예전 버전·잘못된 이름은 건너뜀
                }
            }
            return l;
        }

        static String join(List<ToolbarItem> items) {
            StringBuilder sb = new StringBuilder();
            for (ToolbarItem t : items) {
                if (sb.length() > 0) sb.append(',');
                sb.append(t.name());
            }
            return sb.toString();
        }
    }
}
