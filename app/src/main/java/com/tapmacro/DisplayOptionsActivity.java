package com.tapmacro;

import android.os.Bundle;
import android.view.View;
import android.widget.ScrollView;

import androidx.appcompat.app.AppCompatActivity;

import com.tapmacro.editor.DisplayPanel;
import com.tapmacro.editor.OverlayPrefs;

/** 표시 옵션 (앱 설정 탭). 편집 툴바 ⋯의 "표시 옵션 (빠른 조절)"과 같은 내용. 나갈 때 떠 있는 툴바에 반영한다. */
public class DisplayOptionsActivity extends AppCompatActivity {

    private OverlayPrefs prefs;
    private Runnable refill;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = OverlayPrefs.load(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        View content = getLayoutInflater().inflate(R.layout.panel_display, scroll, false);
        content.setBackground(null);
        content.setElevation(0);
        scroll.addView(content);
        setContentView(scroll);
        refill = DisplayPanel.bind(this, content, prefs, () -> { }, this::finish);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 이 화면이 뒤에 있는 동안 편집 툴바에서 바꾼 값을 다시 읽는다 (나갈 때 옛 값으로 덮지 않게)
        prefs.copyFrom(OverlayPrefs.load(this));
        refill.run();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // 표시 옵션 칸만 쓴다: 이 화면이 열린 동안 편집 툴바에서 바꾼 터치 모드 등을 덮지 않게
        prefs.saveDisplay(this);
        BarSizeSection.notifyService();
    }
}
