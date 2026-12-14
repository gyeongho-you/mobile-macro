package com.tapmacro.model;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

/**
 * 매크로·설정 ↔ JSON.
 * 불러올 때 빠진 필드는 기본값으로 채우고 범위 밖 값은 바로잡는다.
 * 모르는 단계 종류(더 새 버전에서 만든 파일)는 불러오기를 거부한다.
 */
public final class MacroJson {

    // 줄바꿈 없이 저장한다 (보기 좋게 저장하면 파일이 3배 커져 가져오기 상한에 걸린다)
    private static final Gson GSON = new GsonBuilder().create();

    private MacroJson() {
    }

    public static String toJson(Macro macro) {
        return GSON.toJson(macro);
    }

    /** 내보내기용 JSON: 학습 데이터를 뺀 사본 (원본은 그대로) */
    public static String toShareJson(Macro macro) {
        Macro copy = GSON.fromJson(GSON.toJson(macro), Macro.class);
        stripLearning(copy);
        return GSON.toJson(copy);
    }

    /**
     * 기대 픽셀(배운 것·직접 넣은 것)은 찍은 폰 화면의 색이라 다른 기기에서는 맞지 않는다.
     * 해상도를 맞춰도 테마·밝기·글꼴이 달라 색이 다를 수 있으므로 공유 파일에는 넣지 않는다.
     * 학습 범위와 실패했을 때 할 일은 설정이라 남기고, 검사 모드는 끈다.
     */
    public static void stripLearning(Macro macro) {
        if (macro == null) return;
        if (macro.steps != null) {
            for (Step s : macro.steps) {
                if (s == null || s.expect == null) continue;
                if (s.expect.pixels != null) s.expect.pixels.clear();
                s.expect.shots = 0;
                s.expect.oddShots = 0;
                if (s.expect.isEmpty() && s.expect.onFail == StepExpect.OnFail.RETRY) s.expect = null;
            }
        }
        if (macro.run != null) {
            macro.run.verifyMode = RunSettings.VERIFY_OFF;
            macro.run.clearLearnStats();
        }
    }

    /**
     * @param defaults 단계에 설정이 아예 없을 때 채울 값
     * @throws IllegalArgumentException 형식이 잘못됐거나 지원하지 않는 버전·단계 종류일 때
     */
    public static Macro fromJson(String json, StepSettings defaults) {
        return fromJson(json, defaults, null);
    }

    /**
     * @param runDefaults 파일에 실행 설정("run")이 없을 때 쓸 값 (옛 버전 파일). null이면 기본 생성값.
     */
    public static Macro fromJson(String json, StepSettings defaults, RunSettings runDefaults) {
        Macro macro;
        boolean hasRun;
        try {
            com.google.gson.JsonElement root = com.google.gson.JsonParser.parseString(json);
            if (root == null || root.isJsonNull()) throw new IllegalArgumentException("빈 파일");
            // 다른 앱의 JSON도 Gson은 오류 없이 빈 매크로로 읽어 버린다. 단계 목록이 없으면 거부한다.
            if (!root.isJsonObject() || !root.getAsJsonObject().has("steps")
                    || !root.getAsJsonObject().get("steps").isJsonArray()) {
                throw new IllegalArgumentException("Tap Macro 매크로 파일이 아님");
            }
            hasRun = root.getAsJsonObject().has("run");
            macro = GSON.fromJson(root, Macro.class);
        } catch (JsonParseException e) {
            throw new IllegalArgumentException("JSON 형식이 잘못됨: " + e.getMessage(), e);
        }
        if (macro == null) throw new IllegalArgumentException("빈 파일");
        if (macro.schemaVersion > Macro.SCHEMA_VERSION) {
            throw new IllegalArgumentException("더 새 버전 앱에서 만든 파일 (버전 " + macro.schemaVersion + ")");
        }
        if (macro.steps != null && macro.steps.size() > Macro.MAX_STEPS) {
            throw new IllegalArgumentException("단계가 너무 많음 (" + macro.steps.size()
                    + "개, 최대 " + Macro.MAX_STEPS + "개)");
        }
        if (macro.steps != null) {
            for (Step s : macro.steps) {
                // Gson은 모르는 enum 이름을 null로 읽는다. 조용히 탭으로 바꾸지 않고 거부한다.
                if (s != null && s.type == null) {
                    throw new IllegalArgumentException("지원하지 않는 단계 종류가 있음");
                }
            }
        }
        macro.schemaVersion = Macro.SCHEMA_VERSION;
        if (!hasRun && runDefaults != null) macro.run = runDefaults.copy();
        macro.normalize(defaults);
        return macro;
    }

    public static String settingsToJson(StepSettings settings) {
        return GSON.toJson(settings);
    }

    /** 잘못된 값이면 fallback의 복사본을 돌려준다. */
    public static StepSettings settingsFromJson(String json, StepSettings fallback) {
        if (json == null || json.isEmpty()) return fallback.copy();
        try {
            StepSettings s = GSON.fromJson(json, StepSettings.class);
            if (s == null) return fallback.copy();
            s.normalize();
            return s;
        } catch (JsonParseException e) {
            return fallback.copy();
        }
    }
}
