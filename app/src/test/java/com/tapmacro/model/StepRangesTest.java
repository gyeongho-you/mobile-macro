package com.tapmacro.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import java.util.Arrays;
import java.util.TreeSet;

public class StepRangesTest {

    @Test
    public void parsesRangesAndSingles() {
        assertEquals(new TreeSet<>(Arrays.asList(4, 5, 6, 7, 11)), StepRanges.parse("5-8, 12", 20));
        assertEquals(new TreeSet<>(Arrays.asList(4, 5, 6)), StepRanges.parse("5~7", 20));
        assertEquals(new TreeSet<>(Arrays.asList(1, 2, 3)), StepRanges.parse(" 4-2 ", 20)); // 거꾸로 써도 됨
        assertEquals(new TreeSet<>(Arrays.asList(0, 2)), StepRanges.parse("1 3,,", 20));
        assertTrue(StepRanges.parse("", 20).isEmpty());
        assertTrue(StepRanges.parse(null, 20).isEmpty());
    }

    @Test
    public void rejectsOutOfRangeOrGarbage() {
        assertNull(StepRanges.parse("0", 20));
        assertNull(StepRanges.parse("21", 20));
        assertNull(StepRanges.parse("3-25", 20));
        assertNull(StepRanges.parse("a", 20));
        assertNull(StepRanges.parse("1-2-3", 20));
        assertNull(StepRanges.parse("99999999999", 20));
    }

    @Test
    public void formatsCompactly() {
        assertEquals("5-8, 12", StepRanges.format(Arrays.asList(7, 4, 5, 6, 11)));
        assertEquals("1", StepRanges.format(Arrays.asList(0)));
        assertEquals("", StepRanges.format(new TreeSet<>()));
        assertEquals("1-2, 4", StepRanges.format(Arrays.asList(0, 1, 3, 3)));
    }

    @Test
    public void roundTrip() {
        TreeSet<Integer> s = StepRanges.parse("2, 4-6, 10", 10);
        assertEquals(s, StepRanges.parse(StepRanges.format(s), 10));
    }
}
