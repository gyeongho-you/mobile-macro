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

import java.util.List;

/** view_wait_form 레이아웃 ↔ 색 대기 단계 (조건 + 단계 전 지연). */
final class WaitForm {

    final View root;
    final View pickButton;
    private final View swatch;
    private final TextInputLayout color, tolerance, timeout, delay, gotoStep;
    private final MaterialButtonToggleGroup mode, onTimeout;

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
        clearErrors();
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
