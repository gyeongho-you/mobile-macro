package com.tapmacro.editor;

import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.Toast;

import com.tapmacro.DefaultsStore;
import com.tapmacro.MacroDialogs;
import com.tapmacro.MacroStore;
import com.tapmacro.R;
import com.tapmacro.RunPrefs;
import com.tapmacro.ScreenInfo;
import com.tapmacro.engine.MacroRunner;
import com.tapmacro.engine.RunOptions;
import com.tapmacro.engine.ScreenProbe;
import com.tapmacro.model.WaitCondition;
import com.tapmacro.record.RecordConverter;
import com.tapmacro.record.RecordedStroke;
import android.view.View;
import com.tapmacro.model.Macro;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.StepType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 다른 앱 위에서 매크로를 편집한다. 접근성 서비스 안에 살아서 앱 화면을 닫아도 유지된다.
 *
 * 창 구성 (각각 따로 붙임):
 * - 마커 창: 화면 전체, 마커를 그리고 끌기·선택을 받는다. 실행 중·통과 모드에서는 터치를 받지 않는다.
 * - 툴바: [손잡이] [+탭] [+스와이프] [목록] [표시] [통과] [실행] [닫기]. 실행 중에는 숨기고 조작 막대만 남는다.
 * - 패널: 단계 상세 / 목록 / 표시 옵션.
 *
 * 수정할 때마다 자동 저장(1.5초 뒤), 닫을 때 바로 저장.
 */
public final class EditorController implements StepDetailPanel.Host, StepListPanel.Host, MarkerView.Callback {

    /** 서비스 쪽에 요청하는 것 (실행은 서비스가 가진 엔진으로) */
    public interface Runner {
        boolean start(Macro macro, RunOptions options);

        MacroRunner.State state();

        void sampleColor(int x, int y, ScreenProbe.Callback callback);

        /** 스포이드용 화면 한 장. 못 찍으면(Android 10 이하 등) null. */
        void captureScreen(java.util.function.Consumer<android.graphics.Bitmap> callback);

        /** 녹화 전달 모드: 점들을 이은 경로로 제스처를 보낸다. 끝나면 done. */
        void replay(List<float[]> points, long durationMs, Runnable done);
    }

    private final Context themed;
    private final WindowManager wm;
    private final Runner runner;
    private final MacroStore store;
    private final DefaultsStore.Snapshot defaults;
    private final OverlayPrefs prefs;
    private final Macro macro;

    private final MarkerView markers;
    private final WindowManager.LayoutParams markerParams;
    private final OverlayBar toolbar;
    private final ImageView passButton;
    private final StepDetailPanel detail;
    private final StepListPanel list;
    private final DisplayPanel display;

    private int selected = -1;
    private boolean passThrough;
    private boolean running;
    private boolean open;

    public EditorController(Context service, Runner runner) {
        this.themed = new ContextThemeWrapper(service, R.style.Theme_TapMacro);
        this.wm = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
        this.runner = runner;
        DefaultsStore defaultsStore = new DefaultsStore(service);
        this.store = new MacroStore(service, defaultsStore);
        this.defaults = defaultsStore.snapshot(); // 툴바가 떠 있는 동안은 이 값으로 새 단계를 만든다
        this.prefs = OverlayPrefs.load(service);
        this.macro = store.loadCurrent();

        ScreenInfo screen = ScreenInfo.of(service);
        markers = new MarkerView(themed, prefs, this);
        markers.setScreenSize(screen.width, screen.height);
        markers.setSteps(macro.steps);
        markerParams = Overlays.fullScreen(screen.width, screen.height);

        toolbar = new OverlayBar(themed, wm, Overlays.dp(themed, 16), Overlays.dp(themed, 96));
        toolbar.addButton(R.drawable.ic_tap, themed.getString(R.string.bar_add_tap), v -> addStep(StepType.TAP));
        toolbar.addButton(R.drawable.ic_swipe, themed.getString(R.string.bar_add_swipe), v -> addStep(StepType.SWIPE));
        toolbar.addButton(R.drawable.ic_wait, themed.getString(R.string.bar_add_wait), v -> addStep(StepType.WAIT_COLOR));
        toolbar.addButton(R.drawable.ic_record, themed.getString(R.string.bar_record), v -> startRecording());
        toolbar.addButton(R.drawable.ic_play, themed.getString(R.string.bar_run), v -> runAll());
        toolbar.newRow(); // 9개를 한 줄에 두면 좁은 화면에서 잘림
        toolbar.addButton(R.drawable.ic_list, themed.getString(R.string.bar_list), v -> toggleList());
        toolbar.addButton(R.drawable.ic_eye, themed.getString(R.string.bar_display), v -> toggleDisplay());
        passButton = toolbar.addButton(R.drawable.ic_pan, themed.getString(R.string.bar_pass), v -> setPassThrough(!passThrough));
        toolbar.addButton(R.drawable.ic_save, themed.getString(R.string.bar_save), v -> saveToLibrary());
        toolbar.addButton(R.drawable.ic_close, themed.getString(R.string.bar_close), v -> close());

        detail = new StepDetailPanel(themed, wm, this);
        list = new StepListPanel(themed, wm, this);
        display = new DisplayPanel(themed, wm, prefs, this::applyDisplay);
        applyOpacity();
    }

