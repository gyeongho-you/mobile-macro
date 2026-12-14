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
    /** 학습 및 정확도 향상: 0 끔, 1 학습, 2 검사 */
    public int verifyMode = 0;
    /** 단계당 학습 점 수 (직접 넣은 점은 따로 셈) */
    public int learnPixels = StepExpect.DEFAULT_LEARN_PIXELS;
    /** 매크로 전체 학습 범위. null = 화면 전체. 단계에 부분 범위가 있으면 그 단계는 그것을 쓴다. */
    public LearnArea learnArea;

    public static final int VERIFY_OFF = 0, VERIFY_LEARN = 1, VERIFY_CHECK = 2;

    // ---- 학습 정보 (🎓 학습 창에 보임). 이 폰 화면에서 배운 기록이라 공유 파일에서는 지운다. ----
    /** 학습 기록을 적용한 횟수 */
    public int learnApplied;
    /** 마지막으로 학습을 적용한 시각 (ms, 0 = 없음) */
    public long lastLearnedAt;
    /** 마지막 검사 실행이 끝난 시각 (ms, 0 = 없음) */
    public long lastCheckAt;
    /** 마지막 검사 실행에서 기대 화면이 달라 다시 실행한 횟수 */
    public int lastCheckRetries;
    /** 마지막 검사 실행이 기대 화면이 끝내 안 나와 정지로 끝났음 */
    public boolean lastCheckFailed;

    /** 학습 정보를 비운다 (학습 초기화·화면에 맞추기·공유) */
    public void clearLearnStats() {
        learnApplied = 0;
        lastLearnedAt = 0;
        lastCheckAt = 0;
        lastCheckRetries = 0;
        lastCheckFailed = false;
    }

    public RunSettings copy() {
        RunSettings r = new RunSettings();
        r.loopCount = loopCount;
        r.timeLimitMin = timeLimitMin;
        r.dimScreen = dimScreen;
        r.batchFastTaps = batchFastTaps;
        r.verifyMode = verifyMode;
        r.learnPixels = learnPixels;
        r.learnArea = learnArea != null ? learnArea.copy() : null;
        r.learnApplied = learnApplied;
        r.lastLearnedAt = lastLearnedAt;
        r.lastCheckAt = lastCheckAt;
        r.lastCheckRetries = lastCheckRetries;
        r.lastCheckFailed = lastCheckFailed;
        return r;
    }

    /**
     * 첫 화면에서 고칠 수 있는 값만 가져온 복사본. 학습 범위는 편집기에서 정하므로 base의 것을 그대로 둔다
     * (첫 화면이 들고 있던 옛 범위로 덮어쓰지 않게).
     */
    public RunSettings withUiFrom(RunSettings ui) {
        RunSettings r = copy();
        r.loopCount = ui.loopCount;
        r.timeLimitMin = ui.timeLimitMin;
        r.dimScreen = ui.dimScreen;
        r.batchFastTaps = ui.batchFastTaps;
        r.verifyMode = ui.verifyMode;
        r.learnPixels = ui.learnPixels;
        return r;
    }

    public void normalize() {
        loopCount = Math.max(0, Math.min(999_999, loopCount));
        timeLimitMin = Math.max(0, Math.min(9_999, timeLimitMin));
        // 옛 파일에는 없어서 0으로 읽힌다
        learnArea = LearnArea.clean(learnArea);
        if (learnPixels == 0) learnPixels = StepExpect.DEFAULT_LEARN_PIXELS;
        learnPixels = Math.max(StepExpect.MIN_LEARN_PIXELS, Math.min(StepExpect.MAX_LEARN_PIXELS, learnPixels));
        if (verifyMode < VERIFY_OFF || verifyMode > VERIFY_CHECK) verifyMode = VERIFY_OFF;
        learnApplied = Math.max(0, learnApplied);
        lastLearnedAt = Math.max(0, lastLearnedAt);
        lastCheckAt = Math.max(0, lastCheckAt);
        lastCheckRetries = Math.max(0, lastCheckRetries);
    }
}
