package com.tapmacro.editor;

import android.content.Context;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import com.tapmacro.R;
import com.tapmacro.ScreenInfo;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.StepType;

import java.util.List;

/**
 * 단계 상세 설정 창. 마커나 목록 항목을 길게 누르면 열린다.
 * 단계 하나: 현재 값 표시 → 저장/취소, 기본값으로 되돌리기, 테스트, 복제, 삭제.
 * 일괄 수정: 빈 칸 = 그대로, 입력한 칸만 선택한 단계 모두에 적용.
 * 입력칸이 있어서 이 창만 포커스를 받는다(키보드).
 */
final class StepDetailPanel {

    interface Host {
        List<Step> steps();

        StepSettings defaultsFor(StepType type);

        void onStepsChanged();

        void testStep(int index);

        void duplicateStep(int index);

        void deleteSteps(List<Integer> indices);

        /** 스포이드: 오버레이를 숨기고 화면을 멈춘 채 위치·색을 고른다 ((x, y)에서 시작). */
        void eyedropper(float x, float y, EyedropperSession.Result result);
    }

    /** 스포이드로 고른 위치 (저장을 눌러야 단계에 적용). 없으면 null. */
    private float[] pickedPos;

    private final Context context;
    private final WindowManager wm;
    private final Host host;
    private final PanelFrame frame;
    private final SettingsForm form;
    private final View formRoot;
    private final WaitForm waitForm;
    private final TextView title, subtitle;
    private final View extra;
    private final WindowManager.LayoutParams params;

    private List<Integer> targets;

    StepDetailPanel(Context themed, WindowManager wm, Host host) {
        this.context = themed;
        this.wm = wm;
        this.host = host;
        frame = new PanelFrame(themed);
        View content = LayoutInflater.from(themed).inflate(R.layout.panel_step_detail, frame, false);
        frame.addView(content);
        frame.setOnBack(this::hide);

        formRoot = content.findViewById(R.id.detailForm);
        form = new SettingsForm(formRoot);
        waitForm = new WaitForm(content.findViewById(R.id.waitForm));
        waitForm.pickButton.setOnClickListener(v -> {
            Step s = single();
            if (s == null) return;
            hide(); // 창이 캡처에 찍히지 않게
            float sx = pickedPos != null ? pickedPos[0] : s.x1, sy = pickedPos != null ? pickedPos[1] : s.y1;
            host.eyedropper(sx, sy, new EyedropperSession.Result() {
                @Override
                public void picked(int x, int y, int rgb) {
                    pickedPos = new float[]{x, y};
                    waitForm.setColor(rgb);
                    subtitle.setText(context.getString(R.string.detail_pos_tap_picked, x, y));
                    attach();
                }

                @Override
                public void cancelled() {
                    attach();
                }
            });
        });
        title = content.findViewById(R.id.detailTitle);
        subtitle = content.findViewById(R.id.detailSubtitle);
        extra = content.findViewById(R.id.detailExtra);

        content.findViewById(R.id.btnDetailClose).setOnClickListener(v -> hide());
        content.findViewById(R.id.btnDetailCancel).setOnClickListener(v -> hide());
        content.findViewById(R.id.btnDetailSave).setOnClickListener(v -> save());
        content.findViewById(R.id.btnResetDefaults).setOnClickListener(v -> {
            Step s = single();
            if (s == null) return;
            // 저장을 눌러야 적용
            if (s.type == StepType.WAIT_COLOR) {
                Step d = s.duplicate();
                d.settings = host.defaultsFor(StepType.TAP);
                com.tapmacro.model.WaitCondition w = new com.tapmacro.model.WaitCondition();
                w.color = s.wait.color; // 색은 유지
                d.wait = w;
                waitForm.fill(d, host.steps());
            } else {
                form.fill(host.defaultsFor(s.type));
            }
        });
        content.findViewById(R.id.btnTestStep).setOnClickListener(v -> {
            if (targets.size() != 1) return;
            int index = targets.get(0);
            if (!save()) return;
            host.testStep(index);
        });
        content.findViewById(R.id.btnDuplicateStep).setOnClickListener(v -> {
            if (targets.size() != 1) return;
            int index = targets.get(0);
            hide();
            host.duplicateStep(index);
        });
        content.findViewById(R.id.btnDeleteStep).setOnClickListener(v -> {
            List<Integer> t = targets;
            hide();
            host.deleteSteps(t);
        });

        params = Overlays.floating(0, 0, true);
        params.gravity = Gravity.CENTER;
        params.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
        params.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL; // 창 밖 터치도 여기서 막음
        params.dimAmount = 0.4f;
    }

