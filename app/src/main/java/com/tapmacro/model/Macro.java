package com.tapmacro.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 단계 목록과, 만들 당시의 화면 정보.
 * 실행할 때 화면 크기·방향이 다르면 좌표가 어긋날 수 있으므로 함께 저장한다.
 */
public class Macro {
    public static final int SCHEMA_VERSION = 1;

    public int schemaVersion = SCHEMA_VERSION;
    public String name = "";
    /** 만들 당시 실제 화면 크기(px). 0이면 기록 없음. */
    public int screenWidth;
    public int screenHeight;
    /** 만들 당시 화면 회전 (Surface.ROTATION_0 ~ ROTATION_270) */
    public int rotation;
    public List<Step> steps = new ArrayList<>();

    /** id로 단계 위치를 찾는다. 없으면 -1. */
    public int indexOf(String stepId) {
        for (int i = 0; i < steps.size(); i++) {
            if (steps.get(i).id.equals(stepId)) return i;
        }
        return -1;
    }

    /** 불러온 데이터의 빠진 값과 범위 밖 값을 바로잡는다. */
    public void normalize(StepSettings defaults) {
        if (name == null) name = "";
        if (steps == null) steps = new ArrayList<>();
        steps.removeIf(s -> s == null);
        for (Step s : steps) s.normalize(defaults);
    }
}
