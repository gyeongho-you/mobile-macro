package com.tapmacro;

import android.content.Context;
import android.net.Uri;
import android.text.format.DateFormat;

import com.tapmacro.model.Macro;
import com.tapmacro.model.MacroJson;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;

/** 파일 가져오기·내보내기와 시각 표시 도우미 */
public final class MacroFiles {

    /** 가져올 파일 크기 상한 */
    public static final int MAX_IMPORT_BYTES = 5_000_000;

    private MacroFiles() {
    }

    /** 문서 내용을 읽는다 (상한을 넘으면 IOException). 메인 스레드에서 부르지 않는다. */
    public static String readText(Context c, Uri uri) throws IOException {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("열 수 없음");
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) > 0) {
                buf.write(chunk, 0, n);
                if (buf.size() > MAX_IMPORT_BYTES) throw new IOException("파일이 너무 큼");
            }
            return buf.toString("UTF-8");
        }
    }

    public static void write(Context c, Uri uri, Macro macro) throws IOException {
        try (OutputStream out = c.getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IOException("열 수 없음");
            out.write(MacroJson.toShareJson(macro).getBytes(StandardCharsets.UTF_8)); // 학습 데이터는 빼고
        }
    }

    /** 내보낼 파일 이름 (파일 이름에 못 쓰는 글자는 _) */
    public static String fileName(String name) {
        String base = name == null || name.trim().isEmpty() ? "tap-macro" : name.trim();
        return base.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_") + ".json";
    }

    /** 문서 이름에서 .json을 뗀 것 (가져온 매크로 이름용) */
    public static String baseName(String displayName) {
        if (displayName == null) return "";
        String s = displayName.trim();
        if (s.toLowerCase().endsWith(".json")) s = s.substring(0, s.length() - 5);
        return s.length() > MacroDialogs.NAME_MAX ? s.substring(0, MacroDialogs.NAME_MAX) : s;
    }

    /** 오늘 14:02 / 어제 21:40 / 12월 3일 */
    public static String when(Context c, long millis) {
        Calendar now = Calendar.getInstance();
        Calendar t = Calendar.getInstance();
        t.setTimeInMillis(millis);
        String hm = DateFormat.format("HH:mm", t).toString();
        if (sameDay(now, t)) return c.getString(R.string.time_today, hm);
        now.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(now, t)) return c.getString(R.string.time_yesterday, hm);
        return DateFormat.format("M월 d일", t).toString();
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }
}
