package com.tapmacro.capture;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.IBinder;

import androidx.core.app.NotificationCompat;

import com.tapmacro.MacroService;
import com.tapmacro.R;

/**
 * Android 7~10에서 색 대기 단계가 있는 매크로를 실행하는 동안만 도는 서비스.
 * Android 10은 MediaProjection을 포그라운드 서비스 안에서 만들어야 해서 알림이 하나 뜬다.
 * 실행이 끝나면 MacroService가 멈춘다.
 */
public class ProjectionService extends Service {

    static final String EXTRA_RESULT_CODE = "resultCode";
    static final String EXTRA_DATA = "data";
    private static final String CHANNEL = "capture";
    private static final int NOTIFICATION_ID = 1;

    public static void stop(Context context) {
        context.stopService(new Intent(context, ProjectionService.class));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startAsForeground();
        int code = intent != null ? intent.getIntExtra(EXTRA_RESULT_CODE, 0) : 0;
        Intent data = intent != null ? intent.getParcelableExtra(EXTRA_DATA) : null;
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        MediaProjection mp = data != null && mpm != null ? mpm.getMediaProjection(code, data) : null;
        MacroService service = MacroService.get();
        if (mp == null) {
            if (service != null) service.onProjectionResult(false);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (service == null) {
            // 접근성 서비스가 꺼져 있으면 쓸 곳이 없다: 바로 돌려준다
            mp.stop();
            stopSelf();
            return START_NOT_STICKY;
        }
        ProjectionProbe.start(this, mp);
        service.onProjectionResult(true);
        return START_NOT_STICKY;
    }

    private void startAsForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                    getString(R.string.capture_channel), NotificationManager.IMPORTANCE_LOW));
        }
        Notification n = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_wait)
                .setContentTitle(getString(R.string.capture_notification))
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIFICATION_ID, n);
        }
    }

    @Override
    public void onDestroy() {
        ProjectionProbe.release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
