package com.tapmacro.editor;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.tapmacro.R;
import com.tapmacro.model.ExpectPixel;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepExpect;
import java.util.ArrayList;
import java.util.List;

/**
 * 단계 상세의 "기대 화면" 부분 (학습 및 정확도 향상, 탭·스와이프 단계).
 * 기대 픽셀 보기·지우기·직접 추가, 맞지 않을 때 동작, 이 단계 학습 초기화. 저장을 눌러야 단계에 적용된다.
 */
class ExpectForm {

    /** 스포이드로 위치·색 고르기 (near 근처에서 시작) */
    interface Picker {
        void pick(float[] near, EyedropperSession.Result result);
    }

    /** 화면 위에 범위 사각형 그리기 (initial에서 시작, null = 화면 전체) */
    interface AreaPicker {
        void pick(com.tapmacro.model.LearnArea initial, AreaPickerSession.Result result);
    }

    final LinearLayout root;
    private final Context c;
    private final TextView summary;
    private final com.google.android.material.materialswitch.MaterialSwitch excludeSwitch;
    /** 학습 때 본 장수·다른 장수 (고치지 않고 그대로 넘김) */
    private int shots, oddShots;
    private final LinearLayout rows;
    private final MaterialButton addButton, resetButton, areaButton, areaClear;
    private final TextView areaText;
    private AreaPicker areaPicker;
    /** 이 단계의 부분 범위 (고치는 중), null = 매크로 범위 */
    private com.tapmacro.model.LearnArea area;
    private com.tapmacro.model.LearnArea macroArea;
    private final RadioGroup onFail;
    private final TextInputLayout gotoStep;
    private final int idRetry = View.generateViewId(), idGoto = View.generateViewId(),
            idIgnore = View.generateViewId(), idStop = View.generateViewId();
    private Picker picker;
    /** 고치는 중인 사본 */
    private List<ExpectPixel> pixels = new ArrayList<>();
    private float[] stepPos;
    /** 매크로의 단계당 학습 점 수 */
    private int limit = StepExpect.DEFAULT_LEARN_PIXELS;

    ExpectForm(LinearLayout root) {
        this.root = root;
        this.c = root.getContext();
        int gap = Overlays.dp(c, 8);

        TextView title = new TextView(c);
        title.setText(R.string.expect_title);
        title.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleSmall);
        title.setPadding(0, Overlays.dp(c, 16), 0, 0);
        root.addView(title);

