package com.tapmacro;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;

import androidx.annotation.Nullable;

import com.tapmacro.model.Macro;
import com.tapmacro.model.MacroJson;
import com.tapmacro.model.StepType;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 매크로를 앱 내부 저장소에 JSON으로 저장한다.
 *
 * - current.json: 지금 열린(편집 중인) 매크로. 편집기는 항상 이 파일을 읽고 쓴다.
 * - lib/&lt;id&gt;.json: "내 매크로" 목록에 저장된 매크로.
 * 지금 매크로가 목록의 매크로를 불러온 것이면(linkedId) 저장할 때 그 파일에도 같이 쓴다 (자동 저장).
 * 목록에 없는 새 매크로는 이름을 붙여 저장하기 전까지 current.json에만 있다.
 *
 * 편집 중에는 requestSave()를 부르면 마지막 수정 뒤 1.5초가 지났을 때 한 번만 저장한다.
 * 저장은 AtomicFile로 해서 쓰는 도중 앱이 죽어도 이전 파일이 깨지지 않는다.
 */
public final class MacroStore {

    public static final long AUTOSAVE_DELAY_MS = 1500;
    private static final String DIR = "macros";
    private static final String LIB = "lib";
    private static final String CURRENT = "current.json";
    private static final String META = "macro_meta";
    private static final String KEY_LINKED_ID = "linkedId";
    private static final String KEY_LINKED_NAME = "linkedName";
    /** 목록 하나에 둘 수 있는 최대 개수 (파일을 다 읽어 목록을 만들기 때문에 상한을 둔다) */
    public static final int MAX_ENTRIES = 500;

    /** 목록의 한 줄 */
    public static final class Entry {
        public final String id;
        public final String name;
        public final int stepCount;
        public final int loopCount;
        public final int timeLimitMin;
        public final long modified;

        Entry(String id, Macro m, long modified) {
            this.id = id;
            this.name = m.name;
            this.stepCount = m.steps.size();
            this.loopCount = m.run.loopCount;
            this.timeLimitMin = m.run.timeLimitMin;
            this.modified = modified;
        }
    }

    /**
     * 모든 MacroStore 인스턴스(편집기·첫 화면·목록 화면, 백그라운드 스레드 포함)의 파일 입출력을 한 줄로 세운다.
     * AtomicFile은 읽는 중에 다른 스레드가 쓰면 쓰던 내용이 사라질 수 있다.
     */
    private static final Object IO_LOCK = new Object();
    /** 목록 캐시: 파일 수정 시각·크기가 같으면 다시 파싱하지 않는다 (이름 확인마다 전부 읽지 않게) */
    private static final java.util.Map<String, Cached> CACHE = new java.util.HashMap<>();

    private static final class Cached {
        final long modified, length;
        final Entry entry;

        Cached(long modified, long length, Entry entry) {
            this.modified = modified;
            this.length = length;
            this.entry = entry;
        }
    }

    private final Context context;
    private final DefaultsStore defaults;
    private final SharedPreferences meta;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Macro pendingSave;
    private final Runnable saveTask = this::flush;

    public MacroStore(Context context, DefaultsStore defaults) {
        this.context = context.getApplicationContext();
        this.defaults = defaults;
        this.meta = this.context.getSharedPreferences(META, Context.MODE_PRIVATE);
    }

    // ---- 지금 매크로 ----

    /** 지금 매크로. 없거나 읽을 수 없으면 기본 설정을 가진 새 매크로. */
    public Macro loadCurrent() {
        Macro m = read(currentFile());
        return m != null ? m : blank();
    }

    /** 지금 매크로가 목록의 어느 매크로인지. 새 매크로면 null. */
    @Nullable
    public String linkedId() {
        String id = meta.getString(KEY_LINKED_ID, null);
        if (id != null && !libFile(id).getBaseFile().exists()) {
            unlink(); // 목록에서 지워졌다
            return null;
        }
        return id;
    }

    /** 지금 매크로를 마지막으로 고친 시각 (없으면 0) */
    public long currentModified() {
        return currentFile().getBaseFile().lastModified();
    }

    /** 이름 없이 남아 있는 새 매크로가 있는지 (앱 시작 때 물어볼지 정한다) */
    public boolean hasUnsavedDraft() {
        if (linkedId() != null) return false;
        Macro m = read(currentFile());
        return m != null && !m.steps.isEmpty();
    }

