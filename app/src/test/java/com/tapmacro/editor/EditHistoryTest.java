package com.tapmacro.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.StepType;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class EditHistoryTest {

    private static List<Step> taps(int n) {
        List<Step> l = new ArrayList<>();
        for (int i = 0; i < n; i++) l.add(Step.tap(i, i, new StepSettings()));
        return l;
    }

    @Test
    public void undoRedoUpToFive() {
        EditHistory h = new EditHistory();
        h.reset(taps(0));
        for (int i = 1; i <= 8; i++) h.record(taps(i));
        int undone = 0;
        List<Step> last = null;
        while (h.canUndo()) {
            last = h.undo();
            undone++;
        }
        assertEquals(5, undone);
        assertEquals(3, last.size()); // 8개에서 5번 되돌림
        int redone = 0;
        while (h.canRedo()) {
            last = h.redo();
            redone++;
        }
        assertEquals(5, redone);
        assertEquals(8, last.size());
    }

    @Test
    public void newEditDropsRedoAndSameStateIgnored() {
        EditHistory h = new EditHistory();
        List<Step> one = taps(1);
        h.reset(one);
        h.record(one); // 같음 → 무시
        assertFalse(h.canUndo());
        h.record(taps(2));
        h.record(taps(3));
        h.undo();
        assertTrue(h.canRedo());
        h.record(taps(5));
        assertFalse(h.canRedo());
        assertNull(h.redo());
        assertEquals(2, h.undo().size());
    }

    @Test
    public void changeTypeTapSwipe() {
        Step s = Step.tap(500, 1000, new StepSettings());
        StepDetailPanel.changeType(s, StepType.SWIPE, 1000, 2000);
        assertEquals(StepType.SWIPE, s.type);
        assertEquals(500f, s.x2, 0.01f);
        assertEquals(750f, s.y2, 0.01f);
        // 위에 자리가 없으면 아래로
        Step top = Step.tap(10, 100, new StepSettings());
        StepDetailPanel.changeType(top, StepType.SWIPE, 1000, 2000);
        assertEquals(350f, top.y2, 0.01f);
        StepDetailPanel.changeType(s, StepType.TAP, 1000, 2000);
        assertEquals(StepType.TAP, s.type);
        assertEquals(s.y1, s.y2, 0.01f);
    }
}
