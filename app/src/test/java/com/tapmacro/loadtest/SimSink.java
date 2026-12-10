package com.tapmacro.loadtest;

import com.tapmacro.engine.GestureBatch;
import com.tapmacro.engine.GestureSink;
import com.tapmacro.engine.PlannedGesture;

/**
 * 부하 테스트용 제스처 출구: 제스처 길이 + overheadMs 뒤에 자동으로 완료를 알린다.
 * manual=true면 완료를 테스트가 직접 부른다(complete()).
 */
final class SimSink implements GestureSink {
    private final SimClock clock;
    long overheadMs;
    boolean manual;

    long dispatches;
    long batchDispatches;
    long strokes;
    int maxStrokesInBatch;
    long maxBatchDurationMs;
    long batchViolations;
    long lateCallbacks;
    private Result pending;
    private int dispatchGen;

    SimSink(SimClock clock, long overheadMs) {
        this.clock = clock;
        this.overheadMs = overheadMs;
    }

    @Override
    public boolean dispatch(PlannedGesture g, Result result) {
        if (pending != null) throw new AssertionError("이전 제스처가 끝나기 전에 새 제스처");
        dispatches++;
        strokes++;
        pending = result;
        finishAfter(g.durationMs + overheadMs);
        return true;
    }

    @Override
    public boolean dispatchBatch(GestureBatch b, Result result) {
        if (pending != null) throw new AssertionError("이전 제스처가 끝나기 전에 새 제스처");
        dispatches++;
        batchDispatches++;
        strokes += b.size();
        maxStrokesInBatch = Math.max(maxStrokesInBatch, b.size());
        maxBatchDurationMs = Math.max(maxBatchDurationMs, b.totalDurationMs());
        if (!BatchChecks.valid(b)) batchViolations++;
        pending = result;
        finishAfter(b.totalDurationMs() + overheadMs);
        return true;
    }

    private void finishAfter(long ms) {
        if (manual) return;
        final int gen = ++dispatchGen;
        clock.postSystem(() -> {
            if (gen != dispatchGen || pending == null) {
                lateCallbacks++;
                return;
            }
            complete();
        }, ms);
    }

    boolean hasPending() {
        return pending != null;
    }

    void complete() {
        Result r = pending;
        pending = null;
        r.onCompleted();
    }

    @Override
    public int screenWidth() {
        return 1080;
    }

    @Override
    public int screenHeight() {
        return 2400;
    }

    /** 묶음 제약: stroke 1~20개, 전체 60초 이내, 시작 시각 증가, stroke 겹치지 않음 */
    static final class BatchChecks {
        static boolean valid(GestureBatch b) {
            if (b.size() < 1 || b.size() > GestureBatch.MAX_STROKES) return false;
            if (b.totalDurationMs() > 60_000) return false;
            if (b.startOffsetsMs.get(0) != 0) return false;
            for (int i = 0; i < b.size(); i++) {
                long start = b.startOffsetsMs.get(i);
                if (start < 0) return false;
                long d = b.gestures.get(i).durationMs;
                if (d < 1 || d > 60_000) return false;
                if (i > 0) {
                    long prevEnd = b.startOffsetsMs.get(i - 1) + b.gestures.get(i - 1).durationMs;
                    if (start <= prevEnd) return false; // 겹치거나 맞닿음 (최소 1ms 띄워야 함)
                }
            }
            return true;
        }
    }
}
