package com.tapmacro.editor;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.tapmacro.editor.OverlayPrefs.ToolbarItem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

/** 툴바 줄 나누기·보일 버튼·막대 크기·버튼 목록 저장의 경계 사례 */
public class ToolbarRedesignTest {

    private static int rows(boolean[] b) {
        int n = b.length > 0 ? 1 : 0;
        for (boolean x : b) if (x) n++;
        return n;
    }

    // ---- breaks ----

    @Test
    public void singleChunkNeverBreaksEvenIfHuge() {
        assertArrayEquals(new boolean[]{false}, OverlayBar.breaks(new int[]{10_000}, 10));
    }

    @Test
    public void everyChunkWiderThanAvailableGetsOwnRow() {
        boolean[] b = OverlayBar.breaks(new int[]{200, 200, 200}, 100);
        assertArrayEquals(new boolean[]{false, true, true}, b);
    }

    @Test
    public void zeroAvailableEachNonZeroChunkOwnRow() {
        boolean[] b = OverlayBar.breaks(new int[]{1, 1, 1}, 0);
        assertArrayEquals(new boolean[]{false, true, true}, b);
    }

    @Test
    public void negativeAvailableDoesNotThrow() {
        boolean[] b = OverlayBar.breaks(new int[]{5, 5}, -100);
        assertEquals(2, b.length);
        assertFalse(b[0]);
        assertTrue(b[1]);
    }

    @Test
    public void zeroWidthChunksStayOnRow() {
        // 앞이 0폭이면 used==0 이라 넘쳐도 줄을 안 바꾼다 (줄 첫 덩어리 취급).
        // 넘친 줄 뒤의 0폭 덩어리는 다음 줄로 (실제 버튼 폭은 0이 아니라 상관없음)
        boolean[] b = OverlayBar.breaks(new int[]{0, 0, 150, 0}, 100);
        assertArrayEquals(new boolean[]{false, false, false, true}, b);
    }

    @Test
    public void exactFillThenOneMoreBreaks() {
        boolean[] b = OverlayBar.breaks(new int[]{50, 50, 1}, 100);
        assertArrayEquals(new boolean[]{false, false, true}, b);
    }

    @Test
    public void manyItemsRowCountMatchesCeil() {
        int n = 1000;
        int[] w = new int[n];
        Arrays.fill(w, 36);
        boolean[] b = OverlayBar.breaks(w, 360); // 한 줄에 10개
        assertEquals(100, rows(b));
        for (int i = 0; i < n; i++) assertEquals("i=" + i, i % 10 == 0 && i > 0, b[i]);
    }

    @Test
    public void inputArrayNotModified() {
        int[] w = {30, 40, 50};
        int[] copy = w.clone();
        OverlayBar.breaks(w, 60);
        assertArrayEquals(copy, w);
    }

    @Test
    public void noRowExceedsAvailableUnlessSingleChunk() {
        java.util.Random r = new java.util.Random(7);
        for (int t = 0; t < 500; t++) {
            int n = r.nextInt(30);
            int[] w = new int[n];
            for (int i = 0; i < n; i++) w[i] = 1 + r.nextInt(150); // 실제 덩어리 폭은 항상 양수
            int avail = 1 + r.nextInt(400);
            boolean[] b = OverlayBar.breaks(w, avail);
            int used = 0, count = 0;
            for (int i = 0; i < n; i++) {
                if (b[i]) {
                    assertTrue(count > 0);
                    used = 0;
                    count = 0;
                }
                used += w[i];
                count++;
                if (count > 1) assertTrue("줄이 폭을 넘음", used <= avail);
            }
        }
    }

    // ---- visible ----

    @Test
    public void visibleEmptyAndOnlyCloseOrLearn() {
        assertTrue(ToolbarLayout.visible(Collections.emptyList(), true).isEmpty());
        assertTrue(ToolbarLayout.visible(Arrays.asList(ToolbarItem.CLOSE), true).isEmpty());
        assertTrue(ToolbarLayout.visible(Arrays.asList(ToolbarItem.LEARN), false).isEmpty());
        assertEquals(Arrays.asList(ToolbarItem.LEARN), ToolbarLayout.visible(Arrays.asList(ToolbarItem.LEARN), true));
    }

