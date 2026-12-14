package com.tapmacro;

import android.app.Activity;
import android.content.Intent;

import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * 아래쪽 탭 (홈 / 내 매크로 / 설정). 탭마다 화면(Activity) 하나.
 * 화면 쌓임은 항상 [홈] 또는 [홈, 다른 탭] 하나: 다른 탭끼리 옮길 때는 지금 탭을 닫고,
 * 홈으로 갈 때도 지금 탭을 닫는다. 그래서 뒤로 가기는 다른 탭에서 홈으로, 홈에서 앱 밖으로.
 * 탭을 옮길 때 화면 전환 움직임은 없앤다.
 */
final class Tabs {

    private Tabs() {
    }

    static void attach(Activity a, int selectedId) {
        BottomNavigationView nav = a.findViewById(R.id.bottomNav);
        nav.setSelectedItemId(selectedId);
        nav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == selectedId) return true;
            go(a, selectedId, id);
            return false; // 이 화면의 탭 표시는 그대로 (다른 화면이 뜬다)
        });
        nav.setOnItemReselectedListener(item -> { });
    }

    /** 빠르게 두 번 눌러 같은 화면이 두 개 쌓이지 않게 */
    private static long lastGo;

    private static void go(Activity from, int fromId, int toId) {
        long now = android.os.SystemClock.uptimeMillis();
        if (from.isFinishing() || now - lastGo < 500) return;
        lastGo = now;
        if (toId == R.id.tabHome) {
            from.finish();
        } else {
            Class<?> target = toId == R.id.tabLibrary ? LibraryActivity.class : SettingsActivity.class;
            from.startActivity(new Intent(from, target).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            if (fromId != R.id.tabHome) from.finish();
        }
        from.overridePendingTransition(0, 0);
    }
}
