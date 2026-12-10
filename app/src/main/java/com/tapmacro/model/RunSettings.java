package com.tapmacro.model;

/**
 * 매크로 하나의 실행 설정 (첫 화면 "실행 설정" 카드). 매크로와 함께 저장·내보내기된다.
 * 새 매크로는 기본 설정 화면의 값을 복사해 시작한다.
 */
public class RunSettings {
    /** 전체 반복 횟수, 0 = 정지할 때까지 */
    public int loopCount = 1;
    /** 시간 제한(분), 0 = 없음 */
    public int timeLimitMin = 0;
    /** 실행 중 화면 밝기 최저 */
    public boolean dimScreen = false;
    /** 빠른 연타 묶음 */
    public boolean batchFastTaps = false;

    public RunSettings copy() {
        RunSettings r = new RunSettings();
        r.loopCount = loopCount;
        r.timeLimitMin = timeLimitMin;
        r.dimScreen = dimScreen;
        r.batchFastTaps = batchFastTaps;
        return r;
    }

    public void normalize() {
        loopCount = Math.max(0, Math.min(999_999, loopCount));
        timeLimitMin = Math.max(0, Math.min(9_999, timeLimitMin));
    }
}
