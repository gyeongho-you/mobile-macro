package com.tapmacro.editor;

import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.textfield.TextInputLayout;
import com.tapmacro.R;
import com.tapmacro.model.Step;
import com.tapmacro.model.WaitCondition;
import com.tapmacro.model.WaitPoint;

import java.util.ArrayList;
import java.util.List;

/** view_wait_form 레이아웃 ↔ 색 대기 단계 (조건 + 단계 전 지연). */
final class WaitForm {

    final View root;
    final View pickButton;
    private final View swatch;
    private final TextInputLayout color, tolerance, timeout, delay, gotoStep;
    private final MaterialButtonToggleGroup mode, onTimeout, match;
    private final android.widget.LinearLayout pointRows;
    private final View addPoint;
    /** 편집 중인 추가 지점 (저장 전) */
    private final List<WaitPoint> points = new ArrayList<>();

    /** 스포이드로 점 하나를 고른다. near는 시작 위치(null이면 단계 위치). */
    interface Picker {
        void pick(float[] near, EyedropperSession.Result result);
    }

    private Picker picker;

    void setPicker(Picker p) {
        picker = p;
    }

    WaitForm(View root) {
        this.root = root;
        swatch = root.findViewById(R.id.waitSwatch);
        color = root.findViewById(R.id.fWaitColor);
        tolerance = root.findViewById(R.id.fWaitTolerance);
        timeout = root.findViewById(R.id.fWaitTimeout);
        delay = root.findViewById(R.id.fWaitDelay);
        gotoStep = root.findViewById(R.id.fWaitGoto);
        mode = root.findViewById(R.id.waitModeToggle);
        onTimeout = root.findViewById(R.id.timeoutToggle);
        pickButton = root.findViewById(R.id.btnPickColor);
        match = root.findViewById(R.id.waitMatchToggle);
        pointRows = root.findViewById(R.id.waitPoints);
        addPoint = root.findViewById(R.id.btnAddWaitPoint);
        addPoint.setOnClickListener(v -> {
            if (points.size() >= WaitCondition.MAX_POINTS - 1) {
                android.widget.Toast.makeText(root.getContext(), root.getContext().getString(
                        R.string.wait_points_full, WaitCondition.MAX_POINTS), android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            pickPoint(-1);
        });

        onTimeout.addOnButtonCheckedListener((g, id, checked) -> {
            if (checked) gotoStep.setVisibility(id == R.id.btnTimeoutGoto ? View.VISIBLE : View.GONE);
        });
        color.getEditText().addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                Integer c = parseColor(s.toString());
                if (c != null) swatch.setBackgroundTintList(ColorStateList.valueOf(0xFF000000 | c));
            }
        });
    }

    void fill(Step step, List<Step> steps) {
        WaitCondition w = step.wait != null ? step.wait : new WaitCondition();
        setColor(w.color);
        tolerance.getEditText().setText(String.valueOf(w.tolerance));
        timeout.getEditText().setText(String.valueOf(w.timeoutMs / 1000));
        delay.getEditText().setText(String.valueOf(step.settings.delayMs));
        mode.check(w.appear ? R.id.btnWaitAppear : R.id.btnWaitDisappear);
        int target = -1;
        for (int i = 0; i < steps.size(); i++) {
            if (steps.get(i).id.equals(w.gotoStepId)) target = i;
        }
        gotoStep.getEditText().setText(target >= 0 ? String.valueOf(target + 1) : "");
        onTimeout.check(w.onTimeout == WaitCondition.OnTimeout.NEXT ? R.id.btnTimeoutNext
                : w.onTimeout == WaitCondition.OnTimeout.GOTO ? R.id.btnTimeoutGoto : R.id.btnTimeoutStop);
        gotoStep.setVisibility(w.onTimeout == WaitCondition.OnTimeout.GOTO ? View.VISIBLE : View.GONE);
        points.clear();
        if (w.points != null) for (WaitPoint p : w.points) points.add(p.copy());
        match.check(w.any ? R.id.btnMatchAny : R.id.btnMatchAll);
        renderPoints();
        clearErrors();
    }

    /** index: 다시 고를 지점, -1이면 새로 추가 */
    private void pickPoint(int index) {
        if (picker == null) return;
        float[] near = index >= 0 ? new float[]{points.get(index).x, points.get(index).y}
                : !points.isEmpty() ? new float[]{points.get(points.size() - 1).x, points.get(points.size() - 1).y} : null;
        picker.pick(near, new EyedropperSession.Result() {
            @Override
            public void picked(int x, int y, int rgb) {
                if (index >= 0 && index < points.size()) {
                    WaitPoint p = points.get(index);
                    p.x = x;
                    p.y = y;
                    p.color = rgb & 0xFFFFFF;
                } else if (points.size() < WaitCondition.MAX_POINTS - 1) {
                    points.add(new WaitPoint(x, y, rgb, true));
                }
                renderPoints();
            }

            @Override
            public void cancelled() {
            }
        });
    }

    /** 추가 지점 줄: [색] 2 · #RRGGBB (x, y)   [이 색 / 이 색 아님] [✕] */
    private void renderPoints() {
        android.content.Context c = root.getContext();
        pointRows.removeAllViews();
        int sw = Overlays.dp(c, 24), gap = Overlays.dp(c, 8);
        for (int i = 0; i < points.size(); i++) {
            final int idx = i;
            WaitPoint p = points.get(i);
            android.widget.LinearLayout row = new android.widget.LinearLayout(c);
            row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Overlays.dp(c, 44));

            View swatchView = new View(c);
            swatchView.setBackgroundResource(R.drawable.bg_badge);
            swatchView.setBackgroundTintList(ColorStateList.valueOf(0xFF000000 | p.color));
            row.addView(swatchView, new android.widget.LinearLayout.LayoutParams(sw, sw));

            android.widget.TextView label = new android.widget.TextView(c);
            label.setText(c.getString(R.string.wait_point_row, i + 2, p.color, Math.round(p.x), Math.round(p.y)));
            label.setMaxLines(1);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setPadding(gap, 0, gap, 0);
            label.setMinHeight(Overlays.dp(c, 44));
            label.setGravity(android.view.Gravity.CENTER_VERTICAL);
            label.setOnClickListener(v -> pickPoint(idx));
            row.addView(label, new android.widget.LinearLayout.LayoutParams(0,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            com.google.android.material.button.MaterialButton cond = new com.google.android.material.button.MaterialButton(
                    c, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            cond.setText(p.appear ? R.string.wait_point_is : R.string.wait_point_not);
            cond.setMaxLines(1);
            cond.setOnClickListener(v -> {
                p.appear = !p.appear;
                renderPoints();
            });
            row.addView(cond, new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));

            android.widget.ImageButton del = new android.widget.ImageButton(c);
            del.setImageResource(R.drawable.ic_close);
            del.setContentDescription(c.getString(R.string.wait_point_delete));
            android.util.TypedValue tv = new android.util.TypedValue();
            c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
            del.setBackgroundResource(tv.resourceId);
            del.setOnClickListener(v -> {
                points.remove(idx);
                renderPoints();
            });
            int b = Overlays.dp(c, 44);
            row.addView(del, new android.widget.LinearLayout.LayoutParams(b, b));
            pointRows.addView(row);
        }
        match.setVisibility(points.isEmpty() ? View.GONE : View.VISIBLE);
        addPoint.setVisibility(points.size() >= WaitCondition.MAX_POINTS - 1 ? View.GONE : View.VISIBLE);
    }

    void setColor(int rgb) {
        color.getEditText().setText(String.format("%06X", rgb & 0xFFFFFF));
    }

    /** @return 입력이 잘못됐으면 false (오류 표시, step은 바뀌지 않음) */
    boolean readInto(Step step, List<Step> steps) {
        clearErrors();
        boolean ok = true;
        Integer c = parseColor(String.valueOf(color.getEditText().getText()));
        if (c == null) {
            color.setError(root.getContext().getString(R.string.err_color));
            ok = false;
        }
        Long tol = number(tolerance, 0, 255);
        Long sec = number(timeout, 1, 3600);
        Long del = number(delay, 0, 3_600_000);
        if (tol == null || sec == null || del == null) ok = false;
        int checked = onTimeout.getCheckedButtonId();
        String gotoId = null;
        if (checked == R.id.btnTimeoutGoto) {
            Long n = number(gotoStep, 1, steps.size());
            if (n == null) ok = false;
            else gotoId = steps.get((int) (n - 1)).id;
        }
        if (!ok) return false;

        WaitCondition w = new WaitCondition();
        w.color = c;
        w.tolerance = (int) (long) tol;
        w.timeoutMs = sec * 1000;
        w.appear = mode.getCheckedButtonId() != R.id.btnWaitDisappear;
        w.onTimeout = checked == R.id.btnTimeoutNext ? WaitCondition.OnTimeout.NEXT
                : checked == R.id.btnTimeoutGoto ? WaitCondition.OnTimeout.GOTO : WaitCondition.OnTimeout.STOP;
        w.gotoStepId = gotoId;
        for (WaitPoint p : points) w.points.add(p.copy());
        w.any = match.getCheckedButtonId() == R.id.btnMatchAny;
        w.normalize();
        step.wait = w;
        step.settings.delayMs = del;
        return true;
    }

    private Long number(TextInputLayout f, long min, long max) {
        String s = String.valueOf(f.getEditText().getText()).trim();
        try {
            long n = Long.parseLong(s);
            if (n >= min && n <= max) return n;
        } catch (NumberFormatException ignored) {
            // 아래에서 오류 표시
        }
        f.setError(root.getContext().getString(R.string.err_range, min, max));
        return null;
    }

    private void clearErrors() {
        for (TextInputLayout f : new TextInputLayout[]{color, tolerance, timeout, delay, gotoStep}) f.setError(null);
    }

    static Integer parseColor(String hex) {
        String s = hex.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() != 6) return null;
        try {
            return Integer.parseInt(s, 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
