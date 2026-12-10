package com.tapmacro.engine;

/** 제스처를 실제로 보내는 곳. 앱에서는 AccessibilityService.dispatchGesture. */
public interface GestureSink {

    interface Result {
        void onCompleted();

        void onCancelled();
    }

    /**
     * 제스처를 보낸다. 결과는 나중에 result로 알려준다 (Scheduler와 같은 스레드에서).
     *
     * @return 보내지 못했으면 false (서비스가 끊긴 경우 등). 이때 result는 호출되지 않는다.
     */
    boolean dispatch(PlannedGesture gesture, Result result);

    /** 묶음 하나를 GestureDescription 하나로 보낸다. 취소되면 묶음 전체가 취소된다. */
    boolean dispatchBatch(GestureBatch batch, Result result);

    /** 현재 실제 화면 너비(px) */
    int screenWidth();

    /** 현재 실제 화면 높이(px) */
    int screenHeight();
}
