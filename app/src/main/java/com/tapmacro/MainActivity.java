package com.tapmacro;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        status = findViewById(R.id.txtStatus);

        findViewById(R.id.btnOpenAccessibility).setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));

        findViewById(R.id.btnTestTap).setOnClickListener(v -> testTap());
    }

    @Override
    protected void onResume() {
        super.onResume();
        status.setText(MacroService.get() == null ? "서비스: 꺼짐" : "서비스: 켜짐");
    }

    /** 1단계 첫 목표: 고정 좌표 한 곳을 탭해 보기 */
    private void testTap() {
        MacroService service = MacroService.get();
        if (service == null) {
            status.setText(R.string.service_off);
            return;
        }
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float x = dm.widthPixels / 2f;
        float y = dm.heightPixels / 2f;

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
}
