package com.tapmacro;

import android.content.Context;

/** "학습 및 정확도 향상" 기능 켜기 (앱 전체). 끄면 매크로마다 고른 학습·검사도 쓰지 않는다. */
public final class VerifyPrefs {
    private static final String FILE = "verify";
    private static final String KEY = "enabled";

    private VerifyPrefs() {
    }

    public static boolean enabled(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY, false);
    }

    public static void setEnabled(Context c, boolean on) {
        c.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply();
    }
}
