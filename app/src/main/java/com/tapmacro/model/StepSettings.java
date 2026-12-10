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
        if (repeatCount < 1) repeatCount = 1;
        if (repeatIntervalMs < 0) repeatIntervalMs = 0;
        if (delayMs < 0) delayMs = 0;
        if (randomDelayMs < 0) randomDelayMs = 0;
        if (durationMs < 1) durationMs = 1;
        if (randomDurationMs < 0) randomDurationMs = 0;
        if (!(randomDistancePx >= 0)) randomDistancePx = 0; // NaN도 0으로
    }
}
