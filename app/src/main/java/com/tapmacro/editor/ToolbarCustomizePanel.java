package com.tapmacro.editor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.tapmacro.R;
import com.tapmacro.ScreenInfo;
import com.tapmacro.editor.OverlayPrefs.ToolbarItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * 툴바 꾸미기: 버튼을 켜고 끄고, 손잡이를 끌어 순서를 바꾼다.
 * ▶ 실행, ⋯ 메뉴, ✕ 닫기는 항상 툴바 맨 뒤에 있어서 목록에 없다. 툴바에서 뺀 기능도 ⋯ 메뉴에는 남는다.
 */
final class ToolbarCustomizePanel {

    /** 버튼 아이콘 */
    static int icon(ToolbarItem t) {
        switch (t) {
            case ADD_TAP: return R.drawable.ic_tap;
            case ADD_SWIPE: return R.drawable.ic_swipe;
            case ADD_WAIT: return R.drawable.ic_wait;
            case RECORD: return R.drawable.ic_record;
            case UNDO: return R.drawable.ic_undo;
            case REDO: return R.drawable.ic_redo;
            case DELETE: return R.drawable.ic_backspace;
            case TOUCH_MODE: return R.drawable.ic_touch_both;
            case GHOST: return R.drawable.ic_opacity;
            case HIDE_MARKERS: return R.drawable.ic_visibility_off;
            case LIST: return R.drawable.ic_list;
            case DISPLAY: return R.drawable.ic_eye;
            case SAVE: return R.drawable.ic_save;
            case DEFAULTS: return R.drawable.ic_tune;
            case CLEAR_ALL: return R.drawable.ic_clear_all;
            default: return R.drawable.ic_close;
        }
    }

    /** 버튼 이름 */
    static int label(ToolbarItem t) {
        switch (t) {
            case ADD_TAP: return R.string.bar_add_tap;
            case ADD_SWIPE: return R.string.bar_add_swipe;
            case ADD_WAIT: return R.string.bar_add_wait;
            case RECORD: return R.string.bar_record;
            case UNDO: return R.string.bar_undo;
            case REDO: return R.string.bar_redo;
            case DELETE: return R.string.bar_delete;
            case TOUCH_MODE: return R.string.bar_touch_mode;
            case GHOST: return R.string.bar_ghost;
            case HIDE_MARKERS: return R.string.bar_hide_markers;
            case LIST: return R.string.bar_list;
            case DISPLAY: return R.string.bar_display;
            case SAVE: return R.string.bar_save;
            case DEFAULTS: return R.string.bar_defaults;
            case CLEAR_ALL: return R.string.bar_clear_all;
            default: return R.string.bar_close;
        }
    }

    private final Context context;
    private final WindowManager wm;
    private final OverlayPrefs prefs;
    private final Runnable onChanged;
    private final PanelFrame frame;
    private final WindowManager.LayoutParams params;
    /** 화면에 보이는 순서 (켜진 것 먼저, 그 뒤 꺼진 것) */
    private final List<ToolbarItem> order = new ArrayList<>();
    private final Set<ToolbarItem> enabled = EnumSet.noneOf(ToolbarItem.class);
    private final Adapter adapter = new Adapter();
    private final ItemTouchHelper touchHelper;

    ToolbarCustomizePanel(Context themed, WindowManager wm, OverlayPrefs prefs, Runnable onChanged) {
        this.context = themed;
        this.wm = wm;
        this.prefs = prefs;
        this.onChanged = onChanged;
        frame = new PanelFrame(themed);
        frame.setOnBack(this::hide);

        LinearLayout root = new LinearLayout(themed);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.bg_panel);
        root.setElevation(Overlays.dp(themed, 8));
        int pad = Overlays.dp(themed, 16);

