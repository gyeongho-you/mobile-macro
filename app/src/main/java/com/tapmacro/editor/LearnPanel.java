package com.tapmacro.editor;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.tapmacro.R;
import com.tapmacro.ScreenInfo;
import com.tapmacro.model.LearnArea;
import com.tapmacro.model.LearnStats;
import com.tapmacro.model.Macro;
import com.tapmacro.model.RunSettings;

/**
 * 🎓 학습 창 (편집 툴바의 학습 버튼, 학습 기능을 켰을 때만).
 * 이 매크로의 학습 모드(끔/학습/검사), 학습 범위, 학습 정보, 단계별로 보기, 학습 초기화.
 */
final class LearnPanel {

    private final Context context;
    private final WindowManager wm;
    private final EditorController host;
    private final PanelFrame frame;
    private final WindowManager.LayoutParams params;
    private final MaterialButtonToggleGroup modes;
    private final MaterialButton off, learn, check;
    private final TextView modeDesc, areaText, infoText;
    private boolean filling;

    LearnPanel(Context themed, WindowManager wm, EditorController host) {
        this.context = themed;
        this.wm = wm;
        this.host = host;
        frame = new PanelFrame(themed);
        frame.setOnBack(this::hide);
        int pad = Overlays.dp(themed, 16);

        LinearLayout root = new LinearLayout(themed);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = text(com.google.android.material.R.style.TextAppearance_Material3_TitleLarge);
        title.setText(R.string.learn_panel_title);
        root.addView(title);

        modes = new MaterialButtonToggleGroup(themed);
        modes.setSingleSelection(true);
        modes.setSelectionRequired(true);
        off = modeButton(R.string.verify_off);
        learn = modeButton(R.string.verify_learn);
        check = modeButton(R.string.verify_check);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = Overlays.dp(themed, 12);
        root.addView(modes, mlp);
        modes.addOnButtonCheckedListener((g, id, on) -> {
            if (!on || filling) return;
            host.setVerifyMode(id == learn.getId() ? RunSettings.VERIFY_LEARN
                    : id == check.getId() ? RunSettings.VERIFY_CHECK : RunSettings.VERIFY_OFF);
            refresh();
        });
        modeDesc = text(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
        modeDesc.setPadding(0, Overlays.dp(themed, 6), 0, 0);
        root.addView(modeDesc);

        TextView areaTitle = text(R.style.TextAppearance_TapMacro_Section);
        areaTitle.setText(R.string.learn_area_title);
        areaTitle.setPadding(0, pad, 0, 0);
        root.addView(areaTitle);
        LinearLayout areaRow = new LinearLayout(themed);
        areaRow.setGravity(Gravity.CENTER_VERTICAL);
        areaText = text(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
        areaRow.addView(areaText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        MaterialButton pick = new MaterialButton(themed, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        pick.setText(R.string.learn_area_pick);
        pick.setMaxLines(1);
        pick.setOnClickListener(v -> host.pickLearnAreaFromPanel());
        areaRow.addView(pick);
        root.addView(areaRow);

        TextView infoTitle = text(R.style.TextAppearance_TapMacro_Section);
        infoTitle.setText(R.string.learn_info_title);
        infoTitle.setPadding(0, pad, 0, 0);
        root.addView(infoTitle);
        infoText = text(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
        infoText.setLineSpacing(0, 1.25f);
        root.addView(infoText);

        // 버튼 세 개는 세로로 (한 줄에 두면 좁은 화면에서 글자가 접힌다)
        MaterialButton steps = stacked(R.string.learn_show_steps, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        steps.setOnClickListener(v -> host.showStepsFromPanel());
        LinearLayout.LayoutParams first = (LinearLayout.LayoutParams) steps.getLayoutParams();
        first.topMargin = pad;
        root.addView(steps, first);
        MaterialButton reset = stacked(R.string.learn_reset, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        reset.setOnClickListener(v -> host.confirmResetLearningFromPanel());
        root.addView(reset);
        MaterialButton close = stacked(R.string.close, com.google.android.material.R.attr.borderlessButtonStyle);
        close.setOnClickListener(v -> hide());
        root.addView(close);

        ScrollView scroll = new ScrollView(themed);
        scroll.setBackgroundResource(R.drawable.bg_panel);
        scroll.setElevation(Overlays.dp(themed, 8));
        scroll.addView(root);
        frame.addView(scroll);

        params = Overlays.floating(0, WindowManager.LayoutParams.WRAP_CONTENT, false);
        params.gravity = Gravity.CENTER;
    }

    private TextView text(int style) {
        TextView t = new TextView(context);
        t.setTextAppearance(style);
        return t;
    }

    private MaterialButton modeButton(int label) {
        MaterialButton b = new MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setId(View.generateViewId());
        b.setText(label);
        b.setMaxLines(1);
        modes.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return b;
    }

    private MaterialButton stacked(int label, int styleAttr) {
        MaterialButton b = new MaterialButton(context, null, styleAttr);
        b.setText(label);
        b.setMaxLines(1);
        b.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return b;
    }

    /** 지금 매크로 값으로 채운다 */
    void refresh() {
        Macro m = host.learnMacro();
        RunSettings run = m.run != null ? m.run : new RunSettings();
        filling = true;
        modes.check(run.verifyMode == RunSettings.VERIFY_LEARN ? learn.getId()
                : run.verifyMode == RunSettings.VERIFY_CHECK ? check.getId() : off.getId());
        filling = false;
        modeDesc.setText(run.verifyMode == RunSettings.VERIFY_LEARN ? R.string.learn_mode_desc_learn
                : run.verifyMode == RunSettings.VERIFY_CHECK ? R.string.learn_mode_desc_check
                : R.string.learn_mode_desc_off);
        LearnArea a = run.learnArea;
        areaText.setText(a == null ? context.getString(R.string.area_full_screen)
                : context.getString(R.string.area_rect, Math.round(a.left), Math.round(a.top),
                Math.round(a.right), Math.round(a.bottom)));
        infoText.setText(info(context, m));
    }

    /** 학습 정보 글자 (여러 줄) */
    static String info(Context c, Macro m) {
        RunSettings run = m.run != null ? m.run : new RunSettings();
        LearnStats s = LearnStats.of(m);
        StringBuilder sb = new StringBuilder();
        sb.append(c.getString(R.string.learn_info_applied, run.learnApplied));
        sb.append('\n').append(run.lastLearnedAt > 0
                ? c.getString(R.string.learn_info_last, when(c, run.lastLearnedAt))
                : c.getString(R.string.learn_info_never));
        sb.append('\n').append(c.getString(R.string.learn_info_ready, s.ready, s.total));
        if (s.excluded > 0) sb.append(" · ").append(c.getString(R.string.verify_excluded, s.excluded));
        sb.append('\n').append(c.getString(R.string.learn_info_points, s.confirmed, run.learnPixels));
        sb.append('\n');
        if (run.lastCheckAt <= 0) sb.append(c.getString(R.string.learn_info_check_none));
        else if (run.lastCheckFailed) sb.append(c.getString(R.string.learn_info_check_failed, when(c, run.lastCheckAt)));
        else if (run.lastCheckRetries == 0) sb.append(c.getString(R.string.learn_info_check_ok, when(c, run.lastCheckAt)));
        else sb.append(c.getString(R.string.learn_info_check_retried, when(c, run.lastCheckAt), run.lastCheckRetries));
        return sb.toString();
    }

    private static String when(Context c, long ms) {
        return android.text.format.DateUtils.formatDateTime(c, ms,
                android.text.format.DateUtils.FORMAT_SHOW_DATE | android.text.format.DateUtils.FORMAT_SHOW_TIME
                        | android.text.format.DateUtils.FORMAT_ABBREV_MONTH);
    }

    void show() {
        refresh();
        ScreenInfo screen = ScreenInfo.of(context);
        params.width = Math.min(Math.round(screen.width * 0.92f), Overlays.dp(context, 400));
        if (Overlays.isAdded(frame)) wm.updateViewLayout(frame, params);
        else wm.addView(frame, params);
    }

    void hide() {
        boolean was = Overlays.isAdded(frame);
        Overlays.remove(wm, frame);
        if (was) host.onLearnPanelClosed();
    }

    boolean isShown() {
        return Overlays.isAdded(frame);
    }
}
