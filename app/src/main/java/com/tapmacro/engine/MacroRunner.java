package com.tapmacro.engine;

import com.tapmacro.model.Macro;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepType;

import java.util.ArrayList;
import java.util.List;

/**
 * 단계를 순서대로 실행한다.
 *
 * 흐름: 단계 전 대기 → 제스처 전송 → 완료 콜백 → (반복이 남았으면) 반복 간격 대기 → 제스처 ...
 * → 마지막 반복이 끝나면 다음 단계 → 구간 끝 → (전체 반복이 남았으면) 구간 처음부터.
 *
 * - 취소(onCancelled)되면 같은 제스처를 잠시 뒤 다시 보낸다. 재시도는 반복 횟수에 넣지 않는다.
 *   사용자가 화면을 만지는 동안은 계속 취소되므로, 연속 취소가 상한을 넘으면 정지한다.
 * - 이미 보낸 제스처는 멈출 수 없다. 일시정지는 대기 중이면 즉시, 제스처 중이면 콜백이 온 뒤에 걸린다.
 *   남은 대기 시간은 저장했다가 이어하기 때 그대로 쓴다.
 * - 시간 제한은 elapsedRealtime 기준, 일시정지한 시간은 빼고 센다. 대기 중에도 제한 시각이 되면 바로 끝낸다.
 * - 빠른 연타 묶음이 켜져 있으면 간격이 짧은 탭 반복을 최대 20개씩 제스처 하나로 보낸다.
 * - 모든 메서드와 콜백은 Scheduler와 같은 스레드(메인 스레드)에서 호출해야 한다.
 */
public class MacroRunner {

    public enum State { IDLE, RUNNING, PAUSED }

    public enum EndReason {
        /** 구간의 마지막 단계까지(전체 반복까지) 끝남 */
        COMPLETED,
        /** stop() 호출 (정지 버튼, 볼륨 키 등) */
        STOPPED,
        /** 시간 제한에 도달 */
        TIME_LIMIT,
        /** 색 대기 시간 초과 (초과 시 동작이 정지일 때) */
        WAIT_TIMEOUT,
        /** 화면 색을 읽을 수 없음 (권한 없음 등) */
        PROBE_FAILED,
        /** 연속 취소가 상한을 넘음 */
        TOO_MANY_CANCELS,
        /** 제스처를 보내지 못함 (서비스가 끊긴 경우 등) */
        DISPATCH_FAILED
    }

    public interface Listener {
        default void onStateChanged(State state) {}

        /** 제스처를 보내기 직전. repeat는 1부터. 실행 중 마커 강조 등에 쓴다. */
        default void onGesture(int stepIndex, int repeat, int repeatCount, PlannedGesture gesture) {}

        /** 색 대기 중. 검사할 때마다 남은 시간과 함께 불린다. */
        default void onWait(int stepIndex, long remainingMs) {}

        /** 전체 반복의 새 회차 시작 (loop는 1부터, loopCount 0은 무한) */
        default void onLoop(int loop, int loopCount) {}

        default void onFinished(EndReason reason) {}

        default void log(String message) {}
    }

    /** 연속 취소 허용 횟수. 넘으면 정지한다. */
    public static final int MAX_CONSECUTIVE_CANCELS = 10;
    /** 취소된 뒤 다시 보내기까지의 대기 */
    public static final long RETRY_DELAY_MS = 300;

    private final Scheduler scheduler;
    private final GestureSink sink;
    private final GesturePlanner planner;
    private ScreenProbe probe;
    private Listener listener = new Listener() {};
    /** 지금 색 대기를 시작한 시각 (activeElapsedMs 기준) */
    private long waitStartedAt;

    private State state = State.IDLE;
    /** start/stop마다 바뀐다. 이전 실행의 늦게 온 콜백을 무시하는 데 쓴다. */
    private int generation;

    private List<Step> steps = new ArrayList<>();
    private RunOptions options;
    private int index;
    /** 현재 단계에서 완료된 반복 수 */
    private int repeatsDone;
    /** 끝난 전체 반복 회차 수 */
    private int loopsDone;
    private int consecutiveCancels;

    private PlannedGesture current;
    /** 묶음으로 보내는 중이면 그 묶음, 아니면 null */
    private GestureBatch currentBatch;
    private boolean inFlight;

    /** 예약됐거나(실행 중) 보관된(일시정지 중) 다음 동작 */
    private Runnable pendingAction;
    /** 실행 중: 예약 시각 */
    private long pendingDueAt;
    /** 일시정지 중: 남은 대기 시간 */
    private long pendingRemainingMs;

    /** 일시정지 전까지 쌓인 실행 시간 */
    private long activeElapsedMs;
    /** 마지막으로 RUNNING이 된 시각 (elapsedRealtime) */
    private long runningSince;

