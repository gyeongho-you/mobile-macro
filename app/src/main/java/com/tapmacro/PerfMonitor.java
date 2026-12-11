package com.tapmacro;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;

import java.util.Locale;

/**
 * 성능 기록 (로그 화면에서 켬). 켜 둔 채 매크로를 실행하면 1분마다, 그리고 끝날 때 실행 로그에 한 줄씩 남긴다.
 * adb 없이 앱이 스스로 읽을 수 있는 값만 쓴다:
 * - 이 앱의 CPU 시간 (Process.getElapsedCpuTime), GC 횟수 (art.gc.gc-count), Java·네이티브 메모리
 * - 배터리 %, 온도, 순간 전류 (BatteryManager, 기기에 따라 전류는 없음), 발열 단계 (Android 10+)
 * - 색 검사 1회 비용: 화면 받기(요청→결과)와 복사 시간, 복사 크기
 * 꺼져 있으면 타이머도 돌지 않고 기록 함수는 바로 돌아간다 (평소 배터리 영향 없음).
 */
public final class PerfMonitor {

    private static final String PREFS = "perf";
    private static final long TICK_MS = 60_000;

    private static PerfMonitor instance;

    public static synchronized PerfMonitor get(Context c) {
        if (instance == null) instance = new PerfMonitor(c.getApplicationContext());
        return instance;
    }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    /**
     * 성능 줄은 실행 로그와 따로 보관한다. 빠른 연타에서는 실행 로그 1000줄이 몇 초 만에 밀려나기 때문.
     * 1분에 한 줄이라 300줄이면 5시간 분량.
     */
    private static final int MAX_LINES = 300;
    private final java.util.ArrayDeque<String> lines = new java.util.ArrayDeque<>();
    private final java.text.SimpleDateFormat time =
            new java.text.SimpleDateFormat("MM-dd HH:mm:ss", Locale.US);

    private void log(String line) {
        RunLog.INSTANCE.add(line);
        if (lines.size() == MAX_LINES) lines.removeFirst();
        lines.addLast(time.format(new java.util.Date()) + "  " + line);
    }

    /** 성능 기록 줄 전체 (로그 화면·저장 파일 맨 앞) */
    public String dump() {
        StringBuilder sb = new StringBuilder();
        for (String l : lines) sb.append(l).append('\n');
        return sb.toString();
    }

    public void clear() {
        lines.clear();
    }
    private boolean enabled;
    private boolean active;

    // 실행 시작 시점
    private Snapshot start;
    // 지난 기록 시점 (1분 구간 계산용)
    private Snapshot last;

