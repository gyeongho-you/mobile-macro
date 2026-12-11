package com.tapmacro.editor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.tapmacro.R;
import com.tapmacro.ScreenInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * 다른 앱 위에서 쓰는 메뉴 창. PopupMenu는 오버레이 창에 붙이면 화면 밖으로 밀리거나 화면 높이만큼 늘어나서
 * 직접 그린다. 누른 버튼 아래(자리가 없으면 위)에 화면 안으로 맞춰 띄우고, 바깥을 누르면 닫힌다.
 */
final class OverlayMenu {

    private static final class Item {
        final String label;
        final boolean checked, enabled;
        final Runnable action;

        Item(String label, boolean checked, boolean enabled, Runnable action) {
            this.label = label;
            this.checked = checked;
            this.enabled = enabled;
            this.action = action;
        }
    }

    private final Context context;
    private final WindowManager wm;
    private final List<Item> items = new ArrayList<>();
    private final List<Integer> dividersBefore = new ArrayList<>();
    private ScrollView root;

    OverlayMenu(Context themed, WindowManager wm) {
        this.context = themed;
        this.wm = wm;
    }

    OverlayMenu add(String label, Runnable action) {
        return add(label, false, true, action);
    }

    /** checked면 앞에 ✓ */
    OverlayMenu add(String label, boolean checked, boolean enabled, Runnable action) {
        items.add(new Item(label, checked, enabled, action));
        return this;
    }

    /** 다음 항목 앞에 구분선 */
    OverlayMenu divider() {
        dividersBefore.add(items.size());
        return this;
    }

    boolean isShown() {
        return root != null && root.isAttachedToWindow();
    }

    void dismiss() {
        if (root != null) Overlays.remove(wm, root);
        root = null;
    }

    @SuppressLint("ClickableViewAccessibility")
    void show(View anchor) {
        dismiss();
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        int padV = Overlays.dp(context, 6);
        list.setPadding(0, padV, 0, padV);
        int padH = Overlays.dp(context, 16);
        for (int i = 0; i < items.size(); i++) {
            if (dividersBefore.contains(i) && i > 0) {
                View line = new View(context);
                line.setBackgroundColor(0x33FFFFFF);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.max(1, Overlays.dp(context, 1)));
                lp.topMargin = lp.bottomMargin = Overlays.dp(context, 4);
                list.addView(line, lp);
            }
            Item it = items.get(i);
            TextView row = new TextView(context);
            row.setText((it.checked ? "✓  " : "") + it.label);
            row.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
            row.setTextColor(0xFFFFFFFF);
            row.setMaxLines(1);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(padH, 0, padH * 2, 0);
            row.setMinHeight(Overlays.dp(context, 44));
            row.setAlpha(it.enabled ? 1f : 0.4f);
            if (it.enabled) {
                row.setBackgroundResource(android.R.drawable.list_selector_background);
                row.setOnClickListener(v -> {
                    dismiss();
                    it.action.run();
                });
            }
            list.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        root = new ScrollView(context);
        root.setBackgroundResource(R.drawable.bg_overlay_bar);
        root.setElevation(Overlays.dp(context, 8));
        root.addView(list);
        // 바깥을 누르면 닫기
        root.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                dismiss();
                return true;
            }
            return false;
        });

        ScreenInfo screen = ScreenInfo.of(context);
        int margin = Overlays.dp(context, 8);
        root.measure(View.MeasureSpec.makeMeasureSpec(screen.width - margin * 2, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.UNSPECIFIED);
        int w = Math.min(root.getMeasuredWidth(), screen.width - margin * 2);
        int h = Math.min(root.getMeasuredHeight(), screen.height - margin * 2);

        int[] at = new int[2];
        anchor.getLocationOnScreen(at);
        int x = at[0] + anchor.getWidth() - w; // 오른쪽 끝을 버튼에 맞춤
        if (x < margin) x = at[0];
        x = Math.max(margin, Math.min(screen.width - w - margin, x));
        int below = at[1] + anchor.getHeight();
        int y = below + h + margin <= screen.height ? below : at[1] - h;
        y = Math.max(margin, Math.min(screen.height - h - margin, y));

        WindowManager.LayoutParams p = Overlays.floating(w, h, false);
        p.flags |= WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            p.setFitInsetsTypes(0);
        } else if (android.os.Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        p.x = x;
        p.y = y;
        wm.addView(root, p);
    }
}
