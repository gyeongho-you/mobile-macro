package com.tapmacro;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.tapmacro.editor.OverlayPrefs;

/**
 * 설정 탭: 앱 전체 설정 (매크로마다 저장되는 것은 홈에).
 * 툴바·마커 / 새 매크로 기본값 / 조작 / 학습 / 도구 / 정보.
 */
public class SettingsActivity extends AppCompatActivity {

    private LinearLayout list;
    private MaterialSwitch swRecordPass, swVerify, swPerf;
    private android.widget.RadioGroup captureGroup;
    private final android.widget.RadioButton[] captureButtons = new android.widget.RadioButton[3];

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.menuHelp) {
                startActivity(new Intent(this, HelpActivity.class));
                return true;
            }
            return false;
        });
        Tabs.attach(this, R.id.tabSettings);
        list = findViewById(R.id.settingsList);

        section(R.string.set_section_bars);
        link(R.string.customize_title, R.string.set_customize_sub, ToolbarCustomizeActivity.class);
        link(R.string.runbar_title, R.string.set_runbar_sub, RunBarCustomizeActivity.class);
        link(R.string.bar_display, R.string.set_display_sub, DisplayOptionsActivity.class);

        section(R.string.set_section_defaults);
        link(R.string.run_defaults_title, R.string.set_run_defaults_sub, RunDefaultsActivity.class);
        link(R.string.bar_defaults, R.string.set_step_defaults_sub, DefaultsActivity.class);

        section(R.string.set_section_controls);
        link(R.string.keys_title, 0, KeysActivity.class);
        swRecordPass = toggle(R.string.record_pass, R.string.set_record_pass_sub, on -> {
            OverlayPrefs p = OverlayPrefs.load(this);
            p.recordPassThrough = on;
            p.save(this);
            BarSizeSection.notifyService();
        });

        section(R.string.set_section_learning);
        swVerify = toggle(R.string.verify_feature, R.string.set_verify_sub, on -> {
            VerifyPrefs.setEnabled(this, on);
            BarSizeSection.notifyService(); // 툴바의 🎓 버튼
            Toast.makeText(this, on ? R.string.verify_on_toast : R.string.verify_off_toast, Toast.LENGTH_SHORT).show();
        });

        section(R.string.set_section_capture);
        captureGroup = captureOptions();

        section(R.string.set_section_tools);
        link(R.string.log_title, 0, LogActivity.class);
        swPerf = toggle(R.string.perf_record, R.string.set_perf_sub, on -> {
            PerfMonitor.get(this).setEnabled(on);
            Toast.makeText(this, on ? R.string.perf_on : R.string.perf_off, Toast.LENGTH_LONG).show();
        });
        link(R.string.touch_test_title, 0, TouchTestActivity.class);

        section(R.string.set_section_info);
        row(R.string.set_setup_again, R.string.set_setup_again_sub, true, v -> setupAgain());
        link(R.string.help_title, 0, HelpActivity.class);
        TextView version = row(R.string.set_version, 0, false, null);
        version.setText(getString(R.string.set_version_value, versionName()));
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 다른 곳(편집 툴바 표시 옵션, 로그 화면)에서 바꿨을 수 있다
        setQuietly(swRecordPass, OverlayPrefs.load(this).recordPassThrough);
        setQuietly(swVerify, VerifyPrefs.enabled(this));
        setQuietly(swPerf, PerfMonitor.get(this).isEnabled());
        refreshCapture();
    }

    // ---- 화면 읽기 방식 ----

    /** 방식 3개를 라디오 버튼으로. 버튼마다 아래에 짧은 설명. 이 폰에서 못 쓰는 방식은 눌리지 않는다. */
    private android.widget.RadioGroup captureOptions() {
        android.widget.RadioGroup g = new android.widget.RadioGroup(this);
        g.setOrientation(LinearLayout.VERTICAL);
        g.setPadding(dp(8), 0, dp(16), dp(8));
        int[] titles = {R.string.capture_screenshot, R.string.capture_record, R.string.capture_app};
        int[] descs = {R.string.capture_screenshot_desc, R.string.capture_record_desc, R.string.capture_app_desc};
        for (int i = 0; i < 3; i++) {
            com.google.android.material.radiobutton.MaterialRadioButton b =
                    new com.google.android.material.radiobutton.MaterialRadioButton(this);
            b.setId(View.generateViewId());
            b.setText(titles[i]);
            b.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
            b.setMaxLines(1);
            final int mode = i;
            b.setOnCheckedChangeListener((v, on) -> {
                if (on && v.getTag() == null) CapturePrefs.set(this, mode);
            });
            g.addView(b);
            captureButtons[i] = b;
            TextView d = new TextView(this);
            d.setText(descs[i]);
            d.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
            d.setTextColor(ContextCompat.getColor(this, R.color.on_surface_variant));
            d.setPadding(dp(40), 0, 0, dp(8));
            d.setTag("desc" + i);
            g.addView(d);
        }
        list.addView(g);
        return g;
    }

    /** 쓸 수 있는지(폰·접근성) 다시 보고 고른 방식을 표시한다 */
    private void refreshCapture() {
        boolean connected = MacroService.get() != null;
        int current = CapturePrefs.effective(this);
        for (int i = 0; i < 3; i++) {
            android.widget.RadioButton b = captureButtons[i];
            // 스크린샷은 접근성 서비스가 찍으므로 연결돼 있어야 한다
            boolean ok = CapturePrefs.supported(i) && (i != CapturePrefs.SCREENSHOT || connected);
            b.setEnabled(ok);
            TextView d = captureGroup.findViewWithTag("desc" + i);
            int base = i == 0 ? R.string.capture_screenshot_desc : i == 1 ? R.string.capture_record_desc
                    : R.string.capture_app_desc;
            String text = getString(base);
            if (!CapturePrefs.supported(i)) text += "\n" + getString(R.string.capture_unsupported);
            else if (!ok) text += "\n" + getString(R.string.capture_needs_accessibility);
            d.setText(text);
            d.setAlpha(ok ? 1f : 0.5f);
            b.setTag(Boolean.TRUE);
            b.setChecked(i == current);
            b.setTag(null);
        }
    }

    private static void setQuietly(MaterialSwitch s, boolean on) {
        s.setTag(Boolean.TRUE);
        s.setChecked(on);
        s.setTag(null);
    }

    // ---- 줄 만들기 ----

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private void section(int title) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextAppearance(R.style.TextAppearance_TapMacro_Section);
        t.setTextColor(ContextCompat.getColor(this, R.color.primary));
        t.setPadding(dp(16), dp(20), dp(16), dp(4));
        list.addView(t);
    }

    private void link(int title, int sub, Class<?> target) {
        row(title, sub, true, v -> startActivity(new Intent(this, target)));
    }

    /** 제목·설명 한 줄. 오른쪽에 ›(chevron)를 붙일 수 있다. @return 설명 글자 칸 */
    private TextView row(int title, int sub, boolean chevron, View.OnClickListener onClick) {
        LinearLayout row = baseRow();
        TextView subText = texts(row, title, sub);
        if (chevron) {
            ImageView c = new ImageView(this);
            c.setImageResource(R.drawable.ic_chevron);
            c.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.on_surface_variant)));
            c.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(c, new LinearLayout.LayoutParams(dp(24), dp(24)));
        }
        if (onClick != null) {
            row.setOnClickListener(onClick);
            TypedValue tv = new TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
            row.setBackgroundResource(tv.resourceId);
        }
        list.addView(row);
        return subText;
    }

    private MaterialSwitch toggle(int title, int sub, java.util.function.Consumer<Boolean> onChange) {
        LinearLayout row = baseRow();
        texts(row, title, sub);
        MaterialSwitch s = new MaterialSwitch(this);
        s.setContentDescription(getString(title));
        s.setOnCheckedChangeListener((b, on) -> {
            if (b.getTag() == null) onChange.accept(on);
        });
        row.addView(s);
        row.setOnClickListener(v -> s.toggle());
        list.addView(row);
        return s;
    }

    private LinearLayout baseRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setPadding(dp(16), dp(8), dp(16), dp(8));
        return row;
    }

    private TextView texts(LinearLayout row, int title, int sub) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
        col.addView(t);
        TextView s = new TextView(this);
        s.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
        s.setTextColor(ContextCompat.getColor(this, R.color.on_surface_variant));
        if (sub != 0) s.setText(sub);
        else s.setVisibility(View.GONE);
        col.addView(s);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return s;
    }

    // ---- 정보 ----

    /** 권한·배터리 다시 설정: 첫 화면의 배터리 안내도 다시 보이게 한다 */
    private void setupAgain() {
        getSharedPreferences("MainActivity", MODE_PRIVATE).edit().remove("batteryDismissed").apply();
        MacroDialogs.stacked(this, getString(R.string.set_setup_again), getString(R.string.set_setup_again_msg),
                new String[]{getString(R.string.set_open_accessibility), getString(R.string.set_open_battery),
                        getString(R.string.set_open_app_info)},
                new Runnable[]{
                        () -> SafeStart.open(this, SetupState.accessibilitySettingsIntent()),
                        this::openBattery,
                        () -> SafeStart.open(this, SetupState.appDetailsIntent(this))},
                true);
    }

    private void openBattery() {
        SafeStart.open(this, new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.fromParts("package", getPackageName(), null)),
                new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                SetupState.appDetailsIntent(this));
    }

    /** 설치된 앱 버전 (예: 0.3.15) */
    private String versionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v != null ? v : "?";
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "?";
        }
    }
}
