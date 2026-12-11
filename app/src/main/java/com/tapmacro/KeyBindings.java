package com.tapmacro;

import android.content.Context;
import android.view.KeyEvent;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 실행 중 하드웨어 키 동작 (볼륨 키, 블루투스 리모컨·이어폰 버튼, 외장 키보드).
 * 실행 중일 때만 가로채고, 그 외에는 키가 평소대로 동작한다.
 * 전원·홈·최근 앱·제스처 내비게이션은 접근성 서비스로 받을 수 없다.
 */
public final class KeyBindings {

    public enum Action {
        /** 정지 */
        STOP,
        /** 일시정지 ↔ 이어하기 */
        PAUSE,
        /** 가로채지 않음 (키가 평소대로) */
        NONE
    }

    private static final String PREFS = "keys";
    private static final String KEY = "bindings";
    static final String DEFAULT = KeyEvent.KEYCODE_VOLUME_UP + ":STOP," + KeyEvent.KEYCODE_VOLUME_DOWN + ":STOP";

    /** 키 코드 → 동작 (등록한 순서) */
    public final Map<Integer, Action> map = new LinkedHashMap<>();

    public static KeyBindings load(Context c) {
        return parse(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, DEFAULT));
    }

    public void save(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, join()).apply();
    }

    /** 잘못된 조각은 건너뛴다 */
    static KeyBindings parse(String s) {
        KeyBindings b = new KeyBindings();
        if (s == null) return b;
        for (String part : s.split(",")) {
            String[] kv = part.trim().split(":");
            if (kv.length != 2) continue;
            try {
                int code = Integer.parseInt(kv[0].trim());
                if (code <= 0) continue;
                b.map.put(code, Action.valueOf(kv[1].trim()));
            } catch (IllegalArgumentException ignored) {
                // 숫자가 아니거나 모르는 동작
            }
        }
        return b;
    }

    String join() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, Action> e : map.entrySet()) {
            if (sb.length() > 0) sb.append(',');
            sb.append(e.getKey()).append(':').append(e.getValue().name());
        }
        return sb.toString();
    }

    /** 이 키의 동작. 등록 안 된 키는 NONE. */
    public Action actionFor(int keyCode) {
        Action a = map.get(keyCode);
        return a == null ? Action.NONE : a;
    }

    /** 등록할 수 없는 키 (시스템이 쓰거나 앱 화면 조작에 필요한 키) */
    public static boolean isReserved(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_HOME:
            case KeyEvent.KEYCODE_APP_SWITCH:
            case KeyEvent.KEYCODE_POWER:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_UNKNOWN:
                return true;
            default:
                return false;
        }
    }

    /** 보여 줄 이름 */
    public static String label(Context c, int keyCode) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) return c.getString(R.string.key_volume_up);
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) return c.getString(R.string.key_volume_down);
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || keyCode == KeyEvent.KEYCODE_HEADSETHOOK) {
            return c.getString(R.string.key_media_button);
        }
        String s = KeyEvent.keyCodeToString(keyCode);
        return s.startsWith("KEYCODE_") ? s.substring(8) : s;
    }
}