    /** 닫힌 뒤 서비스에 알릴 것 */
    private Runnable onClosed;

    public void setOnClosed(Runnable onClosed) {
        this.onClosed = onClosed;
    }

    public void open() {
        if (open) return;
        open = true;
        wm.addView(markers, markerParams);
        toolbar.show();
    }

    /** 표시 옵션이 바뀌었을 때 */
    private void applyDisplay() {
        markers.relayout();
        applyOpacity();
    }

    /** 툴바·마커·설정 창의 진하기 (창 단위 투명도) */
    private void applyOpacity() {
        toolbar.setRestingAlpha(prefs.barAlpha());
        markerParams.alpha = prefs.barAlpha();
        Overlays.setWindowAlpha(wm, markers, prefs.barAlpha());
        detail.setPanelAlpha(prefs.panelAlpha());
        list.setPanelAlpha(prefs.panelAlpha());
        display.setPanelAlpha(prefs.panelAlpha());
    }

    public boolean isOpen() {
        return open;
    }

    public void close() {
        if (!open) return;
        open = false;
        if (recording != null) {
            recording.cancel();
            recording = null;
        }
        if (eyedropperSession != null) {
            eyedropperSession.dismiss();
            eyedropperSession = null;
        }
        detail.hide();
        list.hide();
        display.hide();
        toolbar.hide();
        Overlays.remove(wm, markers);
        saveNow();
        if (onClosed != null) onClosed.run();
    }

    // ---- 실행 상태 (서비스가 알려줌) ----

    public void onRunStateChanged(MacroRunner.State state) {
        if (!open) return;
        markers.setPulsing(state == MacroRunner.State.RUNNING); // 일시정지 중에는 깜빡임도 멈춘다
        boolean nowRunning = state != MacroRunner.State.IDLE;
        if (nowRunning == running) return;
        running = nowRunning;
        if (running) {
            detail.hide();
            list.hide();
            display.hide();
            toolbar.hide(); // 실행 중에는 조작 막대(일시정지·정지)만
            Overlays.setTouchable(wm, markers, markerParams, false);
        } else {
            toolbar.show();
            Overlays.setTouchable(wm, markers, markerParams, !passThrough);
        }
        markers.setRunning(running);
    }

    public void onGesture(int stepIndex) {
        if (open && running) markers.setHighlight(stepIndex);
    }

    /** 화면 회전·크기 변경 */
    public void onScreenChanged() {
        if (!open) return;
        ScreenInfo screen = ScreenInfo.of(themed);
        markers.setScreenSize(screen.width, screen.height);
        markerParams.width = screen.width;
        markerParams.height = screen.height;
        if (markers.isAttachedToWindow()) wm.updateViewLayout(markers, markerParams);
        markers.relayout();
        if (list.isShown()) list.show();
        if (display.isShown()) display.show();
    }

    // ---- 툴바 ----

