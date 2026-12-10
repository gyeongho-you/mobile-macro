package com.tapmacro;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

/**
 * 시작 준비 상태: 제한된 설정 허용, 접근성 서비스 켜짐/연결.
 */
public final class SetupState {

    public enum Accessibility {
        /** 설정에서 꺼져 있음 */
        OFF,
        /** 설정은 켜져 있는데 서비스가 연결되지 않음 (강제 종료 등) */
        ENABLED_NOT_CONNECTED,
        /** 켜져 있고 연결됨 */
        CONNECTED
    }

    /** 제한된 설정 안내가 필요한 기기인지: Android 13 이상 + Play 스토어 밖에서 설치 */
    public final boolean restrictedSettingsRelevant;
    public final Accessibility accessibility;

    private SetupState(boolean restrictedSettingsRelevant, Accessibility accessibility) {
        this.restrictedSettingsRelevant = restrictedSettingsRelevant;
        this.accessibility = accessibility;
    }

    public boolean isReady() {
        return accessibility == Accessibility.CONNECTED;
    }

    public static SetupState check(Context context) {
        boolean enabled = isServiceEnabled(context);
        Accessibility a;
        if (!enabled) a = Accessibility.OFF;
        else if (MacroService.get() == null) a = Accessibility.ENABLED_NOT_CONNECTED;
        else a = Accessibility.CONNECTED;
        return new SetupState(needsRestrictedSettings(context), a);
    }

    /** 시스템 설정의 켜진 접근성 서비스 목록에 우리 서비스가 있는지 */
    static boolean isServiceEnabled(Context context) {
        String list = Settings.Secure.getString(context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (list == null || list.isEmpty()) return false;
        ComponentName me = new ComponentName(context, MacroService.class);
        for (String part : list.split(":")) {
            ComponentName cn = ComponentName.unflattenFromString(part);
            if (me.equals(cn)) return true;
        }
        return false;
    }

    private static boolean needsRestrictedSettings(Context context) {
        if (Build.VERSION.SDK_INT < 33) return false;
        try {
            String installer = context.getPackageManager()
                    .getInstallSourceInfo(context.getPackageName())
                    .getInstallingPackageName();
            return !"com.android.vending".equals(installer);
        } catch (PackageManager.NameNotFoundException e) {
            return true;
        }
    }

    /** 이 앱의 앱 정보 화면 (제한된 설정 허용 메뉴가 있는 곳) */
    public static Intent appDetailsIntent(Context context) {
        return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.getPackageName(), null));
    }

    public static Intent accessibilitySettingsIntent() {
        return new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
    }
}