    public MacroRunner(Scheduler scheduler, GestureSink sink, GesturePlanner planner) {
        this.scheduler = scheduler;
        this.sink = sink;
        this.planner = planner;
    }

    public void setListener(Listener listener) {
        this.listener = listener != null ? listener : new Listener() {};
    }

    /** 색 대기 단계에 쓸 화면 읽기. 없으면 대기 단계에서 PROBE_FAILED로 끝난다. */
    public void setProbe(ScreenProbe probe) {
        this.probe = probe;
    }

    public State getState() {
        return state;
    }

    public boolean isActive() {
        return state != State.IDLE;
    }

    /** 현재 단계 위치. 실행 중이 아니면 -1. */
    public int getCurrentIndex() {
        return state == State.IDLE ? -1 : index;
    }

    /**
     * 구간 실행을 시작한다. 이미 실행 중이면 먼저 정지한다.
     *
     * @return 구간이 잘못됐으면 false
     */
    public boolean start(Macro macro, RunOptions opts) {
        if (state != State.IDLE) finish(EndReason.STOPPED);
        int n = macro.steps.size();
        if (n == 0 || opts.start < 0 || opts.end >= n || opts.start > opts.end) {
            listener.log("잘못된 구간: " + opts.start + "~" + opts.end + " (단계 " + n + "개)");
            return false;
        }
        warnIfScreenChanged(macro);

        generation++;
        steps = new ArrayList<>(macro.steps); // 실행 중 목록이 바뀌어도 영향 없게
        options = opts;
        index = opts.firstStart > opts.start && opts.firstStart <= opts.end ? opts.firstStart : opts.start;
        repeatsDone = 0;
        loopsDone = 0;
        consecutiveCancels = 0;
        inFlight = false;
        pendingAction = null;
        activeElapsedMs = 0;
        runningSince = scheduler.elapsedRealtime();
        setState(State.RUNNING);
        listener.log("시작: 단계 " + (index + 1) + "~" + (opts.end + 1)
                + (opts.loopCount == 1 ? "" : opts.loopCount == 0 ? ", 무한 반복" : ", 전체 " + opts.loopCount + "회")
                + (opts.timeLimitMs > 0 ? ", 제한 " + (opts.timeLimitMs / 1000) + "초" : "")
                + (opts.ignoreRepeat ? ", 반복 무시" : "")
                + (opts.ignoreDelay ? ", 지연 무시" : "")
                + (opts.batchFastTaps ? ", 연타 묶음" : ""));
        if (opts.loopCount != 1) listener.onLoop(1, opts.loopCount);
        beginStep();
        return true;
    }

    public void pause() {
        if (state != State.RUNNING) return;
        if (pendingAction != null) {
            scheduler.cancelAll();
            pendingRemainingMs = Math.max(0, pendingDueAt - scheduler.now());
        }
        activeElapsedMs += scheduler.elapsedRealtime() - runningSince;
        // 제스처를 보내는 중이면 콜백에서 schedule()이 일시정지 상태를 보고 보관한다
        setState(State.PAUSED);
        listener.log("일시정지");
    }

    public void resume() {
        if (state != State.PAUSED) return;
        runningSince = scheduler.elapsedRealtime();
        setState(State.RUNNING);
        listener.log("이어하기");
        if (pendingAction != null) {
            Runnable action = pendingAction;
            schedule(action, pendingRemainingMs);
        }
    }

    public void stop() {
        if (state == State.IDLE) return;
        finish(EndReason.STOPPED);
    }

    /** 실행한 시간 (일시정지 제외) */
    public long activeElapsedMs() {
        if (state == State.RUNNING) return activeElapsedMs + scheduler.elapsedRealtime() - runningSince;
        return activeElapsedMs;
    }

    // ---- 내부 흐름 ----

    private void beginStep() {
        Step step = steps.get(index);
        long wait = options.ignoreDelay ? 0 : planner.delayBefore(step);
        schedule(step.type == StepType.WAIT_COLOR ? this::beginWait : this::fireNewGesture, wait);
    }

    // ---- 색 대기 ----

    private void beginWait() {
        Step step = steps.get(index);
        waitStartedAt = activeElapsedMs();
        listener.log("색 대기 시작: 단계 " + (index + 1) + String.format(" (%.0f,%.0f) #%06X %s, %d초",
                step.x1, step.y1, step.wait.color, step.wait.appear ? "나타날 때까지" : "사라질 때까지",
                step.wait.timeoutMs / 1000));
        listener.onWait(index, step.wait.timeoutMs);
        poll();
    }

