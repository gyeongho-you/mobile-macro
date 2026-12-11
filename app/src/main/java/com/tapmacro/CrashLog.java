package com.tapmacro;

import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 앱이 튕기면 오류 내용을 파일에 남기고, 다음에 앱을 열 때 보여 준다.
 * (기기 로그를 볼 수 없어도 원인을 알 수 있게)
 */
public final class CrashLog {

    private static final String FILE = "crash.txt";
    private static boolean installed;

    private CrashLog() {
    }

    /** 앱 프로세스에서 한 번만 설치 (서비스·첫 화면 어느 쪽이 먼저 떠도 됨) */
    public static synchronized void install(Context context) {
        if (installed) return;
        installed = true;
        Context app = context.getApplicationContext();
        Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                write(app, t, e);
            } catch (Throwable ignored) {
                // 기록에 실패해도 원래 처리는 그대로
            }
            if (prev != null) prev.uncaughtException(t, e);
        });
    }

    private static void write(Context app, Thread t, Throwable e) throws Exception {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        pw.println(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()));
        String version = "?";
        try {
            version = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName;
        } catch (Exception ignored) {
            // 버전을 몰라도 기록
        }
        pw.println("앱 " + version + " · Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ") · "
                + Build.MANUFACTURER + " " + Build.MODEL);
        pw.println("스레드: " + t.getName());
        e.printStackTrace(pw);
        pw.flush();
        try (FileOutputStream out = new FileOutputStream(new File(app.getFilesDir(), FILE))) {
            out.write(sw.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    /** 남은 오류 기록 (없으면 null) */
    public static String read(Context context) {
        File f = new File(context.getFilesDir(), FILE);
        if (!f.exists()) return null;
        try {
            byte[] buf = new byte[(int) Math.min(f.length(), 256 * 1024)];
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                int n = 0, r;
                while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
                return new String(buf, 0, n, StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            return null;
        }
    }

    public static void clear(Context context) {
        //noinspection ResultOfMethodCallIgnored
        new File(context.getFilesDir(), FILE).delete();
    }
}
