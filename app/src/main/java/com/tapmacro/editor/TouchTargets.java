package com.tapmacro.editor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.List;

/**
 * "둘 다 누르기" 모드: 마커 그림은 터치를 받지 않는 화면 창 하나에 그대로 그리고,
 * 마커 자리에만 아무것도 그리지 않는 작은 투명 창을 둬서 그 자리 터치만 마커로 보낸다.
 * 나머지 화면은 아래 앱이 그대로 받는다.
 *
 * 창은 다시 쓰고(위치만 옮김), 점이 MAX개를 넘으면 기준점(선택한 마커, 없으면 화면 가운데)에
 * 가까운 MAX개에만 둔다. 놓는 데 걸린 시간은 성능 기록에 남긴다.
 */
final class TouchTargets {

    /** 이보다 많으면 작은 창 방식을 쓰지 않는다 */
    static final int MAX = 300;

    private final Context context;
    private final WindowManager wm;
    private final MarkerView markers;
    private final List<View> views = new ArrayList<>();
    private boolean shown;
    /** 한 번에 새로 띄우는 창 수. 창 하나 띄우는 데 수 ms가 걸려서, 수백 개를 한꺼번에 띄우면 화면이 1초 넘게 멈춘다. */
    static final int ADD_PER_PASS = 30;
    private boolean continuePosted;

    TouchTargets(Context context, WindowManager wm, MarkerView markers) {
        this.context = context;
        this.wm = wm;
        this.markers = markers;
    }

    /**
     * 지금 마커 위치에 맞춰 창을 놓는다.
     *
     * @return 너무 많아서 창을 두지 못한 점 수 (0이면 전부 둠)
     */
    int update() {
        long t0 = System.nanoTime();
        List<float[]> points = markers.touchPoints();
        int all = points.size();
        // 기준점에 가까운 순으로 둔다 (나눠서 띄울 때 가까운 마커부터 눌리게, MAX를 넘으면 가까운 MAX개만)
        points = nearest(points, markers.anchorPoint(), Math.min(all, MAX));
        shown = true;
        int size = Math.round(markers.touchRadius() * 2);
        int added = 0;
        for (int i = 0; i < points.size(); i++) {
            if (added >= ADD_PER_PASS && i >= views.size()) {
                // 나머지는 다음 화면 갱신 때 이어서 띄운다 (가까운 순이라 기준점 주변이 먼저 눌린다)
                postContinue();
                break;
            }
            float[] pt = points.get(i);
            View v = i < views.size() ? views.get(i) : create();
            WindowManager.LayoutParams p = (WindowManager.LayoutParams) v.getLayoutParams();
            if (p == null) p = params(size);
            int x = Math.round(pt[0]) - size / 2, y = Math.round(pt[1]) - size / 2;
            if (Overlays.isAdded(v)) {
                if (p.x != x || p.y != y || p.width != size) {
                    p.x = x;
                    p.y = y;
                    p.width = p.height = size;
                    wm.updateViewLayout(v, p);
                }
            } else {
                p.x = x;
                p.y = y;
                p.width = p.height = size;
                wm.addView(v, p);
                added++;
            }
        }
        // 남는 창은 치운다
        while (views.size() > points.size()) {
            View v = views.remove(views.size() - 1);
            Overlays.remove(wm, v);
        }
        com.tapmacro.PerfMonitor.get(context).recordTouchTargets(points.size(), (System.nanoTime() - t0) / 1e6);
        return all - points.size();
    }

    /** anchor에 가까운 순으로 max개 */
    static List<float[]> nearest(List<float[]> points, float[] anchor, int max) {
        List<float[]> sorted = new ArrayList<>(points);
        sorted.sort((a, b) -> Double.compare(
                Math.hypot(a[0] - anchor[0], a[1] - anchor[1]),
                Math.hypot(b[0] - anchor[0], b[1] - anchor[1])));
        return new ArrayList<>(sorted.subList(0, Math.min(max, sorted.size())));
    }

    private void postContinue() {
        if (continuePosted) return;
        continuePosted = true;
        markers.post(() -> {
            continuePosted = false;
            if (shown) update();
        });
    }

    void hide() {
        shown = false;
        for (View v : views) Overlays.remove(wm, v);
        views.clear();
    }

    boolean isShown() {
        return shown;
    }

    @SuppressLint("ClickableViewAccessibility")
    private View create() {
        View v = new View(context);
        // 터치를 받은 창은 손가락을 뗄 때까지 계속 받으므로, 창 밖으로 끌어도 마커가 따라간다
        v.setOnTouchListener((view, e) -> markers.handleTouch(e));
        views.add(v);
        return v;
    }

    private static WindowManager.LayoutParams params(int size) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= 30) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            p.setFitInsetsTypes(0);
        } else if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        return p;
    }
}