    private void poll() {
        if (probe == null) {
            listener.log("화면 읽기를 쓸 수 없음");
            finish(EndReason.PROBE_FAILED);
            return;
        }
        final int gen = generation;
        final Step step = steps.get(index);
        inFlight = true;
        probe.sample(new int[]{Math.round(step.x1)}, new int[]{Math.round(step.y1)}, new ScreenProbe.Callback() {
            @Override
            public void onColors(int[] argb) {
                if (gen != generation) return;
                inFlight = false;
                if (step.wait.satisfiedBy(argb[0])) {
                    listener.log(String.format("색 조건 맞음: 단계 %d, 읽은 색 #%06X", index + 1, argb[0] & 0xFFFFFF));
                    advanceStep();
                } else {
                    waitMore(step);
                }
            }

            @Override
            public void onError(String reason, boolean fatal) {
                if (gen != generation) return;
                inFlight = false;
                listener.log("화면 읽기 실패" + (fatal ? " (중단)" : "") + ": " + reason);
                if (fatal) finish(EndReason.PROBE_FAILED);
                else waitMore(step);
            }
        });
    }

    private void waitMore(Step step) {
        long waited = activeElapsedMs() - waitStartedAt;
        long remaining = step.wait.timeoutMs - waited;
        if (remaining <= 0) {
            onWaitTimeout(step);
            return;
        }
        listener.onWait(index, remaining);
        schedule(this::poll, Math.min(ScreenProbe.pollInterval(waited), remaining));
    }

    private void onWaitTimeout(Step step) {
        switch (step.wait.onTimeout) {
            case NEXT:
                listener.log("대기 시간 초과: 단계 " + (index + 1) + ", 다음 단계로");
                advanceStep();
                return;
            case GOTO:
                int target = -1;
                for (int i = 0; i < steps.size(); i++) {
                    if (steps.get(i).id.equals(step.wait.gotoStepId)) target = i;
                }
                if (target < options.start || target > options.end) {
                    listener.log("대기 시간 초과: 이동할 단계가 없거나 실행 구간 밖, 정지");
                    finish(EndReason.WAIT_TIMEOUT);
                    return;
                }
                listener.log("대기 시간 초과: 단계 " + (index + 1) + " → " + (target + 1) + "번으로 이동");
                index = target;
                repeatsDone = 0;
                beginStep();
                return;
            default:
                listener.log("대기 시간 초과: 단계 " + (index + 1) + ", 정지");
                finish(EndReason.WAIT_TIMEOUT);
        }
    }

    private void fireNewGesture() {
        Step step = steps.get(index);
        int remaining = repeatCount(step) - repeatsDone;
        if (options.batchFastTaps && remaining >= 2 && GesturePlanner.batchable(step)) {
            currentBatch = planner.planBatch(step, remaining, options.ignoreDelay,
                    sink.screenWidth(), sink.screenHeight());
            current = currentBatch.gestures.get(0);
        } else {
            currentBatch = null;
            current = planner.plan(step, sink.screenWidth(), sink.screenHeight());
        }
        listener.onGesture(index, repeatsDone + 1, repeatCount(step), current);
        send();
    }

    /** 이보다 늦으면 실행 로그에 남긴다 (게임과 박자가 어긋나는 원인 찾기용) */
    static final long LATE_LOG_MS = 250;
    private long sentAtMs;

    private void send() {
        final int gen = generation;
        inFlight = true;
        sentAtMs = scheduler.now();
        GestureSink.Result result = new GestureSink.Result() {
            @Override
            public void onCompleted() {
                if (gen != generation) return;
                inFlight = false;
                long took = scheduler.now() - sentAtMs;
                long expected = currentBatch != null ? currentBatch.totalDurationMs() : current.durationMs;
                if (took > expected + LATE_LOG_MS) {
                    listener.log("늦게 끝남: 단계 " + (index + 1) + " 터치 " + expected + "ms인데 보낸 뒤 "
                            + took + "ms 걸림 (시스템이 터치를 늦게 처리함)");
                }
                onGestureCompleted();
            }

            @Override
            public void onCancelled() {
                if (gen != generation) return;
                inFlight = false;
                onGestureCancelled();
            }
        };
        boolean sent = currentBatch != null
                ? sink.dispatchBatch(currentBatch, result)
                : sink.dispatch(current, result);
        if (!sent) {
            inFlight = false;
            listener.log("제스처 전송 실패: " + describeCurrent());
            finish(EndReason.DISPATCH_FAILED);
        }
    }

    private void onGestureCompleted() {
        consecutiveCancels = 0;
        repeatsDone += currentBatch != null ? currentBatch.size() : 1;
        Step step = steps.get(index);
        listener.log("완료: 단계 " + (index + 1) + " (" + repeatsDone + "/" + repeatCount(step) + ") " + describeCurrent());

        if (repeatsDone < repeatCount(step)) {
            long wait = options.ignoreDelay ? 0 : planner.repeatInterval(step);
            schedule(this::fireNewGesture, wait);
            return;
        }
        advanceStep();
    }

