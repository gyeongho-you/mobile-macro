package com.tapmacro.editor;

import android.content.Context;
import android.content.Intent;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.tapmacro.DefaultsStore;
import com.tapmacro.MacroDialogs;
import com.tapmacro.MacroStore;
import com.tapmacro.R;
import com.tapmacro.RunPrefs;
import com.tapmacro.ScreenInfo;
import com.tapmacro.editor.OverlayPrefs.ToolbarItem;
import com.tapmacro.editor.OverlayPrefs.TouchMode;
import com.tapmacro.engine.MacroRunner;
import com.tapmacro.engine.RunOptions;
import com.tapmacro.engine.ScreenProbe;
import com.tapmacro.model.Macro;
import com.tapmacro.model.Step;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.StepType;
import com.tapmacro.model.WaitCondition;
import com.tapmacro.record.RecordConverter;
import com.tapmacro.record.RecordedStroke;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 다른 앱 위에서 매크로를 편집한다. 접근성 서비스 안에 살아서 앱 화면을 닫아도 유지된다.
 *
 * 창 구성 (각각 따로 붙임):
 * - 마커 창: 화면 전체에 마커를 그린다. 터치는 모드에 따라:
 *   마커만(기본) = 마커 창이 화면 전체 터치를 받는다. 화면만 = 아무 터치도 안 받고 아래 앱이 받는다.
 *   마커 숨기기 중에는 고정한 단계와 실행 중인 단계만 그린다.
 * - 툴바: 꾸밀 수 있는 버튼들 + ▶ 실행 + ⋯ 메뉴(모든 기능). 투명하게 하면 눌리지 않고 작은 되돌리기 버튼만 남는다.
 * - 고정 선택 툴: 목록에서 고정한 단계 옆에 ⚙ · ▶ 여기부터 · 🗑 · ✕.
 * - 패널: 단계 상세 / 목록 / 표시 옵션 / 툴바 꾸미기.
 *
 * 선택: 마커를 누르면 일반 선택(새 단계는 그 뒤에 끼움, 다시 누르면 설정). 목록에서 고정하면 그 단계만 옮길 수 있다.
 * 수정할 때마다 자동 저장(1.5초 뒤), 닫을 때 바로 저장. 되돌리기 5단계.
 */
public final class EditorController implements StepDetailPanel.Host, StepListPanel.Host, MarkerView.Callback {

    /** 서비스 쪽에 요청하는 것 (실행은 서비스가 가진 엔진으로) */
    public interface Runner {
        boolean start(Macro macro, RunOptions options);

        MacroRunner.State state();

        void sampleColor(int x, int y, ScreenProbe.Callback callback);

        /** 스포이드용 화면 한 장. 못 찍으면(Android 10 이하 등) null. */
        void captureScreen(java.util.function.Consumer<android.graphics.Bitmap> callback);

        /** 녹화 전달 모드: 점들을 이은 경로로 제스처를 보낸다. 끝나면 done(끝까지 갔는지). */
        void replay(List<float[]> points, long durationMs, java.util.function.Consumer<Boolean> done);
    }

    private final Context themed;
    private final WindowManager wm;
    private final Runner runner;
    private final MacroStore store;
    private final DefaultsStore defaultsStore;
    private final OverlayPrefs prefs;
    private final Macro macro;

    private final MarkerView markers;
    private final WindowManager.LayoutParams markerParams;
    private final OverlayBar toolbar;
    /** 툴바를 투명하게 했을 때 남는 작은 되돌리기 버튼 */
    private final OverlayBar ghostHandle;
    /** 고정 선택 툴 */
    private final OverlayBar pinTools;
    private final TextView pinLabel;
    private final ImageView pinPrev, pinNext;
    private final StepDetailPanel detail;
    private final StepListPanel list;
    private final DisplayPanel display;
    private final EditHistory history = new EditHistory();

    private int selected = -1;
    private int pinned = -1;
    private boolean hideMarkers;
    private boolean ghost;
    private boolean running;
    private boolean open;
    /** 마커를 끄는 중 (고정 툴 잠깐 숨김) */
    private boolean dragging;

