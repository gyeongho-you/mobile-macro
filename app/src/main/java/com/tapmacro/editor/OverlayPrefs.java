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

    /** 막대 두께 단계: 매우 작게 ~ 매우 크게. 값은 버튼 칸 크기(dp). */
    public static final int[] BAR_SIZES_DP = {28, 32, 36, 42, 48};
    public static final int DEFAULT_BAR_SIZE = 2;
    /** 편집 툴바 두께 (BAR_SIZES_DP 위치) */
    public int toolbarSize = DEFAULT_BAR_SIZE;
    /** 실행 막대 두께 */
    public int runBarSize = DEFAULT_BAR_SIZE;
    /** 실행 막대 오른쪽에 보일 것. ⏸ ⏹은 항상 있다. */
    public boolean runShowProgress = true, runShowMode = true, runShowProgressBar = true,
            runShowTime = true, runShowWait = true;

    public static int barSizeDp(int level) {
        return BAR_SIZES_DP[clampSize(level)];
    }

    static int clampSize(int level) {
        return Math.max(0, Math.min(BAR_SIZES_DP.length - 1, level));
    }

    /** 막대 글자 크기 (sp): 두께에 맞춰 */
    public static float barTextSp(int level) {
        return 11f + clampSize(level);
    }

    /** 다른 화면(앱 설정)에서 바꾼 값을 지금 쓰는 객체에 넣는다 (패널들이 같은 객체를 들고 있어서) */
    public void copyFrom(OverlayPrefs o) {
        orderLines = o.orderLines;
        groupOverlaps = o.groupOverlaps;
        hiddenKeepActive = o.hiddenKeepActive;
        nearSelectedOnly = o.nearSelectedOnly;
        runDisplay = o.runDisplay;
        recordPassThrough = o.recordPassThrough;
        recordTapSlopDp = o.recordTapSlopDp;
        touchMode = o.touchMode;
        markerOpacity = o.markerOpacity;
        toolbarClear = o.toolbarClear;
        listClear = o.listClear;
        toolbar = new ArrayList<>(o.toolbar);
        toolbarSize = o.toolbarSize;
        runBarSize = o.runBarSize;
        runShowProgress = o.runShowProgress;
        runShowMode = o.runShowMode;
        runShowProgressBar = o.runShowProgressBar;
        runShowTime = o.runShowTime;
        runShowWait = o.runShowWait;
    }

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
        o.toolbarSize = clampSize(p.getInt("toolbarSize", o.toolbarSize));
        o.runBarSize = clampSize(p.getInt("runBarSize", o.runBarSize));
        o.runShowProgress = p.getBoolean("runShowProgress", true);
        o.runShowMode = p.getBoolean("runShowMode", true);
        o.runShowProgressBar = p.getBoolean("runShowProgressBar", true);
        o.runShowTime = p.getBoolean("runShowTime", true);
        o.runShowWait = p.getBoolean("runShowWait", true);
        String bar = p.getString("toolbar", null);
        if (bar != null) o.toolbar = ToolbarItem.parse(bar);
        // 0.3.5: 물방울(툴바 투명하게)을 기본 툴바에서 뺐다. 이전에 저장된 툴바에서도 한 번만 뺀다
        // (⋯ 메뉴에는 남고, 툴바 꾸미기에서 다시 넣을 수 있음)
        if (p.getInt("toolbarVersion", 1) < 2) {
            o.toolbar.remove(ToolbarItem.GHOST);
            p.edit().putInt("toolbarVersion", 2).putString("toolbar", ToolbarItem.join(o.toolbar)).apply();
        }
        // 0.3.15: 🎓 학습 버튼이 생겼다 (학습 기능을 켰을 때만 보임). 이전에 저장된 툴바에도 한 번만 넣는다.
        // 새 단계 기본값 버튼은 앱 설정으로 옮겨 없어졌다 (parse가 모르는 이름을 건너뜀).
        if (p.getInt("toolbarVersion", 1) < 3) {
            if (!o.toolbar.contains(ToolbarItem.LEARN)) o.toolbar.add(ToolbarItem.LEARN);
            p.edit().putInt("toolbarVersion", 3).putString("toolbar", ToolbarItem.join(o.toolbar)).apply();
        }
        return o;
    }

    /**
     * 표시 옵션 칸(순서 선·묶기·가까운 것만·숨김 중 유지·실행 중 마커·녹화·진하기·투명도)만 파일에 쓴다.
     * 파일의 다른 값(터치 모드, 툴바, 두께 등)은 그대로 두어, 다른 화면이 들고 있는 옛 값으로 덮지 않는다.
     */
    public void saveDisplay(Context context) {
        OverlayPrefs f = load(context);
        f.orderLines = orderLines;
        f.groupOverlaps = groupOverlaps;
        f.nearSelectedOnly = nearSelectedOnly;
        f.hiddenKeepActive = hiddenKeepActive;
        f.runDisplay = runDisplay;
        f.recordPassThrough = recordPassThrough;
        f.recordTapSlopDp = recordTapSlopDp;
        f.markerOpacity = markerOpacity;
        f.toolbarClear = toolbarClear;
        f.listClear = listClear;
        f.save(context);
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
                .putInt("toolbarSize", toolbarSize)
                .putInt("runBarSize", runBarSize)
                .putBoolean("runShowProgress", runShowProgress)
                .putBoolean("runShowMode", runShowMode)
                .putBoolean("runShowProgressBar", runShowProgressBar)
                .putBoolean("runShowTime", runShowTime)
                .putBoolean("runShowWait", runShowWait)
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
        HIDE_MARKERS, LIST, DISPLAY, SAVE, CLEAR_ALL, LEARN, CLOSE;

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
            l.add(LEARN);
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
