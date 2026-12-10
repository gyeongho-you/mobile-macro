package com.tapmacro.engine;

/**
 * 시간 예약. 앱에서는 메인 Looper의 Handler로, 테스트에서는 가짜 시계로 구현한다.
 * 모든 호출과 실행은 같은 스레드(메인 스레드)에서 일어난다고 가정한다.
 */
public interface Scheduler {
    /** 지금 시각 (ms, 단조 증가) */
    long now();

    /** 실행 시간 제한용 시각. 기기가 잠들어 있던 시간도 포함 (앱: SystemClock.elapsedRealtime). */
    default long elapsedRealtime() {
        return now();
    }

    /** delayMs 뒤에 task를 실행한다. */
    void post(Runnable task, long delayMs);

    /** post로 예약한 것 중 아직 실행되지 않은 것을 모두 취소한다. */
    void cancelAll();
}
