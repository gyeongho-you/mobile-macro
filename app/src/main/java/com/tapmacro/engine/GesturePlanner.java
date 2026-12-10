package com.tapmacro.engine;

import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.StepType;

import java.util.Random;

/** 단계 설정에 랜덤 값을 적용해 실제 제스처와 대기 시간을 정한다. */
public final class GesturePlanner {

    /** GestureDescription.getMaxGestureDuration() 값 (API 24 이후 60초로 고정) */
    public static final long MAX_GESTURE_DURATION_MS = 60_000;

    private final Random random;

    public GesturePlanner(Random random) {
        this.random = random;
    }

    /**
     * @param screenWidth  실제 화면 너비(px). 좌표를 [0, width-1]로 제한하는 데 쓴다.
     * @param screenHeight 실제 화면 높이(px)
     */
    public PlannedGesture plan(Step step, int screenWidth, int screenHeight) {
        StepSettings s = step.settings;

        float dx = 0, dy = 0;
        if (s.randomDistancePx > 0) {
            // 원 안에서 균일하게: 반지름에 sqrt를 씌워야 가운데로 몰리지 않는다
            double r = s.randomDistancePx * Math.sqrt(random.nextDouble());
            double theta = 2 * Math.PI * random.nextDouble();
            dx = (float) (r * Math.cos(theta));
            dy = (float) (r * Math.sin(theta));
        }

        long duration = s.durationMs + randomUpTo(s.randomDurationMs);
        duration = clamp(duration, 1, MAX_GESTURE_DURATION_MS);

        float maxX = Math.max(0, screenWidth - 1);
        float maxY = Math.max(0, screenHeight - 1);
        boolean swipe = step.type == StepType.SWIPE;
        float x1 = clamp(step.x1 + dx, 0, maxX);
        float y1 = clamp(step.y1 + dy, 0, maxY);
        float x2 = swipe ? clamp(step.x2 + dx, 0, maxX) : x1;
        float y2 = swipe ? clamp(step.y2 + dy, 0, maxY) : y1;
        return new PlannedGesture(swipe, x1, y1, x2, y2, duration);
    }

    /** 단계 첫 실행 전 대기 */
    public long delayBefore(Step step) {
        return step.settings.delayMs + randomUpTo(step.settings.randomDelayMs);
    }

    /** 반복 사이 대기 */
    public long repeatInterval(Step step) {
        return step.settings.repeatIntervalMs + randomUpTo(step.settings.randomDelayMs);
    }

    /** [0, max] 범위의 균일한 정수. max가 0 이하면 0. */
    long randomUpTo(long max) {
        if (max <= 0) return 0;
        // nextDouble()은 1을 포함하지 않으므로 max+1을 곱해 max까지 나오게 한다
        return Math.min(max, (long) (random.nextDouble() * (max + 1)));
    }

    static long clamp(long v, long min, long max) {
        return Math.max(min, Math.min(max, v));
    }

    static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
