package com.tapmacro;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputLayout;
import com.tapmacro.model.Macro;
import com.tapmacro.model.MacroJson;
import com.tapmacro.model.StepType;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * 첫 화면.
 * - 시작 준비(제한된 설정 허용, 접근성 켜기)가 남아 있으면 단계 카드를 보여주고, 다 끝나면 통째로 숨긴다.
 * - 준비가 끝나면 편집 시작(플로팅 툴바)과 기본 설정으로 들어간다.
 * 상태는 화면에 돌아올 때마다(onResume) 다시 확인한다.
 */
public class MainActivity extends AppCompatActivity {

    private View setupSection;
    private View mainSection;
    private TextView setupBanner;
    private StepCard stepRestricted;
    private StepCard stepAccessibility;
    private TextView macroSummary;
    private MaterialButton btnEdit;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        setupSection = findViewById(R.id.setupSection);
        mainSection = findViewById(R.id.mainSection);
        setupBanner = findViewById(R.id.setupBanner);
        stepRestricted = new StepCard(findViewById(R.id.stepRestricted));
        stepAccessibility = new StepCard(findViewById(R.id.stepAccessibility));
        macroSummary = findViewById(R.id.txtMacroSummary);
        btnEdit = findViewById(R.id.btnEdit);

        stepRestricted.action.setOnClickListener(v -> startActivity(SetupState.appDetailsIntent(this)));
        stepAccessibility.action.setOnClickListener(v -> startActivity(SetupState.accessibilitySettingsIntent()));

        btnEdit.setOnClickListener(v -> toggleEditor());
        findViewById(R.id.btnDefaults).setOnClickListener(v ->
                startActivity(new Intent(this, DefaultsActivity.class)));