    /** 단계를 n개 더 넣을 수 있는지. 안 되면 알리고 false. */
    private boolean roomFor(int n) {
        if (macro.steps.size() + n <= Macro.MAX_STEPS) return true;
        Toast.makeText(themed, themed.getString(R.string.too_many_steps, Macro.MAX_STEPS), Toast.LENGTH_LONG).show();
        return false;
    }

    private void addStep(StepType type) {
        if (!roomFor(1)) return;
        ScreenInfo screen = ScreenInfo.of(themed);
        float cx = screen.width / 2f, cy = screen.height / 2f;
        // 같은 자리에 계속 쌓이지 않게, 선택한 단계 옆에 놓는다
        if (selected >= 0 && selected < macro.steps.size()) {
            Step s = macro.steps.get(selected);
            float off = Overlays.dp(themed, 48);
            cx = Math.min(screen.width - 1, s.x1 + off);
            cy = Math.min(screen.height - 1, s.y1 + off);
        }
        if (type == StepType.WAIT_COLOR) {
            // 색 대기는 스포이드로 위치와 색을 한 번에 고른 뒤 만든다
            final float fx = cx, fy = cy;
            eyedropper(cx, cy, new EyedropperSession.Result() {
                @Override
                public void picked(int x, int y, int rgb) {
                    WaitCondition c = new WaitCondition();
                    c.color = rgb;
                    insertStep(Step.waitColor(x, y, defaults.forNewStep(StepType.TAP), c));
                    Toast.makeText(themed, themed.getString(R.string.wait_added, rgb, x, y), Toast.LENGTH_SHORT).show();
                }

                @Override
                public void cancelled() {
                    // 만들지 않음
                }

                @Override
                public void unavailable() {
                    // Android 10 이하: 가운데에 만들고 색은 직접 입력
                    insertStep(Step.waitColor(fx, fy, defaults.forNewStep(StepType.TAP), new WaitCondition()));
                }
            });
            return;
        }
        Step step;
        if (type == StepType.SWIPE) {
            float len = Math.min(screen.width, screen.height) * 0.25f;
            float endY = cy - len >= 0 ? cy - len : Math.min(screen.height - 1, cy + len);
            step = Step.swipe(cx, cy, cx, endY, defaults.forNewStep(StepType.SWIPE));
        } else {
            step = Step.tap(cx, cy, defaults.forNewStep(StepType.TAP));
        }
        insertStep(step);
    }

    /** 선택한 단계 다음에(없으면 끝에) 끼워 넣고 선택 */
    private void insertStep(Step step) {
        if (!roomFor(1)) return;
        int at = selected >= 0 && selected < macro.steps.size() ? selected + 1 : macro.steps.size();
        macro.steps.add(at, step);
        if (passThrough) setPassThrough(false); // 새 마커를 바로 끌 수 있게
        select(at);
        onStepsChanged();
    }

    // ---- 녹화 ----

    private RecordSession recording;
    private EyedropperSession eyedropperSession;

    private void startRecording() {
        if (recording != null || running) return;
        if (!roomFor(1)) return;
        detail.hide();
        list.hide();
        display.hide();
        toolbar.hide();
        markers.setVisibility(View.INVISIBLE);
        Overlays.setTouchable(wm, markers, markerParams, false);
        recording = new RecordSession(themed, wm, prefs.recordPassThrough, new RecordSession.Host() {
            @Override
            public void replay(List<float[]> points, long durationMs, Runnable done) {
                runner.replay(points, durationMs, done);
            }

            @Override
            public void onRecordingFinished(List<RecordedStroke> strokes, long startedAt) {
                recording = null;
                List<Step> added = RecordConverter.convert(strokes, startedAt,
                        Overlays.dp(themed, prefs.recordTapSlopDp),
                        defaults.forNewStep(StepType.TAP), defaults.forNewStep(StepType.SWIPE));
                markers.setVisibility(View.VISIBLE);
                Overlays.setTouchable(wm, markers, markerParams, !passThrough);
                toolbar.show();
                if (added.isEmpty()) {
                    Toast.makeText(themed, R.string.record_nothing, Toast.LENGTH_SHORT).show();
                    return;
                }
                int room = Macro.MAX_STEPS - macro.steps.size();
                if (added.size() > room) {
                    // 넘치는 뒤쪽은 버리고 알린다
                    added = new ArrayList<>(added.subList(0, Math.max(0, room)));
                    Toast.makeText(themed, themed.getString(R.string.too_many_steps, Macro.MAX_STEPS), Toast.LENGTH_LONG).show();
                    if (added.isEmpty()) return;
                }
                int at = selected >= 0 ? selected + 1 : macro.steps.size();
                macro.steps.addAll(at, added);
                select(at + added.size() - 1);
                onStepsChanged();
                Toast.makeText(themed, themed.getString(R.string.record_added, added.size()), Toast.LENGTH_SHORT).show();
            }
        });
        recording.start();
        Toast.makeText(themed, prefs.recordPassThrough ? R.string.record_started_pass : R.string.record_started_only,
                Toast.LENGTH_LONG).show();
    }

