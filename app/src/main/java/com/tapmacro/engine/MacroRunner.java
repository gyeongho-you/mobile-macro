package com.tapmacro.engine;

import com.tapmacro.model.Macro;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepType;
import com.tapmacro.model.WaitCondition;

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
        /** 기대 화면이 계속 안 나옴 (검사 모드) */
        VERIFY_FAILED,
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
    private java.util.Random random = new java.util.Random();
    /** 학습 모드: 이번 실행에서 모은 기록 */
    private LearnSession learnSession;
    /** 마지막으로 화면을 찍기 시작한 시각 (scheduler.now). 시스템이 약 1/3초에 한 장만 허락한다. */
    private long lastShotAt = Long.MIN_VALUE / 2;
    /** 학습·검사용 찍기가 진행 중 */
    private boolean verifyShotInFlight;
    /** 방금 마친 탭·스와이프 단계 위치 (학습·검사 찍기 대상). 없으면 -1. */
    private int lastDone = -1;
    /** 단계 위치 → 기대 화면 연속 실패 수 */
    private final java.util.Map<Integer, Integer> verifyFails = new java.util.HashMap<>();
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

    /** 테스트용: 학습 위치 뽑기 */
    void setRandom(java.util.Random random) {
        this.random = random;
    }

    /** 학습 모드로 실행했으면 그 기록을 넘기고 비운다. 없으면 null. */
    public LearnSession takeLearnSession() {
        LearnSession s = learnSession;
        learnSession = null;
        return s;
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
        lastDone = -1;
        verifyShotInFlight = false;
        verifyFails.clear();
        learnSession = opts.verifyMode == com.tapmacro.model.RunSettings.VERIFY_LEARN ? new LearnSession() : null;
        if (learnSession != null) {
            learnSession.learnPixels = opts.learnPixels;
            learnSession.learnArea = opts.learnArea != null ? opts.learnArea.copy() : null;
            for (int i = opts.start; i < opts.end; i++) if (shotAfter(i, i + 1)) learnSession.candidateSteps++;
            if (opts.loopCount != 1 && shotAfter(opts.end, opts.start)) learnSession.candidateSteps++;
        }
        runningSince = scheduler.elapsedRealtime();
        setState(State.RUNNING);
        listener.log("시작: 단계 " + (index + 1) + "~" + (opts.end + 1)
                + (opts.loopCount == 1 ? "" : opts.loopCount == 0 ? ", 무한 반복" : ", 전체 " + opts.loopCount + "회")
                + (opts.timeLimitMs > 0 ? ", 제한 " + (opts.timeLimitMs / 1000) + "초" : "")
                + (opts.ignoreRepeat ? ", 반복 무시" : "")
                + (opts.ignoreDelay ? ", 지연 무시" : "")
                + (opts.batchFastTaps ? ", 연타 묶음" : "")
                + (opts.verifyMode == com.tapmacro.model.RunSettings.VERIFY_LEARN ? ", 학습"
                : opts.verifyMode == com.tapmacro.model.RunSettings.VERIFY_CHECK ? ", 검사" : ""));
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
        int done = lastDone;
        lastDone = -1;
        if (done >= 0 && options.verifyMode != com.tapmacro.model.RunSettings.VERIFY_OFF && shotAfter(done, index)) {
            planVerifyShot(done, wait);
        }
        schedule(step.type == StepType.WAIT_COLOR ? this::beginWait : this::fireNewGesture, wait);
    }

    // ---- 학습 및 정확도 향상 ----

    /** 시스템 화면 찍기 간격 제한 (약 333ms) + 여유 */
    static final long SHOT_GAP_MS = 340;
    /** 다음 단계 직전 이만큼 앞서 찍는다 (화면이 가장 자리 잡은 때) */
    static final long SHOT_LEAD_MS = 40;
    /** 다음 단계까지 이보다 짧으면 찍지 않는다 (화면이 바뀌는 중이라 값이 흔들림) */
    static final long MIN_GAP_FOR_SHOT_MS = 80;
    /** 학습 위치는 마커·색 대기 지점에서 이만큼 떨어뜨린다 (px) */
    static final int MARKER_CLEARANCE_PX = 56;

    /**
     * done 단계를 마치고 next 단계로 갈 때 찍을지.
     * 색 대기 단계 자체와, 바로 뒤가 색 대기인 단계는 찍지 않는다 (색 대기가 화면을 확인하고 찍기도 독차지한다).
     */
    private boolean shotAfter(int done, int next) {
        if (done < 0 || done >= steps.size() || next < 0 || next >= steps.size()) return false;
        return steps.get(done).type != StepType.WAIT_COLOR && steps.get(next).type != StepType.WAIT_COLOR;
    }

    private void planVerifyShot(int done, long gapMs) {
        if (gapMs < MIN_GAP_FOR_SHOT_MS || probe == null) return;
        Step step = steps.get(done);
        if (options.verifyMode == com.tapmacro.model.RunSettings.VERIFY_CHECK
                && (step.expect == null || !step.expect.ready(options.learnPixels, options.learnArea))) return;
        final int gen = generation;
        scheduler.post(() -> {
            if (gen != generation || state != State.RUNNING) return;
            takeVerifyShot(done);
        }, Math.max(0, gapMs - SHOT_LEAD_MS));
    }

    private void takeVerifyShot(int done) {
        long now = scheduler.now();
        // 앞 찍기가 아직이거나 시스템 제한에 걸리면 건너뛴다 (실행을 늦추지 않는다, 다음 바퀴에 채워짐)
        if (verifyShotInFlight || inWait() || now - lastShotAt < SHOT_GAP_MS) return;
        Step step = steps.get(done);
        final int[] xs, ys;
        final java.util.List<com.tapmacro.model.ExpectPixel> checked;
        if (options.verifyMode == com.tapmacro.model.RunSettings.VERIFY_LEARN) {
            LearnSession.Entry e = learnEntry(step);
            if (e == null) return;
            xs = e.xs;
            ys = e.ys;
            checked = null;
        } else {
            checked = step.expect.checkable(options.learnPixels, options.learnArea);
            xs = new int[checked.size()];
            ys = new int[checked.size()];
            for (int i = 0; i < xs.length; i++) {
                xs[i] = Math.round(checked.get(i).x);
                ys[i] = Math.round(checked.get(i).y);
            }
        }
        final int gen = generation;
        verifyShotInFlight = true;
        lastShotAt = now;
        probe.sample(xs, ys, new ScreenProbe.Callback() {
            @Override
            public void onColors(int[] argb) {
                if (gen != generation) return;
                verifyShotInFlight = false;
                if (checked == null) {
                    LearnSession.Entry e = learnSession != null ? learnSession.entries.get(step.id) : null;
                    if (e != null && argb.length >= e.xs.length) {
                        int[] rgb = new int[argb.length];
                        for (int i = 0; i < argb.length; i++) rgb[i] = argb[i] & 0xFFFFFF;
                        e.colors.add(rgb);
                    }
                } else {
                    onVerifyResult(done, step, checked, argb);
                }
            }

            @Override
            public void onError(String reason, boolean fatal) {
                if (gen != generation) return;
                verifyShotInFlight = false;
                listener.log("학습·검사용 화면 읽기 건너뜀: " + reason);
            }
        });
    }

    private boolean inWait() {
        return index >= 0 && index < steps.size() && steps.get(index).type == StepType.WAIT_COLOR;
    }

    /** 이 단계에서 읽을 위치: 이미 학습한 위치 + 모자라면 새 무작위 위치 */
    private LearnSession.Entry learnEntry(Step step) {
        if (learnSession == null) return null;
        LearnSession.Entry e = learnSession.entries.get(step.id);
        if (e != null) return e;
        int limit = options.learnPixels;
        java.util.List<int[]> pts = new java.util.ArrayList<>();
        if (step.expect != null) {
            // 점 수를 줄였으면 믿을 만한 점부터 limit개만 다시 본다
            for (com.tapmacro.model.ExpectPixel p : step.expect.activeLearned(limit, options.learnArea)) {
                pts.add(new int[]{Math.round(p.x), Math.round(p.y)});
            }
        }
        int w = sink.screenWidth(), h = sink.screenHeight();
        // 범위: 이 단계의 부분 범위, 없으면 매크로 범위, 둘 다 없으면 화면 전체 (화면 밖은 잘라냄)
        com.tapmacro.model.LearnArea a = com.tapmacro.model.StepExpect.areaFor(step.expect, options.learnArea);
        int left = a != null ? Math.max(0, (int) Math.ceil(a.left)) : 0;
        int top = a != null ? Math.max(0, (int) Math.ceil(a.top)) : 0;
        int right = a != null ? Math.min(w - 1, (int) Math.floor(a.right)) : w - 1;
        int bottom = a != null ? Math.min(h - 1, (int) Math.floor(a.bottom)) : h - 1;
        int want = limit - pts.size();
        // 작은 범위에서는 마커를 피하다 못 채울 수 있어 시도 횟수를 넉넉히
        for (int tries = 0; want > 0 && tries < 50 * limit && right >= left && bottom >= top; tries++) {
            int x = left + random.nextInt(right - left + 1), y = top + random.nextInt(bottom - top + 1);
            if (nearMarker(x, y)) continue;
            pts.add(new int[]{x, y});
            want--;
        }
        if (pts.isEmpty()) return null;
        int[] xs = new int[pts.size()], ys = new int[pts.size()];
        for (int i = 0; i < xs.length; i++) {
            xs[i] = pts.get(i)[0];
            ys[i] = pts.get(i)[1];
        }
        e = new LearnSession.Entry(xs, ys);
        learnSession.entries.put(step.id, e);
        return e;
    }

    /** 마커가 그려지는 자리 근처면 true (마커 색이 기대값으로 들어가지 않게) */
    private boolean nearMarker(int x, int y) {
        long r2 = (long) MARKER_CLEARANCE_PX * MARKER_CLEARANCE_PX;
        for (Step s : steps) {
            if (dist2(x, y, s.x1, s.y1) < r2) return true;
            if (s.type == StepType.SWIPE && dist2(x, y, s.x2, s.y2) < r2) return true;
            if (s.wait != null) {
                for (int i = 0; i < s.wait.pointCount(); i++) {
                    if (dist2(x, y, s.wait.pointX(i, s.x1), s.wait.pointY(i, s.y1)) < r2) return true;
                }
            }
        }
        return false;
    }

    private static long dist2(int x, int y, float px, float py) {
        long dx = Math.round(px) - x, dy = Math.round(py) - y;
        return dx * dx + dy * dy;
    }

    private void onVerifyResult(int done, Step step, java.util.List<com.tapmacro.model.ExpectPixel> checked, int[] argb) {
        int ok = 0;
        for (int i = 0; i < checked.size() && i < argb.length; i++) {
            if (com.tapmacro.model.StepExpect.close(argb[i], checked.get(i).color,
                    com.tapmacro.model.StepExpect.TOLERANCE)) ok++;
        }
        if (com.tapmacro.model.StepExpect.passes(checked, argb)) {
            verifyFails.remove(done);
            return;
        }
        int fails = verifyFails.getOrDefault(done, 0) + 1;
        verifyFails.put(done, fails);
        String what = "기대 화면 다름: 단계 " + (done + 1) + " (" + ok + "/" + checked.size() + " 맞음)";
        com.tapmacro.model.StepExpect.OnFail action = step.expect.onFail;
        if (action == com.tapmacro.model.StepExpect.OnFail.IGNORE) {
            listener.log(what + ", 무시");
            return;
        }
        if (action == com.tapmacro.model.StepExpect.OnFail.STOP) {
            listener.log(what + ", 정지");
            finish(EndReason.VERIFY_FAILED);
            return;
        }
        if (fails > com.tapmacro.model.StepExpect.MAX_RETRIES) {
            listener.log(what + ", " + com.tapmacro.model.StepExpect.MAX_RETRIES + "번 다시 해도 안 됨, 정지");
            finish(EndReason.VERIFY_FAILED);
            return;
        }
        int target = done;
        if (action == com.tapmacro.model.StepExpect.OnFail.GOTO) {
            target = -1;
            for (int i = 0; i < steps.size(); i++) {
                if (steps.get(i).id.equals(step.expect.gotoStepId)) target = i;
            }
            if (target < options.start || target > options.end) {
                listener.log(what + ", 이동할 단계가 없거나 실행 구간 밖, 정지");
                finish(EndReason.VERIFY_FAILED);
                return;
            }
        }
        listener.log(what + ", " + (target + 1) + "번부터 다시 (" + fails + "/"
                + com.tapmacro.model.StepExpect.MAX_RETRIES + ")");
        jumpTo(target);
    }

    /** 지금 하던 것(대기·보내는 중인 터치)을 버리고 target 단계부터 */
    private void jumpTo(int target) {
        generation++;
        scheduler.cancelAll();
        pendingAction = null;
        inFlight = false;
        verifyShotInFlight = false;
        currentBatch = null;
        index = target;
        repeatsDone = 0;
        lastDone = -1;
        beginStep();
    }

    // ---- 색 대기 ----

    private void beginWait() {
        Step step = steps.get(index);
        waitStartedAt = activeElapsedMs();
        WaitCondition w = step.wait;
        StringBuilder points = new StringBuilder();
        for (int i = 0; i < w.pointCount(); i++) {
            if (i > 0) points.append(w.any ? " 또는 " : " 그리고 ");
            points.append(String.format(java.util.Locale.US, "(%.0f,%.0f) #%06X %s",
                    w.pointX(i, step.x1), w.pointY(i, step.y1), w.pointColor(i),
                    w.pointAppear(i) ? "나타남" : "사라짐"));
        }
        listener.log("색 대기 시작: 단계 " + (index + 1) + " " + points + String.format(java.util.Locale.US, ", %d초",
                w.timeoutMs / 1000));
        listener.onWait(index, step.wait.timeoutMs);
        // 학습·검사 찍기를 기다리지 않는다. 시스템 제한이 풀리는 즉시 첫 검사.
        long gap = SHOT_GAP_MS - (scheduler.now() - lastShotAt);
        if (gap > 0) schedule(this::poll, gap);
        else poll();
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
        lastShotAt = scheduler.now();
        // 지점이 여럿이어도 화면은 한 장만 찍고 그 안에서 모두 읽는다
        int n = step.wait.pointCount();
        int[] xs = new int[n], ys = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = Math.round(step.wait.pointX(i, step.x1));
            ys[i] = Math.round(step.wait.pointY(i, step.y1));
        }
        probe.sample(xs, ys, new ScreenProbe.Callback() {
            @Override
            public void onColors(int[] argb) {
                if (gen != generation) return;
                inFlight = false;
                if (step.wait.satisfiedBy(argb)) {
                    StringBuilder read = new StringBuilder();
                    for (int c : argb) read.append(String.format(" #%06X", c & 0xFFFFFF));
                    listener.log(String.format("색 조건 맞음: 단계 %d, 읽은 색%s", index + 1, read));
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
        lastDone = steps.get(index).type == StepType.WAIT_COLOR ? -1 : index;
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
