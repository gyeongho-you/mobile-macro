package com.tapmacro.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.TreeSet;
import org.junit.Test;

/** 0.3.16 심층 리뷰 수정: 범위 입력 띄어쓰기, 중복 단계 id */
public class ReviewFixModelTest {

    @Test
    public void rangeAllowsSpacesAroundDash() {
        assertEquals(new TreeSet<>(Arrays.asList(4, 5, 6, 7, 11)), StepRanges.parse("5 - 8, 12", 20));
        assertEquals(new TreeSet<>(Arrays.asList(4, 5, 6, 7)), StepRanges.parse("5 ~ 8", 20));
        assertEquals(new TreeSet<>(Arrays.asList(4, 5, 6, 7)), StepRanges.parse("5～8", 20));
        assertEquals(new TreeSet<>(Arrays.asList(1, 4)), StepRanges.parse("2 5", 20));
        assertNull(StepRanges.parse("5 - ", 20));
        assertNull(StepRanges.parse("-3", 20));
    }

    @Test
    public void duplicateStepIdsAreMadeUnique() {
        Macro m = new Macro();
        Step a = Step.tap(1, 1, new StepSettings());
        Step b = Step.tap(2, 2, new StepSettings());
        Step c = Step.tap(3, 3, new StepSettings());
        b.id = a.id;
        c.id = a.id;
        m.steps.add(a);
        m.steps.add(b);
        m.steps.add(c);
        String first = a.id;
        m.normalize(new StepSettings());
        assertEquals("첫 단계는 id를 그대로", first, a.id);
        assertNotEquals(a.id, b.id);
        assertNotEquals(a.id, c.id);
        assertNotEquals(b.id, c.id);
    }
}
