package com.tapmacro.editor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.tapmacro.R;
import com.tapmacro.ScreenInfo;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * 단계 목록 패널. 화면 아래쪽에 뜬다.
 * - 항목을 누르면 그 단계 선택(마커 강조), 길게 누르면 상세 설정.
 * - 손잡이를 끌어 순서 변경.
 * - 선택 모드: 여러 단계를 골라 일괄 수정·복제·삭제.
 */
final class StepListPanel {

    interface Host {
        List<Step> steps();

        int selected();

        void select(int index);

        /** 고정 선택: 이 단계만 고치고 옮길 수 있게 */
        void pin(int index);

        int pinned();

        void openDetail(int index);

        void openBulk(List<Integer> indices);

        void duplicateSteps(List<Integer> indices);

        void deleteSteps(List<Integer> indices);

        /** 순서 변경이 끝났을 때 */
        void onReordered();

        void onClosed();
    }

    private final Context context;
    private final WindowManager wm;
    private final Host host;
    private final PanelFrame frame;
    private final WindowManager.LayoutParams params;
    private final RecyclerView recycler;
    private final TextView title, empty, selectedCount;
    private final View actions, selectBar;
    private final MaterialButton selectMode, selectAll, selectRange;
    private final Adapter adapter = new Adapter();
    private final ItemTouchHelper touchHelper;

    private boolean selecting;
    /** 체크한 단계 (번호가 아니라 단계 자체로 들고 있어서, 단계가 끼거나 빠져도 엉뚱한 단계를 가리키지 않는다) */
    private final Set<Step> checked = Collections.newSetFromMap(new IdentityHashMap<>());

    StepListPanel(Context themed, WindowManager wm, Host host) {
        this.context = themed;
        this.wm = wm;
        this.host = host;
        frame = new PanelFrame(themed);
        View content = LayoutInflater.from(themed).inflate(R.layout.panel_step_list, frame, false);
        frame.addView(content);
        frame.setOnBack(this::hide);

        title = content.findViewById(R.id.listTitle);
        empty = content.findViewById(R.id.listEmpty);
        selectedCount = content.findViewById(R.id.listSelectedCount);
        actions = content.findViewById(R.id.listActions);
        selectBar = content.findViewById(R.id.listSelectBar);
        selectAll = content.findViewById(R.id.btnSelectAll);
        selectRange = content.findViewById(R.id.btnSelectRange);
        selectMode = content.findViewById(R.id.btnSelectMode);
        recycler = content.findViewById(R.id.listRecycler);
        recycler.setLayoutManager(new LinearLayoutManager(themed));
        recycler.setAdapter(adapter);

        touchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder from,
                                  @NonNull RecyclerView.ViewHolder to) {
                int a = from.getBindingAdapterPosition(), b = to.getBindingAdapterPosition();
                List<Step> steps = host.steps();
                Step moved = steps.remove(a);
                steps.add(b, moved);
                // 선택한 단계가 같은 단계를 계속 가리키게
                int sel = host.selected();
                if (sel == a) host.select(b);
                else if (a < sel && b >= sel) host.select(sel - 1);
                else if (a > sel && b <= sel) host.select(sel + 1);
                adapter.notifyItemMoved(a, b);
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int direction) {
            }

            @Override
            public boolean isLongPressDragEnabled() {
                return false; // 길게 누르기는 상세 설정, 순서 변경은 손잡이로
            }

