package com.tapmacro.capture;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;

import com.tapmacro.MacroService;

/**
 * 화면 녹화 동의 창만 띄우고 바로 닫히는 투명 화면 ("화면 녹화"·"앱 하나만 녹화" 방식, Android 10 이하).
 * 동의하면 ProjectionService를 시작하고, 서비스가 MacroService에 결과를 알린다.
 */
public class ProjectionPermissionActivity extends Activity {

    private static final int REQUEST = 1;
    /** CapturePrefs.RECORD(화면 전체) 또는 APP(앱 하나 고르기) */
    public static final String EXTRA_MODE = "mode";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) return; // 회전 등으로 다시 만들어지면 결과만 기다림
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        if (mpm == null) {
            deny();
            return;
        }
        try {
            startActivityForResult(captureIntent(mpm), REQUEST);
        } catch (android.content.ActivityNotFoundException e) {
            deny();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST) return;
        if (resultCode != RESULT_OK || data == null) {
            deny();
            return;
        }
        Intent svc = new Intent(this, ProjectionService.class)
                .putExtra(ProjectionService.EXTRA_RESULT_CODE, resultCode)
                .putExtra(ProjectionService.EXTRA_DATA, data);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc);
        else startService(svc);
        finish();
    }

    private Intent captureIntent(MediaProjectionManager mpm) {
        if (Build.VERSION.SDK_INT >= 34) {
            int mode = getIntent().getIntExtra(EXTRA_MODE, com.tapmacro.CapturePrefs.RECORD);
            // 앱 하나: 허락 창에서 앱을 고르게 한다. 화면 녹화: 화면 전체로 고정한다.
            return mpm.createScreenCaptureIntent(mode == com.tapmacro.CapturePrefs.APP
                    ? android.media.projection.MediaProjectionConfig.createConfigForUserChoice()
                    : android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay());
        }
        return mpm.createScreenCaptureIntent();
    }

    private void deny() {
        MacroService s = MacroService.get();
        if (s != null) s.onProjectionResult(false);
        finish();
    }
}