    // 색 검사 통계 (구간·전체)
    private final Stats lap = new Stats();
    private final Stats total = new Stats();

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!active) return;
            Snapshot now = Snapshot.take(context);
            log("[성능] 최근 1분: " + describe(last, now, lap));
            last = now;
            lap.reset();
            main.postDelayed(this, TICK_MS);
        }
    };

    private PerfMonitor(Context context) {
        this.context = context;
        enabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", false);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean on) {
        enabled = on;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", on).apply();
        if (!on) stop(null);
    }

    /** 실행이 시작될 때 (서비스가 부름) */
    public void start() {
        if (!enabled || active) return;
        active = true;
        start = last = Snapshot.take(context);
        lap.reset();
        total.reset();
        log("[성능] 기록 시작: " + start.state());
        main.postDelayed(tick, TICK_MS);
    }

    /** 실행이 끝날 때. reason은 로그에 그대로 붙인다. */
    public void stop(String reason) {
        if (!active) return;
        active = false;
        main.removeCallbacks(tick);
        Snapshot now = Snapshot.take(context);
        log("[성능] 전체 요약" + (reason != null ? " (" + reason + ")" : "") + ": "
                + describe(start, now, total));
        start = last = null;
    }

    /**
     * 색 검사 한 번의 비용. 메인 스레드에서만 부른다.
     *
     * @param captureMs 화면을 요청해서 결과를 받을 때까지
     * @param copyMs    받은 화면을 읽을 수 있게 복사하는 데 걸린 시간 (복사가 없으면 0)
     * @param copyBytes 복사한 크기
     */
    public void recordProbe(double captureMs, double copyMs, long copyBytes) {
        if (!active) return;
        lap.add(captureMs, copyMs, copyBytes);
        total.add(captureMs, copyMs, copyBytes);
    }

    public boolean isActive() {
        return active;
    }

    private int lastTargets = -1;
    private long lastTargetsLogAt;

    /**
     * 편집기 "둘 다 누르기"의 작은 터치 창을 놓은 비용. 기록이 켜져 있을 때만,
     * 개수가 50개 단위로 바뀌거나 16ms 넘게 걸렸을 때 (2초에 한 번까지) 남긴다.
     */
    public void recordTouchTargets(int count, double ms) {
        if (!enabled) return;
        long now = android.os.SystemClock.uptimeMillis();
        boolean bucketChanged = lastTargets < 0 || count / 50 != lastTargets / 50;
        if ((bucketChanged || ms > 16) && now - lastTargetsLogAt >= 2000) {
            lastTargetsLogAt = now;
            lastTargets = count;
            log(String.format(Locale.US, "[성능] 터치 창 %d개, 놓는 데 %.1fms", count, ms));
        }
    }

    private static String describe(Snapshot a, Snapshot b, Stats s) {
        long wall = Math.max(1, b.wallMs - a.wallMs);
        double cpu = 100.0 * (b.cpuMs - a.cpuMs) / wall;
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US, "%d초 · CPU %.1f%% · GC %d회", wall / 1000, cpu, b.gcCount - a.gcCount));
        sb.append(String.format(Locale.US, " · 메모리 Java %.1fMB 네이티브 %.1fMB", b.javaMb, b.nativeMb));
        sb.append(" · 배터리 ").append(b.batteryPct).append('%');
        if (a.batteryPct >= 0 && b.batteryPct >= 0) sb.append(String.format(Locale.US, "(%+d)", b.batteryPct - a.batteryPct));
        if (b.tempC > -100) sb.append(String.format(Locale.US, " %.1f℃(%+.1f)", b.tempC, b.tempC - a.tempC));
        if (b.currentMa != Integer.MIN_VALUE) sb.append(" · 전류 ").append(b.currentMa).append("mA");
        if (b.thermal >= 0) sb.append(" · 발열 ").append(b.thermal);
        if (s.count > 0) {
            sb.append(String.format(Locale.US, " · 색 검사 %d회 받기 평균 %.1fms(최대 %.0f) 복사 평균 %.1fms(최대 %.0f) %.1fMB/회",
                    s.count, s.captureSum / s.count, s.captureMax, s.copySum / s.count, s.copyMax,
                    s.bytesSum / (double) s.count / (1024 * 1024)));
        }
        return sb.toString();
    }

    private static final class Stats {
        int count;
        double captureSum, captureMax, copySum, copyMax;
        long bytesSum;

        void add(double capture, double copy, long bytes) {
            count++;
            captureSum += capture;
            captureMax = Math.max(captureMax, capture);
            copySum += copy;
            copyMax = Math.max(copyMax, copy);
            bytesSum += bytes;
        }

        void reset() {
            count = 0;
            captureSum = captureMax = copySum = copyMax = 0;
            bytesSum = 0;
        }
    }

    /** 한 시점의 값 */
    private static final class Snapshot {
        long wallMs, cpuMs, gcCount;
        double javaMb, nativeMb;
        int batteryPct = -1, currentMa = Integer.MIN_VALUE, thermal = -1;
        double tempC = -999;

        static Snapshot take(Context c) {
            Snapshot s = new Snapshot();
            s.wallMs = SystemClock.elapsedRealtime();
            s.cpuMs = Process.getElapsedCpuTime();
            try {
                s.gcCount = Long.parseLong(Debug.getRuntimeStat("art.gc.gc-count"));
            } catch (RuntimeException e) {
                s.gcCount = 0;
            }
            Runtime rt = Runtime.getRuntime();
            s.javaMb = (rt.totalMemory() - rt.freeMemory()) / (1024.0 * 1024);
            s.nativeMb = Debug.getNativeHeapAllocatedSize() / (1024.0 * 1024);
            // 배터리 상태는 고정 방송(sticky)이라 리시버 없이 한 번 읽기만 한다
            Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                if (level >= 0 && scale > 0) s.batteryPct = Math.round(100f * level / scale);
                int t = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
                if (t != Integer.MIN_VALUE) s.tempC = t / 10.0;
            }
            BatteryManager bm = (BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
            if (bm != null) {
                int ua = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                // 지원하지 않는 기기는 0 또는 MIN_VALUE. 단위는 마이크로암페어 (부호는 기기마다 다름)
                if (ua != 0 && ua != Integer.MIN_VALUE) s.currentMa = ua / 1000;
            }
            if (Build.VERSION.SDK_INT >= 29) {
                PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
                if (pm != null) s.thermal = pm.getCurrentThermalStatus();
            }
            return s;
        }

        String state() {
            return String.format(Locale.US, "배터리 %d%% %.1f℃ · 발열 %d · 메모리 Java %.1fMB 네이티브 %.1fMB · Android %d",
                    batteryPct, tempC, thermal, javaMb, nativeMb, Build.VERSION.SDK_INT);
        }
    }
}
