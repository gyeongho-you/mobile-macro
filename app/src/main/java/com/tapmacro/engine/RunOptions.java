package com.tapmacro.engine;

/** 구간 실행·테스트 실행 옵션. */
public class RunOptions {
    /** 시작 단계 위치 (포함) */
    public int start;
    /** 첫 바퀴만 이 단계부터 시작 ("여기부터 실행"). -1이면 start. 반복할 때는 start부터. */
    public int firstStart = -1;
    /** 끝 단계 위치 (포함). 단계 하나만 테스트하려면 start와 같게. */
    public int end;
    /** 반복 무시: 각 단계를 한 번씩만 실행 */
    public boolean ignoreRepeat;
    /** 지연 무시: 단계 전 대기와 반복 사이 대기를 모두 0으로 */
    public boolean ignoreDelay;
    /** 구간 전체 반복 횟수. 0이면 정지할 때까지 무한. */
    public int loopCount = 1;
    /** 실행 시간 제한 (ms, 일시정지한 시간은 빼고 셈). 0이면 없음. */
    public long timeLimitMs;
    /** 빠른 연타 묶음: 간격이 짧은 탭 반복을 제스처 하나에 여러 stroke로 */
    public boolean batchFastTaps;
    /** 학습 및 정확도 향상: RunSettings.VERIFY_OFF / VERIFY_LEARN / VERIFY_CHECK */
    public int verifyMode;
    /** 단계당 학습 점 수 */
    public int learnPixels = com.tapmacro.model.StepExpect.DEFAULT_LEARN_PIXELS;
    /** 매크로 전체 학습 범위 (null = 화면 전체) */
    public com.tapmacro.model.LearnArea learnArea;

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
