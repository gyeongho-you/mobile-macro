package com.tapmacro;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.tapmacro.engine.Scheduler;

/** 메인 Looper 위에서 동작하는 Scheduler. 토큰으로 묶어 한 번에 취소한다. */
class HandlerScheduler implements Scheduler {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Object token = new Object();

    @Override
    public long now() {
        return SystemClock.uptimeMillis();
    }

    @Override
    public long elapsedRealtime() {
        return SystemClock.elapsedRealtime();
    }

    @Override
    public void post(Runnable task, long delayMs) {
        handler.postAtTime(task, token, SystemClock.uptimeMillis() + Math.max(0, delayMs));
    }

    @Override
    public void cancelAll() {
        handler.removeCallbacksAndMessages(token);
    }
}
