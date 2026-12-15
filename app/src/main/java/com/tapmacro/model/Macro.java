package com.tapmacro.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 단계 목록과, 만들 당시의 화면 정보.
 * 실행할 때 화면 크기·방향이 다르면 좌표가 어긋날 수 있으므로 함께 저장한다.
 */
public class Macro {
    public static final int SCHEMA_VERSION = 1;
    /** 한 매크로의 단계 수 상한 (마커 그리기·저장이 폰을 멈추지 않는 범위) */
    public static final int MAX_STEPS = 2000;

    public int schemaVersion = SCHEMA_VERSION;
    public String name = "";
    /** 만들 당시 실제 화면 크기(px). 0이면 기록 없음. */
    public int screenWidth;
    public int screenHeight;
    /** 만들 당시 화면 회전 (Surface.ROTATION_0 ~ ROTATION_270) */
    public int rotation;
    public List<Step> steps = new ArrayList<>();
    /** 실행 설정 (전체 반복·시간 제한 등). 옛 파일에는 없을 수 있다. */
    public RunSettings run = new RunSettings();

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
        if (run == null) run = new RunSettings();
        run.normalize();
        steps.removeIf(s -> s == null);
        // 같은 id가 여러 번 나오면 (손으로 고친 파일 등) 뒤의 것에 새 id를 준다: 이동·학습이 한 단계만 가리키게
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Step s : steps) {
            s.normalize(defaults);
            if (!seen.add(s.id)) {
                s.id = Step.newId();
                seen.add(s.id);
            }
        }
    }
}
