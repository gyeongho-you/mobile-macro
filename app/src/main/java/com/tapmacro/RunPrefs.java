package com.tapmacro;

import android.content.Context;
import android.content.SharedPreferences;

import com.tapmacro.engine.RunOptions;

/** 전체 실행 설정 (첫 화면의 "실행 설정" 카드). 앱을 다시 켜도 유지. */
public final class RunPrefs {

    private static final String PREFS = "run";

    /** 전체 반복 횟수, 0 = 무한 */
    public int loopCount = 1;
    /** 시간 제한(분), 0 = 없음 */
    public int timeLimitMin = 0;
    /** 실행 중 화면 밝기 최저 */
    public boolean dimScreen = false;
    /** 빠른 연타 묶음 */
    public boolean batchFastTaps = false;

    public static RunPrefs load(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        RunPrefs r = new RunPrefs();
        r.loopCount = Math.max(0, p.getInt("loopCount", r.loopCount));
        r.timeLimitMin = Math.max(0, p.getInt("timeLimitMin", r.timeLimitMin));
        r.dimScreen = p.getBoolean("dimScreen", r.dimScreen);
        r.batchFastTaps = p.getBoolean("batchFastTaps", r.batchFastTaps);
        return r;
    }

    public void save(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("loopCount", loopCount)
                .putInt("timeLimitMin", timeLimitMin)
                .putBoolean("dimScreen", dimScreen)
                .putBoolean("batchFastTaps", batchFastTaps)
                .apply();
    }

    /** 전체 실행용 옵션 */
    public RunOptions toOptions(int stepCount) {
        RunOptions o = RunOptions.all(stepCount);
        o.loopCount = loopCount;
        o.timeLimitMs = timeLimitMin * 60_000L;
        o.batchFastTaps = batchFastTaps;
        return o;
    }
}
