package com.tapmacro;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.res.Configuration;
import android.graphics.Path;
import android.os.Build;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.tapmacro.capture.ProjectionPermissionActivity;
import com.tapmacro.capture.ProjectionProbe;
import com.tapmacro.capture.ProjectionService;
import com.tapmacro.capture.ScreenshotProbe;
import com.tapmacro.editor.EditorController;
import com.tapmacro.engine.ScreenProbe;
import com.tapmacro.model.StepType;
import com.tapmacro.engine.GestureBatch;
import com.tapmacro.engine.GesturePlanner;
import com.tapmacro.engine.GestureSink;
import com.tapmacro.engine.MacroRunner;
import com.tapmacro.engine.PlannedGesture;
import com.tapmacro.engine.RunOptions;
import com.tapmacro.model.Macro;

import java.util.Random;

/**
 * 탭·스와이프를 실제로 보내는 접근성 서비스. 설정 > 접근성에서 사용자가 켜야 동작한다.
 * 실행 엔진(MacroRunner)과 조작 막대는 Activity가 아니라 여기에 있어서 앱 화면을 닫아도 계속 돈다.
 *
 * 정지 방법: 떠 있는 정지 버튼, 또는 실행 중 볼륨 키(위/아래 아무거나).
 * 화면이 꺼지면 자동으로 일시정지하고, 다시 켜도 자동으로 이어 하지 않는다(사용자가 ▶를 누름).
 */
public class MacroService extends AccessibilityService implements GestureSink {

    private static final String TAG = "TapMacro";

    private static MacroService instance;

    private MacroRunner runner;
    private ControlOverlay overlay;
    private MacroRunner.Listener uiListener;
    private boolean debugLog;
    private boolean receiverRegistered;
    private EditorController editor;
    /** 이번 실행 동안 화면 밝기를 최저로 */
    private boolean dimWhileRunning;
    /** 화면 캡처 동의를 기다리는 실행 (Android 10 이하) */
    private Macro pendingMacro;
    private RunOptions pendingOptions;

    /** 서비스가 켜져 있으면 인스턴스, 꺼져 있으면 null */
    public static MacroService get() {
        return instance;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        CrashLog.install(this);
        debugLog = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;

        runner = new MacroRunner(new HandlerScheduler(), this, new GesturePlanner(new Random()));
        runner.setListener(runnerListener);
        runner.setProbe(probe);
        // 학습·검사 화면에는 우리 마커와 실행 막대가 함께 찍힌다: 그 자리를 뺀다
        // 마커 반지름 16dp + 대기 고리 5dp + 테두리, 여유까지
        runner.setMarkerClearancePx(com.tapmacro.editor.Overlays.dp(this, 32));
        runner.setOverlayArea((x, y) -> overlay != null && overlay.covers(x, y));
        overlay =new ControlOverlay(this, new ControlOverlay.Actions() {
            @Override
            public void onPauseResume() {
                if (runner.getState() == MacroRunner.State.PAUSED) runner.resume();
                else runner.pause();
            }

            @Override
            public void onStop() {
                runner.stop();
            }
        });

        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        receiverRegistered = true;

        instance = this;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        shutdown();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        shutdown();
        super.onDestroy();
    }