    public EditorController(Context service, Runner runner) {
        this.themed = new ContextThemeWrapper(service, R.style.Theme_TapMacro);
        this.wm = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
        this.runner = runner;
        this.defaultsStore = new DefaultsStore(service);
        this.store = new MacroStore(service, defaultsStore);
        this.prefs = OverlayPrefs.load(service);
        this.macro = store.loadCurrent();

        ScreenInfo screen = ScreenInfo.of(service);
        markers = new MarkerView(themed, prefs, this);
        markers.setScreenSize(screen.width, screen.height);
        markers.setSteps(macro.steps);
        markerParams = Overlays.fullScreen(screen.width, screen.height);

        toolbar = new OverlayBar(themed, wm, Overlays.dp(themed, 8), Overlays.dp(themed, 96));

        ghostHandle = new OverlayBar(themed, wm, 0, 0);
        ghostHandle.setButtonSizeDp(36);
        ghostHandle.addButton(R.drawable.ic_opacity, themed.getString(R.string.ghost_restore), v -> setGhost(false));
        ghostHandle.setRestingAlpha(0.7f);

        pinTools = new OverlayBar(themed, wm, 0, 0);
        pinTools.setButtonSizeDp(36);
        pinPrev = addStepArrow(pinTools, false, v -> { if (pinned > 0) pin(pinned - 1); });
        pinLabel = pinTools.addText();
        pinLabel.setVisibility(View.VISIBLE);
        pinNext = addStepArrow(pinTools, true, v -> { if (pinned >= 0) pin(pinned + 1); });
        pinTools.addButton(R.drawable.ic_settings, themed.getString(R.string.pin_settings), v -> {
            if (pinned >= 0) openDetail(pinned);
        });
        pinTools.addButton(R.drawable.ic_play, themed.getString(R.string.pin_run_from), v -> runFrom(pinned));
        pinTools.addButton(R.drawable.ic_delete, themed.getString(R.string.delete), v -> deleteAt(pinned));
        pinTools.addButton(R.drawable.ic_close, themed.getString(R.string.pin_release), v -> unpin());

        detail = new StepDetailPanel(themed, wm, this);
        list = new StepListPanel(themed, wm, this);
        display = new DisplayPanel(themed, wm, prefs, this::applyDisplay);
        learnPanel = new LearnPanel(themed, wm, this);
        history.reset(macro.steps);
        buildToolbar();
        markers.setAlpha(prefs.markerAlpha());
        toolbar.setRestingAlpha(prefs.toolbarAlpha());
        list.setAlpha(prefs.listAlpha());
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
        applyTouch();
    }

    /** 표시 옵션이 바뀌었을 때 */
    private void applyDisplay() {
        markers.relayout();
        markers.setAlpha(prefs.markerAlpha());
        toolbar.setGhost(ghost, ghost ? prefs.ghostAlpha() : prefs.toolbarAlpha());
        list.setAlpha(prefs.listAlpha());
        applyTouch();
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
        if (areaSession != null) {
            areaSession.dismiss();
            areaSession = null;
        }
        if (moreMenu != null) moreMenu.dismiss();
        detail.hide();
        list.hide();
        display.hide();
        learnPanel.hide();
        toolbar.hide();
        ghostHandle.hide();
        pinTools.hide();
        Overlays.remove(wm, markers);
        saveNow();
        if (onClosed != null) onClosed.run();
    }

    // ---- 터치 모드 ----

    /** 스포이드가 화면을 찍는 중 (오버레이를 모두 숨김) */
    private boolean capturing;
    /** 화면 녹화 허락 창을 기다리는 중 (오버레이를 숨겨 허락 창을 가리거나 터치를 가로채지 않게) */
    private boolean awaitingConsent;

    /** 서비스가 녹화 허락 창을 띄우기 전(true)과 결과를 받은 뒤(false)에 부른다 */
    public void setAwaitingConsent(boolean on) {
        if (!open || awaitingConsent == on) return;
        awaitingConsent = on;
        if (on) {
            if (moreMenu != null) moreMenu.dismiss();
            detail.hide();
            list.hide();
            display.hide();
            learnPanel.hide();
            toolbar.hide();
            ghostHandle.hide();
            markers.setVisibility(View.INVISIBLE);
        } else {
            markers.setVisibility(View.VISIBLE);
            if (!running) {
                toolbar.show();
                if (ghost) ghostHandle.show();
            }
        }
        applyTouch();
    }

    /**
     * 지금 상태에 맞게 마커 창의 터치 여부를 정한다. 마커·모드·상태가 바뀔 때마다 부른다.
     * 마커를 숨기면 마커 창은 터치를 안 받는다 (고정한 단계가 보여도 보이기만, 터치는 아래 앱으로).
     */
    private void applyTouch() {
        boolean editable = open && !running && recording == null && !capturing && !awaitingConsent && !hideMarkers;
        boolean full = editable && prefs.touchMode == TouchMode.MARKERS;
        Overlays.setTouchable(wm, markers, markerParams, full);
        updatePinTools();
    }

    private void cycleTouchMode() {
        prefs.touchMode = prefs.touchMode.next();
        prefs.save(themed);
        applyTouch();
        buildToolbar();
        Toast.makeText(themed, touchModeName(prefs.touchMode), Toast.LENGTH_SHORT).show();
    }

    private void setTouchMode(TouchMode mode) {
        prefs.touchMode = mode;
        prefs.save(themed);
        applyTouch();
        buildToolbar();
    }

    private int touchModeName(TouchMode m) {
        return m == TouchMode.SCREEN ? R.string.touch_screen : R.string.touch_markers;
    }

    private static int touchModeIcon(TouchMode m) {
        return m == TouchMode.SCREEN ? R.drawable.ic_pan : R.drawable.ic_touch_markers;
    }

    private void setHideMarkers(boolean hide) {
        hideMarkers = hide;
        markers.setHideOthers(hide);
        applyTouch();
        buildToolbar();
        if (hide) Toast.makeText(themed, R.string.markers_hidden, Toast.LENGTH_SHORT).show();
    }

