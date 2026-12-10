package com.tapmacro;

import android.os.Bundle;
import android.widget.Toast;

import com.tapmacro.editor.SettingsForm;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.StepType;

/**
 * 기본 설정 화면: 새 단계에 복사될 값 (탭·스와이프 따로).
 * 이미 만든 단계와, 지금 떠 있는 툴바에는 적용되지 않는다 (툴바를 다시 열면 적용).
 */
public class DefaultsActivity extends AppCompatActivity {

    private DefaultsStore store;
    private SettingsForm form;
    private final StepSettings[] edited = new StepSettings[2]; // [탭, 스와이프]
    private StepType current = StepType.TAP;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_defaults);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        store = new DefaultsStore(this);
        edited[0] = store.get(StepType.TAP);
        edited[1] = store.get(StepType.SWIPE);

        form = new SettingsForm(findViewById(R.id.form));
        show(StepType.TAP);

        MaterialButtonToggleGroup toggle = findViewById(R.id.typeToggle);
        toggle.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            StepType next = checkedId == R.id.btnTypeSwipe ? StepType.SWIPE : StepType.TAP;
            if (next == current) return;
            // 바꾸기 전 칸의 입력을 보관. 잘못된 값이면 전환을 막는다.
            if (!form.readInto(edited[index(current)])) {
                group.check(current == StepType.SWIPE ? R.id.btnTypeSwipe : R.id.btnTypeTap);
                return;
            }
            show(next);
        });

        findViewById(R.id.btnSave).setOnClickListener(v -> {
            if (!form.readInto(edited[index(current)])) return;
            store.set(StepType.TAP, edited[0]);
            store.set(StepType.SWIPE, edited[1]);
            Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    private void show(StepType type) {
        current = type;
        form.setType(type);
        form.fill(edited[index(type)]);
    }

    private static int index(StepType type) {
        return type == StepType.SWIPE ? 1 : 0;
    }
}
