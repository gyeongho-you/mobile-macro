package com.tapmacro;

import android.app.Dialog;
import android.content.Context;
import android.text.InputFilter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.tapmacro.model.Macro;

import java.io.IOException;
import java.util.function.Consumer;

/**
 * 매크로 이름 입력·확인 창. 첫 화면(Activity)과 편집 툴바(접근성 오버레이) 양쪽에서 쓴다.
 * overlay=true면 창 종류를 접근성 오버레이로 바꿔 다른 앱 위에 띄운다.
 */
public final class MacroDialogs {

    public static final int NAME_MAX = 40;

    private MacroDialogs() {
    }

    /** 이름 입력 창. 빈 이름이면 확인 버튼이 눌리지 않는다. */
    public static void askName(Context c, boolean overlay, int titleRes, String initial,
                               @Nullable String message, int okRes, Consumer<String> ok) {
        View content = LayoutInflater.from(c).inflate(R.layout.dialog_name, null);
        TextInputLayout field = content.findViewById(R.id.fName);
        TextView msg = content.findViewById(R.id.txtMessage);
        EditText edit = field.getEditText();
        edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(NAME_MAX)});
        edit.setText(initial);
        edit.selectAll();
        if (message != null) msg.setText(message);
        else msg.setVisibility(View.GONE);

        AlertDialog d = new MaterialAlertDialogBuilder(c)
                .setTitle(titleRes)
                .setView(content)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(okRes, null)
                .create();
        d.setOnShowListener(x -> {
            Button b = d.getButton(Dialog.BUTTON_POSITIVE);
            b.setOnClickListener(v -> {
                String name = String.valueOf(edit.getText()).trim();
                if (name.isEmpty()) {
                    field.setError(c.getString(R.string.name_empty));
                    return;
                }
                d.dismiss();
                ok.accept(name);
            });
            edit.requestFocus();
        });
        show(d, overlay, true);
    }

    /** 예/아니요 확인 */
    public static void confirm(Context c, boolean overlay, String title, String message,
                               int okRes, Runnable ok) {
        AlertDialog d = new MaterialAlertDialogBuilder(c)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(okRes, (x, w) -> ok.run())
                .create();
        show(d, overlay, false);
    }

    /**
     * 버튼 세 개 이상인 확인 창. 버튼 글자가 줄바꿈되지 않게 세로로 쌓는다 (주 행동이 맨 위).
     * labels[i]를 누르면 actions[i]를 실행하고 닫는다.
     */
    public static Dialog stacked(Context c, String title, String message, String[] labels,
                                 Runnable[] actions, boolean cancelable) {
        return stacked(c, title, message, labels, actions, cancelable, false, null);
    }

    /** overlay면 다른 앱 위(접근성 창)로 띄운다. 바깥을 눌러 닫으면 onCancel. */
    public static Dialog stacked(Context c, String title, String message, String[] labels,
                                 Runnable[] actions, boolean cancelable, boolean overlay, Runnable onCancel) {
        View content = LayoutInflater.from(c).inflate(R.layout.dialog_stacked, null);
        ((TextView) content.findViewById(R.id.txtMessage)).setText(message);
        LinearLayout box = content.findViewById(R.id.buttons);
        AlertDialog d = new MaterialAlertDialogBuilder(c)
                .setTitle(title)
                .setView(content)
                .setCancelable(cancelable)
                .create();
        int[] styles = {R.layout.dialog_button_primary, R.layout.dialog_button_tonal, R.layout.dialog_button_text};
        for (int i = 0; i < labels.length; i++) {
            Button b = (Button) LayoutInflater.from(c).inflate(styles[Math.min(i, styles.length - 1)], box, false);
            b.setText(labels[i]);
            Runnable a = actions[i];
            b.setOnClickListener(v -> {
                d.dismiss();
                if (a != null) a.run();
            });
            box.addView(b);
        }
        if (onCancel != null) d.setOnCancelListener(x -> onCancel.run());
        show(d, overlay, false);
        return d;
    }

    /**
     * 지금 매크로(macro)를 이름을 붙여 목록에 저장한다. 같은 이름이 있으면 덮어쓸지 묻는다.
     * 저장되면 done에 이름을 넘긴다.
     */
    public static void saveAs(Context c, boolean overlay, MacroStore store, Macro macro,
                              @Nullable String initial, Consumer<String> done) {
        String suggestion = initial != null && !initial.isEmpty()
                ? initial : store.suggestName(c.getString(R.string.macro_name_prefix));
        String info = c.getString(R.string.save_dialog_info, macro.steps.size());
        askName(c, overlay, R.string.save_dialog_title, suggestion, info, R.string.save, name -> {
            String existing = store.findByName(name);
            if (existing == null && store.isFull()) {
                // 목록이 꽉 찼어도 같은 이름에 덮어쓰기는 된다 (개수가 늘지 않음)
                Toast.makeText(c, c.getString(R.string.library_full, MacroStore.MAX_ENTRIES), Toast.LENGTH_LONG).show();
                return;
            }
            if (existing != null && !existing.equals(store.linkedId())) {
                confirm(c, overlay, c.getString(R.string.overwrite_title),
                        c.getString(R.string.overwrite_msg, name), R.string.overwrite,
                        () -> doSave(c, store, macro, name, existing, done));
            } else {
                doSave(c, store, macro, name, existing, done);
            }
        });
    }

    /**
     * 다른 매크로로 바꾸기 전에: 실행 중이면 막고, 저장 안 한 단계가 있으면 버릴지 묻고, 편집기를 닫는다.
     */
    public static void beforeSwitch(Context c, MacroStore store, Runnable proceed) {
        MacroService s = MacroService.get();
        if (s != null && s.getRunState() != com.tapmacro.engine.MacroRunner.State.IDLE) {
            Toast.makeText(c, R.string.busy_running, Toast.LENGTH_LONG).show();
            return;
        }
        if (s != null) s.flushEditor();
        Runnable go = () -> {
            MacroService svc = MacroService.get();
            // 확인 창이 떠 있는 동안 툴바에서 실행했을 수 있다
            if (svc != null && svc.getRunState() != com.tapmacro.engine.MacroRunner.State.IDLE) {
                Toast.makeText(c, R.string.busy_running, Toast.LENGTH_LONG).show();
                return;
            }
            if (svc != null) svc.closeEditor(); // 편집기가 옛 매크로로 덮어쓰지 않게
            proceed.run();
        };
        if (store.hasUnsavedDraft()) {
            int steps = store.loadCurrent().steps.size();
            confirm(c, false, c.getString(R.string.discard_title),
                    c.getString(R.string.discard_msg, steps), R.string.discard_ok, go);
        } else {
            go.run();
        }
    }

    private static void doSave(Context c, MacroStore store, Macro macro, String name,
                               @Nullable String overwriteId, Consumer<String> done) {
        try {
            store.saveCurrentAs(macro, name, overwriteId);
            Toast.makeText(c, c.getString(R.string.saved_as, name), Toast.LENGTH_SHORT).show();
            done.accept(name);
        } catch (IOException e) {
            Toast.makeText(c, c.getString(R.string.export_failed, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private static void show(AlertDialog d, boolean overlay, boolean keyboard) {
        if (overlay && d.getWindow() != null) {
            d.getWindow().setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
        }
        if (keyboard && d.getWindow() != null) {
            d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        d.show();
    }
}
