package com.tapmacro.editor;

import com.tapmacro.model.Step;
import com.tapmacro.model.StepType;

import java.util.ArrayList;
import java.util.List;

/**
 * 마커를 어디에 무엇으로 그릴지 정한다 (안드로이드 의존 없음, 단위 테스트 대상).
 * 계산은 편집할 때(단계·옵션이 바뀔 때)만 다시 하고, 실행 중에는 그대로 쓴다.
 */
public final class MarkerLayout {

    /** 겹쳐서 하나로 묶인 시작점 마커 */
    public static final class Group {
        /** 묶인 단계 위치들 (오름차순). 첫 번째 번호를 동그라미에 표시한다. */
        public final List<Integer> members = new ArrayList<>();
        public float x, y;
    }

    /** 마커를 눌렀을 때의 대상 */
    public static final class Hit {
        public final int index;
        /** 스와이프 끝점을 잡았는지 */
        public final boolean end;

        Hit(int index, boolean end) {
            this.index = index;
            this.end = end;
        }
    }

    private MarkerLayout() {
    }

    /**
     * 보일 단계 위치들.
     *
     * @param selected  선택한 단계 (-1이면 없음)
     * @param highlight 실행 중 지금 단계 (-1이면 없음)
     */
    public static boolean[] visible(int count, int selected, int highlight, boolean running, OverlayPrefs prefs) {
        boolean[] v = new boolean[count];
        if (running) {
            switch (prefs.runDisplay) {
                case HIDDEN:
                    return v;
                case CURRENT:
                    if (highlight >= 0 && highlight < count) v[highlight] = true;
                    return v;
                default:
                    java.util.Arrays.fill(v, true);
                    return v;
            }
        }
        if (prefs.nearSelectedOnly && selected >= 0 && selected < count) {
            for (int i = Math.max(0, selected - 2); i <= Math.min(count - 1, selected + 2); i++) v[i] = true;
            return v;
        }
        java.util.Arrays.fill(v, true);
        return v;
    }

    /**
     * 보이는 시작점들을 묶는다. groupOverlaps가 꺼져 있으면 각자 하나씩.
     * 이미 만든 묶음의 중심에서 mergeDistance 안이면 같은 묶음.
     */
    public static List<Group> group(List<Step> steps, boolean[] visible, boolean merge, float mergeDistance) {
        List<Group> groups = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            if (!visible[i]) continue;
            Step s = steps.get(i);
            Group target = null;
            if (merge) {
                for (Group g : groups) {
                    if (Math.hypot(g.x - s.x1, g.y - s.y1) <= mergeDistance) {
                        target = g;
                        break;
                    }
                }
            }
            if (target == null) {
                target = new Group();
                target.x = s.x1;
                target.y = s.y1;
                groups.add(target);
            }
            target.members.add(i);
        }
        return groups;
    }

    /**
     * 화면 좌표 (x, y)에서 잡히는 마커. 나중에 그려진(번호가 큰) 것이 위에 있으므로 뒤에서부터 찾는다.
     * 묶음은 가장 큰 번호를 잡는다.
     */
    public static Hit hitTest(List<Step> steps, boolean[] visible, List<Group> groups,
                              float x, float y, float radius) {
        float r2 = radius * radius;
        // 스와이프 끝점 먼저 (시작점과 따로 끌 수 있어야 함)
        for (int i = steps.size() - 1; i >= 0; i--) {
            if (!visible[i]) continue;
            Step s = steps.get(i);
            if (s.type == StepType.SWIPE && dist2(s.x2, s.y2, x, y) <= r2) return new Hit(i, true);
        }
        for (int g = groups.size() - 1; g >= 0; g--) {
            Group group = groups.get(g);
            if (dist2(group.x, group.y, x, y) <= r2) {
                return new Hit(group.members.get(group.members.size() - 1), false);
            }
        }
        return null;
    }

    private static float dist2(float ax, float ay, float bx, float by) {
        float dx = ax - bx, dy = ay - by;
        return dx * dx + dy * dy;
    }
}
