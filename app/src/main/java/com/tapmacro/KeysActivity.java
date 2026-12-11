package com.tapmacro;

import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Map;

/**
 * 실행 중 키 설정. 키마다 정지 / 일시정지·이어하기 / 쓰지 않음을 고르고,
 * "키 추가"를 누른 뒤 리모컨·이어폰 버튼 등을 누르면 그 키가 등록된다.
 * 실행 중이 아닐 때는 키를 가로채지 않으므로, 이 화면에서 누른 키는 여기로 그대로 들어온다.
 */
public class KeysActivity extends AppCompatActivity {

    private KeyBindings bindings;
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_keys);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        list = findViewById(R.id.keysList);
        bindings = KeyBindings.load(this);
        findViewById(R.id.btnAddKey).setOnClickListener(v -> captureKey());
        render();
    }

    private void render() {
        list.removeAllViews();
        for (Map.Entry<Integer, KeyBindings.Action> e : new ArrayList<>(bindings.map.entrySet())) {
            list.addView(row(e.getKey(), e.getValue()));
        }
    }

    private View row(int keyCode, KeyBindings.Action action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        TextView name = new TextView(this);
        name.setText(KeyBindings.label(this, keyCode));
        name.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
        name.setMaxLines(1);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        MaterialButton pick = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        pick.setText(actionName(action));
        pick.setMaxLines(1);
        pick.setOnClickListener(v -> showActions(v, keyCode));
        row.addView(pick);
        return row;
    }

    private void showActions(View anchor, int keyCode) {
        PopupMenu menu = new PopupMenu(this, anchor, Gravity.END);
        menu.getMenu().add(0, 1, 0, R.string.key_action_stop);
        menu.getMenu().add(0, 2, 0, R.string.key_action_pause);
        menu.getMenu().add(0, 3, 0, R.string.key_action_none);
        menu.getMenu().add(0, 4, 0, R.string.key_remove);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: bindings.map.put(keyCode, KeyBindings.Action.STOP); break;
                case 2: bindings.map.put(keyCode, KeyBindings.Action.PAUSE); break;
                case 3: bindings.map.put(keyCode, KeyBindings.Action.NONE); break;
                case 4: bindings.map.remove(keyCode); break;
                default: return false;
            }
            bindings.save(this);
            render();
            return true;
        });
        menu.show();
    }

    /** 다음에 누르는 키를 등록 (뒤로 가기는 취소) */
    private void captureKey() {
        AlertDialog d = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.keys_add)
                .setMessage(R.string.keys_press)
                .setNegativeButton(R.string.cancel, null)
                .create();
        d.setOnKeyListener((dialog, code, event) -> {
            if (code == KeyEvent.KEYCODE_BACK) return false; // 취소
            if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (KeyBindings.isReserved(code)) {
                Toast.makeText(this, R.string.keys_reserved, Toast.LENGTH_SHORT).show();
                return true;
            }
            if (!bindings.map.containsKey(code)) bindings.map.put(code, KeyBindings.Action.STOP);
            bindings.save(this);
            render();
            Toast.makeText(this, getString(R.string.keys_added, KeyBindings.label(this, code)), Toast.LENGTH_SHORT).show();
            dialog.dismiss();
            return true;
        });
        d.show();
    }

    private int actionName(KeyBindings.Action a) {
        return a == KeyBindings.Action.STOP ? R.string.key_action_stop
                : a == KeyBindings.Action.PAUSE ? R.string.key_action_pause : R.string.key_action_none;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
