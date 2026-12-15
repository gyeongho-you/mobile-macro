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

        /** 이 매크로의 단계당 학습 점 수 */
        int learnPixels();

        /** 매크로 전체 학습 범위 (null = 화면 전체) */
        com.tapmacro.model.LearnArea macroLearnArea();

        /** 화면 위에 학습 범위 사각형을 그리게 한다 */
        void pickArea(com.tapmacro.model.LearnArea initial, String title, AreaPickerSession.Result result);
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
    private final ExpectForm expectForm;
    private final TextView title, subtitle;
    private final View extra;
    /** 종류 바꾸기 (탭·스와이프 단계 하나를 볼 때만) */
    private final com.google.android.material.button.MaterialButtonToggleGroup typeGroup;
    /** 지금 고른 종류 (저장하면 적용) */
    private StepType chosenType;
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
        expectForm = new ExpectForm(content.findViewById(R.id.expectForm));
        expectForm.setPicker(this::pickNear);
        expectForm.setAreaPicker((initial, result) -> {
            if (single() == null) return;
            hide(); // 창이 범위를 가리지 않게
            host.pickArea(initial, context.getString(R.string.area_title_step), new AreaPickerSession.Result() {
                @Override
                public void picked(com.tapmacro.model.LearnArea area) {
                    result.picked(area);
                    attach();
                }

                @Override
                public void cancelled() {
                    result.cancelled();
                    attach();
                }
            });
        });
        waitForm.setPicker(this::pickNear);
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
        extra = content.findViewById(R.id.btnDetailMore);
        typeGroup = content.findViewById(R.id.detailType);
        typeGroup.addOnButtonCheckedListener((g, id, checked) -> {
            if (!checked || chosenType == null) return;
            StepType t = id == R.id.btnTypeSwipe ? StepType.SWIPE : StepType.TAP;
            if (t == chosenType) return;
            chosenType = t;
            // 누르는 시간만 새 종류의 기본값으로 (나머지 입력은 유지)
            StepSettings now = new StepSettings();
            if (form.readInto(now)) {
                StepSettings d = host.defaultsFor(t);
                now.durationMs = d.durationMs;
                now.randomDurationMs = d.randomDurationMs;
                form.fill(now);
            }
            form.setType(t);
        });
        extra.setOnClickListener(this::showMenu);

        content.findViewById(R.id.btnDetailCancel).setOnClickListener(v -> hide());
        content.findViewById(R.id.btnDetailSave).setOnClickListener(v -> save());
        resetDefaults = () -> {
            Step s = single();
            if (s == null) return;
            // 저장을 눌러야 적용
            if (s.type == StepType.WAIT_COLOR) {
                Step d = s.duplicate();
                d.settings = host.defaultsFor(StepType.TAP);
                com.tapmacro.model.WaitCondition w = new com.tapmacro.model.WaitCondition();
                w.color = s.wait.color; // 색과 함께 볼 지점은 유지
                for (com.tapmacro.model.WaitPoint p : s.wait.points) w.points.add(p.copy());
                w.any = s.wait.any;
                d.wait = w;
                waitForm.fill(d, host.steps());
            } else {
                form.fill(host.defaultsFor(s.type));
            }
        };

        params = Overlays.floating(0, 0, true);
        params.gravity = Gravity.CENTER;
        // 뒤를 어둡게 하지 않는다 (반투명 창 뒤로 마커가 비쳐 보이게)
        params.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL; // 창 밖 터치도 여기서 막음
    }

    private final Runnable resetDefaults;

    /** 열려 있는 ⋮ 메뉴 (창을 닫을 때 같이 닫는다) */
    private OverlayMenu menu;

    /** ⋮ 메뉴 (창 오른쪽 위, 그 아래로 열림) */
    private void showMenu(View anchor) {
        if (targets == null || targets.size() != 1) return;
        int index = targets.get(0);
        if (menu != null) menu.dismiss();
        OverlayMenu menu = new OverlayMenu(context, wm);
        this.menu = menu;
        menu.add(context.getString(R.string.test_step), () -> {
            if (save()) host.testStep(index);
        });
        menu.add(context.getString(R.string.duplicate), () -> {
            hide();
            host.duplicateStep(index);
        });
        menu.add(context.getString(R.string.reset_defaults), resetDefaults); // 저장을 눌러야 적용
        menu.add(context.getString(R.string.delete), () -> {
            List<Integer> t = targets;
            hide();
            host.deleteSteps(t);
        });
        menu.show(anchor);
    }

    /** 스포이드: 창을 숨기고 near(없으면 고른 위치, 단계 위치) 근처에서 시작, 끝나면 창을 다시 띄운다 */
    private void pickNear(float[] near, EyedropperSession.Result result) {
        Step s = single();
        if (s == null) return;
        hide(); // 창이 캡처에 찍히지 않게
        float sx = near != null ? near[0] : pickedPos != null ? pickedPos[0] : s.x1;
        float sy = near != null ? near[1] : pickedPos != null ? pickedPos[1] : s.y1;
        host.eyedropper(sx, sy, new EyedropperSession.Result() {
            @Override
            public void picked(int x, int y, int rgb) {
                result.picked(x, y, rgb);
                attach();
            }

            @Override
            public void cancelled() {
                result.cancelled();
                attach();
            }

            @Override
            public void unavailable() {
                result.unavailable();
                attach();
            }
        });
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
        chosenType = null; // 아래 check가 리스너를 부르지 않게
        typeGroup.setVisibility(isWait ? View.GONE : View.VISIBLE);
        typeGroup.check(s.type == StepType.SWIPE ? R.id.btnTypeSwipe : R.id.btnTypeTap);
        chosenType = isWait ? null : s.type;
        formRoot.setVisibility(isWait ? View.GONE : View.VISIBLE);
        waitForm.root.setVisibility(isWait ? View.VISIBLE : View.GONE);
        boolean showExpect = !isWait && com.tapmacro.VerifyPrefs.enabled(context);
        expectForm.root.setVisibility(showExpect ? View.VISIBLE : View.GONE);
        if (showExpect) expectForm.fill(s, host.steps(), host.learnPixels(), host.macroLearnArea());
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
        expectForm.root.setVisibility(View.GONE);
        typeGroup.setVisibility(View.GONE);
        chosenType = null;
        form.setBulk(true);
        form.setType(null);
        form.clear();
        extra.setVisibility(View.GONE);
        attach();
    }

    boolean isShown() {
        return Overlays.isAdded(frame);
    }

    void hide() {
        if (menu != null) {
            menu.dismiss();
            menu = null;
        }
        Overlays.remove(wm, frame);
    }

    private void attach() {
        ScreenInfo screen = ScreenInfo.of(context);
        params.width = Math.min(Math.round(screen.width * 0.92f), Overlays.dp(context, 440));
        params.height = Math.min(Math.round(screen.height * 0.8f), Overlays.dp(context, 620));
        if (Overlays.isAdded(frame)) wm.updateViewLayout(frame, params);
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
    /**
     * 탭 ↔ 스와이프. 탭→스와이프는 끝점을 화면 짧은 변의 1/4만큼 위(자리가 없으면 아래)에,
     * 스와이프→탭은 시작점 하나만 남긴다.
     */
    static void changeType(Step s, StepType to, int screenW, int screenH) {
        if (to == StepType.SWIPE) {
            float len = Math.min(screenW, screenH) * 0.25f;
            s.x2 = s.x1;
            s.y2 = s.y1 - len >= 0 ? s.y1 - len : Math.min(screenH - 1, s.y1 + len);
        } else {
            s.x2 = s.x1;
            s.y2 = s.y1;
        }
        s.type = to;
    }

    private void changeType(Step s, StepType to) {
        ScreenInfo screen = ScreenInfo.of(context);
        changeType(s, to, screen.width, screen.height);
    }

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
            Step st = steps.get(targets.get(0));
            StepSettings edited = st.settings.copy();
            if (!form.readInto(edited)) return false;
            if (expectForm.root.getVisibility() == View.VISIBLE && !expectForm.readInto(st, steps)) return false;
            st.settings = edited;
            if (chosenType != null && chosenType != st.type) changeType(st, chosenType);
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
