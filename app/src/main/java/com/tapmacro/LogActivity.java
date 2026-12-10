package com.tapmacro;

import android.net.Uri;
import android.os.Bundle;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 실행 로그 화면: 최근 로그 보기, 파일로 저장, 비우기. */
public class LogActivity extends AppCompatActivity {

    private TextView text;
    private ScrollView scroll;

    private final ActivityResultLauncher<String> saveLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("text/plain"), this::saveTo);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_log);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.menuSave) {
                String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
                saveLauncher.launch("tap-macro-log-" + stamp + ".txt");
                return true;
            }
            if (item.getItemId() == R.id.menuClear) {
                RunLog.INSTANCE.clear();
                render();
                return true;
            }
            return false;
        });
        text = findViewById(R.id.logText);
        scroll = findViewById(R.id.logScroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        String dump = RunLog.INSTANCE.dump();
        text.setText(dump.isEmpty() ? getString(R.string.log_empty) : dump);
        scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private void saveTo(Uri uri) {
        if (uri == null) return;
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IOException("열 수 없음");
            out.write(RunLog.INSTANCE.dump().getBytes(StandardCharsets.UTF_8));
            Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show();
        } catch (IOException e) {
            Toast.makeText(this, getString(R.string.export_failed, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }
}
