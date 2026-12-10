package com.tapmacro.editor;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class MarkerLayoutTest {

    private static final StepSettings S = new StepSettings();

    @Test
    public void editingShowsAllByDefault() {
        boolean[] v = MarkerLayout.visible(4, 1, -1, false, new OverlayPrefs());
        assertArrayEquals(new boolean[]{true, true, true, true}, v);
    }

    @Test
    public void nearSelectedShowsTwoEachSide() {
        OverlayPrefs p = new OverlayPrefs();
        p.nearSelectedOnly = true;
        boolean[] v = MarkerLayout.visible(8, 4, -1, false, p);
        assertArrayEquals(new boolean[]{false, false, true, true, true, true, true, false}, v);
        // 선택이 없으면 전체
        assertTrue(MarkerLayout.visible(3, -1, -1, false, p)[0]);
    }

    @Test
    public void runDisplayModes() {
        OverlayPrefs p = new OverlayPrefs();
        p.runDisplay = OverlayPrefs.RunDisplay.CURRENT;
        assertArrayEquals(new boolean[]{false, true, false}, MarkerLayout.visible(3, 0, 1, true, p));
        p.runDisplay = OverlayPrefs.RunDisplay.HIDDEN;
        assertArrayEquals(new boolean[]{false, false, false}, MarkerLayout.visible(3, 0, 1, true, p));
        p.runDisplay = OverlayPrefs.RunDisplay.ALL;
        assertArrayEquals(new boolean[]{true, true, true}, MarkerLayout.visible(3, 0, 1, true, p));
    }

    @Test
    public void overlappingStartsAreGroupedOnlyWhenEnabled() {
        List<Step> steps = Arrays.asList(Step.tap(100, 100, S), Step.tap(105, 100, S), Step.tap(500, 500, S));
        boolean[] all = {true, true, true};
        List<MarkerLayout.Group> merged = MarkerLayout.group(steps, all, true, 20);
        assertEquals(2, merged.size());
        assertEquals(Arrays.asList(0, 1), merged.get(0).members);
        assertEquals(3, MarkerLayout.group(steps, all, false, 20).size());
    }

    @Test
    public void hitTestPrefersSwipeEndThenTopmostStart() {
        List<Step> steps = Arrays.asList(Step.tap(100, 100, S), Step.swipe(100, 100, 300, 300, S));
        boolean[] all = {true, true};
        List<MarkerLayout.Group> groups = MarkerLayout.group(steps, all, false, 20);

        MarkerLayout.Hit end = MarkerLayout.hitTest(steps, all, groups, 302, 298, 30);
        assertNotNull(end);
        assertEquals(1, end.index);
        assertTrue(end.end);

        MarkerLayout.Hit start = MarkerLayout.hitTest(steps, all, groups, 100, 100, 30);
        assertNotNull(start);
        assertEquals(1, start.index); // 나중 단계가 위에 그려짐
        assertFalse(start.end);

        assertNull(MarkerLayout.hitTest(steps, all, groups, 700, 700, 30));
    }

    @Test
    public void hiddenMarkersCannotBeHit() {
        List<Step> steps = Arrays.asList(Step.tap(100, 100, S));
        boolean[] none = {false};
        List<MarkerLayout.Group> groups = MarkerLayout.group(steps, none, false, 20);
        assertNull(MarkerLayout.hitTest(steps, none, groups, 100, 100, 30));
    }
}
