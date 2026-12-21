package com.tapmacro.engine;

/**
 * 화면의 지정 좌표 색을 읽는다. 검사할 때만 화면을 한 장 받아 필요한 점만 읽는다.
 * 앱에서는 Android 11+ takeScreenshot, 7~10은 MediaProjection.
 */
public interface ScreenProbe {

    interface Callback {
        /** xs·ys 순서대로 0xAARRGGBB */
        void onColors(int[] argb);

        /**
         * @param fatal true면 다시 시도해도 안 됨 (권한 없음 등) → 실행을 끝낸다.
         *              false면 이번만 실패 (호출 간격이 너무 짧음 등) → 다음 검사 때 다시.
         */
        void onError(String reason, boolean fatal);
    }

    /** 결과는 Scheduler와 같은 스레드(메인)로 알려준다. */
    void sample(int[] xs, int[] ys, Callback callback);

    /** 곧 sample을 부른다는 알림 (녹화는 이때 화면 받기를 미리 붙인다). 기본은 아무것도 안 함. */
    default void warmUp() {
    }

    /** 검사 간격: 처음 30초 333ms → 5분까지 1초 → 이후 2.5초 */
    static long pollInterval(long waitedMs) {
        if (waitedMs < 30_000) return 333;
        if (waitedMs < 300_000) return 1_000;
        return 2_500;
    }
}
