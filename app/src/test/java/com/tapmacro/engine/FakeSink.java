package com.tapmacro.engine;

import java.util.ArrayList;
import java.util.List;

/** 테스트용: 보낸 제스처를 기록하고, 테스트가 완료/취소를 직접 알려준다. */
class FakeSink implements GestureSink {
    final List<PlannedGesture> sent = new ArrayList<>();
    final List<Long> sentAt = new ArrayList<>();
    Result pending;
    boolean failDispatch;
    private final FakeClock clock;

    FakeSink(FakeClock clock) {
        this.clock = clock;
    }

    @Override
    public boolean dispatch(PlannedGesture gesture, Result result) {
        if (failDispatch) return false;
        if (pending != null) throw new AssertionError("이전 제스처가 끝나기 전에 새 제스처를 보냄");
        sent.add(gesture);
        sentAt.add(clock.now());
        pending = result;
        return true;
    }

    final List<GestureBatch> batches = new ArrayList<>();

    @Override
    public boolean dispatchBatch(GestureBatch batch, Result result) {
        if (failDispatch) return false;
        if (pending != null) throw new AssertionError("이전 제스처가 끝나기 전에 새 제스처를 보냄");
        batches.add(batch);
        sentAt.add(clock.now());
        pending = result;
        return true;
    }

    void complete() {
        Result r = pending;
        pending = null;
        r.onCompleted();
    }

    void cancel() {
        Result r = pending;
        pending = null;
        r.onCancelled();
    }

    @Override
    public int screenWidth() {
        return 1000;
    }

    @Override
    public int screenHeight() {
        return 2000;
    }
}