    /** 툴바 투명: 진하기를 낮추고 눌리지 않게. 작은 버튼으로 되돌린다. */
    private void setGhost(boolean on) {
        ghost = on;
        toolbar.setGhost(on, on ? prefs.ghostAlpha() : prefs.toolbarAlpha());
        if (on) {
            ghostHandle.params.x = toolbar.params.x;
            ghostHandle.params.y = Math.max(0, toolbar.params.y - Overlays.dp(themed, 48));
            ghostHandle.show();
            Toast.makeText(themed, R.string.ghost_on, Toast.LENGTH_SHORT).show();
        } else {
            ghostHandle.hide();
        }
    }

    // ---- 실행 상태 (서비스가 알려줌) ----

    public void onRunStateChanged(MacroRunner.State state) {
        if (!open) return;
        markers.setPulsing(state == MacroRunner.State.RUNNING); // 일시정지 중에는 깜빡임도 멈춘다
        boolean nowRunning = state != MacroRunner.State.IDLE;
        if (nowRunning == running) return;
        running = nowRunning;
        if (running) {
            if (moreMenu != null) moreMenu.dismiss();
            detail.hide();
            list.hide();
            display.hide();
            learnPanel.hide();
            toolbar.hide(); // 실행 중에는 조작 막대(일시정지·정지)만
            ghostHandle.hide();
        } else {
            toolbar.show();
            if (ghost) ghostHandle.show();
        }
        markers.setRunning(running);
        applyTouch();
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
        if (Overlays.isAdded(markers)) wm.updateViewLayout(markers, markerParams);
        markers.relayout();
        if (list.isShown()) list.show();
        if (display.isShown()) display.show();
        if (learnPanel.isShown()) learnPanel.show();
        buildToolbar();
        if (ghost) ghostHandle.clampIntoScreen(); // 회전 뒤 되돌리기 버튼이 화면 밖에 남지 않게
        applyTouch();
    }

    // ---- 툴바 ----

    /**
     * 툴바 버튼을 설정대로 다시 만든다.
     * 줄 나누기는 막대가 지금 어디 있든 화면 전체 폭으로 정한다 (화면 끝으로 끌어도 줄이 바뀌지 않게).
     * 창 크기는 내용 크기로 고정하고, 순서는 [꾸민 버튼들] [‹ 3번 ›] [▶ ⋯ ✕]: ✕는 항상 마지막 줄 끝.
     */
    private void buildToolbar() {
        ScreenInfo screen = ScreenInfo.of(themed);
        List<ToolbarItem> items = ToolbarLayout.visible(prefs.toolbar, com.tapmacro.VerifyPrefs.enabled(themed));
        boolean chip = selected >= 0 && pinned < 0;
        int chipWidth = chip ? ToolbarLayout.chipWidthPx(themed, prefs.toolbarSize,
                themed.getString(R.string.selected_chip, selected + 1)) : 0;
        ToolbarLayout.build(themed, toolbar, prefs.toolbarSize, items, screen.width, this::addToolbarButton,
                chip ? this::addSelectionChip : null, chipWidth, () -> {
                    ImageView run = toolbar.addButton(R.drawable.ic_play, themed.getString(R.string.bar_run), v -> runAll());
                    run.setBackgroundResource(R.drawable.bg_overlay_active);
                    toolbar.addButton(R.drawable.ic_more, themed.getString(R.string.more), this::showMoreMenu);
                    // 편집 닫기는 꾸미기와 상관없이 항상 맨 끝
                    toolbar.addButton(R.drawable.ic_close, themed.getString(R.string.bar_close), v -> close());
                });
        // WRAP_CONTENT면 화면 끝에서 시스템이 남은 폭에 맞춰 줄을 다시 나눈다: 크기를 고정하고 화면 안으로
        toolbar.fixSizeToContent(screen.width);
        toolbar.clampIntoScreen();
    }

    /** 일반 선택 표시: "‹ 3번 ›" (가운데를 누르면 선택 해제, 화살표로 이전·다음 단계) */
    private void addSelectionChip() {
        int btn = toolbar.buttonSizePx();
        ImageView prev = addStepArrow(toolbar, false, v -> stepSelection(-1));
        prev.setAlpha(selected > 0 ? 1f : 0.35f);
        TextView chip = toolbar.addText();
        chip.setVisibility(View.VISIBLE);
        chip.setText(themed.getString(R.string.selected_chip, selected + 1));
        chip.setMinHeight(btn);
        chip.setGravity(Gravity.CENTER);
        chip.setBackgroundResource(R.drawable.bg_overlay_active);
        chip.setContentDescription(themed.getString(R.string.selection_clear));
        chip.setOnClickListener(v -> select(-1));
        ImageView next = addStepArrow(toolbar, true, v -> stepSelection(1));
        next.setAlpha(selected < macro.steps.size() - 1 ? 1f : 0.35f);
    }

    /** 이전·다음 단계 버튼 (오른쪽 화살표 아이콘을 돌려 쓴다) */
    private ImageView addStepArrow(OverlayBar bar, boolean next, View.OnClickListener onClick) {
        ImageView b = bar.addButton(R.drawable.ic_chevron,
                themed.getString(next ? R.string.step_next : R.string.step_prev), onClick);
        if (!next) b.setRotation(180);
        return b;
    }

