package com.tapmacro;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;

import com.tapmacro.model.Macro;
import com.tapmacro.model.MacroJson;
import com.tapmacro.model.StepType;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 매크로를 앱 내부 저장소에 JSON으로 저장한다.
 * 편집 중에는 requestSave()를 부르면 마지막 수정 뒤 1.5초가 지났을 때 한 번만 저장한다.
 * 저장은 AtomicFile로 해서 쓰는 도중 앱이 죽어도 이전 파일이 깨지지 않는다.
 */
public final class MacroStore {

    public static final long AUTOSAVE_DELAY_MS = 1500;
    private static final String DIR = "macros";
    private static final String CURRENT = "current.json";

    private final Context context;
    private final DefaultsStore defaults;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Macro pendingSave;
    private final Runnable saveTask = this::flush;

    public MacroStore(Context context, DefaultsStore defaults) {
        this.context = context.getApplicationContext();
        this.defaults = defaults;
    }

    /** 저장된 매크로. 없거나 읽을 수 없으면 빈 매크로. */
    public Macro loadCurrent() {
        AtomicFile file = file(CURRENT);
        if (!file.getBaseFile().exists()) return new Macro();
        try (FileInputStream in = file.openRead()) {
            String json = new String(readAll(in), StandardCharsets.UTF_8);
            return MacroJson.fromJson(json, defaults.get(StepType.TAP));
        } catch (IOException | IllegalArgumentException e) {
            return new Macro();
        }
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
        try {
            write(CURRENT, MacroJson.toJson(m));
        } catch (IOException ignored) {
            // 다음 수정 때 다시 저장된다
        }
    }

    private void write(String name, String json) throws IOException {
        AtomicFile file = file(name);
        FileOutputStream out = file.startWrite();
        try {
            out.write(json.getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (IOException e) {
            file.failWrite(out);
            throw e;
        }
    }

    private AtomicFile file(String name) {
        File dir = new File(context.getFilesDir(), DIR);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new AtomicFile(new File(dir, name));
    }

    private static byte[] readAll(FileInputStream in) throws IOException {
        java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int n;
        while ((n = in.read(chunk)) > 0) buf.write(chunk, 0, n);
        return buf.toByteArray();
    }
}
