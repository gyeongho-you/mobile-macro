package com.tapmacro;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/**
 * 실행 로그: 최근 MAX_LINES줄만 메모리에 고정 크기로 보관한다 (오래된 줄부터 버림).
 * 화면에서 보거나 파일로 내보낼 때만 문자열로 만든다.
 */
public final class RunLog {

    /** 앱 전체에서 하나 (서비스가 쓰고 로그 화면이 읽음) */
    public static final RunLog INSTANCE = new RunLog();

    public static final int MAX_LINES = 1000;

    private final ArrayDeque<String> lines = new ArrayDeque<>(MAX_LINES);
    private final SimpleDateFormat time = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);

    public synchronized void add(String message) {
        if (lines.size() == MAX_LINES) lines.removeFirst();
        lines.addLast(time.format(new Date()) + "  " + message);
    }

    public synchronized void clear() {
        lines.clear();
    }

    public synchronized int size() {
        return lines.size();
    }

    public synchronized String dump() {
        StringBuilder sb = new StringBuilder(lines.size() * 48);
        for (String l : lines) sb.append(l).append('\n');
        return sb.toString();
    }
}
