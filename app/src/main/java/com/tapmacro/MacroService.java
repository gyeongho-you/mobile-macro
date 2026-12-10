package com.tapmacro;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.view.accessibility.AccessibilityEvent;

/**
 * 탭·스와이프를 실제로 보내는 접근성 서비스.
 * 설정 > 접근성에서 사용자가 켜야 동작한다.
 */
public class MacroService extends AccessibilityService {

    private static MacroService instance;

    /** 서비스가 켜져 있으면 인스턴스, 꺼져 있으면 null */
    public static MacroService get() {
        return instance;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // 사용하지 않음
    }

    @Override
    public void onInterrupt() {
        // 사용하지 않음
    }

    /** 동작 확인용: (x, y)를 한 번 탭한다. */
    public boolean tap(float x, float y, long durationMs, GestureResultCallback callback) {
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, Math.max(1, durationMs)))
                .build();
        return dispatchGesture(gesture, callback, null);
    }

    // TODO 1단계: Step 목록을 받아 순차 실행 (onCompleted → 다음 단계, onCancelled → 재시도)
}