    /** 기본 설정 값을 가진 빈 매크로 */
    public Macro blank() {
        Macro m = new Macro();
        m.run = RunPrefs.load(context).toSettings();
        return m;
    }

    /** 지금 매크로를 새 매크로로 바꾼다 (목록 연결 끊음). */
    public Macro startNew() {
        cancelPending();
        Macro m = blank();
        unlink();
        writeQuietly(CURRENT, m);
        return m;
    }

    /** 목록의 매크로를 지금 매크로로 연다. 읽을 수 없으면 null. */
    @Nullable
    public Macro open(String id) {
        Macro m = read(libFile(id));
        if (m == null) return null;
        cancelPending();
        link(id, m.name);
        writeQuietly(CURRENT, m);
        return m;
    }

    /** 편집할 때마다 부른다. 마지막 호출 뒤 1.5초가 지나면 저장한다. */
    public void requestSave(Macro macro) {
        pendingSave = macro;
        handler.removeCallbacks(saveTask);
        handler.postDelayed(saveTask, AUTOSAVE_DELAY_MS);
    }

    /** 기다리지 않고 바로 저장 (화면을 떠날 때 등). */
    public void flush() {
        handler.removeCallbacks(saveTask);
        if (pendingSave == null) return;
        Macro m = pendingSave;
        pendingSave = null;
        saveCurrent(m);
    }

    /** 지금 매크로를 바로 쓴다. 목록과 연결돼 있으면 그 파일에도 쓴다. */
    public void saveCurrent(Macro m) {
        String id = linkedId();
        if (id != null) {
            // 이름은 목록 쪽이 기준 (편집 중에 첫 화면에서 이름을 바꿀 수 있다)
            m.name = meta.getString(KEY_LINKED_NAME, m.name);
            writeQuietly(LIB + "/" + id + ".json", m);
        }
        writeQuietly(CURRENT, m);
    }

    // ---- 내 매크로 목록 ----

    /** 최근 수정 순서 */
    public List<Entry> list() {
        List<Entry> out = new ArrayList<>();
        synchronized (IO_LOCK) {
            File[] files = libDir().listFiles((d, n) -> n.endsWith(".json"));
            if (files == null) return out;
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (File f : files) {
                String id = f.getName().substring(0, f.getName().length() - 5);
                seen.add(id);
                long mod = f.lastModified(), len = f.length();
                Cached c = CACHE.get(id);
                if (c == null || c.modified != mod || c.length != len) {
                    Macro m = read(new AtomicFile(f));
                    if (m == null) {
                        CACHE.remove(id);
                        continue;
                    }
                    c = new Cached(mod, len, new Entry(id, m, mod));
                    CACHE.put(id, c);
                }
                out.add(c.entry);
            }
            CACHE.keySet().retainAll(seen);
        }
        out.sort((a, b) -> Long.compare(b.modified, a.modified));
        return out;
    }

    private java.util.Set<String> names() {
        java.util.Set<String> s = new java.util.HashSet<>();
        for (Entry e : list()) s.add(e.name);
        return s;
    }

    /** 목록의 매크로 하나. 읽을 수 없으면 null. */
    @Nullable
    public Macro get(String id) {
        return read(libFile(id));
    }

    /** 같은 이름의 매크로 id. 없으면 null. */
    @Nullable
    public String findByName(String name) {
        for (Entry e : list()) {
            if (e.name.equals(name)) return e.id;
        }
        return null;
    }

    /** "매크로 1", "매크로 2"… 중 아직 없는 이름 */
    public String suggestName(String prefix) {
        java.util.Set<String> used = names();
        for (int n = 1; ; n++) {
            String name = prefix + " " + n;
            if (!used.contains(name)) return name;
        }
    }

    /** 이름 뒤에 (2), (3)…을 붙여 겹치지 않게 */
    public String uniqueName(String name) {
        java.util.Set<String> used = names();
        if (!used.contains(name)) return name;
        for (int n = 2; ; n++) {
            String candidate = name + " (" + n + ")";
            if (!used.contains(candidate)) return candidate;
        }
    }

    public boolean isFull() {
        File[] files;
        synchronized (IO_LOCK) {
            files = libDir().listFiles((d, n) -> n.endsWith(".json"));
        }
        return files != null && files.length >= MAX_ENTRIES;
    }

