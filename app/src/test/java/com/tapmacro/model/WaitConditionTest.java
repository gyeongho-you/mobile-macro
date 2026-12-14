package com.tapmacro.model;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WaitConditionTest {

    private static final int RED = 0xFFFF0000, GREEN = 0xFF00FF00, BLUE = 0xFF0000FF;

    /** 1번: 빨강이면, 2번: 초록이면, 3번: 파랑이 아니면 */
    private static WaitCondition three(boolean any) {
        WaitCondition c = new WaitCondition();
        c.color = 0xFF0000;
        c.tolerance = 10;
        c.points.add(new WaitPoint(1, 1, 0x00FF00, true));
        c.points.add(new WaitPoint(2, 2, 0x0000FF, false));
        c.any = any;
        return c;
    }

    @Test
    public void allNeedsEveryPoint() {
        WaitCondition c = three(false);
        assertTrue(c.satisfiedBy(new int[]{RED, GREEN, RED}));
        assertFalse(c.satisfiedBy(new int[]{RED, GREEN, BLUE})); // 3번이 파랑
        assertFalse(c.satisfiedBy(new int[]{GREEN, GREEN, RED})); // 1번이 빨강 아님
    }

    @Test
    public void anyNeedsOnePoint() {
        WaitCondition c = three(true);
        assertTrue(c.satisfiedBy(new int[]{BLUE, BLUE, RED})); // 3번만 맞음
        assertTrue(c.satisfiedBy(new int[]{RED, BLUE, BLUE})); // 1번만 맞음
        assertFalse(c.satisfiedBy(new int[]{BLUE, BLUE, BLUE})); // 아무것도 안 맞음
    }

    @Test
    public void missingReadsCountAsNotMatched() {
        assertFalse(three(false).satisfiedBy(new int[]{RED}));
        assertTrue(three(true).satisfiedBy(new int[]{RED}));
        assertFalse(three(true).satisfiedBy(new int[]{}));
    }

    @Test
    public void singlePointStillWorksAsBefore() {
        WaitCondition c = new WaitCondition();
        c.color = 0xFF0000;
        c.tolerance = 10;
        assertTrue(c.satisfiedBy(new int[]{0xFFF50505}));
        assertTrue(c.satisfiedBy(0xFFF50505));
        c.appear = false;
        assertFalse(c.satisfiedBy(new int[]{RED}));
    }
}