    // ---- 스포이드: 오버레이를 모두 숨긴 뒤 한 장 찍어 멈추고, 짚은 점의 위치·색을 고른다 ----

    @Override
    public void eyedropper(float x, float y, EyedropperSession.Result result) {
        markers.setVisibility(View.INVISIBLE);
        Overlays.setTouchable(wm, markers, markerParams, false);
        toolbar.hide();
        boolean listWasShown = list.isShown();
        boolean displayWasShown = display.isShown();
        list.hide();
        display.hide();
        Runnable restore = () -> {
            if (!open) return;
            markers.setVisibility(View.VISIBLE);
            Overlays.setTouchable(wm, markers, markerParams, !passThrough && !running);
            if (!running) toolbar.show();
            if (listWasShown) list.show();
            if (displayWasShown) display.show();
        };
        // 창이 실제로 사라진 화면이 그려질 때까지 조금 기다린 뒤 찍는다
        markers.postDelayed(() -> runner.captureScreen(shot -> {
            if (!open) {
                if (shot != null) shot.recycle();
                return;
            }
            if (shot == null) {
                restore.run();
                Toast.makeText(themed, R.string.eyedropper_unavailable, Toast.LENGTH_LONG).show();
                result.unavailable();
                return;
            }
            eyedropperSession = new EyedropperSession(themed, wm, shot, x, y, new EyedropperSession.Result() {
                @Override
                public void picked(int px, int py, int rgb) {
                    eyedropperSession = null;
                    if (!open) return; // 편집기가 이미 닫힘: 지금 매크로를 건드리지 않는다
                    restore.run();
                    result.picked(px, py, rgb);
                }

                @Override
                public void cancelled() {
                    eyedropperSession = null;
                    if (!open) return;
                    restore.run();
                    result.cancelled();
                }
            });
            eyedropperSession.show();
            Toast.makeText(themed, R.string.eyedropper_hint, Toast.LENGTH_SHORT).show();
        }), 200);
    }

    private void toggleList() {
        if (list.isShown()) list.hide();
        else {
            display.hide();
            list.show();
        }
    }

    private void toggleDisplay() {
        if (display.isShown()) display.hide();
        else {
            list.hide();
            display.show();
        }
    }

    /** 통과 모드: 마커가 터치를 받지 않아 아래 앱을 그대로 조작할 수 있다. */
    private void setPassThrough(boolean on) {
        passThrough = on;
        toolbar.setActive(passButton, on);
        Overlays.setTouchable(wm, markers, markerParams, !on && !running);
        if (on) Toast.makeText(themed, R.string.pass_on, Toast.LENGTH_SHORT).show();
    }

