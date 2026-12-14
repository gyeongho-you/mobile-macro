package com.tapmacro;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.Menu;
import android.view.View;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputLayout;
import com.tapmacro.engine.MacroRunner;
import com.tapmacro.model.Macro;
import com.tapmacro.model.RunSettings;

import java.io.IOException;

/**
 * 첫 화면.
 * - 시작 준비(제한된 설정 허용, 접근성 켜기)가 남아 있으면 단계 카드를 보여주고, 다 끝나면 통째로 숨긴다.
 * - 준비가 끝나면 지금 매크로 카드(편집 시작·저장·불러오기)와 그 매크로의 실행 설정을 보여준다.
 * - 앱을 새로 열면 항상 기본 설정 값을 가진 새 매크로로 시작한다 (저장 안 한 단계가 있으면 한 번 묻는다).
 * 상태는 화면에 돌아올 때마다(onResume) 다시 확인한다.
 */
public class MainActivity extends AppCompatActivity {

    private View setupSection;
    private View mainSection;
    private TextView setupBanner;
    private StepCard stepRestricted;
    private StepCard stepAccessibility;
    private TextView macroName, macroStatus, macroSummary;
    private MaterialButton btnEdit, btnMacroLeft;

    private MacroStore store;
    /** 화면에 보이는 매크로 (renderMain에서 다시 읽음) */
    private Macro macro;
    private boolean linked;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashLog.install(this);
        setContentView(R.layout.activity_main);
        store = new MacroStore(this, new DefaultsStore(this));
        ((com.google.android.material.appbar.MaterialToolbar) findViewById(R.id.toolbar)).setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.menuHelp) {
                startActivity(new Intent(this, HelpActivity.class));
                return true;
            }
            if (item.getItemId() == R.id.menuVerify) {
                boolean on = !VerifyPrefs.enabled(this);
                VerifyPrefs.setEnabled(this, on);
                item.setChecked(on);
                renderVerify();
                Toast.makeText(this, on ? R.string.verify_on_toast : R.string.verify_off_toast, Toast.LENGTH_SHORT).show();
                return true;
            }
            if (item.getItemId() == R.id.menuTouchTest) {
                startActivity(new Intent(this, TouchTestActivity.class));
                return true;
            }
            return false;
        });
        ((android.widget.TextView) findViewById(R.id.versionText)).setText(getString(R.string.version_label, versionName()));
        setupSection = findViewById(R.id.setupSection);
        mainSection = findViewById(R.id.mainSection);
        setupBanner = findViewById(R.id.setupBanner);
        stepRestricted = new StepCard(findViewById(R.id.stepRestricted));
        stepAccessibility = new StepCard(findViewById(R.id.stepAccessibility));
        macroName = findViewById(R.id.txtMacroName);
        macroStatus = findViewById(R.id.txtMacroStatus);
        macroSummary = findViewById(R.id.txtMacroSummary);
        btnEdit = findViewById(R.id.btnEdit);
        btnMacroLeft = findViewById(R.id.btnMacroLeft);

        stepRestricted.action.setOnClickListener(v -> startActivity(SetupState.appDetailsIntent(this)));
        stepAccessibility.action.setOnClickListener(v -> startActivity(SetupState.accessibilitySettingsIntent()));

        btnEdit.setOnClickListener(v -> toggleEditor());
        btnMacroLeft.setOnClickListener(v -> {
            if (linked) newMacro();
            else saveAs();
        });
        findViewById(R.id.btnLoad).setOnClickListener(v -> {
            saveRunSettings();
            startActivity(new Intent(this, LibraryActivity.class));
        });
        findViewById(R.id.btnMacroMore).setOnClickListener(this::showMacroMenu);
        findViewById(R.id.btnRunMore).setOnClickListener(this::showRunMenu);

        setupRunSettings();
        setupBattery();
        findViewById(R.id.btnLog).setOnClickListener(v -> startActivity(new Intent(this, LogActivity.class)));
        findViewById(R.id.btnDefaults).setOnClickListener(v -> startActivity(new Intent(this, DefaultsActivity.class)));
        findViewById(R.id.btnKeys).setOnClickListener(v -> startActivity(new Intent(this, KeysActivity.class)));

        if (savedInstanceState == null) onAppStart();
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
        saveExcludedSteps();
    }

    // ---- 앱 시작: 항상 새 매크로 ----

    private void onAppStart() {
        if (showLastCrash()) return;
        MacroService s = MacroService.get();
        // 편집·실행 중에 첫 화면을 다시 연 것이면 그대로 둔다
        if (s != null && (s.isEditorOpen() || s.getRunState() != MacroRunner.State.IDLE)) return;
        if (store.hasUnsavedDraft()) {
            Macro draft = store.loadCurrent();
            MacroDialogs.stacked(this, getString(R.string.draft_title),
                    getString(R.string.draft_msg, draft.steps.size(), MacroFiles.when(this, store.currentModified())),
                    new String[]{getString(R.string.draft_save), getString(R.string.draft_continue), getString(R.string.draft_discard)},
                    new Runnable[]{
                            () -> MacroDialogs.saveAs(this, false, store, store.loadCurrent(), null, n -> renderMain()),
                            null,
                            () -> {
                                store.startNew();
                                renderMain();
                            }},
                    false);
        } else {
            store.startNew();
        }
    }

    /** 지난번에 앱이 튕겼으면 오류 내용을 보여 주고 복사할 수 있게 한다 */
    private boolean showLastCrash() {
        String crash = CrashLog.read(this);
        if (crash == null) return false;
        CrashLog.clear(this);
        TextView body = new TextView(this);
        body.setText(crash);
        body.setTextIsSelectable(true);
        body.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);
        body.setTypeface(android.graphics.Typeface.MONOSPACE);
        int p = Math.round(getResources().getDisplayMetrics().density * 20);
        body.setPadding(p, p / 2, p, 0);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(body);
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.crash_title)
                .setMessage(R.string.crash_msg)
                .setView(scroll)
                .setPositiveButton(R.string.crash_copy, (d, w) -> {
                    android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", crash));
                    Toast.makeText(this, R.string.crash_copied, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.close, null)
                .setOnDismissListener(d -> onAppStart())
                .show();
        return true;
    }

    // ---- 매크로 카드 ----

    private void newMacro() {
        saveRunSettings();
        MacroDialogs.beforeSwitch(this, store, () -> {
            store.startNew();
            renderMain();
        });
    }

    private void saveAs() {
        saveRunSettings();
        MacroService s = MacroService.get();
        if (s != null) s.flushEditor();
        Macro current = store.loadCurrent();
        String initial = linked ? getString(R.string.copy_name, current.name) : null;
        MacroDialogs.saveAs(this, false, store, current, initial, n -> renderMain());
    }

    private void showMacroMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor, Gravity.END);
        Menu m = menu.getMenu();
        if (linked) {
            m.add(0, 1, 0, R.string.menu_save_as);
            m.add(0, 2, 0, R.string.menu_rename);
        }
        m.add(0, 3, 0, R.string.menu_export);
        m.add(0, 4, 0, R.string.menu_defaults);
        if (linked) m.add(0, 5, 0, R.string.menu_delete);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: saveAs(); break;
                case 2: rename(); break;
                case 3: exportCurrent(); break;
                case 4: startActivity(new Intent(this, DefaultsActivity.class)); break;
                case 5: deleteCurrent(); break;
            }
            return true;
        });
        menu.show();
    }

    private void rename() {
        String id = store.linkedId();
        if (id == null) return;
        MacroDialogs.askName(this, false, R.string.rename_title, macro.name, null, R.string.save, name -> {
            String other = store.findByName(name);
            if (other != null && !other.equals(id)) {
                MacroDialogs.confirm(this, false, getString(R.string.overwrite_title),
                        getString(R.string.overwrite_msg, name), R.string.overwrite, () -> {
                            store.delete(other);
                            doRename(id, name);
                        });
            } else {
                doRename(id, name);
            }
        });
    }

    private void doRename(String id, String name) {
        try {
            store.rename(id, name);
        } catch (IOException e) {
            Toast.makeText(this, getString(R.string.export_failed, e.getMessage()), Toast.LENGTH_LONG).show();
        }
        renderMain();
    }

    private void deleteCurrent() {
        String id = store.linkedId();
        if (id == null) return;
        MacroDialogs.confirm(this, false, getString(R.string.delete_title),
                getString(R.string.delete_msg, macro.name), R.string.delete, () -> {
                    store.delete(id);
                    Toast.makeText(this, R.string.deleted_macro, Toast.LENGTH_SHORT).show();
                    renderMain();
                });
    }

    // ---- 내보내기 (지금 매크로) ----

    private final ActivityResultLauncher<String> exportLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/json"), this::exportTo);

    private void exportCurrent() {
        saveRunSettings();
        MacroService s = MacroService.get();
        if (s != null) s.flushEditor();
        Macro current = store.loadCurrent();
        exportLauncher.launch(MacroFiles.fileName(linked ? current.name : getString(R.string.macro_new_name)));
    }

    private void exportTo(Uri uri) {
        if (uri == null) return;
        try {
            MacroFiles.write(this, uri, store.loadCurrent());
            Toast.makeText(this, R.string.export_done, Toast.LENGTH_SHORT).show();
        } catch (IOException e) {
            Toast.makeText(this, getString(R.string.export_failed, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    // ---- 실행 설정 (이 매크로에 저장) ----

    private TextInputLayout fLoopCount, fTimeLimit;
    private MaterialSwitch swDim, swBatch, swInfinite;
    private MaterialButtonToggleGroup endToggle, verifyToggle;
    private View verifyBox;
    private android.widget.TextView verifyStatus;
    private TextInputLayout fLearnPixels;
    private TextInputLayout fExcludeSteps;
    private View repeatRow;
    private boolean filling;
    /** "1번부터 다시"로 바꿨을 때 처음 채울 횟수 */
    private static final int DEFAULT_REPEAT = 2;

    private void setupRunSettings() {
        fLoopCount = findViewById(R.id.fLoopCount);
        fTimeLimit = findViewById(R.id.fTimeLimit);
        swDim = findViewById(R.id.swDim);
        swBatch = findViewById(R.id.swBatch);
        swInfinite = findViewById(R.id.swInfinite);
        endToggle = findViewById(R.id.endToggle);
        repeatRow = findViewById(R.id.repeatRow);
        verifyBox = findViewById(R.id.verifyBox);
        verifyToggle = findViewById(R.id.verifyToggle);
        verifyStatus = findViewById(R.id.verifyStatus);
        fLearnPixels = findViewById(R.id.fLearnPixels);
        fExcludeSteps = findViewById(R.id.fExcludeSteps);
        fExcludeSteps.getEditText().setOnFocusChangeListener((v, has) -> {
            if (!has) saveExcludedSteps();
        });
        fExcludeSteps.getEditText().setOnEditorActionListener((v, action, ev) -> {
            saveExcludedSteps();
            v.clearFocus();
            return false;
        });
        verifyToggle.addOnButtonCheckedListener((g, id, checked) -> {
            if (checked) saveRunSettings();
        });
        findViewById(R.id.btnVerifyReset).setOnClickListener(v -> confirmResetLearning());
        swDim.setOnCheckedChangeListener((b, c) -> saveRunSettings());
        swBatch.setOnCheckedChangeListener((b, c) -> saveRunSettings());
        swInfinite.setOnCheckedChangeListener((b, c) -> {
            fLoopCount.setEnabled(!c);
            saveRunSettings();
        });
        endToggle.addOnButtonCheckedListener((g, id, checked) -> {
            if (!checked) return;
            repeatRow.setVisibility(id == R.id.btnEndRepeat ? View.VISIBLE : View.GONE);
            saveRunSettings();
        });
    }

    /**
     * 저장 값(loopCount)과 화면의 대응: 1 = 멈추기, 2 이상 = 1번부터 다시 N번, 0 = 1번부터 다시 무제한.
     */
    private void fillRunSettings(RunSettings r) {
        filling = true;
        boolean repeat = r.loopCount != 1;
        endToggle.check(repeat ? R.id.btnEndRepeat : R.id.btnEndStop);
        repeatRow.setVisibility(repeat ? View.VISIBLE : View.GONE);
        swInfinite.setChecked(r.loopCount == 0);
        fLoopCount.setEnabled(r.loopCount != 0);
        fLoopCount.getEditText().setText(String.valueOf(r.loopCount >= 2 ? r.loopCount : DEFAULT_REPEAT));
        fTimeLimit.getEditText().setText(String.valueOf(r.timeLimitMin));
        swDim.setChecked(r.dimScreen);
        swBatch.setChecked(r.batchFastTaps);
        fLearnPixels.getEditText().setText(String.valueOf(r.learnPixels));
        verifyToggle.check(r.verifyMode == RunSettings.VERIFY_LEARN ? R.id.btnVerifyLearn
                : r.verifyMode == RunSettings.VERIFY_CHECK ? R.id.btnVerifyCheck : R.id.btnVerifyOff);
        filling = false;
    }

    private RunSettings readRunSettings() {
        RunSettings r = macro.run.copy();
        if (endToggle.getCheckedButtonId() != R.id.btnEndRepeat) {
            r.loopCount = 1;
        } else if (swInfinite.isChecked()) {
            r.loopCount = 0;
        } else {
            int n = parseNonNegative(fLoopCount, r.loopCount >= 2 ? r.loopCount : DEFAULT_REPEAT);
            if (n < 2) {
                n = DEFAULT_REPEAT;
                fLoopCount.getEditText().setText(String.valueOf(n));
            }
            r.loopCount = n;
        }
        r.timeLimitMin = parseNonNegative(fTimeLimit, r.timeLimitMin);
        r.dimScreen = swDim.isChecked();
        r.batchFastTaps = swBatch.isChecked();
        r.learnPixels = parseRange(fLearnPixels, r.learnPixels,
                com.tapmacro.model.StepExpect.MIN_LEARN_PIXELS, com.tapmacro.model.StepExpect.MAX_LEARN_PIXELS);
        int vid = verifyToggle.getCheckedButtonId();
        r.verifyMode = vid == R.id.btnVerifyLearn ? RunSettings.VERIFY_LEARN
                : vid == R.id.btnVerifyCheck ? RunSettings.VERIFY_CHECK : RunSettings.VERIFY_OFF;
        return r;
    }

    /** 화면의 값을 지금 매크로에 저장. 편집기가 열려 있으면 편집기의 매크로에 넣는다. */
    private void saveRunSettings() {
        if (filling || macro == null || mainSection.getVisibility() != View.VISIBLE) return;
        RunSettings r = readRunSettings();
        if (same(r, macro.run)) return;
        macro.run = r;
        MacroService s = MacroService.get();
        if (s == null || !s.applyRunSettings(r)) {
            Macro current = store.loadCurrent();
            current.run = (current.run != null ? current.run : new RunSettings()).withUiFrom(r);
            store.saveCurrent(current);
            macro.run = current.run.copy();
        }
    }

    private static boolean same(RunSettings a, RunSettings b) {
        return a.loopCount == b.loopCount && a.timeLimitMin == b.timeLimitMin
                && a.dimScreen == b.dimScreen && a.batchFastTaps == b.batchFastTaps
                && a.verifyMode == b.verifyMode && a.learnPixels == b.learnPixels;
    }

    /** 학습 및 정확도 향상: 켰을 때만 보이고, 검사할 수 있는 단계 수를 보여 준다 */
    private void renderVerify() {
        boolean on = VerifyPrefs.enabled(this);
        verifyBox.setVisibility(on ? View.VISIBLE : View.GONE);
        android.view.MenuItem item = ((com.google.android.material.appbar.MaterialToolbar) findViewById(R.id.toolbar))
                .getMenu().findItem(R.id.menuVerify);
        if (item != null) item.setChecked(on);
        if (!on || macro == null) return;
        int total = 0, ready = 0, learned = 0, excluded = 0;
        java.util.List<Integer> excludedAt = new java.util.ArrayList<>();
        for (int i = 0; i < macro.steps.size(); i++) {
            com.tapmacro.model.Step s = macro.steps.get(i);
            if (s.type == com.tapmacro.model.StepType.WAIT_COLOR) continue;
            if (com.tapmacro.model.StepExpect.isExcluded(s)) {
                excluded++;
                excludedAt.add(i);
                continue;
            }
            total++;
            if (s.expect != null) {
                if (s.expect.ready(macro.run.learnPixels, macro.run.learnArea)) ready++;
                if (!s.expect.isEmpty()) learned++;
            }
        }
        com.tapmacro.model.LearnArea a = macro.run.learnArea;
        String where = a == null ? getString(R.string.area_full_screen)
                : getString(R.string.area_rect, Math.round(a.left), Math.round(a.top), Math.round(a.right), Math.round(a.bottom));
        verifyStatus.setText(getString(R.string.verify_status, ready, total, learned)
                + (excluded > 0 ? " · " + getString(R.string.verify_excluded, excluded) : "") + "\n"
                + getString(R.string.verify_area_macro, where));
        if (!fExcludeSteps.getEditText().hasFocus()) {
            fExcludeSteps.setError(null);
            fExcludeSteps.getEditText().setText(com.tapmacro.model.StepRanges.format(excludedAt));
        }
    }

    /** "학습·검사 제외 단계" 칸의 번호를 단계에 반영. 편집기가 열려 있으면 편집기의 매크로에 넣는다. */
    private void saveExcludedSteps() {
        if (macro == null || fExcludeSteps == null || verifyBox.getVisibility() != View.VISIBLE) return;
        java.util.TreeSet<Integer> want = com.tapmacro.model.StepRanges.parse(
                String.valueOf(fExcludeSteps.getEditText().getText()), macro.steps.size());
        if (want == null) {
            fExcludeSteps.setError(getString(R.string.err_exclude_steps, macro.steps.size()));
            return;
        }
        fExcludeSteps.setError(null);
        java.util.TreeSet<Integer> now = new java.util.TreeSet<>();
        for (int i = 0; i < macro.steps.size(); i++) {
            if (com.tapmacro.model.StepExpect.isExcluded(macro.steps.get(i))) now.add(i);
        }
        // 색 대기 단계는 원래 학습·검사하지 않으므로 뺀다
        want.removeIf(i -> macro.steps.get(i).type == com.tapmacro.model.StepType.WAIT_COLOR);
        if (want.equals(now)) {
            fExcludeSteps.getEditText().setText(com.tapmacro.model.StepRanges.format(now));
            return;
        }
        MacroService s = MacroService.get();
        if (s == null || !s.applyExcludedSteps(want)) {
            Macro current = store.loadCurrent();
            com.tapmacro.editor.EditorController.applyExcluded(current.steps, want);
            store.saveCurrent(current);
        }
        macro = store.loadCurrent();
        renderVerify();
    }

    private void confirmResetLearning() {
        MacroDialogs.stacked(this, getString(R.string.verify_reset_all), getString(R.string.verify_reset_all_message),
                new String[]{getString(R.string.verify_reset), getString(R.string.cancel)},
                new Runnable[]{() -> {
                    MacroService s = MacroService.get();
                    if (s == null || !s.resetLearning()) {
                        Macro current = store.loadCurrent();
                        for (com.tapmacro.model.Step st : current.steps) {
                            if (st.expect != null) st.expect.resetLearned();
                        }
                        store.saveCurrent(current);
                    }
                    macro = store.loadCurrent();
                    renderVerify();
                    Toast.makeText(this, R.string.verify_reset_done, Toast.LENGTH_SHORT).show();
                }, null}, true);
    }

    private void showRunMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor, Gravity.END);
        menu.getMenu().add(0, 1, 0, R.string.run_menu_reset);
        menu.getMenu().add(0, 2, 0, R.string.run_menu_make_default);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                fillRunSettings(RunPrefs.load(this).toSettings());
                saveRunSettings();
                Toast.makeText(this, R.string.run_reset_done, Toast.LENGTH_SHORT).show();
            } else {
                saveRunSettings();
                RunPrefs.of(readRunSettings()).save(this);
                Toast.makeText(this, R.string.run_default_done, Toast.LENGTH_SHORT).show();
            }
            return true;
        });
        menu.show();
    }

    /** min~max 숫자. 벗어나면 오류를 보이고 fallback */
    private int parseRange(TextInputLayout f, int fallback, int min, int max) {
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
        return fallback;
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
        MacroService service = MacroService.get();
        if (service != null) service.flushEditor(); // 편집 중인 내용이 파일에 반영되게
        macro = store.loadCurrent();
        linked = store.linkedId() != null;
        macroName.setText(linked && !macro.name.isEmpty() ? macro.name : getString(R.string.macro_new_name));
        macroStatus.setText(linked ? R.string.macro_status_autosaved : R.string.macro_status_unsaved);
        macroSummary.setText(macro.steps.isEmpty()
                ? getString(R.string.macro_detail_empty)
                : getString(R.string.macro_detail, macro.steps.size(), MacroFiles.when(this, store.currentModified())));
        btnMacroLeft.setText(linked ? R.string.btn_new_macro : R.string.btn_save_macro);
        btnMacroLeft.setIconResource(linked ? R.drawable.ic_add : R.drawable.ic_save);
        fillRunSettings(macro.run);
        renderVerify();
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
            saveRunSettings();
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

    /** 설치된 앱 버전 (예: 0.3.9) */
    private String versionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v != null ? v : "?";
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "?";
        }
    }
}