    /** 선택한 단계를 앞뒤로 옮긴다 (끝에서는 그대로) */
    private void stepSelection(int delta) {
        int to = selected + delta;
        if (selected < 0 || to < 0 || to >= macro.steps.size()) return;
        select(to);
        if (list.isShown()) list.refresh();
    }

    private void addToolbarButton(ToolbarItem t) {
        String label = themed.getString(ToolbarIcons.label(t));
        switch (t) {
            case ADD_TAP:
                toolbar.addButton(R.drawable.ic_tap, label, v -> addStep(StepType.TAP));
                break;
            case ADD_SWIPE:
                toolbar.addButton(R.drawable.ic_swipe, label, v -> addStep(StepType.SWIPE));
                break;
            case ADD_WAIT:
                toolbar.addButton(R.drawable.ic_wait, label, v -> addStep(StepType.WAIT_COLOR));
                break;
            case RECORD: {
                toolbar.addDivider();
                ImageView b = toolbar.addButton(R.drawable.ic_record, label, v -> startRecording());
                // 추가 버튼과 헷갈리지 않게 빨간 녹화 점
                b.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFF5252));
                toolbar.addDivider();
                break;
            }
            case UNDO: {
                ImageView b = toolbar.addButton(R.drawable.ic_undo, label, v -> undo());
                b.setAlpha(history.canUndo() ? 1f : 0.35f);
                break;
            }
            case REDO: {
                ImageView b = toolbar.addButton(R.drawable.ic_redo, label, v -> redo());
                b.setAlpha(history.canRedo() ? 1f : 0.35f);
                break;
            }
            case DELETE:
                toolbar.addButton(R.drawable.ic_backspace, label, v -> deleteSelectedOrLast());
                break;
            case TOUCH_MODE:
                toolbar.addButton(touchModeIcon(prefs.touchMode),
                        label + ": " + themed.getString(touchModeName(prefs.touchMode)), v -> cycleTouchMode());
                break;
            case GHOST:
                toolbar.addButton(R.drawable.ic_opacity, label, v -> setGhost(true));
                break;
            case HIDE_MARKERS: {
                ImageView b = toolbar.addButton(R.drawable.ic_visibility_off, label, v -> setHideMarkers(!hideMarkers));
                toolbar.setActive(b, hideMarkers);
                break;
            }
            case LIST:
                toolbar.addButton(R.drawable.ic_list, label, v -> toggleList());
                break;
            case DISPLAY:
                toolbar.addButton(R.drawable.ic_eye, label, v -> toggleDisplay());
                break;
            case SAVE:
                toolbar.addButton(R.drawable.ic_save, label, v -> saveToLibrary());
                break;
            case LEARN: {
                ImageView b = toolbar.addButton(R.drawable.ic_school, label, v -> toggleLearnPanel());
                toolbar.setActive(b, learnPanel.isShown());
                break;
            }
            case CLEAR_ALL:
                toolbar.addButton(R.drawable.ic_clear_all, label, v -> confirmClearAll());
                break;
            case CLOSE:
                toolbar.addButton(R.drawable.ic_close, label, v -> close());
                break;
        }
    }

    /**
     * ⋯ 메뉴 (오버레이에서는 PopupMenu가 화면 밖으로 밀려서 직접 그린 창).
     * 터치 모드와 🎓 학습은 툴바 버튼이 본래 자리라서, 툴바 꾸미기에서 뺐을 때만 여기에 나온다 (못 바꾸게 되는 일이 없게).
     */
    private void showMoreMenu(View anchor) {
        if (moreMenu != null && moreMenu.isShown()) {
            moreMenu.dismiss();
            return;
        }
        OverlayMenu m = new OverlayMenu(themed, wm);
        m.add(themed.getString(R.string.bar_list), this::toggleList);
        if (selected >= 0) m.add(themed.getString(R.string.run_from_n, selected + 1), () -> runFrom(selected));
        m.add(themed.getString(R.string.bar_undo), false, history.canUndo(), this::undo);
        m.add(themed.getString(R.string.bar_redo), false, history.canRedo(), this::redo);
        m.divider();
        m.add(themed.getString(R.string.bar_hide_markers), hideMarkers, true, () -> setHideMarkers(!hideMarkers));
        m.add(themed.getString(R.string.bar_ghost), this::toggleGhostFromMenu);
        m.add(themed.getString(R.string.bar_display_quick), this::toggleDisplay);
        if (!prefs.toolbar.contains(ToolbarItem.TOUCH_MODE)) {
            m.add(themed.getString(R.string.touch_markers), prefs.touchMode == TouchMode.MARKERS, true, () -> setTouchMode(TouchMode.MARKERS));
            m.add(themed.getString(R.string.touch_screen), prefs.touchMode == TouchMode.SCREEN, true, () -> setTouchMode(TouchMode.SCREEN));
        }
        if (!prefs.toolbar.contains(ToolbarItem.LEARN) && com.tapmacro.VerifyPrefs.enabled(themed)) {
            m.add(themed.getString(R.string.learn_panel_title), this::toggleLearnPanel);
        }
        m.divider();
        m.add(themed.getString(R.string.bar_save), this::saveToLibrary);
        m.divider();
        m.add(themed.getString(R.string.bar_clear_all), this::confirmClearAll);
        m.add(themed.getString(R.string.bar_close), this::close);
        moreMenu = m;
        m.show(anchor);
    }

    private OverlayMenu moreMenu;

    private void toggleGhostFromMenu() {
        setGhost(true);
    }

    /** 단계를 n개 더 넣을 수 있는지. 안 되면 알리고 false. */
    private boolean roomFor(int n) {
        if (macro.steps.size() + n <= Macro.MAX_STEPS) return true;
        Toast.makeText(themed, themed.getString(R.string.too_many_steps, Macro.MAX_STEPS), Toast.LENGTH_LONG).show();
        return false;
    }

    /** 새 단계에 쓸 기본값 (기본 설정을 바꾸면 바로 반영) */
    private DefaultsStore.Snapshot defaults() {
        return defaultsStore.snapshot();
    }

    private void addStep(StepType type) {
        if (!roomFor(1)) return;
        ScreenInfo screen = ScreenInfo.of(themed);
        // 새 마커는 항상 화면 가운데
        float cx = screen.width / 2f, cy = screen.height / 2f;
        if (type == StepType.WAIT_COLOR) {
            // 색 대기는 스포이드로 위치와 색을 한 번에 고른 뒤 만든다
            eyedropper(cx, cy, new EyedropperSession.Result() {
                @Override
                public void picked(int x, int y, int rgb) {
                    WaitCondition c = new WaitCondition();
                    c.color = rgb;
                    insertStep(Step.waitColor(x, y, defaults().forNewStep(StepType.TAP), c));
                    Toast.makeText(themed, themed.getString(R.string.wait_added, rgb, x, y), Toast.LENGTH_SHORT).show();
                }

                @Override
                public void cancelled() {
                    // 만들지 않음
                }

                @Override
                public void unavailable() {
                    // Android 10 이하: 가운데에 만들고 색은 직접 입력
                    insertStep(Step.waitColor(cx, cy, defaults().forNewStep(StepType.TAP), new WaitCondition()));
                }
            });
            return;
        }
        Step step;
        if (type == StepType.SWIPE) {
            float len = Math.min(screen.width, screen.height) * 0.25f;
            float endY = cy - len >= 0 ? cy - len : Math.min(screen.height - 1, cy + len);
            step = Step.swipe(cx, cy, cx, endY, defaults().forNewStep(StepType.SWIPE));
        } else {
            step = Step.tap(cx, cy, defaults().forNewStep(StepType.TAP));
        }
        insertStep(step);
    }

    /** 선택한 단계 다음에(없으면 끝에) 끼워 넣고 선택을 옮긴다 (고정 선택이면 고정도 옮김) */
    private void insertStep(Step step) {
        if (!roomFor(1)) return;
        int at = selected >= 0 && selected < macro.steps.size() ? selected + 1 : macro.steps.size();
        macro.steps.add(at, step);
        if (pinned >= 0) pinned = at;
        markers.setPinned(pinned);
        select(at);
        onStepsChanged();
    }

    /** ⌫: 선택한 단계를 지우고 그 앞 단계를 선택 (없으면 마지막 단계를 지움) */
    private void deleteSelectedOrLast() {
        if (macro.steps.isEmpty()) return;
        deleteAt(selected >= 0 && selected < macro.steps.size() ? selected : macro.steps.size() - 1);
    }

    private void deleteAt(int index) {
        if (index < 0 || index >= macro.steps.size()) return;
        boolean wasSelected = index == selected;
        boolean wasPinned = index == pinned;
        macro.steps.remove(index);
        int prev = Math.min(index - 1, macro.steps.size() - 1);
        if (wasPinned) pinned = prev;
        else if (pinned > index) pinned--;
        if (wasSelected || wasPinned) selected = prev;
        else if (selected > index) selected--;
        markers.setPinned(pinned);
        markers.setSelected(selected);
        onStepsChanged();
        buildToolbar();
        Toast.makeText(themed, themed.getString(R.string.deleted_n, index + 1), Toast.LENGTH_SHORT).show();
    }

    private void confirmClearAll() {
        if (macro.steps.isEmpty()) return;
        MacroDialogs.confirm(themed, true, themed.getString(R.string.clear_all_title),
                themed.getString(R.string.clear_all_msg, macro.steps.size()), R.string.bar_clear_all, () -> {
                    if (!open) return;
                    macro.steps.clear();
                    selected = pinned = -1;
                    markers.setPinned(-1);
                    markers.setSelected(-1);
                    onStepsChanged();
                    buildToolbar();
                });
    }

    private void undo() {
        restore(history.undo());
    }

    private void redo() {
        restore(history.redo());
    }

    private void restore(List<Step> steps) {
        if (steps == null) return;
        macro.steps.clear();
        macro.steps.addAll(steps);
        pinned = -1;
        markers.setPinned(-1);
        if (selected >= macro.steps.size()) selected = macro.steps.size() - 1;
        markers.setSelected(selected);
        markers.setSteps(macro.steps);
        if (list.isShown()) list.refresh();
        detail.hide();
        stampScreen();
        store.requestSave(macro);
        applyTouch();
        buildToolbar();
    }

    // ---- 🎓 학습 창 ----

    private final LearnPanel learnPanel;

    private void toggleLearnPanel() {
        if (learnPanel.isShown()) learnPanel.hide();
        else {
            list.hide();
            display.hide();
            learnPanel.show();
        }
        buildToolbar();
    }

    /** 학습 창이 닫혔을 때 툴바의 🎓 켜짐 표시를 끈다 */
    void onLearnPanelClosed() {
        if (open) buildToolbar();
    }

    Macro learnMacro() {
        return macro;
    }

    void setVerifyMode(int mode) {
        macro.run.verifyMode = mode;
        saveNow();
    }

    void pickLearnAreaFromPanel() {
        learnPanel.hide();
        pickMacroLearnArea();
    }

    void showStepsFromPanel() {
        learnPanel.hide();
        if (!list.isShown()) toggleList();
    }

    void confirmResetLearningFromPanel() {
        MacroDialogs.confirm(themed, true, themed.getString(R.string.verify_reset_all),
                themed.getString(R.string.verify_reset_all_message), R.string.verify_reset_all,
                () -> {
                    if (open) resetLearning(null);
                });
    }

    // ---- 고정 선택 ----

    @Override
    public void pin(int index) {
        if (index < 0 || index >= macro.steps.size()) return;
        if (index == pinned) {
            // 고정한 단계의 📌를 다시 누르면 고정을 푼다 (목록은 그대로)
            unpin();
            return;
        }
        pinned = index;
        selected = index;
        markers.setPinned(index);
        markers.setSelected(index);
        if (list.isShown()) list.refresh(); // 목록은 열어 둔다 (📌 색만 바뀜)
        applyTouch();
        buildToolbar();
    }

    @Override
    public int pinned() {
        return pinned;
    }

    private void unpin() {
        pinned = -1;
        markers.setPinned(-1);
        if (list.isShown()) list.refresh();
        applyTouch();
        buildToolbar();
    }

    /** 고정 선택 툴을 고정한 마커 옆(아래, 자리가 없으면 위)에 놓는다 */
    private void updatePinTools() {
        boolean show = open && pinned >= 0 && pinned < macro.steps.size() && !running && recording == null
                && !capturing && !awaitingConsent && !dragging && (!hideMarkers || prefs.hiddenKeepActive);
        if (!show) {
            pinTools.hide();
            return;
        }
        Step s = macro.steps.get(pinned);
        pinLabel.setText(themed.getString(R.string.pin_label, pinned + 1));
        pinPrev.setAlpha(pinned > 0 ? 1f : 0.35f);
        pinNext.setAlpha(pinned < macro.steps.size() - 1 ? 1f : 0.35f);
        pinTools.view.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int w = pinTools.view.getMeasuredWidth(), h = pinTools.view.getMeasuredHeight();
        ScreenInfo screen = ScreenInfo.of(themed);
        int gap = Math.round(markers.touchRadius()) + Overlays.dp(themed, 8);
        int x = Math.round(s.x1) - w / 2;
        int y = Math.round(s.y1) + gap;
        if (y + h > screen.height) y = Math.round(s.y1) - gap - h;
        pinTools.params.x = Math.max(0, Math.min(screen.width - w, x));
        pinTools.params.y = Math.max(0, Math.min(screen.height - h, y));
        if (pinTools.isShown()) wm.updateViewLayout(pinTools.view, pinTools.params);
        else pinTools.show();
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
        learnPanel.hide();
        toolbar.hide();
        ghostHandle.hide();
        markers.setVisibility(View.INVISIBLE);
        recording = new RecordSession(themed, wm, prefs.recordPassThrough, new RecordSession.Host() {
            @Override
            public void replay(List<float[]> points, long durationMs, java.util.function.Consumer<Boolean> done) {
                runner.replay(points, durationMs, done);
            }

            @Override
            public void onRecordingFinished(List<RecordedStroke> strokes, long startedAt) {
                recording = null;
                DefaultsStore.Snapshot d = defaults();
                List<Step> added = RecordConverter.convert(strokes, startedAt,
                        Overlays.dp(themed, prefs.recordTapSlopDp),
                        d.forNewStep(StepType.TAP), d.forNewStep(StepType.SWIPE));
                markers.setVisibility(View.VISIBLE);
                toolbar.show();
                if (ghost) ghostHandle.show();
                applyTouch();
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
                if (pinned >= 0) {
                    pinned = at + added.size() - 1;
                    markers.setPinned(pinned);
                }
                select(at + added.size() - 1);
                onStepsChanged();
                Toast.makeText(themed, themed.getString(R.string.record_added, added.size()), Toast.LENGTH_SHORT).show();
            }
        });
        applyTouch();
        recording.start();
        Toast.makeText(themed, prefs.recordPassThrough ? R.string.record_started_pass : R.string.record_started_only,
                Toast.LENGTH_LONG).show();
    }

    // ---- 스포이드: 오버레이를 모두 숨긴 뒤 한 장 찍어 멈추고, 짚은 점의 위치·색을 고른다 ----

    private AreaPickerSession areaSession;

    @Override
    public com.tapmacro.model.LearnArea macroLearnArea() {
        return macro.run != null ? macro.run.learnArea : null;
    }

    /** 학습 범위 고르기: 오버레이를 숨기고 화면 위에 사각형을 그리게 한다 */
    @Override
    public void pickArea(com.tapmacro.model.LearnArea initial, String title, AreaPickerSession.Result result) {
        if (areaSession != null) return;
        capturing = true;
        markers.setVisibility(View.INVISIBLE);
        applyTouch();
        toolbar.hide();
        ghostHandle.hide();
        boolean listWasShown = list.isShown();
        boolean displayWasShown = display.isShown();
        boolean learnWasShown = learnPanel.isShown();
        list.hide();
        display.hide();
        learnPanel.hide(); // 학습 창이 화면에 찍히거나 범위 그리기를 가리지 않게
        Runnable restore = () -> {
            capturing = false;
            areaSession = null;
            if (!open) return;
            markers.setVisibility(View.VISIBLE);
            if (!running) {
                toolbar.show();
                if (ghost) ghostHandle.show();
            }
            if (listWasShown) list.show();
            if (displayWasShown) display.show();
            if (learnWasShown && !running) learnPanel.show();
            applyTouch();
        };
        areaSession = new AreaPickerSession(themed, wm, initial, title, new AreaPickerSession.Result() {
            @Override
            public void picked(com.tapmacro.model.LearnArea area) {
                restore.run();
                if (open) result.picked(area);
            }

            @Override
            public void cancelled() {
                restore.run();
                if (open) result.cancelled();
            }
        });
        areaSession.show();
    }

    /** ⋯ 메뉴: 매크로 전체 학습 범위 */
    private void pickMacroLearnArea() {
        pickArea(macroLearnArea(), themed.getString(R.string.area_title_macro), new AreaPickerSession.Result() {
            @Override
            public void picked(com.tapmacro.model.LearnArea area) {
                macro.run.learnArea = area;
                saveNow();
                Toast.makeText(themed, area == null ? R.string.area_saved_full : R.string.area_saved,
                        Toast.LENGTH_SHORT).show();
            }

            @Override
            public void cancelled() {
            }
        });
    }

    @Override
    public int learnPixels() {
        return macro.run != null ? macro.run.learnPixels : com.tapmacro.model.StepExpect.DEFAULT_LEARN_PIXELS;
    }

    @Override
    public void eyedropper(float x, float y, EyedropperSession.Result result) {
        capturing = true;
        markers.setVisibility(View.INVISIBLE);
        applyTouch();
        toolbar.hide();
        ghostHandle.hide();
        boolean listWasShown = list.isShown();
        boolean displayWasShown = display.isShown();
        boolean learnWasShown = learnPanel.isShown();
        list.hide();
        display.hide();
        learnPanel.hide(); // 학습 창이 화면에 찍히거나 범위 그리기를 가리지 않게
        Runnable restore = () -> {
            capturing = false;
            if (!open) return;
            markers.setVisibility(View.VISIBLE);
            if (!running) {
                toolbar.show();
                if (ghost) ghostHandle.show();
            }
            if (listWasShown) list.show();
            if (displayWasShown) display.show();
            if (learnWasShown && !running) learnPanel.show();
            applyTouch();
        };
        // 창이 실제로 사라진 화면이 그려질 때까지 조금 기다린 뒤 찍는다
        markers.postDelayed(() -> runner.captureScreen(shot -> {
            if (!open) {
                capturing = false;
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
            learnPanel.hide();
            list.show();
        }
    }

    private void toggleDisplay() {
        if (display.isShown()) display.hide();
        else {
            list.hide();
            learnPanel.hide();
            display.show();
        }
    }

    private void runAll() {
        runFrom(0);
    }

    /** 첫 화면의 ▶ 실행 (편집기가 열려 있을 때). 녹화·스포이드·범위 그리기 중이면 하지 않고 false. */
    public boolean runFromStart() {
        if (recording != null || eyedropperSession != null || areaSession != null || capturing || running) return false;
        runAll();
        return true;
    }

    /** index번부터 실행 (반복할 때는 실행 설정대로 1번부터 다시) */
    private void runFrom(int index) {
        if (macro.steps.isEmpty()) {
            Toast.makeText(themed, R.string.run_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        saveNow();
        RunOptions o = RunPrefs.options(macro.run, macro.steps.size());
        if (index > 0 && index < macro.steps.size()) o.firstStart = index;
        runner.start(macro, o);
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
        macro.run = (macro.run != null ? macro.run : new com.tapmacro.model.RunSettings()).withUiFrom(run);
        saveNow();
    }

    /** 학습 기록을 지금 매크로에 더하고 저장한다. */
    public int[] applyLearning(com.tapmacro.engine.LearnSession s) {
        int[] r = s.applyTo(macro.steps, s.learnPixels, s.learnArea);
        macro.run.learnApplied++;
        macro.run.lastLearnedAt = System.currentTimeMillis();
        closeStaleDetail();
        if (learnPanel != null && learnPanel.isShown()) learnPanel.refresh();
        onStepsChanged();
        saveNow();
        return r;
    }

    /** 학습한 픽셀을 지운다 (직접 넣은 것은 남김). stepId가 null이면 모든 단계. */
    public void resetLearning(String stepId) {
        for (Step s : macro.steps) {
            if (s.expect != null && (stepId == null || stepId.equals(s.id))) s.expect.resetLearned();
        }
        if (stepId == null) {
            closeStaleDetail();
            macro.run.clearLearnStats();
        }
        if (learnPanel != null && learnPanel.isShown()) learnPanel.refresh();
        onStepsChanged();
        saveNow();
    }

    /** 검사 실행 결과를 학습 정보에 적는다 */
    public void recordCheck(boolean failed, int retries) {
        macro.run.lastCheckAt = System.currentTimeMillis();
        macro.run.lastCheckFailed = failed;
        macro.run.lastCheckRetries = retries;
        saveNow();
        if (learnPanel != null && learnPanel.isShown()) learnPanel.refresh();
    }

    /** 앱 설정에서 바꾼 툴바·표시 옵션을 바로 반영한다 */
    public void reloadPrefs(OverlayPrefs fresh) {
        prefs.copyFrom(fresh);
        if (!com.tapmacro.VerifyPrefs.enabled(themed)) learnPanel.hide();
        display.refill();
        applyDisplay();
        buildToolbar();
    }

    /** 첫 화면의 "학습·검사 제외 단계": 고른 위치만 제외, 나머지는 제외를 푼다 */
    public void setExcludedSteps(java.util.Set<Integer> indices) {
        applyExcluded(macro.steps, indices);
        closeStaleDetail();
        onStepsChanged();
        saveNow();
    }

    public static void applyExcluded(List<Step> steps, java.util.Set<Integer> indices) {
        for (int i = 0; i < steps.size(); i++) {
            Step s = steps.get(i);
            if (s.type == com.tapmacro.model.StepType.WAIT_COLOR) continue;
            boolean on = indices.contains(i);
            if (on) {
                if (s.expect == null) s.expect = new com.tapmacro.model.StepExpect();
                s.expect.excluded = true;
            } else if (s.expect != null) {
                s.expect.excluded = false;
                if (s.expect.isEmpty() && s.expect.onFail == com.tapmacro.model.StepExpect.OnFail.RETRY) s.expect = null;
            }
        }
    }

    /**
     * 단계 상세 창은 열 때 기대 픽셀을 복사해 둔다. 학습을 적용·초기화한 뒤 그 창에서 저장하면
     * 옛 복사본으로 덮어써 학습이 되돌아가므로 닫는다.
     */
    private void closeStaleDetail() {
        if (detail.isShown()) detail.hide();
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
        // 선택한(또는 고정한) 마커를 다시 누르면 설정, 아니면 일반 선택
        if (index == selected || index == pinned) openDetail(index);
        else select(index);
    }

    @Override
    public void onMarkerLongPress(int index) {
        if (pinned < 0) select(index);
        openDetail(index);
    }

    @Override
    public void onMarkerMoved(int index) {
        dragging = false;
        onStepsChanged();
    }

    @Override
    public void onDragStart() {
        dragging = true;
        pinTools.hide();
    }

    @Override
    public void onMarkerTouch(boolean touching) {
        // 잡고 있는 동안은 진하게
        markers.setAlpha(touching ? 1f : prefs.markerAlpha());
        if (!touching && dragging) {
            dragging = false;
            updatePinTools();
        }
    }

    @Override
    public void onEmptyTap() {
        if (selected >= 0 && pinned < 0) select(-1);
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
        if (pinned >= 0 && index != pinned && index >= 0) return; // 고정 중에는 바꾸지 않음
        selected = index;
        markers.setSelected(index);
        applyTouch();
        buildToolbar();
    }

    @Override
    public StepSettings defaultsFor(StepType type) {
        return defaults().forNewStep(type);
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
        if (pinned >= macro.steps.size()) pinned = -1;
        markers.setSelected(selected);
        markers.setPinned(pinned);
        markers.setSteps(macro.steps);
        if (list.isShown()) list.refresh();
        stampScreen();
        store.requestSave(macro);
        boolean couldUndo = history.canUndo(), couldRedo = history.canRedo();
        history.record(macro.steps);
        applyTouch();
        if (couldUndo != history.canUndo() || couldRedo != history.canRedo()) buildToolbar();
    }

    @Override
    public void onReordered() {
        pinned = -1; // 순서가 바뀌면 고정은 푼다 (번호가 달라짐)
        markers.setPinned(-1);
        markers.setSelected(selected);
        onStepsChanged();
        buildToolbar();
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
        if (pinned >= 0) {
            pinned = at;
            markers.setPinned(pinned);
        }
        selected = at;
        onStepsChanged();
        buildToolbar();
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
        pinned = -1;
        markers.setPinned(-1);
        onStepsChanged();
        buildToolbar();
        Toast.makeText(themed, themed.getString(R.string.deleted, indices.size()), Toast.LENGTH_SHORT).show();
    }

    @SuppressWarnings("unused")
    private int color(int res) {
        return ContextCompat.getColor(themed, res);
    }
}
