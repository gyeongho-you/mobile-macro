package com.tapmacro;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;

/** 기기에 없을 수도 있는 설정·파일 화면을 열 때 튕기지 않게 한다. */
public final class SafeStart {
    private SafeStart() {
    }

    /** 앞에서부터 열리는 화면을 연다. 하나도 없으면 안내만 띄운다. */
    public static boolean open(Context c, Intent... intents) {
        for (Intent i : intents) {
            try {
                c.startActivity(i);
                return true;
            } catch (ActivityNotFoundException | SecurityException ignored) {
                // 다음 화면을 시도
            }
        }
        Toast.makeText(c, R.string.err_no_screen, Toast.LENGTH_LONG).show();
        return false;
    }

    /** 파일 고르기·저장 화면 (문서 앱이 없는 기기도 있다) */
    public static <I> void launch(Context c, ActivityResultLauncher<I> launcher, I input) {
        try {
            launcher.launch(input);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(c, R.string.err_no_screen, Toast.LENGTH_LONG).show();
        }
    }
}