        TextView title = new TextView(themed);
        title.setText(R.string.customize_title);
        title.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleLarge);
        title.setPadding(pad + Overlays.dp(themed, 8), pad, pad, 0);
        root.addView(title);
        TextView sub = new TextView(themed);
        sub.setText(R.string.customize_desc);
        sub.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
        sub.setPadding(pad + Overlays.dp(themed, 8), Overlays.dp(themed, 4), pad, Overlays.dp(themed, 8));
        root.addView(sub);

        RecyclerView recycler = new RecyclerView(themed);
        recycler.setLayoutManager(new LinearLayoutManager(themed));
        recycler.setAdapter(adapter);
        root.addView(recycler, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        touchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder from,
                                  @NonNull RecyclerView.ViewHolder to) {
                int a = from.getBindingAdapterPosition(), b = to.getBindingAdapterPosition();
                if (a == RecyclerView.NO_POSITION || b == RecyclerView.NO_POSITION) return false;
                Collections.swap(order, a, b);
                adapter.notifyItemMoved(a, b);
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int direction) {
            }

            @Override
            public boolean isLongPressDragEnabled() {
                return false; // 손잡이로만
            }
        });
        touchHelper.attachToRecyclerView(recycler);

        LinearLayout buttons = new LinearLayout(themed);
        buttons.setGravity(Gravity.END);
        buttons.setPadding(pad, Overlays.dp(themed, 8), pad, pad);
        // 취소: 바꾼 것을 버리고 닫음 (다시 열면 저장된 상태로 채워짐), 완료: 지금 바꾼 것을 저장
        MaterialButton cancel = new MaterialButton(themed, null, com.google.android.material.R.attr.borderlessButtonStyle);
        cancel.setText(R.string.cancel);
        cancel.setMaxLines(1);
        cancel.setOnClickListener(v -> hide());
        MaterialButton done = new MaterialButton(themed);
        done.setText(R.string.done);
        done.setMaxLines(1);
        done.setOnClickListener(v -> apply());
        buttons.addView(cancel);
        buttons.addView(done);
        root.addView(buttons);
        frame.addView(root);

        params = Overlays.floating(0, 0, false);
        params.gravity = Gravity.CENTER;
        params.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL; // 창 밖 터치도 막음
    }

    private void fill(List<ToolbarItem> on) {
        order.clear();
        enabled.clear();
        for (ToolbarItem t : on) {
            if (t == ToolbarItem.CLOSE) continue; // 닫기는 항상 툴바 끝에 있음
            order.add(t);
            enabled.add(t);
        }
        for (ToolbarItem t : ToolbarItem.values()) {
            if (t != ToolbarItem.CLOSE && !enabled.contains(t)) order.add(t);
        }
        adapter.notifyDataSetChanged();
    }

    private void apply() {
        List<ToolbarItem> on = new ArrayList<>();
        for (ToolbarItem t : order) if (enabled.contains(t)) on.add(t);
        prefs.toolbar = on;
        prefs.save(context);
        hide();
        onChanged.run();
    }

    void show() {
        fill(prefs.toolbar);
        ScreenInfo screen = ScreenInfo.of(context);
        params.width = Math.min(Math.round(screen.width * 0.92f), Overlays.dp(context, 420));
        params.height = Math.min(Math.round(screen.height * 0.8f), Overlays.dp(context, 640));
        if (Overlays.isAdded(frame)) wm.updateViewLayout(frame, params);
        else wm.addView(frame, params);
    }

    void hide() {
        Overlays.remove(wm, frame);
    }

    boolean isShown() {
        return Overlays.isAdded(frame);
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(new LinearLayout(parent.getContext()));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            h.bind(order.get(position));
        }

        @Override
        public int getItemCount() {
            return order.size();
        }
    }

    private final class Holder extends RecyclerView.ViewHolder {
        final ImageView handle, icon;
        final TextView name;
        final MaterialCheckBox check;
        ToolbarItem item;

        @SuppressLint("ClickableViewAccessibility")
        Holder(LinearLayout row) {
            super(row);
            row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    Overlays.dp(context, 48)));
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Overlays.dp(context, 8), 0, Overlays.dp(context, 16), 0);
            int onSurface = ContextCompat.getColor(context, R.color.on_surface_variant);
            handle = new ImageView(context);
            handle.setImageResource(R.drawable.ic_drag);
            handle.setImageTintList(ColorStateList.valueOf(onSurface));
            int hp = Overlays.dp(context, 12);
            handle.setPadding(hp, hp, hp, hp);
            handle.setContentDescription(context.getString(R.string.reorder));
            row.addView(handle, new LinearLayout.LayoutParams(Overlays.dp(context, 48), Overlays.dp(context, 48)));
            icon = new ImageView(context);
            icon.setImageTintList(ColorStateList.valueOf(onSurface));
            row.addView(icon, new LinearLayout.LayoutParams(Overlays.dp(context, 24), Overlays.dp(context, 24)));
            name = new TextView(context);
            name.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
            name.setMaxLines(1);
            name.setPadding(Overlays.dp(context, 16), 0, 0, 0);
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            check = new MaterialCheckBox(context);
            check.setClickable(false);
            check.setFocusable(false);
            row.addView(check);
            row.setOnClickListener(v -> {
                if (item == null) return;
                if (!enabled.remove(item)) enabled.add(item);
                check.setChecked(enabled.contains(item));
                name.setAlpha(enabled.contains(item) ? 1f : 0.5f);
            });
            handle.setOnTouchListener((v, e) -> {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) touchHelper.startDrag(this);
                return true;
            });
        }

        void bind(ToolbarItem t) {
            item = t;
            icon.setImageResource(icon(t));
            name.setText(label(t));
            boolean on = enabled.contains(t);
            check.setChecked(on);
            name.setAlpha(on ? 1f : 0.5f);
        }
    }
}
