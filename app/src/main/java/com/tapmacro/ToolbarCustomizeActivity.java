package com.tapmacro;

import android.annotation.SuppressLint;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.tapmacro.editor.OverlayBar;
import com.tapmacro.editor.OverlayPrefs;
import com.tapmacro.editor.OverlayPrefs.ToolbarItem;
import com.tapmacro.editor.ToolbarIcons;
import com.tapmacro.editor.ToolbarLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * 툴바 꾸미기 (앱 설정 탭): 맨 위에서 두께를 고르고 예시를 보며, 버튼을 켜고 끄고 손잡이를 끌어 순서를 바꾼다.
 * ▶ 실행, ⋯ 메뉴, ✕ 닫기는 항상 툴바 맨 뒤에 있어서 목록에 없다.
 * 취소는 바꾼 것을 버리고, 완료는 저장하고 떠 있는 툴바에 바로 반영한다.
 */
public class ToolbarCustomizeActivity extends AppCompatActivity {

    /** 화면에 보이는 순서 (켜진 것 먼저, 그 뒤 꺼진 것) */
    private final ArrayList<ToolbarItem> order = new ArrayList<>();
    private final Set<ToolbarItem> enabled = EnumSet.noneOf(ToolbarItem.class);
    private final Adapter adapter = new Adapter();
    private ItemTouchHelper touchHelper;
    private OverlayPrefs prefs;
    private BarSizeSection size;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_toolbar_customize);
        prefs = OverlayPrefs.load(this);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        List<ToolbarItem> on = prefs.toolbar;
        int startSize = prefs.toolbarSize;
        if (savedInstanceState != null) {
            // 화면을 돌려도 고치던 내용이 남게
            on = new ArrayList<>();
            for (String n : savedInstanceState.getStringArrayList("on")) on.add(ToolbarItem.valueOf(n));
            startSize = savedInstanceState.getInt("size", startSize);
        }
        fill(on);

        RecyclerView recycler = findViewById(R.id.list);
        recycler.setLayoutManager(new LinearLayoutManager(this));
        recycler.setAdapter(adapter);
        touchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder from,
                                  @NonNull RecyclerView.ViewHolder to) {
                int a = from.getBindingAdapterPosition(), b = to.getBindingAdapterPosition();
                if (a == RecyclerView.NO_POSITION || b == RecyclerView.NO_POSITION) return false;
                Collections.swap(order, a, b);
                adapter.notifyItemMoved(a, b);
                size.refresh();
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

        size = new BarSizeSection(this, findViewById(R.id.sizeSection), startSize, R.string.customize_example_hint,
                this::fillExample);
        findViewById(R.id.btnCancel).setOnClickListener(v -> finish());
        findViewById(R.id.btnDone).setOnClickListener(v -> apply());
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        ArrayList<String> on = new ArrayList<>();
        for (ToolbarItem t : chosen()) on.add(t.name());
        out.putStringArrayList("on", on);
        out.putInt("size", size.level());
    }

    /** 예시: 실제 툴바와 같은 배치 (학습 버튼은 학습 기능을 켰을 때만) */
    private void fillExample(OverlayBar bar, int level) {
        int screenW = ScreenInfo.of(this).width;
        List<ToolbarItem> items = ToolbarLayout.visible(chosen(), VerifyPrefs.enabled(this));
        ToolbarLayout.build(this, bar, level, items, screenW,
                t -> ToolbarLayout.addIcon(this, bar, t), null, 0, () -> ToolbarLayout.addTail(this, bar));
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

    private List<ToolbarItem> chosen() {
        List<ToolbarItem> on = new ArrayList<>();
        for (ToolbarItem t : order) if (enabled.contains(t)) on.add(t);
        return on;
    }

    private void apply() {
        OverlayPrefs p = OverlayPrefs.load(this); // 다른 값은 지금 저장된 그대로
        p.toolbar = chosen();
        p.toolbarSize = size.level();
        p.save(this);
        BarSizeSection.notifyService();
        finish();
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

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private final class Holder extends RecyclerView.ViewHolder {
        final ImageView handle, icon;
        final TextView name;
        final MaterialCheckBox check;
        ToolbarItem item;

        @SuppressLint("ClickableViewAccessibility")
        Holder(LinearLayout row) {
            super(row);
            row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), 0, dp(16), 0);
            row.setBackgroundResource(android.R.drawable.list_selector_background);
            int onSurface = ContextCompat.getColor(ToolbarCustomizeActivity.this, R.color.on_surface_variant);
            handle = new ImageView(ToolbarCustomizeActivity.this);
            handle.setImageResource(R.drawable.ic_drag);
            handle.setImageTintList(ColorStateList.valueOf(onSurface));
            int hp = dp(12);
            handle.setPadding(hp, hp, hp, hp);
            handle.setContentDescription(getString(R.string.reorder));
            row.addView(handle, new LinearLayout.LayoutParams(dp(48), dp(48)));
            icon = new ImageView(ToolbarCustomizeActivity.this);
            icon.setImageTintList(ColorStateList.valueOf(onSurface));
            row.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
            name = new TextView(ToolbarCustomizeActivity.this);
            name.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
            name.setMaxLines(1);
            name.setPadding(dp(16), 0, 0, 0);
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            check = new MaterialCheckBox(ToolbarCustomizeActivity.this);
            check.setClickable(false);
            check.setFocusable(false);
            row.addView(check);
            row.setOnClickListener(v -> {
                if (item == null) return;
                if (!enabled.remove(item)) enabled.add(item);
                check.setChecked(enabled.contains(item));
                name.setAlpha(enabled.contains(item) ? 1f : 0.5f);
                size.refresh();
            });
            handle.setOnTouchListener((v, e) -> {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) touchHelper.startDrag(this);
                return true;
            });
        }

        void bind(ToolbarItem t) {
            item = t;
            icon.setImageResource(ToolbarIcons.icon(t));
            String label = getString(ToolbarIcons.label(t));
            if (t == ToolbarItem.LEARN) label = getString(R.string.bar_learn_note, label);
            name.setText(label);
            boolean on = enabled.contains(t);
            check.setChecked(on);
            name.setAlpha(on ? 1f : 0.5f);
        }
    }
}
