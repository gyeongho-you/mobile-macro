package com.tapmacro.model;

import java.util.UUID;

/**
 * 매크로의 한 단계. 좌표는 실제 화면 픽셀 좌표(상태바·내비게이션바 포함)이다.
 * 다른 단계를 가리킬 때는 목록 위치가 아니라 id로 참조한다 (삭제·순서 변경에도 유지).
 */
public class Step {
    public String id;
    public StepType type;
    /** 탭 위치, 스와이프 시작점, 또는 색 대기 검사 위치 */
    public float x1, y1;
    /** 스와이프 끝점 (탭·대기면 쓰지 않음) */
    public float x2, y2;
    public StepSettings settings;
    /** 색 대기 조건 (WAIT_COLOR일 때만) */
    public WaitCondition wait;
    /** 탭·스와이프: 단계를 마친 뒤 기대 화면 (학습 및 정확도 향상). 없으면 null. */
    public StepExpect expect;

    public Step() {
        // Gson용
    }

    public static Step tap(float x, float y, StepSettings defaults) {
        Step s = new Step();
        s.id = newId();
        s.type = StepType.TAP;
        s.x1 = x;
        s.y1 = y;
        s.x2 = x;
        s.y2 = y;
        s.settings = defaults.copy();
        return s;
    }

    public static Step swipe(float startX, float startY, float endX, float endY, StepSettings defaults) {
        Step s = new Step();
        s.id = newId();
        s.type = StepType.SWIPE;
        s.x1 = startX;
        s.y1 = startY;
        s.x2 = endX;
        s.y2 = endY;
        s.settings = defaults.copy();
        return s;
    }

    /** 색 대기. 단계 전 지연만 defaults에서 가져오고 반복은 쓰지 않는다. */
    public static Step waitColor(float x, float y, StepSettings defaults, WaitCondition condition) {
        Step s = tap(x, y, defaults);
        s.type = StepType.WAIT_COLOR;
        s.settings.repeatCount = 1;
        s.wait = condition.copy();
        return s;
    }

    /** 복제: 값은 같고 id만 새로 받는다. */
    public Step duplicate() {
        Step s = new Step();
        s.id = newId();
        s.type = type;
        s.x1 = x1;
        s.y1 = y1;
        s.x2 = x2;
        s.y2 = y2;
        s.settings = settings.copy();
        s.wait = wait != null ? wait.copy() : null;
        s.expect = expect != null ? expect.copy() : null;
        return s;
    }

    /** 불러온 데이터의 빠진 값과 범위 밖 값을 바로잡는다. */
    public void normalize(StepSettings defaults) {
        if (id == null || id.isEmpty()) id = newId();
        if (type == null) type = StepType.TAP;
        if (settings == null) settings = defaults.copy();
        x1 = coord(x1);
        y1 = coord(y1);
        x2 = coord(x2);
        y2 = coord(y2);
        settings.normalize();
        if (type == StepType.WAIT_COLOR) {
            if (wait == null) wait = new WaitCondition();
            wait.normalize();
        } else {
            wait = null;
        }
        if (type == StepType.WAIT_COLOR) expect = null;
        else if (expect != null) {
            expect.normalize();
            if (expect.isEmpty() && expect.onFail == StepExpect.OnFail.RETRY) expect = null;
        }
    }

    /** NaN·무한대·터무니없는 좌표를 막는다 (실제 화면 밖 값은 실행할 때 화면 안으로 맞춘다) */
    private static float coord(float v) {
        if (!Float.isFinite(v)) return 0;
        return Math.max(-100_000f, Math.min(100_000f, v));
    }

    private static String newId() {
        return UUID.randomUUID().toString();
    }
}