        excludeSwitch = new com.google.android.material.materialswitch.MaterialSwitch(c);
        excludeSwitch.setText(R.string.expect_exclude);
        excludeSwitch.setOnCheckedChangeListener((b, on) -> render());
        root.addView(excludeSwitch, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        summary = new TextView(c);
        summary.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
        summary.setPadding(0, Overlays.dp(c, 4), 0, gap);
        root.addView(summary);

        areaText = new TextView(c);
        areaText.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
        root.addView(areaText);
        LinearLayout areaRow = new LinearLayout(c);
        areaRow.setOrientation(LinearLayout.HORIZONTAL);
        areaButton = new MaterialButton(c, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        areaButton.setText(R.string.area_step_set);
        areaButton.setMaxLines(1);
        areaButton.setOnClickListener(v -> {
            if (areaPicker == null) return;
            areaPicker.pick(area != null ? area : macroArea, new AreaPickerSession.Result() {
                @Override
                public void picked(com.tapmacro.model.LearnArea a) {
                    area = a;
                    render();
                }

                @Override
                public void cancelled() {
                }
            });
        });
        areaRow.addView(areaButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        areaClear = new MaterialButton(c, null, com.google.android.material.R.attr.borderlessButtonStyle);
        areaClear.setText(R.string.area_step_clear);
        areaClear.setMaxLines(1);
        areaClear.setOnClickListener(v -> {
            area = null;
            render();
        });
        areaRow.addView(areaClear, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(areaRow);

        rows = new LinearLayout(c);
        rows.setOrientation(LinearLayout.VERTICAL);
        root.addView(rows);

        addButton = new MaterialButton(c, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        addButton.setText(R.string.expect_add);
        addButton.setIconResource(R.drawable.ic_add);
        addButton.setMaxLines(1);
        addButton.setOnClickListener(v -> pickNew());
        root.addView(addButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView failTitle = new TextView(c);
        failTitle.setText(R.string.expect_on_fail);
        failTitle.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelLarge);
        failTitle.setPadding(0, Overlays.dp(c, 12), 0, 0);
        root.addView(failTitle);

        onFail = new RadioGroup(c);
        onFail.setOrientation(RadioGroup.VERTICAL);
        addRadio(idRetry, R.string.expect_fail_retry);
        addRadio(idGoto, R.string.expect_fail_goto);
        addRadio(idIgnore, R.string.expect_fail_ignore);
        addRadio(idStop, R.string.expect_fail_stop);
        root.addView(onFail);

        gotoStep = new TextInputLayout(c, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        gotoStep.setHint(c.getString(R.string.expect_goto_hint));
        TextInputEditText edit = new TextInputEditText(gotoStep.getContext());
        edit.setInputType(InputType.TYPE_CLASS_NUMBER);
        edit.setMaxLines(1);
        gotoStep.addView(edit);
        root.addView(gotoStep);
        onFail.setOnCheckedChangeListener((g, id) -> gotoStep.setVisibility(id == idGoto ? View.VISIBLE : View.GONE));

        TextView failHelp = new TextView(c);
        failHelp.setText(c.getString(R.string.expect_fail_help, StepExpect.MAX_RETRIES));
        failHelp.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
        root.addView(failHelp);

        resetButton = new MaterialButton(c, null, com.google.android.material.R.attr.borderlessButtonStyle);
        resetButton.setText(R.string.expect_reset_step);
        resetButton.setMaxLines(1);
        resetButton.setOnClickListener(v -> {
            pixels.removeIf(p -> !p.manual);
            render();
        });
        root.addView(resetButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addRadio(int id, int text) {
        MaterialRadioButton b = new MaterialRadioButton(c);
        b.setId(id);
        b.setText(text);
        b.setMaxLines(1);
        onFail.addView(b);
    }

    void setAreaPicker(AreaPicker p) {
        this.areaPicker = p;
    }

    void setPicker(Picker picker) {
        this.picker = picker;
    }

    void fill(Step s, List<Step> steps, int learnLimit, com.tapmacro.model.LearnArea macroLearnArea) {
        limit = learnLimit;
        macroArea = macroLearnArea;
        area = s.expect != null && s.expect.area != null ? s.expect.area.copy() : null;
        stepPos = new float[]{s.x1, s.y1};
        pixels = new ArrayList<>();
        StepExpect e = s.expect;
        if (e != null) for (ExpectPixel p : e.pixels) pixels.add(p.copy());
        shots = e != null ? e.shots : 0;
        oddShots = e != null ? e.oddShots : 0;
        excludeSwitch.setChecked(e != null && e.excluded);
        StepExpect.OnFail f = e != null ? e.onFail : StepExpect.OnFail.RETRY;
        onFail.check(f == StepExpect.OnFail.GOTO ? idGoto : f == StepExpect.OnFail.IGNORE ? idIgnore
                : f == StepExpect.OnFail.STOP ? idStop : idRetry);
        int target = -1;
        if (e != null && e.gotoStepId != null) {
            for (int i = 0; i < steps.size(); i++) if (steps.get(i).id.equals(e.gotoStepId)) target = i;
        }
        gotoStep.getEditText().setText(target >= 0 ? String.valueOf(target + 1) : "");
        gotoStep.setError(null);
        gotoStep.setVisibility(f == StepExpect.OnFail.GOTO ? View.VISIBLE : View.GONE);
        render();
    }

    /** @return 입력이 잘못됐으면 false (step은 바뀌지 않음) */
    boolean readInto(Step s, List<Step> steps) {
        gotoStep.setError(null);
        int checked = onFail.getCheckedRadioButtonId();
        String gotoId = null;
        if (checked == idGoto) {
            int n;
            try {
                n = Integer.parseInt(String.valueOf(gotoStep.getEditText().getText()).trim());
            } catch (NumberFormatException e) {
                n = -1;
            }
            if (n < 1 || n > steps.size()) {
                gotoStep.setError(c.getString(R.string.err_range, 1, steps.size()));
                return false;
            }
            gotoId = steps.get(n - 1).id;
        }
        StepExpect e = new StepExpect();
        e.pixels = new ArrayList<>(pixels);
        e.onFail = checked == idGoto ? StepExpect.OnFail.GOTO : checked == idIgnore ? StepExpect.OnFail.IGNORE
                : checked == idStop ? StepExpect.OnFail.STOP : StepExpect.OnFail.RETRY;
        e.gotoStepId = gotoId;
        e.area = area;
        e.excluded = excludeSwitch.isChecked();
        // 학습 점을 이 창에서 지웠으면(초기화) 장수 기록도 처음부터
        boolean anyLearned = false;
        for (ExpectPixel p : pixels) if (!p.manual) anyLearned = true;
        e.shots = anyLearned ? shots : 0;
        e.oddShots = anyLearned ? oddShots : 0;
        s.expect = e.isEmpty() && e.onFail == StepExpect.OnFail.RETRY ? null : e;
        return true;
    }

    private void pickNew() {
        if (picker == null) return;
        float[] near = !pixels.isEmpty()
                ? new float[]{pixels.get(pixels.size() - 1).x, pixels.get(pixels.size() - 1).y} : stepPos;
        picker.pick(near, new EyedropperSession.Result() {
            @Override
            public void picked(int x, int y, int rgb) {
                if (manualCount() < StepExpect.MAX_MANUAL_PIXELS) pixels.add(ExpectPixel.manual(x, y, rgb));
                render();
            }

            @Override
            public void cancelled() {
            }
        });
    }

    private int manualCount() {
        int n = 0;
        for (ExpectPixel p : pixels) if (p.manual) n++;
        return n;
    }

    /** 줄: [색] (x, y) #RRGGBB · 확정 5/5   [✕] */
    private void render() {
        rows.removeAllViews();
        int sw = Overlays.dp(c, 24), gap = Overlays.dp(c, 8), b = Overlays.dp(c, 44);
        int learned = 0, confirmed = 0, manual = 0;
        for (ExpectPixel p : pixels) {
            if (p.manual) manual++;
            else {
                learned++;
                if (StepExpect.confirmed(p)) confirmed++;
            }
        }
        StepExpect tmp = new StepExpect();
        tmp.pixels = pixels;
        tmp.area = area;
        List<ExpectPixel> active = tmp.activeLearned(limit, macroArea);
        com.tapmacro.model.LearnArea shown = area != null ? area : macroArea;
        String where = shown == null ? c.getString(R.string.area_full_screen)
                : c.getString(R.string.area_rect, Math.round(shown.left), Math.round(shown.top),
                Math.round(shown.right), Math.round(shown.bottom));
        areaText.setText(c.getString(area != null ? R.string.area_step_own : R.string.area_step_macro, where));
        areaClear.setVisibility(area != null ? View.VISIBLE : View.GONE);
        summary.setText(pixels.isEmpty() ? c.getString(R.string.expect_empty)
                : c.getString(tmp.ready(limit, macroArea) ? R.string.expect_summary_ready : R.string.expect_summary_wait,
                learned, confirmed, manual, limit));
        tmp.shots = learned > 0 ? shots : 0;
        tmp.oddShots = learned > 0 ? oddShots : 0;
        if (excludeSwitch.isChecked()) {
            summary.setText(c.getString(R.string.expect_excluded_note) + "\n" + summary.getText());
        } else if (tmp.unstable()) {
            summary.append("\n" + c.getString(R.string.expect_unstable, tmp.oddShots, tmp.shots));
        }
        for (int i = 0; i < pixels.size(); i++) {
            final ExpectPixel p = pixels.get(i);
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(b);

            View swatch = new View(c);
            swatch.setBackgroundResource(R.drawable.bg_badge);
            swatch.setBackgroundTintList(ColorStateList.valueOf(0xFF000000 | p.color));
            row.addView(swatch, new LinearLayout.LayoutParams(sw, sw));

            TextView label = new TextView(c);
            boolean unused = !p.manual && !active.contains(p);
            String state = p.manual ? c.getString(R.string.expect_manual)
                    : unused ? c.getString(R.string.expect_unused, p.same, p.seen)
                    : c.getString(StepExpect.confirmed(p) ? R.string.expect_confirmed : R.string.expect_pending,
                    p.same, p.seen);
            label.setText(c.getString(R.string.expect_row, Math.round(p.x), Math.round(p.y), p.color, state));
            label.setMaxLines(1);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setPadding(gap, 0, gap, 0);
            label.setAlpha(unused ? 0.4f : p.manual || StepExpect.confirmed(p) ? 1f : 0.6f);
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            ImageButton del = new ImageButton(c);
            del.setImageResource(R.drawable.ic_close);
            del.setContentDescription(c.getString(R.string.expect_delete));
            TypedValue tv = new TypedValue();
            c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
            del.setBackgroundResource(tv.resourceId);
            del.setOnClickListener(v -> {
                pixels.remove(p);
                render();
            });
            row.addView(del, new LinearLayout.LayoutParams(b, b));
            rows.addView(row);
        }
        addButton.setVisibility(manual >= StepExpect.MAX_MANUAL_PIXELS ? View.GONE : View.VISIBLE);
        resetButton.setVisibility(learned > 0 ? View.VISIBLE : View.GONE);
    }
}