    @Test
    public void visibleDoesNotMutateInputAndKeepsOrder() {
        List<ToolbarItem> conf = new ArrayList<>(Arrays.asList(ToolbarItem.CLOSE, ToolbarItem.SAVE,
                ToolbarItem.LEARN, ToolbarItem.ADD_TAP));
        List<ToolbarItem> v = ToolbarLayout.visible(conf, false);
        assertEquals(Arrays.asList(ToolbarItem.SAVE, ToolbarItem.ADD_TAP), v);
        assertEquals(4, conf.size());
        v.add(ToolbarItem.UNDO);
        assertEquals(4, conf.size());
    }

    @Test
    public void visibleWorksOnImmutableList() {
        List<ToolbarItem> conf = Collections.unmodifiableList(Arrays.asList(ToolbarItem.ADD_TAP, ToolbarItem.CLOSE));
        assertEquals(Arrays.asList(ToolbarItem.ADD_TAP), ToolbarLayout.visible(conf, true));
    }

    // ---- bar sizes ----

    @Test
    public void barSizesAscendingAndTextFollows() {
        int[] s = OverlayPrefs.BAR_SIZES_DP;
        for (int i = 1; i < s.length; i++) assertTrue(s[i] > s[i - 1]);
        for (int i = 0; i < s.length; i++) assertEquals(s[i], OverlayPrefs.barSizeDp(i));
        assertEquals(11f, OverlayPrefs.barTextSp(Integer.MIN_VALUE), 0);
        assertEquals(11f + s.length - 1, OverlayPrefs.barTextSp(Integer.MAX_VALUE), 0);
        assertEquals(OverlayPrefs.barSizeDp(0), OverlayPrefs.barSizeDp(Integer.MIN_VALUE));
        assertEquals(OverlayPrefs.barSizeDp(s.length - 1), OverlayPrefs.barSizeDp(Integer.MAX_VALUE));
        for (int i = 1; i < s.length; i++) {
            assertTrue(OverlayPrefs.barTextSp(i) > OverlayPrefs.barTextSp(i - 1));
        }
    }

    @Test
    public void defaultFieldsUseDefaultSize() {
        OverlayPrefs p = new OverlayPrefs();
        assertEquals(OverlayPrefs.DEFAULT_BAR_SIZE, p.toolbarSize);
        assertEquals(OverlayPrefs.DEFAULT_BAR_SIZE, p.runBarSize);
        assertEquals(ToolbarItem.defaults(), p.toolbar);
    }

    @Test
    public void copyFromCopiesToolbarListIndependently() {
        OverlayPrefs a = new OverlayPrefs();
        a.toolbarSize = 4;
        a.runBarSize = 0;
        a.runShowTime = false;
        a.toolbar = new ArrayList<>(Arrays.asList(ToolbarItem.SAVE));
        OverlayPrefs b = new OverlayPrefs();
        b.copyFrom(a);
        assertEquals(4, b.toolbarSize);
        assertEquals(0, b.runBarSize);
        assertFalse(b.runShowTime);
        a.toolbar.add(ToolbarItem.UNDO);
        assertEquals(1, b.toolbar.size());
    }

    // ---- ToolbarItem parse/join ----

    @Test
    public void defaultsHaveNoDuplicatesNoCloseAndFreshCopy() {
        List<ToolbarItem> d = ToolbarItem.defaults();
        assertEquals(d.size(), new java.util.HashSet<>(d).size());
        assertFalse(d.contains(ToolbarItem.CLOSE));
        d.clear();
        assertFalse(ToolbarItem.defaults().isEmpty());
    }

    @Test
    public void parseEmptyAndGarbage() {
        assertTrue(ToolbarItem.parse("").isEmpty());
        assertTrue(ToolbarItem.parse(",,,").isEmpty());
        assertTrue(ToolbarItem.parse("DEFAULTS").isEmpty());
        assertTrue(ToolbarItem.parse("add_tap").isEmpty()); // 대소문자 다름
        assertEquals(Arrays.asList(ToolbarItem.LEARN, ToolbarItem.SAVE),
                ToolbarItem.parse(" LEARN , SAVE ,LEARN,"));
    }

    @Test
    public void joinParseRoundTripAllItems() {
        List<ToolbarItem> all = Arrays.asList(ToolbarItem.values());
        assertEquals(all, ToolbarItem.parse(ToolbarItem.join(all)));
        assertEquals("", ToolbarItem.join(Collections.emptyList()));
        assertEquals(ToolbarItem.defaults(), ToolbarItem.parse(ToolbarItem.join(ToolbarItem.defaults())));
    }
}
