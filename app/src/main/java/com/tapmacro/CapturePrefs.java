package com.tapmacro;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

/** 화면 읽기 방식 (설정 탭): 색 대기·학습·검사가 화면을 어떻게 읽는지 */
public final class CapturePrefs {
    /** 필요할 때만 접근성 스크린샷 한 장 (약 0.33초에 한 장) */
    public static final int SCREENSHOT = 0;
    /** 실행하는 동안 화면 전체를 녹화로 계속 받음 */
    public static final int RECORD = 1;
    /** 녹화와 같지만 허락 창에서 고른 앱 하나만 받음 */
    public static final int APP = 2;

    private static final String FILE = "capture";
    private static final String KEY_MODE = "mode";

    private CapturePrefs() {
    }

    /** 이 폰에서 그 방식을 쓸 수 있는지 (접근성 연결은 따로 본다) */
    public static boolean supported(int mode) {
        if (mode == SCREENSHOT) return Build.VERSION.SDK_INT >= 30;
        if (mode == APP) return Build.VERSION.SDK_INT >= 34;
        return mode == RECORD;
    }

    /** 고른 방식 (고른 적 없으면 이 폰의 기본값) */
    public static int saved(Context c) {
        return prefs(c).getInt(KEY_MODE, defaultMode());
    }

    /** 실제로 쓸 방식: 고른 방식을 이 폰에서 못 쓰면 기본값 */
    public static int effective(Context c) {
        int m = saved(c);
        return supported(m) ? m : defaultMode();
    }

    public static boolean usesRecording(Context c) {
        return effective(c) != SCREENSHOT;
    }

    public static void set(Context c, int mode) {
        prefs(c).edit().putInt(KEY_MODE, mode).apply();
    }

    private static int defaultMode() {
        return supported(SCREENSHOT) ? SCREENSHOT : RECORD;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
