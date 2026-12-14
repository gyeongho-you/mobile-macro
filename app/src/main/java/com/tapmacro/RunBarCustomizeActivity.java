package com.tapmacro;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.tapmacro.editor.OverlayBar;
import com.tapmacro.editor.OverlayPrefs;
import com.tapmacro.editor.Overlays;

/**
 * 실행 막대 꾸미기 (앱 설정 탭): 두께와, 오른쪽에 보일 글자(진행·모드·진행 줄·시간·대기 초).
 * ⏸ ⏹은 항상 있다. 켠 글자가 들어갈 빈자리가 없으면 실행할 때 잠시 글자를 숨긴 작은 막대가 된다.
 */
public class RunBarCustomizeActivity extends AppCompatActivity {

    private MaterialSwitch swProgress, swMode, swProgressBar, swTime, swWait;
    private BarSizeSection size;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_runbar_customize);
        OverlayPrefs prefs = OverlayPrefs.load(this);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        swProgress = findViewById(R.id.swProgress);
        swMode = findViewById(R.id.swMode);
        swProgressBar = findViewById(R.id.swProgressBar);
        swTime = findViewById(R.id.swTime);
        swWait = findViewById(R.id.swWait);
        // 화면을 돌렸을 때는 스위치 값을 시스템이 되살린다
        if (savedInstanceState == null) {
            swProgress.setChecked(prefs.runShowProgress);
            swMode.setChecked(prefs.runShowMode);
            swProgressBar.setChecked(prefs.runShowProgressBar);
            swTime.setChecked(prefs.runShowTime);
            swWait.setChecked(prefs.runShowWait);
        }
        int start = savedInstanceState != null ? savedInstanceState.getInt("size", prefs.runBarSize) : prefs.runBarSize;
        size = new BarSizeSection(this, findViewById(R.id.sizeSection), start, R.string.runbar_example_hint,
                this::fillExample);
        for (MaterialSwitch s : new MaterialSwitch[]{swProgress, swMode, swProgressBar, swTime, swWait}) {
            s.setOnCheckedChangeListener((b, c) -> size.refresh());
        }
        findViewById(R.id.btnCancel).setOnClickListener(v -> finish());
        findViewById(R.id.btnDone).setOnClickListener(v -> apply());
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("size", size.level());
    }

    /** 예시: 학습 모드로 반복 실행 중, 색 대기 단계 (켠 것은 모두 보이게) */
    private void fillExample(OverlayBar bar, int level) {
        bar.addButton(R.drawable.ic_pause, getString(R.string.bar_pause), v -> { });
        ImageView stop = bar.addButton(R.drawable.ic_stop, getString(R.string.bar_stop), v -> { });
        bar.setDanger(stop);
        if (swMode != null && swMode.isChecked()) {
            TextView badge = bar.addText();
            badge.setText(R.string.verify_learn_short);
            badge.setTextColor(0xFFFFFFFF);
            badge.setBackgroundResource(R.drawable.bg_mode_badge);
            badge.setBackgroundTintList(ColorStateList.valueOf(ControlOverlay.COLOR_LEARN));
            int bp = Overlays.dp(this, 6);
            badge.setPadding(bp, Overlays.dp(this, 1), bp, Overlays.dp(this, 1));
            badge.setVisibility(View.VISIBLE);
        }
        if (swProgress != null && swProgress.isChecked()) {
            TextView p = bar.addText();
            p.setText(getString(R.string.run_progress_loop, 5, 14, 2, 3));
            p.setVisibility(View.VISIBLE);
        }
        boolean time = swTime != null && swTime.isChecked(), wait = swWait != null && swWait.isChecked();
        if (time || wait) bar.newRow();
        if (time) {
            TextView t = bar.addText();
            t.setText(getString(R.string.run_time_total_wait, "0:21", "0:42"));
            t.setVisibility(View.VISIBLE);
        }
        if (wait) {
            TextView w = bar.addText();
            w.setText(getString(R.string.wait_remaining, 4));
            w.setVisibility(View.VISIBLE);
        }
        if (swProgressBar != null && swProgressBar.isChecked()) {
            ProgressBar pb = bar.addProgress();
            pb.setProgress(380);
            pb.setVisibility(View.VISIBLE);
        }
    }

    private void apply() {
        OverlayPrefs p = OverlayPrefs.load(this);
        p.runBarSize = size.level();
        p.runShowProgress = swProgress.isChecked();
        p.runShowMode = swMode.isChecked();
        p.runShowProgressBar = swProgressBar.isChecked();
        p.runShowTime = swTime.isChecked();
        p.runShowWait = swWait.isChecked();
        p.save(this);
        BarSizeSection.notifyService();
        finish();
    }
}
