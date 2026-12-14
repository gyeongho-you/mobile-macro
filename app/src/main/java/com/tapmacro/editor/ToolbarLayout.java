package com.tapmacro.editor;

import android.content.Context;
import android.widget.ImageView;

import com.tapmacro.R;
import com.tapmacro.editor.OverlayPrefs.ToolbarItem;

import java.util.ArrayList;
import java.util.List;

/**
 * 편집 툴바 배치 (편집 툴바와, 앱 설정 "툴바 꾸미기"의 예시가 함께 쓴다).
 * 순서는 [꾸민 버튼들] [‹ 3번 ›] [▶ ⋯ ✕]. 줄 나누기는 막대가 어디 있든 화면 전체 폭으로 정하고,
 * ✕ 닫기는 항상 마지막 줄 끝에 온다.
 */
public final class ToolbarLayout {

    public interface Adder {
        /** 꾸민 버튼 하나를 막대에 넣는다 */
        void add(ToolbarItem item);
    }

    private ToolbarLayout() {
    }

    /** 툴바에 실제로 보일 꾸민 버튼 (✕는 따로 맨 끝, 🎓는 학습 기능을 켰을 때만) */
    public static List<ToolbarItem> visible(List<ToolbarItem> configured, boolean learnOn) {
        List<ToolbarItem> items = new ArrayList<>(configured);
        items.remove(ToolbarItem.CLOSE);
        if (!learnOn) items.remove(ToolbarItem.LEARN);
        return items;
    }

    /**
     * 막대를 비우고 다시 채운다.
     * @param chip  선택 표시 ‹ 3번 › 를 넣을 곳 (없으면 null)
     * @param tail  ▶ ⋯ ✕ 를 넣을 곳
     */
    public static void build(Context c, OverlayBar bar, int sizeLevel, List<ToolbarItem> items, int screenW,
                             Adder adder, Runnable chip, int chipWidth, Runnable tail) {
        bar.clearButtons();
        bar.setButtonSizeDp(OverlayPrefs.barSizeDp(sizeLevel));
        bar.setTextSizeSp(OverlayPrefs.barTextSp(sizeLevel));
        int btn = bar.buttonSizePx();
        int divider = Overlays.dp(c, 7);
        int available = Math.max(btn * 3, screenW - bar.frameWidthPx());
        int[] widths = new int[items.size() + (chip != null ? 1 : 0) + 1];
        for (int i = 0; i < items.size(); i++) {
            widths[i] = btn + (items.get(i) == ToolbarItem.RECORD ? divider * 2 : 0);
        }
        // ‹ 3번 › 와 ▶ ⋯ ✕ 는 각각 한 줄에 붙여 둔다
        if (chip != null) widths[items.size()] = Math.max(chipWidth, btn * 3);
        widths[widths.length - 1] = btn * 3;
        boolean[] br = OverlayBar.breaks(widths, available);
        for (int i = 0; i < items.size(); i++) {
            if (br[i]) bar.newRow();
            adder.add(items.get(i));
        }
        if (chip != null) {
            if (br[items.size()]) bar.newRow();
            chip.run();
        }
        if (br[widths.length - 1]) bar.newRow();
        tail.run();
    }

    /** 선택 표시 ‹ 3번 › 의 실제 폭: 화살표 버튼 둘 + 글자(막대 글자 크기) + 좌우 여백 + 여유 */
    public static int chipWidthPx(Context c, int sizeLevel, String text) {
        android.graphics.Paint p = new android.graphics.Paint();
        p.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,
                OverlayPrefs.barTextSp(sizeLevel), c.getResources().getDisplayMetrics()));
        int textW = (int) Math.ceil(p.measureText(text));
        return 2 * Overlays.dp(c, OverlayPrefs.barSizeDp(sizeLevel)) + textW + Overlays.dp(c, 16 + 4);
    }

    /** 예시용: 아이콘만 있는 버튼 */
    public static ImageView addIcon(Context c, OverlayBar bar, ToolbarItem t) {
        if (t == ToolbarItem.RECORD) bar.addDivider();
        ImageView b = bar.addButton(ToolbarIcons.icon(t), c.getString(ToolbarIcons.label(t)), v -> { });
        if (t == ToolbarItem.RECORD) {
            b.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFF5252));
            bar.addDivider();
        }
        return b;
    }

    /** 예시용: ▶ ⋯ ✕ */
    public static void addTail(Context c, OverlayBar bar) {
        ImageView run = bar.addButton(R.drawable.ic_play, c.getString(R.string.bar_run), v -> { });
        run.setBackgroundResource(R.drawable.bg_overlay_active);
        bar.addButton(R.drawable.ic_more, c.getString(R.string.more), v -> { });
        bar.addButton(R.drawable.ic_close, c.getString(R.string.bar_close), v -> { });
    }
}
