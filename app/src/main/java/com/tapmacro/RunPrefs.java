package com.tapmacro;

import android.content.Context;
import android.content.SharedPreferences;

import com.tapmacro.engine.RunOptions;
import com.tapmacro.model.RunSettings;

/**
 * 실행 설정의 기본값 (기본 설정 화면). 새 매크로가 이 값을 복사해 시작한다.
 * 매크로마다의 실제 값은 Macro.run에 저장된다.
 */
public final class RunPrefs {

    private static final String PREFS = "run";

    public int loopCount = 1;
    public int timeLimitMin = 0;
    public boolean dimScreen = false;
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

    public RunSettings toSettings() {
        RunSettings s = new RunSettings();
        s.loopCount = loopCount;
        s.timeLimitMin = timeLimitMin;
        s.dimScreen = dimScreen;
        s.batchFastTaps = batchFastTaps;
        return s;
    }

    public static RunPrefs of(RunSettings s) {
        RunPrefs r = new RunPrefs();
        r.loopCount = s.loopCount;
        r.timeLimitMin = s.timeLimitMin;
        r.dimScreen = s.dimScreen;
        r.batchFastTaps = s.batchFastTaps;
        return r;
    }

    /** 전체 실행용 옵션 */
    public static RunOptions options(RunSettings s, int stepCount) {
        RunOptions o = RunOptions.all(stepCount);
        o.loopCount = s.loopCount;
        o.timeLimitMs = s.timeLimitMin * 60_000L;
        o.batchFastTaps = s.batchFastTaps;
        o.verifyMode = s.verifyMode;
        o.learnPixels = s.learnPixels;
        o.learnArea = s.learnArea != null ? s.learnArea.copy() : null;
        return o;
    }
}
