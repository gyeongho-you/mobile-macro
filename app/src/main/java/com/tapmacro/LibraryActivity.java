package com.tapmacro;

import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.tapmacro.model.Macro;
import com.tapmacro.model.MacroJson;
import com.tapmacro.model.MacroScaler;
import com.tapmacro.model.StepType;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 내 매크로 목록. 줄을 누르면 불러오기, 줄 오른쪽 위 ⋮: 불러오기·복제·이름 바꾸기·내보내기·삭제.
 * 맨 위 "가져오기"는 .json 파일을 목록에 새 매크로로 추가한다 (지금 매크로는 그대로).
 * 파일 읽기·파싱은 메인 스레드를 막지 않게 따로 돌린다.
 */
public class LibraryActivity extends AppCompatActivity {

    private MacroStore store;
    /** 화면이 회전·종료돼도 진행 중인 가져오기가 끝까지 가고, 결과는 지금 보이는 목록 화면에 알린다 */
    private static final ExecutorService io = Executors.newSingleThreadExecutor();
    private static java.lang.ref.WeakReference<LibraryActivity> visible = new java.lang.ref.WeakReference<>(null);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Adapter adapter = new Adapter();
    private TextView empty;
    private String currentId;
    /** 내보낼 매크로 id (파일 고르는 창이 끝나면 씀) */
    private String exportId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_library);
        store = new MacroStore(this, new DefaultsStore(this));
        if (savedInstanceState != null) exportId = savedInstanceState.getString("exportId");

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.menuHelp) {
                startActivity(new android.content.Intent(this, HelpActivity.class));
                return true;
            }
            return false;
        });
        findViewById(R.id.btnImport).setOnClickListener(v ->
                SafeStart.launch(this, importLauncher, new String[]{"application/json", "text/plain", "application/octet-stream"}));
        Tabs.attach(this, R.id.tabLibrary);

        RecyclerView list = findViewById(R.id.list);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);
        empty = findViewById(R.id.txtEmpty);

        findViewById(R.id.btnNew).setOnClickListener(v -> MacroDialogs.beforeSwitch(this, store, () -> {
            cancelHomeRun();
            store.startNew();
            finish();
        }));
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = new java.lang.ref.WeakReference<>(this);
        reload();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (visible.get() == this) visible.clear();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("exportId", exportId);
    }


    private void reload() {
        MacroService s = MacroService.get();
        if (s != null) s.flushEditor();
        io.execute(() -> {
            List<MacroStore.Entry> entries = store.list();
            String linked = store.linkedId();
            main.post(() -> {
                if (isDestroyed()) return;
                currentId = linked;
                adapter.set(entries);
                empty.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
            });
        });
    }

    // ---- 동작 ----

    private void open(MacroStore.Entry e) {
        if (e.id.equals(currentId)) {
            finish();
            return;
        }
        MacroDialogs.beforeSwitch(this, store, () -> {
            cancelHomeRun();
            Macro m = store.open(e.id);
            if (m == null) {
                Toast.makeText(this, getString(R.string.import_failed, e.name), Toast.LENGTH_LONG).show();
                reload();
                return;
            }
            Toast.makeText(this, getString(R.string.library_opened, m.name), Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    /** 첫 화면 ▶ 실행을 누르고 3초 안에 다른 매크로를 열면 그 실행은 취소 */
    private static void cancelHomeRun() {
        MacroService s = MacroService.get();
        if (s != null) s.cancelHomeRun();
    }

    private void duplicate(MacroStore.Entry e) {
        if (store.isFull()) {
            Toast.makeText(this, getString(R.string.library_full, MacroStore.MAX_ENTRIES), Toast.LENGTH_LONG).show();
            return;
        }
        Macro m = store.get(e.id);
        if (m == null) return;
        m.name = store.uniqueName(getString(R.string.copy_name, e.name));
        try {
            store.add(m);
        } catch (IOException ex) {
            Toast.makeText(this, getString(R.string.export_failed, ex.getMessage()), Toast.LENGTH_LONG).show();
        }
        reload();
    }

    private void rename(MacroStore.Entry e) {
        MacroDialogs.askName(this, false, R.string.rename_title, e.name, null, R.string.save, name -> {
            String other = store.findByName(name);
            Runnable go = () -> {
                try {
                    store.rename(e.id, name);
                } catch (IOException ex) {
                    Toast.makeText(this, getString(R.string.export_failed, ex.getMessage()), Toast.LENGTH_LONG).show();
                }
                reload();
            };
            if (other != null && !other.equals(e.id)) {
                MacroDialogs.confirm(this, false, getString(R.string.overwrite_title),
                        getString(R.string.overwrite_msg, name), R.string.overwrite, () -> {
                            store.delete(other);
                            go.run();
                        });
            } else {
                go.run();
            }
        });
    }

    private void delete(MacroStore.Entry e) {
        MacroDialogs.confirm(this, false, getString(R.string.delete_title),
                getString(R.string.delete_msg, e.name), R.string.delete, () -> {
                    store.delete(e.id);
                    Toast.makeText(this, R.string.deleted_macro, Toast.LENGTH_SHORT).show();
                    reload();
                });
    }

    // ---- 가져오기·내보내기 ----

    private final ActivityResultLauncher<String[]> importLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::importFrom);
    private final ActivityResultLauncher<String> exportLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/json"), this::exportTo);

    private void importFrom(Uri uri) {
        if (uri == null) return;
        if (store.isFull()) {
            Toast.makeText(this, getString(R.string.library_full, MacroStore.MAX_ENTRIES), Toast.LENGTH_LONG).show();
            return;
        }
        String fileName = MacroFiles.baseName(displayName(uri));
        DefaultsStore defaults = new DefaultsStore(this);
        android.content.Context app = getApplicationContext();
        MacroStore bgStore = new MacroStore(app, defaults);
        String fallbackName = getString(R.string.imported_name);
        com.tapmacro.model.RunSettings runDefaults = RunPrefs.load(app).toSettings();
        io.execute(() -> {
            String error = null;
            Macro macro = null;
            try {
                String json = MacroFiles.readText(app, uri);
                macro = MacroJson.fromJson(json, defaults.get(StepType.TAP), runDefaults);
                MacroJson.stripLearning(macro); // 예전 버전이 내보낸 파일의 학습 데이터도 버림
                String name = !macro.name.trim().isEmpty() ? macro.name.trim()
                        : !fileName.isEmpty() ? fileName : fallbackName;
                if (name.length() > MacroDialogs.NAME_MAX) name = name.substring(0, MacroDialogs.NAME_MAX);
                macro.name = name;
            } catch (IOException | RuntimeException e) {
                // 권한이 사라진 문서·오프라인 클라우드 파일 등은 SecurityException 같은 것도 낸다 (잡지 않으면 서비스까지 죽음)
                error = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            }
            String err = error;
            Macro parsed = macro;
            new Handler(Looper.getMainLooper()).post(() -> {
                if (err != null) {
                    Toast.makeText(app, app.getString(R.string.import_failed, err), Toast.LENGTH_LONG).show();
                    return;
                }
                LibraryActivity a = visible.get();
                ScreenInfo screen = ScreenInfo.of(app);
                if (a != null && !a.isDestroyed() && MacroScaler.differs(parsed, screen.width, screen.height)) {
                    // 다른 해상도에서 만든 매크로: 맞출지 묻는다 (원할 때만)
                    a.askFit(parsed, () -> addImported(app, bgStore, parsed));
                } else {
                    addImported(app, bgStore, parsed);
                }
            });
        });
    }

    private void addImported(android.content.Context app, MacroStore bgStore, Macro macro) {
        io.execute(() -> {
            String error = null;
            try {
                macro.name = bgStore.uniqueName(macro.name);
                bgStore.add(macro);
            } catch (IOException e) {
                error = e.getMessage();
            }
            String err = error;
            new Handler(Looper.getMainLooper()).post(() -> {
                if (err != null) {
                    Toast.makeText(app, app.getString(R.string.import_failed, err), Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(app, app.getString(R.string.import_added, macro.name, macro.steps.size()),
                            Toast.LENGTH_SHORT).show();
                    LibraryActivity a = visible.get();
                    if (a != null && !a.isDestroyed()) a.reload();
                }
            });
        });
    }

    /**
     * 만든 화면과 이 화면 크기가 다를 때 좌표를 맞출지 묻는다. 맞추기를 고르면 좌표를 바꾼 뒤 then,
     * 그대로를 고르면 바꾸지 않고 then. 창을 그냥 닫으면 아무것도 안 한다.
     */
    void askFit(Macro m, Runnable then) {
        ScreenInfo screen = ScreenInfo.of(this);
        int[] t = MacroScaler.target(m, screen.width, screen.height);
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.fit_title)
                .setMessage(getString(R.string.fit_message, m.screenWidth, m.screenHeight, t[0], t[1]))
                .setPositiveButton(R.string.fit_yes, (d, w) -> {
                    MacroScaler.fit(m, screen.width, screen.height);
                    MacroScaler.dropLearning(m);
                    then.run();
                })
                .setNegativeButton(R.string.fit_no, (d, w) -> then.run())
                .show();
    }

    /** 목록에서 고른 매크로를 이 화면에 맞춘다 */
    private void fitToScreen(MacroStore.Entry e) {
        if (e.id.equals(store.linkedId())) {
            MacroService s = MacroService.get();
            if (s != null && s.isEditorOpen()) {
                Toast.makeText(this, R.string.fit_close_editor, Toast.LENGTH_LONG).show();
                return;
            }
        }
        Macro m = store.get(e.id);
        if (m == null) return;
        askFit(m, () -> {
            try {
                store.replace(e.id, m);
                Toast.makeText(this, R.string.fit_done, Toast.LENGTH_SHORT).show();
                reload();
            } catch (IOException ex) {
                Toast.makeText(this, getString(R.string.import_failed, ex.getMessage()), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void export(MacroStore.Entry e) {
        exportId = e.id;
        SafeStart.launch(this, exportLauncher, MacroFiles.fileName(e.name));
    }

    private void exportTo(Uri uri) {
        String id = exportId;
        exportId = null;
        if (uri == null || id == null) return;
        Macro m = store.get(id);
        try {
            if (m == null) throw new IOException("읽을 수 없음");
            MacroFiles.write(this, uri, m);
            Toast.makeText(this, R.string.export_done, Toast.LENGTH_SHORT).show();
        } catch (IOException | RuntimeException e) {
            Toast.makeText(this, getString(R.string.export_failed, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private String displayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (RuntimeException ignored) {
            // 이름을 못 얻으면 기본 이름
        }
        return "";
    }

    // ---- 목록 ----

    private String detail(MacroStore.Entry e) {
        StringBuilder b = new StringBuilder(getString(R.string.library_steps, e.stepCount));
        if (e.loopCount == 0) b.append(" · ").append(getString(R.string.library_loop_inf));
        else if (e.loopCount > 1) b.append(" · ").append(getString(R.string.library_loop_n, e.loopCount));
        if (e.timeLimitMin > 0) b.append(" · ").append(getString(R.string.library_limit, e.timeLimitMin));
        b.append(" · ").append(MacroFiles.when(this, e.modified));
        if (e.id.equals(currentId)) b.append(" · ").append(getString(R.string.library_current));
        return b.toString();
    }

    private void showMenu(View anchor, MacroStore.Entry e) {
        PopupMenu menu = new PopupMenu(this, anchor, Gravity.END);
        Menu m = menu.getMenu();
        // 순서: 불러오기 · 이름 바꾸기 · 복제 · 내보내기 · (다른 해상도면) 화면에 맞추기 · 삭제
        m.add(0, 1, 0, R.string.menu_open);
        m.add(0, 3, 0, R.string.menu_rename);
        m.add(0, 2, 0, R.string.menu_duplicate);
        m.add(0, 4, 0, R.string.menu_export);
        Macro full = store.get(e.id);
        ScreenInfo screen = ScreenInfo.of(this);
        if (full != null && MacroScaler.differs(full, screen.width, screen.height)) {
            m.add(0, 6, 0, R.string.menu_fit);
        }
        m.add(0, 5, 0, R.string.menu_delete);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 6: fitToScreen(e); break;
                case 1: open(e); break;
                case 2: duplicate(e); break;
                case 3: rename(e); break;
                case 4: export(e); break;
                case 5: delete(e); break;
            }
            return true;
        });
        menu.show();
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        private final List<MacroStore.Entry> items = new ArrayList<>();

        void set(List<MacroStore.Entry> entries) {
            items.clear();
            items.addAll(entries);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_macro_row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            MacroStore.Entry e = items.get(position);
            h.name.setText(e.name);
            h.avatar.setText(e.name.isEmpty() ? "?" : e.name.substring(0, e.name.offsetByCodePoints(0, 1)));
            h.detail.setText(detail(e));
            h.itemView.setOnClickListener(v -> open(e));
            h.more.setOnClickListener(v -> showMenu(v, e));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final TextView avatar, name, detail;
        final View more;

        Holder(View v) {
            super(v);
            avatar = v.findViewById(R.id.avatar);
            name = v.findViewById(R.id.name);
            detail = v.findViewById(R.id.detail);
            more = v.findViewById(R.id.more);
        }
    }
}
