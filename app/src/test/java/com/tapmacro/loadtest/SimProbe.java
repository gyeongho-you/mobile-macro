package com.tapmacro.loadtest;

import com.tapmacro.engine.ScreenProbe;

import java.util.ArrayList;
import java.util.List;

/** 부하 테스트용 화면 읽기: latencyMs 뒤에 고정 색을 돌려준다 (takeScreenshot 지연 흉내). */
final class SimProbe implements ScreenProbe {
    private final SimClock clock;
    final long latencyMs;
    int color = 0x000000;
    final List<Long> sampledAt = new ArrayList<>();
    long callbacksDelivered;

    SimProbe(SimClock clock, long latencyMs) {
        this.clock = clock;
        this.latencyMs = latencyMs;
    }

    @Override
    public void sample(int[] xs, int[] ys, Callback cb) {
        sampledAt.add(clock.now());
        clock.postSystem(() -> {
            callbacksDelivered++;
            cb.onColors(new int[]{0xFF000000 | color});
        }, latencyMs);
    }

    long countBetween(long fromInclusive, long toExclusive) {
        long n = 0;
        for (long t : sampledAt) if (t >= fromInclusive && t < toExclusive) n++;
        return n;
    }
}
