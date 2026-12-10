package com.tapmacro.model;

/**
 * 단계 하나의 타이밍·랜덤 설정. 새 단계를 만들 때 기본 설정을 그대로 복사해 쓴다
 * (기본 설정을 나중에 바꿔도 이미 만든 단계는 그대로).
 *
 * 값의 뜻 (모든 시간은 ms, 0은 진짜 0):
 * - repeatCount: 이 단계를 몇 번 실행할지. 최소 1.
 * - repeatIntervalMs: 한 번 실행이 끝난 뒤(제스처 완료 시점) 다음 반복을 시작하기까지의 대기.
 * - delayMs: 이 단계의 첫 실행 전에 기다리는 시간 (앞 단계가 끝난 시점부터).
 * - randomDelayMs: 이 단계의 모든 대기(delay, 반복 간격)에 [0, randomDelayMs] 범위의 값을 더한다.
 * - durationMs: 손가락을 누르고 있는 시간(탭) 또는 스와이프에 걸리는 시간. 최소 1.
 * - randomDurationMs: durationMs에 [0, randomDurationMs] 범위의 값을 더한다.
 * - randomDistancePx: 좌표를 반지름 randomDistancePx 원 안에서 균일하게 옮긴다.
 *   스와이프는 시작점과 끝점을 같은 만큼 옮긴다.
 */
public class StepSettings {
    public int repeatCount = 1;
    public long repeatIntervalMs = 100;
    public long delayMs = 100;
    public long randomDelayMs = 0;
    public long durationMs = 50;
    public long randomDurationMs = 0;
    public float randomDistancePx = 0;

    public StepSettings copy() {
        StepSettings s = new StepSettings();
        s.repeatCount = repeatCount;
        s.repeatIntervalMs = repeatIntervalMs;
        s.delayMs = delayMs;
        s.randomDelayMs = randomDelayMs;
        s.durationMs = durationMs;
        s.randomDurationMs = randomDurationMs;
        s.randomDistancePx = randomDistancePx;
        return s;
    }

    /** 범위를 벗어난 값을 바로잡는다 (불러온 JSON이나 사용자 입력에 대비). */
    public void normalize() {
        // 상한은 입력 칸(SettingsForm)과 같다. 큰 값이 시간 계산에서 넘치지 않게 한다.
        repeatCount = (int) clamp(repeatCount, 1, MAX_REPEAT);
        repeatIntervalMs = clamp(repeatIntervalMs, 0, MAX_WAIT_MS);
        delayMs = clamp(delayMs, 0, MAX_WAIT_MS);
        randomDelayMs = clamp(randomDelayMs, 0, MAX_WAIT_MS);
        durationMs = clamp(durationMs, 1, MAX_DURATION_MS);
        randomDurationMs = clamp(randomDurationMs, 0, MAX_DURATION_MS);
        if (!(randomDistancePx >= 0)) randomDistancePx = 0; // NaN도 0으로
        if (randomDistancePx > MAX_DISTANCE_PX) randomDistancePx = MAX_DISTANCE_PX;
    }

    public static final int MAX_REPEAT = 999_999;
    public static final long MAX_WAIT_MS = 3_600_000;
    public static final long MAX_DURATION_MS = 60_000;
    public static final float MAX_DISTANCE_PX = 2_000;

    private static long clamp(long v, long min, long max) {
        return Math.max(min, Math.min(max, v));
    }
}
