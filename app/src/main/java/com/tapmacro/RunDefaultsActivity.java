package com.tapmacro;

import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputLayout;

/** 실행 설정 기본값 (앱 설정 탭): 새 매크로가 복사해 시작하는 값. 이미 있는 매크로는 바뀌지 않는다. */
public class RunDefaultsActivity extends AppCompatActivity {

    private static final int DEFAULT_REPEAT = 2;
    private MaterialButtonToggleGroup endToggle;
    private TextInputLayout fLoopCount, fTimeLimit;
    private MaterialSwitch swInfinite, swDim, swBatch;
    private View repeatRow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_run_defaults);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        endToggle = findViewById(R.id.endToggle);
        fLoopCount = findViewById(R.id.fLoopCount);
        fTimeLimit = findViewById(R.id.fTimeLimit);
        swInfinite = findViewById(R.id.swInfinite);
        swDim = findViewById(R.id.swDim);
        swBatch = findViewById(R.id.swBatch);
        repeatRow = findViewById(R.id.repeatRow);
        endToggle.addOnButtonCheckedListener((g, id, checked) -> {
            if (checked) repeatRow.setVisibility(id == R.id.btnEndRepeat ? View.VISIBLE : View.GONE);
        });
        swInfinite.setOnCheckedChangeListener((b, c) -> fLoopCount.setEnabled(!c));
        if (savedInstanceState == null) fill(RunPrefs.load(this));
        findViewById(R.id.btnCancel).setOnClickListener(v -> finish());
        findViewById(R.id.btnDone).setOnClickListener(v -> {
            RunPrefs r = read();
            if (r == null) return;
            r.save(this);
            Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    private void fill(RunPrefs r) {
        boolean repeat = r.loopCount != 1;
        endToggle.check(repeat ? R.id.btnEndRepeat : R.id.btnEndStop);
        repeatRow.setVisibility(repeat ? View.VISIBLE : View.GONE);
        swInfinite.setChecked(r.loopCount == 0);
        fLoopCount.setEnabled(r.loopCount != 0);
        fLoopCount.getEditText().setText(String.valueOf(r.loopCount >= 2 ? r.loopCount : DEFAULT_REPEAT));
        fTimeLimit.getEditText().setText(String.valueOf(r.timeLimitMin));
        swDim.setChecked(r.dimScreen);
        swBatch.setChecked(r.batchFastTaps);
    }

    /** 잘못된 값이면 칸에 오류를 보이고 null */
    private RunPrefs read() {
        RunPrefs r = new RunPrefs();
        if (endToggle.getCheckedButtonId() != R.id.btnEndRepeat) r.loopCount = 1;
        else if (swInfinite.isChecked()) r.loopCount = 0;
        else {
            Integer n = number(fLoopCount, 2, 999_999);
            if (n == null) return null;
            r.loopCount = n;
        }
        Integer t = number(fTimeLimit, 0, 9_999);
        if (t == null) return null;
        r.timeLimitMin = t;
        r.dimScreen = swDim.isChecked();
        r.batchFastTaps = swBatch.isChecked();
        return r;
    }

    private Integer number(TextInputLayout f, int min, int max) {
        try {
            int n = Integer.parseInt(String.valueOf(f.getEditText().getText()).trim());
            if (n >= min && n <= max) {
                f.setError(null);
                return n;
            }
        } catch (NumberFormatException ignored) {
            // 아래에서 오류 표시
        }
        f.setError(getString(R.string.err_range, min, max));
        return null;
    }
}
