package com.tapmacro;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.tapmacro.engine.MacroRunner;
import com.tapmacro.engine.PlannedGesture;
import com.tapmacro.engine.RunOptions;
import com.tapmacro.model.Macro;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;

/**
 * 1단계 확인용 화면. 단계 편집 화면은 2단계에서 만든다.
 * 지금은 샘플 매크로로 순차 실행, 반복, 랜덤, 구간 실행, 일시정지, 정지를 확인한다.
 */
public class MainActivity extends AppCompatActivity {

    private TextView status;
    private TextView progress;
    private CheckBox chkIgnoreRepeat;
    private CheckBox chkIgnoreDelay;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        status = findViewById(R.id.txtStatus);
        progress = findViewById(R.id.txtProgress);
        chkIgnoreRepeat = findViewById(R.id.chkIgnoreRepeat);
        chkIgnoreDelay = findViewById(R.id.chkIgnoreDelay);

        findViewById(R.id.btnOpenAccessibility).setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        findViewById(R.id.btnTestTap).setOnClickListener(v -> testTap());
        findViewById(R.id.btnRunSample).setOnClickListener(v -> runSample(null));
        findViewById(R.id.btnRunStep2).setOnClickListener(v -> runSample(1));
        findViewById(R.id.btnStop).setOnClickListener(v -> {
            MacroService s = MacroService.get();
            if (s != null) s.stopMacro();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        MacroService service = MacroService.get();
        if (service == null) {
            status.setText("서비스: 꺼짐");
            return;
        }
        status.setText("서비스: 켜짐, " + stateText(service.getRunState()));
        service.setUiListener(uiListener);
    }

    @Override
    protected void onPause() {
        super.onPause();
        MacroService service = MacroService.get();
        if (service != null) service.setUiListener(null);
    }

    private final MacroRunner.Listener uiListener = new MacroRunner.Listener() {
        @Override
        public void onStateChanged(MacroRunner.State state) {
            status.setText("서비스: 켜짐, " + stateText(state));
        }

        @Override
        public void onGesture(int stepIndex, int repeat, int repeatCount, PlannedGesture gesture) {
            progress.setText("단계 " + (stepIndex + 1) + " (" + repeat + "/" + repeatCount + ") " + gesture);
        }

        @Override
        public void onFinished(MacroRunner.EndReason reason) {
            progress.setText("끝: " + reason);
        }
    };

    private static String stateText(MacroRunner.State state) {
        switch (state) {
            case RUNNING: return "실행 중";
            case PAUSED: return "일시정지";
            default: return "대기";
        }
    }

    /** 고정 좌표(실제 화면 가운데) 한 곳을 탭해 보기 */
    private void testTap() {
        MacroService service = MacroService.get();
        if (service == null) {
            status.setText(R.string.service_off);
            return;
        }
        ScreenInfo screen = ScreenInfo.of(this);
        float x = screen.width / 2f;
        float y = screen.height / 2f;

        boolean sent = service.tap(x, y, 75, new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                runOnUiThread(() -> status.setText("탭 완료: (" + (int) x + ", " + (int) y + ")"));
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                runOnUiThread(() -> status.setText("탭 취소됨"));
            }
        });
        if (!sent) status.setText("탭을 보내지 못했습니다");
    }

    /**
     * 샘플 매크로 실행. 이 화면 위에서 돌아도 안전하도록 버튼이 없는 아래쪽 영역만 쓴다.
     *
     * @param onlyIndex null이면 전체, 아니면 그 단계만 테스트
     */
    private void runSample(Integer onlyIndex) {
        MacroService service = MacroService.get();
        if (service == null) {
            status.setText(R.string.service_off);
            return;
        }
        Macro macro = sampleMacro();
        RunOptions options = onlyIndex == null
                ? RunOptions.all(macro.steps.size())
                : RunOptions.single(onlyIndex, chkIgnoreRepeat.isChecked(), chkIgnoreDelay.isChecked());
        if (onlyIndex == null) {
            options.ignoreRepeat = chkIgnoreRepeat.isChecked();
            options.ignoreDelay = chkIgnoreDelay.isChecked();
        }
        service.startMacro(macro, options);
    }

    private Macro sampleMacro() {
        ScreenInfo screen = ScreenInfo.of(this);
        float cx = screen.width / 2f;
        float lowY = screen.height * 0.8f;

        Macro m = new Macro();
        m.name = "샘플";
        m.screenWidth = screen.width;
        m.screenHeight = screen.height;
        m.rotation = screen.rotation;

        StepSettings tapDefaults = new StepSettings();
        tapDefaults.delayMs = 500;
        tapDefaults.repeatCount = 5;
        tapDefaults.repeatIntervalMs = 400;
        tapDefaults.randomDelayMs = 200;
        tapDefaults.durationMs = 60;
        tapDefaults.randomDurationMs = 40;
        tapDefaults.randomDistancePx = dp(24);
        m.steps.add(Step.tap(cx, lowY, tapDefaults));

        StepSettings swipeDefaults = new StepSettings();
        swipeDefaults.delayMs = 600;
        swipeDefaults.repeatCount = 2;
        swipeDefaults.repeatIntervalMs = 500;
        swipeDefaults.durationMs = 300;
        m.steps.add(Step.swipe(screen.width * 0.2f, lowY, screen.width * 0.8f, lowY, swipeDefaults));

        StepSettings lastTap = new StepSettings();
        lastTap.delayMs = 600;
        lastTap.repeatCount = 3;
        lastTap.repeatIntervalMs = 250;
        m.steps.add(Step.tap(cx, screen.height * 0.7f, lastTap));
        return m;
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
