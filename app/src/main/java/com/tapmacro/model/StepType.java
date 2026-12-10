package com.tapmacro.model;

/**
 * 단계 종류. 저장할 때는 이름(문자열)으로 저장한다.
 * 모르는 이름은 불러오기에서 거부된다 (MacroJson).
 */
public enum StepType {
    TAP,
    SWIPE,
    /** 지정 좌표의 색이 조건에 맞을 때까지 대기 (4단계) */
    WAIT_COLOR
}
