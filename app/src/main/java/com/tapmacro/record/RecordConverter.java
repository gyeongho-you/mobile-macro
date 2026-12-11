package com.tapmacro.record;

import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.StepType;

import java.util.ArrayList;
import java.util.List;

/**
 * 녹화한 터치들을 단계 목록으로 바꾼다.
 * - 내린 위치에서 tapSlop 이상 움직이지 않았으면 탭, 넘었으면 스와이프 (시작점·끝점).
 * - 누른 시간 → 터치(스와이프) 시간, 이전 터치가 끝난 뒤 다음 터치가 시작되기까지의 간격 → 다음 단계 지연.
 *   전달 모드에서는 앱이 실제로 받은 시각(다시 보낸 제스처의 시작·끝)으로 잰다. 손가락 기준으로 재면
 *   다시 보내는 데 걸린 시간(누른 시간 + 약 0.1초)만큼 실행이 녹화보다 빨라진다.
 * - 나머지 값(반복 1회, 랜덤 등)은 툴바 세션의 기본 설정 스냅샷에서 가져온다.
 */
public final class RecordConverter {

    private RecordConverter() {
    }

    /**
     * @param recordStart 녹화 시작 시각. 첫 단계의 지연 = 첫 터치까지 걸린 시간.
     * @param tapDefaults 탭 기본 설정, swipeDefaults 스와이프 기본 설정 (복사해서 씀)
     */
    public static List<Step> convert(List<RecordedStroke> strokes, long recordStart, float tapSlopPx,
                                     StepSettings tapDefaults, StepSettings swipeDefaults) {
        List<Step> steps = new ArrayList<>();
        long prevUp = recordStart;
        long prevFingerUp = recordStart;
        for (RecordedStroke s : strokes) {
            if (s.points.isEmpty()) continue;
            boolean swipe = s.maxDistanceFromStart() > tapSlopPx;
            Step step = swipe
                    ? Step.swipe(s.startX(), s.startY(), s.endX(), s.endY(), swipeDefaults)
                    : Step.tap(s.startX(), s.startY(), tapDefaults);
            StepSettings st = step.settings;
            st.repeatCount = 1;
            // 줄을 서서 기다린 터치는 손가락 박자로 (실행할 때는 줄이 없으니 손으로 누른 박자 그대로 재현된다)
            st.delayMs = Math.max(0, s.queued ? s.downTime - prevFingerUp : s.startReference() - prevUp);
            st.durationMs = s.durationMs();
            st.normalize();
            steps.add(step);
            prevUp = s.delayReference();
            prevFingerUp = s.upTime;
        }
        return steps;
    }

    /** 변환 결과가 스와이프인지 (재전송 경로 선택용) */
    public static StepType typeOf(RecordedStroke s, float tapSlopPx) {
        return s.maxDistanceFromStart() > tapSlopPx ? StepType.SWIPE : StepType.TAP;
    }
}
