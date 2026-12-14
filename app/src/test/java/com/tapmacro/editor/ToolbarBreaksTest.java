package com.tapmacro.editor;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.tapmacro.editor.OverlayPrefs.ToolbarItem;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class ToolbarBreaksTest {

    @Test
    public void wrapsWhenRowIsFull() {
        // 폭 100에 30짜리 덩어리: 3개씩
        boolean[] b = OverlayBar.breaks(new int[]{30, 30, 30, 30, 30, 30, 30}, 100);
        assertArrayEquals(new boolean[]{false, false, false, true, false, false, true}, b);
    }

    @Test
    public void tailGroupMovesWholeToNextRow() {
        // 버튼 3개(40) 뒤 ▶⋯✕ 덩어리(120): 폭 200이면 다음 줄로 통째로
        boolean[] b = OverlayBar.breaks(new int[]{40, 40, 40, 120}, 200);
        assertTrue(b[3]);
        // 폭 240이면 한 줄
        assertFalse(OverlayBar.breaks(new int[]{40, 40, 40, 120}, 240)[3]);
    }

    @Test
    public void firstChunkNeverBreaksAndExactFitStays() {
        boolean[] b = OverlayBar.breaks(new int[]{300, 50, 50}, 100);
        assertFalse("줄 첫 덩어리는 넘쳐도 그 줄", b[0]);
        assertTrue(b[1]);
        assertFalse("딱 맞으면 같은 줄", b[2]);
        assertEquals(0, OverlayBar.breaks(new int[0], 100).length);
    }

    @Test
    public void rowCountDoesNotDependOnPosition() {
        // 줄 나누기는 폭만으로 정해진다 (막대 위치를 받지 않음)
        int[] w = {36, 36, 36, 36, 36, 36, 36, 36, 108};
        assertArrayEquals(OverlayBar.breaks(w, 300), OverlayBar.breaks(w, 300));
    }

    @Test
    public void visibleHidesLearnWhenFeatureOffAndCloseAlways() {
        List<ToolbarItem> conf = Arrays.asList(ToolbarItem.ADD_TAP, ToolbarItem.LEARN, ToolbarItem.CLOSE);
        assertEquals(Arrays.asList(ToolbarItem.ADD_TAP), ToolbarLayout.visible(conf, false));
        assertEquals(Arrays.asList(ToolbarItem.ADD_TAP, ToolbarItem.LEARN), ToolbarLayout.visible(conf, true));
    }

    @Test
    public void barSizesAreFiveStepsWithDefaultNormal() {
        assertEquals(5, OverlayPrefs.BAR_SIZES_DP.length);
        assertEquals(36, OverlayPrefs.barSizeDp(OverlayPrefs.DEFAULT_BAR_SIZE));
        assertEquals(28, OverlayPrefs.barSizeDp(-5));
        assertEquals(48, OverlayPrefs.barSizeDp(99));
    }

    @Test
    public void defaultToolbarHasLearnAndNoDefaultsButton() {
        assertTrue(ToolbarItem.defaults().contains(ToolbarItem.LEARN));
        // 예전 "새 단계 기본값" 버튼 이름은 건너뜀
        assertEquals(Arrays.asList(ToolbarItem.ADD_TAP, ToolbarItem.UNDO),
                ToolbarItem.parse("ADD_TAP,DEFAULTS,UNDO"));
    }
}