    /**
     * 지금 매크로를 이 이름으로 목록에 저장하고 연결한다.
     * overwriteId가 있으면 그 매크로를 덮어쓴다 (같은 이름이 있을 때).
     */
    public String saveCurrentAs(Macro m, String name, @Nullable String overwriteId) throws IOException {
        cancelPending();
        String id = overwriteId != null ? overwriteId : newId();
        m.name = name;
        write(LIB + "/" + id + ".json", m);
        link(id, name);
        writeQuietly(CURRENT, m);
        return id;
    }

    /** 목록에 새로 넣는다 (가져오기·복제). 지금 매크로는 그대로. */
    public String add(Macro m) throws IOException {
        String id = newId();
        write(LIB + "/" + id + ".json", m);
        return id;
    }

    /** 목록의 매크로를 통째로 바꾼다 (화면에 맞추기). 지금 열린 매크로면 그것도 바꾼다. */
    public void replace(String id, Macro m) throws IOException {
        write(LIB + "/" + id + ".json", m);
        if (id.equals(linkedId())) writeQuietly(CURRENT, m);
    }

    public void rename(String id, String name) throws IOException {
        Macro m = read(libFile(id));
        if (m == null) throw new IOException("읽을 수 없음");
        m.name = name;
        write(LIB + "/" + id + ".json", m);
        if (id.equals(linkedId())) {
            meta.edit().putString(KEY_LINKED_NAME, name).apply();
            Macro cur = read(currentFile());
            if (cur != null) {
                cur.name = name;
                writeQuietly(CURRENT, cur);
            }
        }
    }

    /** 지금 열린 매크로를 지우면 지금 매크로는 이름 없는 새 매크로로 남는다. */
    public void delete(String id) {
        if (id.equals(meta.getString(KEY_LINKED_ID, null))) unlink();
        synchronized (IO_LOCK) {
            libFile(id).delete();
            CACHE.remove(id);
        }
    }

    // ---- 내부 ----

    private void cancelPending() {
        handler.removeCallbacks(saveTask);
        pendingSave = null;
    }

    private void link(String id, String name) {
        meta.edit().putString(KEY_LINKED_ID, id).putString(KEY_LINKED_NAME, name).apply();
    }

    private void unlink() {
        meta.edit().remove(KEY_LINKED_ID).remove(KEY_LINKED_NAME).apply();
    }

    private static String newId() {
        return UUID.randomUUID().toString();
    }

    @Nullable
    private Macro read(AtomicFile file) {
        String json;
        synchronized (IO_LOCK) {
            if (!file.getBaseFile().exists()) return null;
            try (FileInputStream in = file.openRead()) {
                json = new String(readAll(in), StandardCharsets.UTF_8);
            } catch (IOException e) {
                return null;
            }
        }
        try {
            // 실행 설정이 없는 옛 파일은 지금 기본값(예전 실행 설정 값)으로 채운다
            return MacroJson.fromJson(json, defaults.get(StepType.TAP), RunPrefs.load(context).toSettings());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void writeQuietly(String name, Macro m) {
        try {
            write(name, m);
        } catch (IOException ignored) {
            // 다음 수정 때 다시 저장된다
        }
    }

    private void write(String name, Macro m) throws IOException {
        byte[] bytes = MacroJson.toJson(m).getBytes(StandardCharsets.UTF_8);
        synchronized (IO_LOCK) {
            AtomicFile file = file(name);
            FileOutputStream out = file.startWrite();
            try {
                out.write(bytes);
                file.finishWrite(out);
            } catch (IOException e) {
                file.failWrite(out);
                throw e;
            }
        }
    }

    private AtomicFile currentFile() {
        return file(CURRENT);
    }

    private AtomicFile libFile(String id) {
        // id는 우리가 만든 UUID뿐. 경로 문자가 섞이면 쓰지 않는다.
        if (!id.matches("[0-9a-fA-F-]{36}")) throw new IllegalArgumentException("잘못된 id");
        return file(LIB + "/" + id + ".json");
    }

    private File libDir() {
        File dir = new File(new File(context.getFilesDir(), DIR), LIB);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }

    private AtomicFile file(String name) {
        File f = new File(new File(context.getFilesDir(), DIR), name);
        //noinspection ResultOfMethodCallIgnored
        f.getParentFile().mkdirs();
        return new AtomicFile(f);
    }

    private static byte[] readAll(FileInputStream in) throws IOException {
        java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int n;
        while ((n = in.read(chunk)) > 0) buf.write(chunk, 0, n);
        return buf.toByteArray();
    }
}