    private void runAll() {
        if (macro.steps.isEmpty()) {
            Toast.makeText(themed, R.string.run_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        saveNow();
        runner.start(macro, RunPrefs.options(macro.run, macro.steps.size()));
    }

    /** 💾: 목록에 있는 매크로면 바로 저장, 새 매크로면 이름을 묻는다 */
    private void saveToLibrary() {
        if (store.linkedId() != null) {
            saveNow();
            Toast.makeText(themed, themed.getString(R.string.saved_as, macro.name), Toast.LENGTH_SHORT).show();
            return;
        }
        stampScreen();
        MacroDialogs.saveAs(themed, true, store, macro, null, name -> { });
    }

    /** 첫 화면에서 실행 설정을 바꿨을 때 (편집기가 들고 있는 매크로가 덮어쓰지 않게) */
    public void applyRunSettings(com.tapmacro.model.RunSettings run) {
        macro.run = run.copy();
        saveNow();
    }

    /** 기다리던 자동 저장이 있으면 지금 쓴다 (바뀐 게 없으면 파일을 건드리지 않음) */
    public void flushPending() {
        store.flush();
    }

    /** 기다리지 않고 바로 저장 */
    public void saveNow() {
        stampScreen();
        store.requestSave(macro);
        store.flush();
    }

    private void stampScreen() {
        ScreenInfo screen = ScreenInfo.of(themed);
        macro.screenWidth = screen.width;
        macro.screenHeight = screen.height;
        macro.rotation = screen.rotation;
    }

    // ---- MarkerView.Callback ----

    @Override
    public void onMarkerTap(int index) {
        select(index == selected ? -1 : index);
    }

    @Override
    public void onMarkerLongPress(int index) {
        select(index);
        openDetail(index);
    }

    @Override
    public void onMarkerMoved(int index) {
        onStepsChanged();
    }

    @Override
    public void onMarkerTouch(boolean touching) {
        // 마커를 잡고 있는 동안은 진하게
        Overlays.setWindowAlpha(wm, markers, touching ? 1f : prefs.barAlpha());
    }

    @Override
    public void onEmptyTap() {
        if (selected >= 0) select(-1);
    }

    // ---- 패널 Host ----

    @Override
    public List<Step> steps() {
        return macro.steps;
    }

    @Override
    public int selected() {
        return selected;
    }

    @Override
    public void select(int index) {
        selected = index;
        markers.setSelected(index);
    }

    @Override
    public StepSettings defaultsFor(StepType type) {
        return defaults.forNewStep(type);
    }

    @Override
    public void openDetail(int index) {
        detail.showSingle(index);
    }

    @Override
    public void openBulk(List<Integer> indices) {
        detail.showBulk(indices);
    }

    @Override
    public void onStepsChanged() {
        if (selected >= macro.steps.size()) selected = macro.steps.size() - 1;
        markers.setSelected(selected);
        markers.setSteps(macro.steps);
        if (list.isShown()) list.refresh();
        stampScreen();
        store.requestSave(macro);
    }

    @Override
    public void onReordered() {
        markers.setSelected(selected);
        onStepsChanged();
    }

    @Override
    public void onClosed() {
        // 목록을 닫아도 선택은 유지
    }

    @Override
    public void testStep(int index) {
        if (index < 0 || index >= macro.steps.size()) return;
        runner.start(macro, RunOptions.single(index, false, false));
    }

    @Override
    public void duplicateStep(int index) {
        duplicateSteps(Collections.singletonList(index));
    }

    /** 고른 단계들을 복제해서 마지막으로 고른 단계 뒤에 순서대로 넣는다. */
    @Override
    public void duplicateSteps(List<Integer> indices) {
        if (indices.isEmpty() || !roomFor(indices.size())) return;
        List<Integer> sorted = new ArrayList<>(indices);
        Collections.sort(sorted);
        List<Step> copies = new ArrayList<>();
        for (int i : sorted) copies.add(macro.steps.get(i).duplicate());
        int at = sorted.get(sorted.size() - 1) + 1;
        macro.steps.addAll(at, copies);
        select(at);
        onStepsChanged();
    }

    @Override
    public void deleteSteps(List<Integer> indices) {
        if (indices.isEmpty()) return;
        List<Integer> sorted = new ArrayList<>(indices);
        Collections.sort(sorted, Collections.reverseOrder());
        for (int i : sorted) {
            if (i >= 0 && i < macro.steps.size()) macro.steps.remove(i);
        }
        selected = -1;
        onStepsChanged();
        Toast.makeText(themed, themed.getString(R.string.deleted, indices.size()), Toast.LENGTH_SHORT).show();
    }
}
