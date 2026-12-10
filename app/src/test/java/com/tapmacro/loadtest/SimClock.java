package com.tapmacro.loadtest;

import com.tapmacro.engine.Scheduler;

import java.util.PriorityQueue;

/**
 * 부하 테스트용 가짜 시계.
 * - post(): MacroRunner가 쓰는 예약 (cancelAll로 지워짐). HandlerScheduler처럼 now+delay가 넘쳐 음수가 되면
 *   "이미 지난 시각"으로 보고 바로 실행한다 (Handler.postAtTime에 과거 시각을 준 것과 같음).
 * - postSystem(): 시스템 쪽 콜백(제스처 완료, 화면 캡처 결과). cancelAll로 지워지지 않는다.
 * - 예약 횟수, 대기 중인 예약 최대 개수를 센다.
 */
final class SimClock implements Scheduler {

    private static final class Task implements Comparable<Task> {
        final long at;
        final long seq;
        final Runnable r;
        final boolean runner;

        Task(long at, long seq, Runnable r, boolean runner) {
            this.at = at;
            this.seq = seq;
            this.r = r;
            this.runner = runner;
        }

        @Override
        public int compareTo(Task o) {
            int c = Long.compare(at, o.at);
            return c != 0 ? c : Long.compare(seq, o.seq);
        }
    }

    private long now;
    private long seq;
    private final PriorityQueue<Task> tasks = new PriorityQueue<>();
    private int runnerPending;

    /** MacroRunner가 post한 총 횟수 */
    long posts;
    /** 같은 시각에 바로 실행된 예약 (delay<=0 또는 넘침) */
    long immediatePosts;
    /** delay 계산이 넘쳐 과거 시각이 된 예약 */
    long overflowPosts;
    int maxRunnerPending;
    long cancelAlls;
    /** advance 한 번에서 실행된 작업 수 (바쁜 반복 감지용) */
    long lastAdvanceEvents;

    @Override
    public long now() {
        return now;
    }

    @Override
    public void post(Runnable task, long delayMs) {
        posts++;
        long d = Math.max(0, delayMs);
        long at = now + d;
        if (at < now) { // long 넘침 → Handler에서는 과거 시각이므로 바로 실행
            overflowPosts++;
            at = now;
        }
        if (at == now) immediatePosts++;
        tasks.add(new Task(at, seq++, task, true));
        runnerPending++;
        maxRunnerPending = Math.max(maxRunnerPending, runnerPending);
    }

    void postSystem(Runnable task, long delayMs) {
        tasks.add(new Task(now + Math.max(0, delayMs), seq++, task, false));
    }

    @Override
    public void cancelAll() {
        cancelAlls++;
        tasks.removeIf(t -> t.runner);
        runnerPending = 0;
    }

    int runnerPending() {
        return runnerPending;
    }

    int systemPending() {
        return tasks.size() - runnerPending;
    }

    void advance(long ms) {
        advance(ms, Long.MAX_VALUE);
    }

    /**
     * @param maxEvents 이 개수를 넘게 실행하면 멈추고 false (바쁜 반복으로 판단)
     */
    boolean advance(long ms, long maxEvents) {
        long target = now + ms;
        long events = 0;
        while (!tasks.isEmpty() && tasks.peek().at <= target) {
            if (events >= maxEvents) {
                lastAdvanceEvents = events;
                return false;
            }
            Task t = tasks.poll();
            if (t.runner) runnerPending--;
            now = t.at;
            t.r.run();
            events++;
        }
        now = target;
        lastAdvanceEvents = events;
        return true;
    }
}