    void showSingle(int index) {
        pickedPos = null;
        targets = java.util.Collections.singletonList(index);
        Step s = host.steps().get(index);
        title.setText(context.getString(R.string.detail_title, index + 1, context.getString(typeName(s.type))));
        subtitle.setText(s.type == StepType.SWIPE
                ? context.getString(R.string.detail_pos_swipe, (int) s.x1, (int) s.y1, (int) s.x2, (int) s.y2)
                : context.getString(R.string.detail_pos_tap, (int) s.x1, (int) s.y1));
        boolean isWait = s.type == StepType.WAIT_COLOR;
        formRoot.setVisibility(isWait ? View.GONE : View.VISIBLE);
        waitForm.root.setVisibility(isWait ? View.VISIBLE : View.GONE);
        if (isWait) {
            waitForm.fill(s, host.steps());
        } else {
            form.setBulk(false);
            form.setType(s.type);
            form.fill(s.settings);
        }
        extra.setVisibility(View.VISIBLE);
        attach();
    }

    void showBulk(List<Integer> indices) {
        pickedPos = null;
        if (indices.isEmpty()) return;
        if (indices.size() == 1) {
            showSingle(indices.get(0));
            return;
        }
        targets = new java.util.ArrayList<>(indices);
        title.setText(context.getString(R.string.bulk_title, indices.size()));
        subtitle.setText(R.string.bulk_desc);
        formRoot.setVisibility(View.VISIBLE);
        waitForm.root.setVisibility(View.GONE);
        form.setBulk(true);
        form.setType(null);
        form.clear();
        extra.setVisibility(View.GONE);
        attach();
    }

    boolean isShown() {
        return frame.isAttachedToWindow();
    }

    void hide() {
        Overlays.remove(wm, frame);
    }

    private void attach() {
        ScreenInfo screen = ScreenInfo.of(context);
        params.width = Math.min(Math.round(screen.width * 0.92f), Overlays.dp(context, 440));
        params.height = Math.min(Math.round(screen.height * 0.8f), Overlays.dp(context, 620));
        if (frame.isAttachedToWindow()) wm.updateViewLayout(frame, params);
        else wm.addView(frame, params);
        frame.requestFocus();
    }

    static int typeName(StepType type) {
        if (type == StepType.SWIPE) return R.string.type_swipe;
        if (type == StepType.WAIT_COLOR) return R.string.type_wait;
        return R.string.type_tap;
    }

    private Step single() {
        return targets != null && targets.size() == 1 ? host.steps().get(targets.get(0)) : null;
    }

    /** @return 저장했으면 true (입력 오류가 있으면 창을 그대로 둠) */
    private boolean save() {
        List<Step> steps = host.steps();
        if (targets.size() == 1 && steps.get(targets.get(0)).type == StepType.WAIT_COLOR) {
            Step w = steps.get(targets.get(0));
            if (!waitForm.readInto(w, steps)) return false;
            if (pickedPos != null) {
                w.x1 = w.x2 = pickedPos[0];
                w.y1 = w.y2 = pickedPos[1];
            }
        } else if (targets.size() == 1) {
            StepSettings edited = steps.get(targets.get(0)).settings.copy();
            if (!form.readInto(edited)) return false;
            steps.get(targets.get(0)).settings = edited;
        } else {
            // 입력 검사를 먼저 한 번 하고, 통과하면 각 단계에 적용
            if (!form.readInto(new StepSettings())) return false;
            for (int i : targets) form.readInto(steps.get(i).settings);
        }
        hide();
        host.onStepsChanged();
        return true;
    }
}
