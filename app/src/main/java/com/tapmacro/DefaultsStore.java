package com.tapmacro;

import android.content.Context;
import android.content.SharedPreferences;

import com.tapmacro.model.MacroJson;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.StepType;

/**
 * 새 단계에 복사할 기본 설정 (탭·스와이프 따로). 앱의 기본 설정 화면에서 바꾼다.
 * 툴바를 띄울 때 snapshot()으로 복사해 두고, 툴바가 떠 있는 동안은 그 복사본만 쓴다.
 */
public final class DefaultsStore {

    private static final String PREFS = "defaults";

    private final SharedPreferences prefs;

    public DefaultsStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public StepSettings get(StepType type) {
        return MacroJson.settingsFromJson(prefs.getString(key(type), null), builtIn(type));
    }

    public void set(StepType type, StepSettings settings) {
        StepSettings copy = settings.copy();
        copy.normalize();
        prefs.edit().putString(key(type), MacroJson.settingsToJson(copy)).apply();
    }

    /** 툴바 세션용 스냅샷: 이후 기본 설정을 바꿔도 이 값은 그대로다. */
    public Snapshot snapshot() {
        return new Snapshot(get(StepType.TAP), get(StepType.SWIPE));
    }

    /** 처음 설치했을 때의 기본값 */
    public static StepSettings builtIn(StepType type) {
        StepSettings s = new StepSettings();
        if (type == StepType.SWIPE) {
            s.durationMs = 300;
        }
        return s;
    }

    private static String key(StepType type) {
        return type.name().toLowerCase();
    }

    public static final class Snapshot {
        private final StepSettings tap;
        private final StepSettings swipe;

        Snapshot(StepSettings tap, StepSettings swipe) {
            this.tap = tap;
            this.swipe = swipe;
        }

        /** 새 단계에 넣을 설정 (호출할 때마다 새 복사본) */
        public StepSettings forNewStep(StepType type) {
            return (type == StepType.SWIPE ? swipe : tap).copy();
        }
    }
}
