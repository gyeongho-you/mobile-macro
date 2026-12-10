package com.tapmacro.record;

import static org.junit.Assert.assertEquals;

import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.StepType;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class RecordTest {

    private static RecordedStroke stroke(long down, long up, float... xy) {
        RecordedStroke s = new RecordedStroke();
        for (int i = 0; i < xy.length; i += 2) s.points.add(new float[]{xy[i], xy[i + 1]});
        s.downTime = down;
        s.upTime = up;
        return s;
    }

    @Test
    public void smallMovementIsTapLargeIsSwipe() {
        StepSettings tap = new StepSettings();
        tap.randomDistancePx = 7;
        StepSettings swipe = new StepSettings();
        List<RecordedStroke> strokes = Arrays.asList(
                stroke(1_000, 1_080, 100, 100, 103, 102),           // 탭
                stroke(1_500, 1_900, 100, 500, 120, 400, 140, 300)); // 스와이프
        List<Step> steps = RecordConverter.convert(strokes, 200, 10, tap, swipe);

        assertEquals(2, steps.size());
        Step a = steps.get(0);
        assertEquals(StepType.TAP, a.type);
        assertEquals(100, a.x1, 0);
        assertEquals(800, a.settings.delayMs);      // 녹화 시작부터 첫 터치까지
        assertEquals(80, a.settings.durationMs);
        assertEquals(1, a.settings.repeatCount);
        assertEquals(7, a.settings.randomDistancePx, 0); // 나머지는 기본 설정에서

        Step b = steps.get(1);
        assertEquals(StepType.SWIPE, b.type);
        assertEquals(140, b.x2, 0);
        assertEquals(300, b.y2, 0);
        assertEquals(420, b.settings.delayMs);      // 앞 터치를 뗀 뒤부터
        assertEquals(400, b.settings.durationMs);
    }

    @Test
    public void simplifierKeepsCornersAndDropsNoise() {
        List<float[]> pts = new ArrayList<>();
        for (int i = 0; i <= 10; i++) pts.add(new float[]{i * 10, (i % 2) * 0.5f}); // 거의 직선
        for (int i = 1; i <= 10; i++) pts.add(new float[]{100, i * 10});           // 꺾임
        List<float[]> out = PathSimplifier.simplify(pts, 2);
        assertEquals(3, out.size());
        assertEquals(100, out.get(1)[0], 0.01);
        assertEquals(0, out.get(1)[1], 1);
    }

    @Test
    public void simplifierKeepsShortPaths() {
        List<float[]> two = Arrays.asList(new float[]{0, 0}, new float[]{5, 5});
        assertEquals(2, PathSimplifier.simplify(two, 2).size());
    }
}
