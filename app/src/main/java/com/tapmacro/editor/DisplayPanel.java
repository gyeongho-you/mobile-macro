package com.tapmacro.editor;

import android.content.Context;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;
import android.widget.TextView;
import com.tapmacro.R;
import com.tapmacro.ScreenInfo;

/** 마커 표시 옵션 패널. 바꾸면 바로 적용·저장된다. */
final class DisplayPanel {

    private final Context context;
    private final WindowManager wm;
    private final PanelFrame frame;
    private final WindowManager.LayoutParams params;

    DisplayPanel(Context themed, WindowManager wm, OverlayPrefs prefs, Runnable onChanged) {
        this.context = themed;
        this.wm = wm;
        frame = new PanelFrame(themed);
        View content = LayoutInflater.from(themed).inflate(R.layout.panel_display, frame, false);
        frame.addView(content);
        frame.setOnBack(this::hide);

        MaterialSwitch order = content.findViewById(R.id.swOrderLines);
        MaterialSwitch group = content.findViewById(R.id.swGroup);
        MaterialSwitch near = content.findViewById(R.id.swNear);
        MaterialSwitch keep = content.findViewById(R.id.swHiddenKeep);
        MaterialButtonToggleGroup run = content.findViewById(R.id.runDisplayToggle);

        order.setChecked(prefs.orderLines);
        group.setChecked(prefs.groupOverlaps);
        near.setChecked(prefs.nearSelectedOnly);
        keep.setChecked(prefs.hiddenKeepActive);
        run.check(prefs.runDisplay == OverlayPrefs.RunDisplay.HIDDEN ? R.id.btnRunHidden
                : prefs.runDisplay == OverlayPrefs.RunDisplay.ALL ? R.id.btnRunAll : R.id.btnRunCurrent);

        Runnable apply = () -> {
            prefs.orderLines = order.isChecked();
            prefs.groupOverlaps = group.isChecked();
            prefs.nearSelectedOnly = near.isChecked();
            prefs.hiddenKeepActive = keep.isChecked();
            int id = run.getCheckedButtonId();
            prefs.runDisplay = id == R.id.btnRunHidden ? OverlayPrefs.RunDisplay.HIDDEN
                    : id == R.id.btnRunAll ? OverlayPrefs.RunDisplay.ALL : OverlayPrefs.RunDisplay.CURRENT;
            prefs.save(context);
            onChanged.run();
        };
        order.setOnCheckedChangeListener((b, c) -> apply.run());
        group.setOnCheckedChangeListener((b, c) -> apply.run());
        near.setOnCheckedChangeListener((b, c) -> apply.run());
        keep.setOnCheckedChangeListener((b, c) -> apply.run());
        run.addOnButtonCheckedListener((g, id, isChecked) -> {
            if (isChecked) apply.run();
        });
        content.findViewById(R.id.btnDisplayClose).setOnClickListener(v -> hide());

        // 녹화 옵션
        MaterialSwitch recordPass = content.findViewById(R.id.swRecordPass);
        Slider slop = content.findViewById(R.id.sliderTapSlop);
        TextView slopText = content.findViewById(R.id.txtTapSlop);
        recordPass.setChecked(prefs.recordPassThrough);
        int start = Math.max(4, Math.min(48, prefs.recordTapSlopDp / 2 * 2));
        slop.setValue(start);
        slopText.setText(context.getString(R.string.record_tap_slop, start));
        recordPass.setOnCheckedChangeListener((b, c) -> {
            prefs.recordPassThrough = c;
            prefs.save(context);
        });
        slop.addOnChangeListener((s, value, fromUser) -> {
            prefs.recordTapSlopDp = Math.round(value);
            slopText.setText(context.getString(R.string.record_tap_slop, prefs.recordTapSlopDp));
            prefs.save(context);
        });

        // 진하기·투명도 (마커 / 툴바 / 단계 목록)
        Slider barOp = content.findViewById(R.id.sliderBarOpacity);
        Slider panelOp = content.findViewById(R.id.sliderPanelOpacity);
        Slider listOp = content.findViewById(R.id.sliderListClear);
        TextView barOpText = content.findViewById(R.id.txtBarOpacity);
        TextView panelOpText = content.findViewById(R.id.txtPanelOpacity);
        TextView listOpText = content.findViewById(R.id.txtListClear);
        barOp.setValue(Math.round(prefs.markerOpacity / 5f) * 5);
        panelOp.setValue(Math.round(prefs.toolbarClear / 5f) * 5);
        listOp.setValue(Math.round(prefs.listClear / 5f) * 5);
        barOpText.setText(context.getString(R.string.opacity_marker, prefs.markerOpacity));
        panelOpText.setText(context.getString(R.string.clear_toolbar, prefs.toolbarClear));
        listOpText.setText(context.getString(R.string.clear_list, prefs.listClear));
        barOp.addOnChangeListener((s, value, fromUser) -> {
            prefs.markerOpacity = OverlayPrefs.clampMarker(Math.round(value));
            barOpText.setText(context.getString(R.string.opacity_marker, prefs.markerOpacity));
            onChanged.run();
        });
        panelOp.addOnChangeListener((s, value, fromUser) -> {
            prefs.toolbarClear = OverlayPrefs.clampClear(Math.round(value));
            panelOpText.setText(context.getString(R.string.clear_toolbar, prefs.toolbarClear));
            onChanged.run();
        });
        listOp.addOnChangeListener((s, value, fromUser) -> {
            prefs.listClear = OverlayPrefs.clampClear(Math.round(value));
            listOpText.setText(context.getString(R.string.clear_list, prefs.listClear));
            onChanged.run();
        });
        // 끌기가 끝났을 때만 저장 (끄는 동안 파일을 계속 쓰지 않게)
        Slider.OnSliderTouchListener saveOnRelease = new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(Slider s) {
            }

            @Override
            public void onStopTrackingTouch(Slider s) {
                prefs.save(context);
            }
        };
        barOp.addOnSliderTouchListener(saveOnRelease);
        panelOp.addOnSliderTouchListener(saveOnRelease);
        listOp.addOnSliderTouchListener(saveOnRelease);

        params = Overlays.floating(0, WindowManager.LayoutParams.WRAP_CONTENT, false);
        params.gravity = Gravity.CENTER;
    }

    boolean isShown() {
        return Overlays.isAdded(frame);
    }

    void show() {
        ScreenInfo screen = ScreenInfo.of(context);
        params.width = Math.min(Math.round(screen.width * 0.92f), Overlays.dp(context, 400));
        if (Overlays.isAdded(frame)) wm.updateViewLayout(frame, params);
        else wm.addView(frame, params);
    }

    void hide() {
        Overlays.remove(wm, frame);
    }
}
