package com.tapmacro.editor;

import android.content.Context;
import android.view.KeyEvent;
import android.widget.FrameLayout;

/** 오버레이 패널의 바깥 틀. 뒤로 가기 키를 받아 패널을 닫는다. */
public class PanelFrame extends FrameLayout {

    private Runnable onBack;

    public PanelFrame(Context context) {
        super(context);
        setFocusableInTouchMode(true);
    }

    public void setOnBack(Runnable onBack) {
        this.onBack = onBack;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && onBack != null) {
            if (event.getAction() == KeyEvent.ACTION_UP) onBack.run();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
}