        setupRunSettings();
        setupBattery();
        setupTools();
    }

    @Override
    protected void onResume() {
        super.onResume();
        render(SetupState.check(this));
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveRunSettings();
    }

    // ---- 실행 설정 ----

    private TextInputLayout fLoopCount, fTimeLimit;
    private MaterialSwitch swDim, swBatch;

    private void setupRunSettings() {
        fLoopCount = findViewById(R.id.fLoopCount);
        fTimeLimit = findViewById(R.id.fTimeLimit);
        swDim = findViewById(R.id.swDim);
        swBatch = findViewById(R.id.swBatch);
        RunPrefs p = RunPrefs.load(this);
        fLoopCount.getEditText().setText(String.valueOf(p.loopCount));
        fTimeLimit.getEditText().setText(String.valueOf(p.timeLimitMin));
        swDim.setChecked(p.dimScreen);
        swBatch.setChecked(p.batchFastTaps);
        swDim.setOnCheckedChangeListener((b, c) -> saveRunSettings());
        swBatch.setOnCheckedChangeListener((b, c) -> saveRunSettings());
    }

    private void saveRunSettings() {
        RunPrefs p = RunPrefs.load(this);
        p.loopCount = parseNonNegative(fLoopCount, p.loopCount);
        p.timeLimitMin = parseNonNegative(fTimeLimit, p.timeLimitMin);
        p.dimScreen = swDim.isChecked();
        p.batchFastTaps = swBatch.isChecked();
        p.save(this);
    }

    private static int parseNonNegative(TextInputLayout f, int fallback) {
        try {
            int v = Integer.parseInt(String.valueOf(f.getEditText().getText()).trim());
            return Math.max(0, v);
        } catch (NumberFormatException e) {
            f.getEditText().setText(String.valueOf(fallback));
            return fallback;
        }
    }

    // ---- 배터리 최적화 예외 (선택) ----

    private void setupBattery() {
        findViewById(R.id.btnBatteryAllow).setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.fromParts("package", getPackageName(), null)));
            } catch (ActivityNotFoundException e) {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            }
        });
        findViewById(R.id.btnBatteryLater).setOnClickListener(v -> {
            getPreferences(MODE_PRIVATE).edit().putBoolean("batteryDismissed", true).apply();
            findViewById(R.id.batteryCard).setVisibility(View.GONE);
        });
    }

    private void renderBattery() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean ignoring = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        boolean dismissed = getPreferences(MODE_PRIVATE).getBoolean("batteryDismissed", false);
        findViewById(R.id.batteryCard).setVisibility(ignoring || dismissed ? View.GONE : View.VISIBLE);
    }

    // ---- 도구: 로그, 가져오기, 내보내기 ----

    private final ActivityResultLauncher<String[]> importLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::importFrom);
    private final ActivityResultLauncher<String> exportLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/json"), this::exportTo);

    private void setupTools() {
        findViewById(R.id.btnLog).setOnClickListener(v -> startActivity(new Intent(this, LogActivity.class)));
        findViewById(R.id.btnImport).setOnClickListener(v ->
                importLauncher.launch(new String[]{"application/json", "text/plain", "application/octet-stream"}));
        findViewById(R.id.btnExport).setOnClickListener(v -> {
            MacroService s = MacroService.get();
            if (s != null) s.flushEditor();
            exportLauncher.launch("tap-macro.json");
        });
    }

    private void importFrom(Uri uri) {
        if (uri == null) return;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("열 수 없음");
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) > 0) {
                buf.write(chunk, 0, n);
                if (buf.size() > 5_000_000) throw new IOException("파일이 너무 큼");
            }
            DefaultsStore defaults = new DefaultsStore(this);
            Macro macro = MacroJson.fromJson(buf.toString("UTF-8"), defaults.get(StepType.TAP));
            // 편집 중이면 편집기의 매크로가 가져온 것을 덮어쓰지 않게 먼저 닫는다
            MacroService s = MacroService.get();
            if (s != null) s.closeEditor();
            MacroStore store = new MacroStore(this, defaults);
            store.requestSave(macro);
            store.flush();
            Toast.makeText(this, getString(R.string.import_done, macro.steps.size()), Toast.LENGTH_SHORT).show();
            renderMain();
        } catch (IOException | IllegalArgumentException e) {
            Toast.makeText(this, getString(R.string.import_failed, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void exportTo(Uri uri) {
        if (uri == null) return;
        Macro macro = new MacroStore(this, new DefaultsStore(this)).loadCurrent();
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IOException("열 수 없음");
            out.write(MacroJson.toJson(macro).getBytes(StandardCharsets.UTF_8));
            Toast.makeText(this, R.string.export_done, Toast.LENGTH_SHORT).show();
        } catch (IOException e) {
            Toast.makeText(this, getString(R.string.export_failed, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void render(SetupState state) {
        boolean ready = state.isReady();
        setupSection.setVisibility(ready ? View.GONE : View.VISIBLE);
        mainSection.setVisibility(ready ? View.VISIBLE : View.GONE);
        if (ready) {
            renderMain();
            return;
        }

        boolean accessibilityOn = state.accessibility != SetupState.Accessibility.OFF;
        int number = 1;

        // 1. 제한된 설정 허용 (Android 13+ 이고 스토어 밖 설치일 때만)
        if (state.restrictedSettingsRelevant) {
            stepRestricted.root.setVisibility(View.VISIBLE);
            stepRestricted.title.setText(R.string.setup_restricted_title);
            if (accessibilityOn) {
                // 접근성을 켤 수 있었다면 이미 허용된 것
                stepRestricted.setDone(getString(R.string.chip_done));
                stepRestricted.desc.setText(R.string.setup_restricted_done);
            } else {
                stepRestricted.setTodo(number, getString(R.string.chip_needed));
                stepRestricted.desc.setText(R.string.setup_restricted_desc);
                stepRestricted.setAction(R.string.setup_restricted_action, false);
            }
            number++;
        } else {
            stepRestricted.root.setVisibility(View.GONE);
        }

        // 2. 접근성 서비스 켜기
        stepAccessibility.title.setText(R.string.setup_accessibility_title);
        if (state.accessibility == SetupState.Accessibility.OFF) {
            stepAccessibility.setTodo(number, getString(R.string.chip_off));
            stepAccessibility.desc.setText(R.string.setup_accessibility_desc);
            setupBanner.setText(R.string.setup_banner_todo);
        } else {
            stepAccessibility.setTodo(number, getString(R.string.chip_not_connected));
            stepAccessibility.desc.setText(R.string.setup_accessibility_not_connected);
            setupBanner.setText(R.string.setup_banner_not_connected);
        }
        stepAccessibility.setAction(R.string.setup_accessibility_action, true);
    }

    private void renderMain() {
        renderBattery();
        MacroStore store = new MacroStore(this, new DefaultsStore(this));
        Macro macro = store.loadCurrent();
        macroSummary.setText(macro.steps.isEmpty()
                ? getString(R.string.macro_empty)
                : getString(R.string.macro_summary, macro.steps.size()));
        MacroService service = MacroService.get();
        boolean editing = service != null && service.isEditorOpen();
        btnEdit.setText(editing ? R.string.edit_close : R.string.edit_start);
        btnEdit.setIconResource(editing ? R.drawable.ic_close : R.drawable.ic_play);
    }

    private void toggleEditor() {
        MacroService service = MacroService.get();
        if (service == null) {
            render(SetupState.check(this));
            return;
        }
        if (service.isEditorOpen()) {
            service.closeEditor();
            renderMain();
        } else {
            service.openEditor();
            // 매크로를 걸 앱 화면이 보이도록 이 화면은 뒤로 보낸다
            moveTaskToBack(true);
        }
    }

    /** 시작 준비 카드 하나 */
    private final class StepCard {
        final View root;
        final TextView badge, title, chip, desc;
        final MaterialButton action;

        StepCard(View root) {
            this.root = root;
            badge = root.findViewById(R.id.badge);
            title = root.findViewById(R.id.title);
            chip = root.findViewById(R.id.chip);
            desc = root.findViewById(R.id.desc);
            action = root.findViewById(R.id.action);
        }

        void setTodo(int number, String chipText) {
            badge.setText(String.valueOf(number));
            badge.setCompoundDrawables(null, null, null, null);
            badge.setBackgroundTintList(color(R.color.primary_container));
            badge.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.on_primary_container));
            chip.setText(chipText);
            chip.setBackgroundTintList(color(R.color.warning_container));
            chip.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.warning));
        }

        void setDone(String chipText) {
            badge.setText("✓");
            badge.setBackgroundTintList(color(R.color.success));
            badge.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.on_success));
            chip.setText(chipText);
            chip.setBackgroundTintList(color(R.color.success_container));
            chip.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.success));
            action.setVisibility(View.GONE);
        }

        /** primary=true면 Filled(화면의 주 행동), false면 Tonal */
        void setAction(int textRes, boolean primary) {
            action.setVisibility(View.VISIBLE);
            action.setText(textRes);
            if (primary) {
                action.setBackgroundTintList(color(R.color.primary));
                action.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.on_primary));
            } else {
                action.setBackgroundTintList(color(R.color.primary_container));
                action.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.on_primary_container));
            }
        }

        private ColorStateList color(int res) {
            return ColorStateList.valueOf(ContextCompat.getColor(MainActivity.this, res));
        }
    }
}
