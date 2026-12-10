package com.tapmacro.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 테스트용 가짜 시계: advance()로 시간을 흘려 예약된 작업을 실행한다. */
class FakeClock implements Scheduler {
    private static final class Task {
        final long at;
        final long seq;
        final Runnable r;

        Task(long at, long seq, Runnable r) {
            this.at = at;
            this.seq = seq;
            this.r = r;
        }
    }

    private long now;
    private long seq;
    private final List<Task> tasks = new ArrayList<>();

    @Override
    public long now() {
        return now;
    }

    @Override
    public void post(Runnable task, long delayMs) {
        tasks.add(new Task(now + Math.max(0, delayMs), seq++, task));
    }

    @Override
    public void cancelAll() {
        tasks.clear();
    }

    int pending() {
        return tasks.size();
    }

    /** ms만큼 시간을 흘린다. 그 사이 예약된 작업은 시각 순서대로 실행된다. */
    void advance(long ms) {
        long target = now + ms;
        while (true) {
            Task next = tasks.stream()
                    .filter(t -> t.at <= target)
                    .min(Comparator.<Task>comparingLong(t -> t.at).thenComparingLong(t -> t.seq))
                    .orElse(null);
            if (next == null) break;
            tasks.remove(next);
            now = next.at;
            next.r.run();
        }
        now = target;
    }
}