    private void shutdown() {
        instance = null;
        homeRunHandler.removeCallbacks(homeRun);
        if (runner != null) runner.stop();
        closeEditor();
        pendingMacro = null;
        ProjectionService.stop(this);
        if (overlay != null) overlay.hide();
        if (receiverRegistered) {
            unregisterReceiver(screenReceiver);
            receiverRegistered = false;
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // 이벤트를 구독하지 않음 (config에서 accessibilityEventTypes 없음)
    }

    @Override
    public void onInterrupt() {
        // 사용하지 않음
    }

    /**
     * 실행 중에만 키 설정(KeyBindings)에 등록한 키를 가로챈다 (기본: 볼륨 위·아래 = 정지).
     * 그 외에는 키가 평소대로 동작한다.
     */
    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (runner == null || !runner.isActive()) return false;
        int code = event.getKeyCode();
        KeyBindings.Action action = KeyBindings.load(this).actionFor(code);
        if (action == KeyBindings.Action.NONE) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            String name = KeyBindings.label(this, code);
            if (action == KeyBindings.Action.STOP) {
                log(name + " 키로 정지");
                runner.stop();
            } else if (runner.getState() == MacroRunner.State.PAUSED) {
                log(name + " 키로 이어하기");
                runner.resume();
            } else {
                log(name + " 키로 일시정지");
                runner.pause();
            }
        }
        return true; // 눌림·뗌 모두 소비해서 원래 동작(볼륨 등)이 일어나지 않게
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (editor != null) editor.onScreenChanged();
        if (overlay != null) overlay.onScreenChanged();
    }

    // ---- 외부(MainActivity 등)에서 쓰는 API ----

    /** 다른 앱 위에 편집 툴바와 마커를 띄운다. */
    public void openEditor() {
        if (editor != null && editor.isOpen()) return;
        editor = new EditorController(this, new EditorController.Runner() {
            @Override
            public boolean start(Macro macro, RunOptions options) {
                return startMacro(macro, options);
            }

            @Override
            public MacroRunner.State state() {
                return runner.getState();
            }

            @Override
            public void sampleColor(int x, int y, ScreenProbe.Callback callback) {
                MacroService.this.sampleColor(x, y, callback);
            }

            @Override
            public void captureScreen(java.util.function.Consumer<android.graphics.Bitmap> callback) {
                MacroService.this.captureScreen(callback);
            }

            @Override
            public void replay(java.util.List<float[]> points, long durationMs,
                               java.util.function.Consumer<Boolean> done) {
                Path path = new Path();
                path.moveTo(points.get(0)[0], points.get(0)[1]);
                for (int i = 1; i < points.size(); i++) path.lineTo(points.get(i)[0], points.get(i)[1]);
                GestureDescription g = new GestureDescription.Builder()
                        .addStroke(new GestureDescription.StrokeDescription(path, 0,
                                Math.max(1, Math.min(durationMs, GesturePlanner.MAX_GESTURE_DURATION_MS))))
                        .build();
                boolean sent = dispatchGesture(g, new GestureResultCallback() {
                    @Override
                    public void onCompleted(GestureDescription d) {
                        done.accept(true);
                    }

                    @Override
                    public void onCancelled(GestureDescription d) {
                        done.accept(false);
                    }
                }, null);
                if (!sent) done.accept(false);
            }
        });
        editor.setOnClosed(() -> editor = null);
        editor.open();
    }

    public void closeEditor() {
        if (editor != null) editor.close();
        editor = null;
    }

    /** 첫 화면에서 실행 설정을 바꿨을 때. 편집기가 들고 있는 매크로에도 반영해야 덮어쓰지 않는다. */
    public boolean applyRunSettings(com.tapmacro.model.RunSettings run) {
        if (editor == null || !editor.isOpen()) return false;
        editor.applyRunSettings(run);
        return true;
    }

    /** 편집기가 열려 있으면 그 매크로의 학습·검사 제외 단계를 바꾸고 true */
    public boolean applyExcludedSteps(java.util.Set<Integer> indices) {
        if (editor == null || !editor.isOpen()) return false;
        editor.setExcludedSteps(indices);
        return true;
    }

    /** 편집기가 열려 있으면 그 매크로의 학습 기록을 지우고 true */
    public boolean resetLearning() {
        if (editor == null || !editor.isOpen()) return false;
        editor.resetLearning(null);
        return true;
    }

    public boolean isEditorOpen() {
        return editor != null && editor.isOpen();
    }

    /** 이번 실행의 학습·검사 모드 (끝났을 때 검사 결과를 매크로에 적기 위해) */
    private int runVerifyMode;
    /** 실행한 매크로 (학습·검사 결과를 다른 매크로에 적지 않게) */
    private String runLinkedId;
    private final java.util.Set<String> runStepIds = new java.util.HashSet<>();

    /**
     * 앱 설정에서 툴바·실행 막대 꾸미기, 표시 옵션, 학습 기능 켜기를 바꿨을 때.
     * 떠 있는 툴바·실행 막대에 바로 반영한다.
     */
    public void reloadOverlayPrefs() {
        com.tapmacro.editor.OverlayPrefs p = com.tapmacro.editor.OverlayPrefs.load(this);
        if (editor != null && editor.isOpen()) editor.reloadPrefs(p);
        if (overlay != null) overlay.applyPrefs(p);
    }

    /** 조작 막대의 진행 표시용: 실행 구간과 지금 회차 */
    private int runFirst, runTotal = 1, runLoop = 1, runLoopCount = 1;
    /** 진행 막대의 총 시간 어림 */
    private com.tapmacro.engine.RunEstimate runEstimate;

    public boolean startMacro(Macro macro, RunOptions options) {
        runFirst = Math.max(0, options.start);
        runTotal = Math.max(1, Math.min(options.end, macro.steps.size() - 1) - runFirst + 1);
        runLoop = 1;
        runLoopCount = options.loopCount;
        dimWhileRunning = macro.run != null && macro.run.dimScreen;
        if (overlay != null) overlay.setAvoidPoints(BarPlacer.points(macro.steps, options.start, options.end));
        runEstimate = com.tapmacro.engine.RunEstimate.of(macro.steps, options);
        if (!VerifyPrefs.enabled(this)) options.verifyMode = com.tapmacro.model.RunSettings.VERIFY_OFF;
        if (overlay != null) overlay.setRunShape(runTotal, options.loopCount, runEstimate.hasWait);
        // 시작 안내 토스트는 띄우지 않는다: 학습·검사 화면에 함께 찍힐 수 있다. 모드는 실행 막대에 보인다.
        if (overlay != null) overlay.setMode(options.verifyMode);
        runVerifyMode = options.verifyMode;
        runLinkedId = new MacroStore(this, new DefaultsStore(this)).linkedId();
        runStepIds.clear();
        for (com.tapmacro.model.Step st : macro.steps) runStepIds.add(st.id);
        // Android 10 이하에서 색 대기가 있거나 학습·검사 모드면 먼저 화면 캡처 동의를 받는다
        boolean needsScreen = hasWaitStep(macro, options)
                || options.verifyMode != com.tapmacro.model.RunSettings.VERIFY_OFF;
        int capture = CapturePrefs.effective(this);
        runner.setShotGapMs(capture == CapturePrefs.SCREENSHOT ? MacroRunner.SHOT_GAP_MS : MacroRunner.FAST_SHOT_GAP_MS);
        if (capture != CapturePrefs.SCREENSHOT && needsScreen && ProjectionProbe.active() == null) {
            pendingMacro = macro;
            pendingOptions = options;
            // 허락 창을 편집 마커·툴바가 가리거나 터치를 가로채지 않게 잠시 숨긴다
            if (editor != null && editor.isOpen()) editor.setAwaitingConsent(true);
            startActivity(new Intent(this, ProjectionPermissionActivity.class)
                    .putExtra(ProjectionPermissionActivity.EXTRA_MODE, capture)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
            return true;
        }
        return runner.start(macro, options);
    }

    /** ProjectionService·동의 화면이 알려줌 */
    public void onProjectionResult(boolean granted) {
        if (editor != null && editor.isOpen()) editor.setAwaitingConsent(false);
        Macro m = pendingMacro;
        RunOptions o = pendingOptions;
        pendingMacro = null;
        pendingOptions = null;
        if (m == null) {
            // 기다리던 실행이 없으면 캡처를 붙잡고 있지 않는다 (알림·캐스트 아이콘이 남지 않게)
            if (granted && runner.getState() == MacroRunner.State.IDLE) ProjectionService.stop(this);
            return;
        }
        if (granted) {
            if (!runner.start(m, o)) ProjectionService.stop(this);
        } else {
            Toast.makeText(this, R.string.capture_denied, Toast.LENGTH_LONG).show();
            ProjectionService.stop(this);
        }
    }

    private static boolean hasWaitStep(Macro macro, RunOptions o) {
        for (int i = Math.max(0, o.start); i <= o.end && i < macro.steps.size(); i++) {
            if (macro.steps.get(i).type == StepType.WAIT_COLOR) return true;
        }
        return false;
    }

    /** 화면의 한 점 색 읽기 (편집기의 "화면에서 색 가져오기") */
    public void sampleColor(int x, int y, ScreenProbe.Callback callback) {
        // 편집 중에는 녹화가 없으므로 스크린샷으로 읽는다 (Android 10 이하는 녹화 중일 때만)
        if (Build.VERSION.SDK_INT >= 30) new ScreenshotProbe(this).sample(new int[]{x}, new int[]{y}, callback);
        else probe.sample(new int[]{x}, new int[]{y}, callback);
    }

    /**
     * 스포이드용: 화면 전체를 픽셀을 읽을 수 있는 비트맵으로 한 장 (Android 11+).
     * 10 이하이거나 실패하면 null.
     */
    public void captureScreen(java.util.function.Consumer<android.graphics.Bitmap> callback) {
        if (Build.VERSION.SDK_INT < 30) {
            callback.accept(null);
            return;
        }
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY, ContextCompat.getMainExecutor(this),
                new TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(ScreenshotResult result) {
                        android.hardware.HardwareBuffer buffer = result.getHardwareBuffer();
                        android.graphics.Bitmap copy = null;
                        try {
                            android.graphics.Bitmap hw = android.graphics.Bitmap.wrapHardwareBuffer(
                                    buffer, result.getColorSpace());
                            if (hw != null) {
                                copy = hw.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
                                hw.recycle();
                            }
                        } catch (RuntimeException | OutOfMemoryError e) {
                            log("스포이드 화면 복사 실패: " + e.getMessage());
                            copy = null;
                        } finally {
                            buffer.close();
                        }
                        callback.accept(copy);
                    }

                    @Override
                    public void onFailure(int errorCode) {
                        log("스포이드 화면 캡처 실패: " + errorCode);
                        callback.accept(null);
                    }
                });
    }

    /** 녹화를 허락받아 돌고 있으면 녹화에서, 아니면 스크린샷(Android 11+)으로 읽는다 */
    private final ScreenProbe probe = new ScreenProbe() {
        @Override
        public void sample(int[] xs, int[] ys, Callback cb) {
            ProjectionProbe p = ProjectionProbe.active();
            if (p != null) {
                p.sample(xs, ys, cb);
                return;
            }
            if (Build.VERSION.SDK_INT >= 30) new ScreenshotProbe(MacroService.this).sample(xs, ys, cb);
            else cb.onError(getString(R.string.capture_needs_run), true);
        }

        @Override
        public void warmUp() {
            ProjectionProbe p = ProjectionProbe.active();
            if (p != null) p.warmUp();
        }
    };

    /** 편집기가 들고 있는 매크로를 바로 저장 (내보내기 전 등) */
    private final android.os.Handler homeRunHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable homeRun = this::runCurrentNow;

    /**
     * 첫 화면의 ▶ 실행: delayMs 뒤에 지금 매크로를 실행 설정대로 처음부터 실행한다
     * (그동안 사용자가 매크로를 걸 화면을 연다). 이미 실행 중이거나 단계가 없으면 알리고 false.
     */
    public boolean runCurrentLater(long delayMs) {
        if (runner.isActive()) {
            Toast.makeText(this, R.string.home_run_busy, Toast.LENGTH_SHORT).show();
            return false;
        }
        if (editor != null) editor.flushPending();
        Macro m = new MacroStore(this, new DefaultsStore(this)).loadCurrent();
        if (m.steps.isEmpty()) {
            Toast.makeText(this, R.string.run_empty, Toast.LENGTH_SHORT).show();
            return false;
        }
        homeRunHandler.removeCallbacks(homeRun);
        homeRunHandler.postDelayed(homeRun, delayMs);
        return true;
    }

    /** 기다리던 ▶ 실행을 취소 (첫 화면으로 돌아왔거나, 편집을 열었거나, 다른 매크로를 열었을 때) */
    public void cancelHomeRun() {
        homeRunHandler.removeCallbacks(homeRun);
    }

    private void runCurrentNow() {
        if (runner.isActive()) return;
        if (editor != null && editor.isOpen()) {
            if (!editor.runFromStart()) Toast.makeText(this, R.string.home_run_skipped, Toast.LENGTH_SHORT).show();
            return;
        }
        Macro m = new MacroStore(this, new DefaultsStore(this)).loadCurrent();
        if (m.steps.isEmpty()) return;
        startMacro(m, RunPrefs.options(m.run, m.steps.size()));
    }

    public void flushEditor() {
        if (editor != null) editor.flushPending();
    }

    public void pauseMacro() {
        runner.pause();
    }

    public void resumeMacro() {
        runner.resume();
    }

    public void stopMacro() {
        runner.stop();
    }

    public MacroRunner.State getRunState() {
        return runner.getState();
    }

    /** 실행 상태를 화면에 보여줄 곳. null이면 해제. */
    public void setUiListener(MacroRunner.Listener listener) {
        uiListener = listener;
    }

    /** 동작 확인용: (x, y)를 한 번 탭한다. */
    public boolean tap(float x, float y, long durationMs, GestureResultCallback callback) {
        PlannedGesture g = new PlannedGesture(false, x, y, x, y, Math.max(1, durationMs));
        return dispatchGesture(toDescription(g), callback, null);
    }

    // ---- GestureSink ----

    @Override
    public boolean dispatch(PlannedGesture gesture, Result result) {
        // handler가 null이면 콜백은 메인 스레드에서 온다 (MacroRunner와 같은 스레드)
        return dispatchGesture(toDescription(gesture), new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                result.onCompleted();
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                result.onCancelled();
            }
        }, null);
    }

    @Override
    public boolean dispatchBatch(GestureBatch batch, Result result) {
        GestureDescription.Builder b = new GestureDescription.Builder();
        for (int i = 0; i < batch.size(); i++) {
            PlannedGesture g = batch.gestures.get(i);
            Path path = new Path();
            path.moveTo(g.x1, g.y1);
            b.addStroke(new GestureDescription.StrokeDescription(path, batch.startOffsetsMs.get(i), g.durationMs));
        }
        return dispatchGesture(b.build(), new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                result.onCompleted();
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                result.onCancelled();
            }
        }, null);
    }

    @Override
    public int screenWidth() {
        return ScreenInfo.of(this).width;
    }

    @Override
    public int screenHeight() {
        return ScreenInfo.of(this).height;
    }

    private static GestureDescription toDescription(PlannedGesture g) {
        Path path = new Path();
        path.moveTo(g.x1, g.y1);
        if (g.swipe) path.lineTo(g.x2, g.y2);
        return new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, g.durationMs))
                .build();
    }

    // ---- 내부 ----

    private final MacroRunner.Listener runnerListener = new MacroRunner.Listener() {
        @Override
        public void onStateChanged(MacroRunner.State state) {
            if (state == MacroRunner.State.RUNNING) PerfMonitor.get(MacroService.this).start();
            if (state == MacroRunner.State.IDLE) overlay.hide();
            else {
                overlay.show(state == MacroRunner.State.PAUSED, dimWhileRunning);
                if (state == MacroRunner.State.RUNNING) overlay.startClock(runEstimate, runner::activeElapsedMs);
            }
            if (editor != null) editor.onRunStateChanged(state);
            if (uiListener != null) uiListener.onStateChanged(state);
        }

        @Override
        public void onGesture(int stepIndex, int repeat, int repeatCount, PlannedGesture gesture) {
            overlay.setWaitRemaining(-1);
            overlay.setProgress(stepIndex - runFirst + 1, runTotal, runLoop, runLoopCount);
            if (editor != null) editor.onGesture(stepIndex);
            if (uiListener != null) uiListener.onGesture(stepIndex, repeat, repeatCount, gesture);
        }

        @Override
        public void onLoop(int loop, int loopCount) {
            runLoop = loop;
            runLoopCount = loopCount;
        }

        @Override
        public void onWait(int stepIndex, long remainingMs) {
            overlay.setWaitRemaining(remainingMs);
            overlay.setProgress(stepIndex - runFirst + 1, runTotal, runLoop, runLoopCount);
            if (editor != null) editor.onGesture(stepIndex);
        }

        @Override
        public void onFinished(MacroRunner.EndReason reason) {
            overlay.setWaitRemaining(-1);
            ProjectionService.stop(MacroService.this);
            int msg = 0;
            if (reason == MacroRunner.EndReason.TIME_LIMIT) msg = R.string.end_time_limit;
            else if (reason == MacroRunner.EndReason.WAIT_TIMEOUT) msg = R.string.end_wait_timeout;
            else if (reason == MacroRunner.EndReason.PROBE_FAILED) msg = R.string.end_probe_failed;
            else if (reason == MacroRunner.EndReason.TOO_MANY_CANCELS) msg = R.string.end_cancels;
            else if (reason == MacroRunner.EndReason.DISPATCH_FAILED) msg = R.string.end_dispatch_failed;
            else if (reason == MacroRunner.EndReason.VERIFY_FAILED) msg = R.string.end_verify_failed;
            // 서비스가 꺼지는 중(접근성 끔)이면 창·안내를 띄우지 않는다: 창 토큰이 이미 없어 튕길 수 있다
            boolean closing = instance != MacroService.this;
            if (msg != 0 && !closing) Toast.makeText(MacroService.this, msg, Toast.LENGTH_LONG).show();
            PerfMonitor.get(MacroService.this).stop(reason.name());
            if (uiListener != null) uiListener.onFinished(reason);
            if (runVerifyMode == com.tapmacro.model.RunSettings.VERIFY_CHECK && runner.verifyChecks() > 0) {
                recordCheck(reason == MacroRunner.EndReason.VERIFY_FAILED, runner.verifyRetries());
            }
            com.tapmacro.engine.LearnSession learned = runner.takeLearnSession();
            if (learned != null) log("학습 기록: " + learned.summary());
            if (closing) {
                if (learned != null && !learned.isEmpty()) log("서비스 종료로 학습 기록 버림");
            } else if (learned != null && !learned.isEmpty()) offerLearning(learned);
            else if (learned != null && msg == 0 && reason != MacroRunner.EndReason.STOPPED) {
                // 실패로 끝났으면 그 안내가 이미 떴고, 직접 정지했으면 실행 로그에 남긴다
                int why = learned.candidateSteps == 0 ? R.string.learn_nothing_no_target
                        : learned.failed > 0 && learned.shots() == 0 ? R.string.learn_nothing_probe
                        : R.string.learn_nothing;
                Toast.makeText(MacroService.this, why, Toast.LENGTH_LONG).show();
            }
        }

        @Override
        public void log(String message) {
            MacroService.this.log(message);
        }
    };

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())
                    && runner.getState() == MacroRunner.State.RUNNING) {
                log("화면 꺼짐, 자동 일시정지");
                runner.pause();
            }
        }
    };

    /** 학습 실행이 끝나면 이번 기록을 남길지 묻는다. 닫으면 버린다. */
    private void offerLearning(com.tapmacro.engine.LearnSession s) {
        android.content.Context themed = new android.view.ContextThemeWrapper(this, R.style.Theme_TapMacro);
        String message = getString(R.string.learn_done_message, s.candidateSteps, s.recordedSteps(), s.shots());
        MacroDialogs.stacked(themed, getString(R.string.learn_done_title), message,
                new String[]{getString(R.string.learn_apply), getString(R.string.learn_discard)},
                new Runnable[]{() -> applyLearning(s), () -> log("학습 기록 버림")},
                true, true, () -> log("학습 기록 버림"));
    }

    /** 지금 열린 매크로가 실행했던 매크로와 같은지 (그 사이 새 매크로를 시작하거나 다른 매크로를 열지 않았는지) */
    private boolean sameMacroAsRun() {
        flushEditor();
        MacroStore store = new MacroStore(this, new DefaultsStore(this));
        if (!java.util.Objects.equals(store.linkedId(), runLinkedId)) return false;
        if (runStepIds.isEmpty()) return true;
        for (com.tapmacro.model.Step st : store.loadCurrent().steps) if (runStepIds.contains(st.id)) return true;
        return false;
    }

    private void applyLearning(com.tapmacro.engine.LearnSession s) {
        if (!sameMacroAsRun()) {
            log("학습 적용 안 함: 실행한 매크로가 아님");
            Toast.makeText(this, R.string.learn_other_macro, Toast.LENGTH_LONG).show();
            return;
        }
        int[] r;
        if (editor != null && editor.isOpen()) {
            r = editor.applyLearning(s);
        } else {
            MacroStore store = new MacroStore(this, new DefaultsStore(this));
            Macro m = store.loadCurrent();
            r = s.applyTo(m.steps, s.learnPixels, s.learnArea);
            m.run.learnApplied++;
            m.run.lastLearnedAt = System.currentTimeMillis();
            store.saveCurrent(m);
        }
        log("학습 적용: 새로 검사 가능 " + r[0] + "단계, 검사 가능 " + r[1] + "단계");
        String msg = getString(R.string.learn_applied, r[0], r[1]);
        if (!s.unstableSteps.isEmpty()) {
            // 찍는 순간 화면이 자주 달랐던 단계: 타이밍이 일정하지 않으니 제외를 권한다
            String which = com.tapmacro.model.StepRanges.format(s.unstableSteps);
            log("학습 때 화면이 자주 달랐던 단계: " + which);
            msg += "\n" + getString(R.string.learn_unstable, which);
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    /** 검사 실행 결과를 지금 매크로의 학습 정보에 적는다 */
    private void recordCheck(boolean failed, int retries) {
        if (!sameMacroAsRun()) return;
        if (editor != null && editor.isOpen()) {
            editor.recordCheck(failed, retries);
            return;
        }
        MacroStore store = new MacroStore(this, new DefaultsStore(this));
        Macro m = store.loadCurrent();
        m.run.lastCheckAt = System.currentTimeMillis();
        m.run.lastCheckFailed = failed;
        m.run.lastCheckRetries = retries;
        store.saveCurrent(m);
    }

    private void log(String message) {
        RunLog.INSTANCE.add(message);
        if (debugLog) Log.d(TAG, message); // 릴리스 빌드에서는 Logcat 출력 없음
    }
}
