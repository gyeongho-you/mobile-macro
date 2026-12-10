package com.tapmacro.editor;

import android.content.Context;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.widget.FrameLayout;

/** 오버레이 패널의 바깥 틀. 뒤로 가기 키를 받아 패널을 닫는다. */
public class PanelFrame extends FrameLayout {

    private Runnable onBack;
    private final WindowManager wm;
    private float restingAlpha = 1f;

    public PanelFrame(Context context) {
        super(context);
        setFocusableInTouchMode(true);
        wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    }

    /** 손을 대지 않을 때의 창 투명도 (뒤의 화면이 비쳐 보이게) */
    public void setRestingAlpha(float alpha) {
        restingAlpha = alpha;
        if (getLayoutParams() instanceof WindowManager.LayoutParams) {
            ((WindowManager.LayoutParams) getLayoutParams()).alpha = alpha;
        }
        Overlays.setWindowAlpha(wm, this, alpha);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        // 누르는 동안은 읽기 쉽게 진하게
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) Overlays.setWindowAlpha(wm, this, 1f);
        else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            Overlays.setWindowAlpha(wm, this, restingAlpha);
        }
        return super.dispatchTouchEvent(e);
    }

    public void setOnBack(Runnable onBack) {
        this.onBack = onBack;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && onBack != null) {
            Overlays.setWindowAlpha(wm, this, restingAlpha);
            if (event.getAction() == KeyEvent.ACTION_UP) onBack.run();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
}
