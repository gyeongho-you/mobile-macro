package com.tapmacro.engine;

/** 구간 실행·테스트 실행 옵션. */
public class RunOptions {
    /** 시작 단계 위치 (포함) */
    public int start;
    /** 끝 단계 위치 (포함). 단계 하나만 테스트하려면 start와 같게. */
    public int end;
    /** 반복 무시: 각 단계를 한 번씩만 실행 */
    public boolean ignoreRepeat;
    /** 지연 무시: 단계 전 대기와 반복 사이 대기를 모두 0으로 */
    public boolean ignoreDelay;

    public static RunOptions all(int stepCount) {
        RunOptions o = new RunOptions();
        o.start = 0;
        o.end = stepCount - 1;
        return o;
    }

    /** 단계 하나만 테스트 = run(i, i) */
    public static RunOptions single(int index, boolean ignoreRepeat, boolean ignoreDelay) {
        RunOptions o = new RunOptions();
        o.start = index;
        o.end = index;
        o.ignoreRepeat = ignoreRepeat;
        o.ignoreDelay = ignoreDelay;
        return o;
    }
}