    /** 현재 단계를 마치고 다음 단계(또는 다음 회차, 끝)로 */
    private void advanceStep() {
        index++;
        repeatsDone = 0;
        if (index <= options.end) {
            beginStep();
            return;
        }
        loopsDone++;
        if (options.loopCount == 0 || loopsDone < options.loopCount) {
            index = options.start;
            listener.log("전체 반복 " + (loopsDone + 1) + (options.loopCount == 0 ? "" : "/" + options.loopCount));
            listener.onLoop(loopsDone + 1, options.loopCount);
            beginStep();
        } else {
            finish(EndReason.COMPLETED);
        }
    }

    private void onGestureCancelled() {
        consecutiveCancels++;
        if (consecutiveCancels > MAX_CONSECUTIVE_CANCELS) {
            listener.log("연속 취소 " + consecutiveCancels + "회, 정지");
            finish(EndReason.TOO_MANY_CANCELS);
            return;
        }
        listener.log("취소됨, 재시도 " + consecutiveCancels + "/" + MAX_CONSECUTIVE_CANCELS + ": " + describeCurrent());
        // 같은 제스처(같은 랜덤 값)를 다시 보낸다. 묶음이면 묶음 전체.
        schedule(this::send, RETRY_DELAY_MS);
    }

    private String describeCurrent() {
        return currentBatch != null ? currentBatch.toString() : String.valueOf(current);
    }

    private int repeatCount(Step step) {
        return options.ignoreRepeat ? 1 : Math.max(1, step.settings.repeatCount);
    }

    private boolean timeUp() {
        return options.timeLimitMs > 0 && activeElapsedMs() >= options.timeLimitMs;
    }

    /**
     * 다음 동작을 예약한다. 일시정지 중이면 예약하지 않고 보관만 한다.
     * 시간 제한이 대기 중에 끝나면 그 시각에 깨어나 실행을 끝낸다.
     */
    private void schedule(Runnable action, long delayMs) {
        pendingAction = action;
        if (state == State.PAUSED) {
            pendingRemainingMs = delayMs;
            return;
        }
        if (timeUp()) {
            pendingAction = null;
            listener.log("시간 제한 도달");
            finish(EndReason.TIME_LIMIT);
            return;
        }
        final int gen = generation;
        // 값은 불러올 때 1시간 이하로 맞추지만, 덧셈이 넘쳐 바로 다시 깨는 반복이 생기지 않게 한 번 더 막는다
        delayMs = Math.max(0, Math.min(delayMs, MAX_DELAY_MS));
        final long dueAt = scheduler.now() + delayMs;
        pendingDueAt = dueAt;
        long wake = delayMs;
        if (options.timeLimitMs > 0) {
            wake = Math.min(delayMs, Math.max(0, options.timeLimitMs - activeElapsedMs()));
        }
        scheduler.post(() -> {
            if (gen != generation || state != State.RUNNING || pendingAction != action) return;
            pendingAction = null;
            long left = dueAt - scheduler.now();
            if (-left > LATE_LOG_MS) {
                listener.log("예약보다 " + (-left) + "ms 늦게 실행 (앱이 바빴거나 기기가 잠시 멈춤)");
            }
            if (left > 0) {
                schedule(action, left); // 시간 제한 확인 때문에 일찍 깼음
            } else if (timeUp()) {
                listener.log("시간 제한 도달");
                finish(EndReason.TIME_LIMIT);
            } else {
                action.run();
            }
        }, wake);
    }

    /** 한 번에 기다리는 최대 시간 (하루) */
    static final long MAX_DELAY_MS = 24L * 60 * 60 * 1000;

    private void finish(EndReason reason) {
        if (state == State.RUNNING) activeElapsedMs += scheduler.elapsedRealtime() - runningSince;
        generation++;
        scheduler.cancelAll();
        pendingAction = null;
        inFlight = false;
        currentBatch = null;
        steps = new ArrayList<>(); // 끝난 뒤 단계 복사본을 들고 있지 않게
        setState(State.IDLE);
        listener.log("끝: " + reason);
        listener.onFinished(reason);
    }

    private void setState(State s) {
        if (state == s) return;
        state = s;
        listener.onStateChanged(s);
    }

    private void warnIfScreenChanged(Macro macro) {
        if (macro.screenWidth <= 0 || macro.screenHeight <= 0) return;
        int w = sink.screenWidth(), h = sink.screenHeight();
        if (w != macro.screenWidth || h != macro.screenHeight) {
            listener.log("경고: 만들 때 화면 " + macro.screenWidth + "x" + macro.screenHeight
                    + ", 지금 " + w + "x" + h + ". 좌표가 어긋날 수 있음");
        }
    }
}
