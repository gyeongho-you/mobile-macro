package com.tapmacro.loadtest;

/** 측정값을 표준 출력으로 남긴다 (Gradle 테스트 결과 XML의 system-out에 들어감). */
final class Report {
    private Report() {
    }

    /** 현재 스레드가 지금까지 할당한 바이트 (HotSpot). android.jar로 컴파일하므로 리플렉션으로 부른다. 못 쓰면 -1. */
    static long allocatedBytes() {
        try {
            Object bean = Class.forName("java.lang.management.ManagementFactory")
                    .getMethod("getThreadMXBean").invoke(null);
            Class<?> c = Class.forName("com.sun.management.ThreadMXBean");
            return (long) c.getMethod("getThreadAllocatedBytes", long.class)
                    .invoke(bean, Thread.currentThread().getId());
        } catch (Exception e) {
            return -1;
        }
    }

    static void line(String test, String fmt, Object... args) {
        System.out.println("[LOAD] " + test + ": " + String.format(java.util.Locale.US, fmt, args));
    }

    static void finding(String test, String fmt, Object... args) {
        System.out.println("[FINDING] " + test + ": " + String.format(java.util.Locale.US, fmt, args));
    }
}