            @Override
            public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
                super.clearView(rv, vh);
                adapter.notifyDataSetChanged(); // 번호 다시 매기기
                host.onReordered();
            }
        });
        touchHelper.attachToRecyclerView(recycler);

        content.findViewById(R.id.btnListClose).setOnClickListener(v -> hide());
        selectMode.setOnClickListener(v -> setSelecting(!selecting));
        selectAll.setOnClickListener(v -> {
            int n = host.steps().size();
            if (checked.size() == n) checked.clear();
            else checked.addAll(host.steps());
            refresh();
        });
        selectRange.setOnClickListener(v -> {
            if (checked.size() < 2) {
                android.widget.Toast.makeText(context, R.string.select_range_hint, android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            List<Integer> idx = checkedIndices();
            List<Step> steps = host.steps();
            for (int i = idx.get(0); i <= idx.get(idx.size() - 1); i++) checked.add(steps.get(i));
            refresh();
        });
        content.findViewById(R.id.btnBulkEdit).setOnClickListener(v -> {
            if (!checked.isEmpty()) host.openBulk(checkedIndices());
        });
        content.findViewById(R.id.btnBulkDuplicate).setOnClickListener(v -> {
            if (checked.isEmpty()) return;
            List<Integer> list = checkedIndices();
            setSelecting(false);
            host.duplicateSteps(list);
        });
        content.findViewById(R.id.btnBulkDelete).setOnClickListener(v -> {
            if (checked.isEmpty()) return;
            List<Integer> list = checkedIndices();
            setSelecting(false);
            host.deleteSteps(list);
        });

        params = Overlays.floating(0, 0, false);
        params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
    }

    boolean isShown() {
        return Overlays.isAdded(frame);
    }

    /** 목록 투명도 (뒤의 마커가 비쳐 보이게) */
    void setAlpha(float alpha) {
        frame.setAlpha(alpha);
    }

    void show() {
        ScreenInfo screen = ScreenInfo.of(context);
        params.width = Math.min(Math.round(screen.width * 0.96f), Overlays.dp(context, 480));
        params.height = Math.round(screen.height * 0.45f);
        params.y = Overlays.dp(context, 24);
        refresh();
        if (Overlays.isAdded(frame)) wm.updateViewLayout(frame, params);
        else wm.addView(frame, params);
    }

    void hide() {
        boolean wasShown = isShown();
        setSelecting(false);
        Overlays.remove(wm, frame);
        if (wasShown) host.onClosed();
    }

    @SuppressLint("NotifyDataSetChanged")
    void refresh() {
        int n = host.steps().size();
        // 지워진 단계는 체크에서 뺀다
        if (!checked.isEmpty()) {
            Set<Step> present = Collections.newSetFromMap(new IdentityHashMap<>());
            present.addAll(host.steps());
            checked.retainAll(present);
        }
        title.setText(context.getString(R.string.list_title, n));
        empty.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
        recycler.setVisibility(n == 0 ? View.GONE : View.VISIBLE);
        actions.setVisibility(selecting ? View.VISIBLE : View.GONE);
        selectBar.setVisibility(selecting ? View.VISIBLE : View.GONE);
        selectMode.setText(selecting ? R.string.done : R.string.select);
        updateCount();
        adapter.notifyDataSetChanged();
        int sel = host.selected();
        if (sel >= 0 && sel < n) recycler.scrollToPosition(sel);
    }

    private void updateCount() {
        selectedCount.setText(context.getString(R.string.selected_count, checked.size()));
        int n = host.steps().size();
        selectAll.setText(n > 0 && checked.size() == n ? R.string.select_none : R.string.select_all);
    }

    private void setSelecting(boolean on) {
        selecting = on;
        checked.clear();
        if (isShown()) refresh();
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_step_row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            h.bind(position);
        }

        @Override
        public int getItemCount() {
            return host.steps().size();
        }
    }

    private final class Holder extends RecyclerView.ViewHolder {
        final View root;
        final TextView number, title, detail;
        final MaterialCheckBox check;
        final android.widget.ImageView pin;

        @SuppressLint("ClickableViewAccessibility")
        Holder(View v) {
            super(v);
            root = v.findViewById(R.id.rowRoot);
            number = v.findViewById(R.id.rowNumber);
            title = v.findViewById(R.id.rowTitle);
            detail = v.findViewById(R.id.rowDetail);
            check = v.findViewById(R.id.rowCheck);
            pin = v.findViewById(R.id.rowPin);
            pin.setOnClickListener(x -> {
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) host.pin(pos);
            });
            v.findViewById(R.id.rowHandle).setOnTouchListener((hv, e) -> {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) touchHelper.startDrag(this);
                return true;
            });
            root.setOnClickListener(x -> {
                int pos = getBindingAdapterPosition();
                if (pos == RecyclerView.NO_POSITION) return;
                if (selecting) {
                    Step st = host.steps().get(pos);
                    if (!checked.remove(st)) checked.add(st);
                    updateCount();
                    adapter.notifyItemChanged(pos);
                } else {
                    int before = host.selected();
                    host.select(pos);
                    if (before >= 0) adapter.notifyItemChanged(before);
                    adapter.notifyItemChanged(pos);
                }
            });
            root.setOnLongClickListener(x -> {
                int pos = getBindingAdapterPosition();
                if (pos == RecyclerView.NO_POSITION) return false;
                host.openDetail(pos);
                return true;
            });
        }

        void bind(int position) {
            Step s = host.steps().get(position);
            number.setText(String.valueOf(position + 1));
            boolean swipe = s.type == StepType.SWIPE;
            title.setText(StepDetailPanel.typeName(s.type));
            String pos = swipe
                    ? context.getString(R.string.row_pos_swipe, (int) s.x1, (int) s.y1, (int) s.x2, (int) s.y2)
                    : context.getString(R.string.row_pos_tap, (int) s.x1, (int) s.y1);
            if (s.type == StepType.WAIT_COLOR && s.wait != null) {
                detail.setText(context.getString(R.string.row_detail_wait, pos, s.wait.color & 0xFFFFFF,
                        context.getString(s.wait.appear ? R.string.wait_appear : R.string.wait_disappear),
                        s.wait.timeoutMs / 1000));
                if (s.wait.pointCount() > 1) {
                    detail.append(" · " + context.getString(s.wait.any ? R.string.wait_points_any_short
                            : R.string.wait_points_all_short, s.wait.pointCount()));
                }
            } else {
                detail.setText(context.getString(R.string.row_detail, pos, s.settings.repeatCount, s.settings.delayMs));
                if (com.tapmacro.model.StepExpect.isExcluded(s)) {
                    detail.append(" · " + context.getString(R.string.row_excluded));
                }
            }
            check.setVisibility(selecting ? View.VISIBLE : View.GONE);
            pin.setVisibility(selecting ? View.GONE : View.VISIBLE);
            boolean isPinned = position == host.pinned();
            pin.setImageTintList(android.content.res.ColorStateList.valueOf(isPinned ? 0xFFF57C00
                    : com.google.android.material.color.MaterialColors.getColor(pin,
                    com.google.android.material.R.attr.colorOnSurfaceVariant)));
            boolean isChecked = checked.contains(s);
            check.setChecked(isChecked);
            boolean highlighted = selecting ? isChecked : position == host.selected();
            root.setBackgroundResource(highlighted ? R.drawable.bg_row_selected : 0);
        }
    }

    /** 체크한 단계의 지금 번호 (오름차순) */
    List<Integer> checkedIndices() {
        List<Integer> l = new ArrayList<>();
        List<Step> steps = host.steps();
        for (int i = 0; i < steps.size(); i++) if (checked.contains(steps.get(i))) l.add(i);
        return l;
    }
}
