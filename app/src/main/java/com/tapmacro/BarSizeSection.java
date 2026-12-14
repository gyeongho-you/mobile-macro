package com.tapmacro;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.google.android.material.slider.Slider;
import com.tapmacro.editor.OverlayBar;
import com.tapmacro.editor.OverlayPrefs;

import java.util.function.ObjIntConsumer;

/** 꾸미기 화면 위쪽: 막대 두께 5단계와 예시. 예시는 실제 막대와 같은 코드로 그린다. */
final class BarSizeSection {

    private static final int[] NAMES = {R.string.bar_size_xs, R.string.bar_size_s, R.string.bar_size_m,
            R.string.bar_size_l, R.string.bar_size_xl};

    private final Activity activity;
    private final TextView label;
    private final FrameLayout box;
    private final ObjIntConsumer<OverlayBar> fill;
    private int level;

    /**
     * @param fill 새 막대(두께는 이미 맞춰 둠)에 예시 내용을 채운다. 둘째 값은 두께 단계
     */
    BarSizeSection(Activity a, View section, int startLevel, int hintRes, ObjIntConsumer<OverlayBar> fill) {
        activity = a;
        this.fill = fill;
        label = section.findViewById(R.id.txtBarSize);
        box = section.findViewById(R.id.exampleBox);
        ((TextView) section.findViewById(R.id.txtExampleHint)).setText(hintRes);
        Slider slider = section.findViewById(R.id.sliderBarSize);
        level = Math.max(0, Math.min(NAMES.length - 1, startLevel));
        slider.setValue(level);
        slider.addOnChangeListener((s, value, fromUser) -> {
            level = Math.round(value);
            refresh();
        });
        refresh();
    }

    int level() {
        return level;
    }

    /** 두께 글자와 예시를 다시 그린다 */
    void refresh() {
        label.setText(activity.getString(R.string.bar_size_label, activity.getString(NAMES[level]),
                OverlayPrefs.barSizeDp(level)));
        box.removeAllViews();
        OverlayBar bar = new OverlayBar(activity, (WindowManager) activity.getSystemService(Activity.WINDOW_SERVICE), 0, 0);
        bar.setButtonSizeDp(OverlayPrefs.barSizeDp(level));
        bar.setTextSizeSp(OverlayPrefs.barTextSp(level));
        fill.accept(bar, level);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        box.addView(bar.view, lp);
    }

    /** 바꾼 막대 설정을 떠 있는 툴바·실행 막대에 바로 반영 */
    static void notifyService() {
        MacroService s = MacroService.get();
        if (s != null) s.reloadOverlayPrefs();
    }
}
