package com.tapmacro.model;

/**
 * 다른 해상도의 폰에서 만든 매크로를 이 화면에 맞춘다 (사용자가 원할 때만).
 * 좌표를 가로·세로 비율대로 늘리거나 줄인다. 위치 랜덤 반경은 두 비율의 평균만큼.
 * 매크로가 가로 화면용이면 이 폰도 가로로 놓았을 때의 크기로 맞춘다.
 * 화면 비율(예: 20:9와 16:9)이 다르면 앱마다 화면 배치가 달라 조금 어긋날 수 있다.
 */
public final class MacroScaler {

    private MacroScaler() {
    }

    /** 매크로 방향에 맞춘 이 화면 크기 {w, h} */
    public static int[] target(Macro m, int screenW, int screenH) {
        boolean macroLandscape = m.screenWidth > m.screenHeight;
        boolean screenLandscape = screenW > screenH;
        return macroLandscape == screenLandscape ? new int[]{screenW, screenH} : new int[]{screenH, screenW};
    }

    /** 만든 화면 크기를 알고, 이 화면과 다르면 true */
    public static boolean differs(Macro m, int screenW, int screenH) {
        if (m.screenWidth <= 0 || m.screenHeight <= 0) return false;
        int[] t = target(m, screenW, screenH);
        return t[0] != m.screenWidth || t[1] != m.screenHeight;
    }

    /** 좌표를 이 화면에 맞춘다. 만든 화면 크기를 모르면 아무것도 안 한다. */
    /**
     * 화면에 맞춘 뒤 부르는 정리: 학습한 색은 옛 화면에서 본 것이라 지우고, 검사 모드면 끈다.
     * 직접 넣은 픽셀은 사용자가 고른 것이라 위치만 옮겨 남긴다.
     */
    public static void dropLearning(Macro m) {
        for (Step s : m.steps) {
            if (s.expect != null) s.expect.resetLearned();
        }
        if (m.run != null && m.run.verifyMode == RunSettings.VERIFY_CHECK) m.run.verifyMode = RunSettings.VERIFY_OFF;
        if (m.run != null) m.run.clearLearnStats();
    }

    public static void fit(Macro m, int screenW, int screenH) {
        if (m.screenWidth <= 0 || m.screenHeight <= 0) return;
        int[] t = target(m, screenW, screenH);
        float sx = t[0] / (float) m.screenWidth, sy = t[1] / (float) m.screenHeight;
        float avg = (sx + sy) / 2f;
        if (m.run != null && m.run.learnArea != null) m.run.learnArea.scale(sx, sy);
        for (Step s : m.steps) {
            s.x1 *= sx;
            s.y1 *= sy;
            s.x2 *= sx;
            s.y2 *= sy;
            if (s.wait != null && s.wait.points != null) {
                for (WaitPoint p : s.wait.points) {
                    p.x *= sx;
                    p.y *= sy;
                }
            }
            if (s.expect != null && s.expect.area != null) s.expect.area.scale(sx, sy);
            if (s.expect != null && s.expect.pixels != null) {
                for (ExpectPixel p : s.expect.pixels) {
                    p.x *= sx;
                    p.y *= sy;
                }
            }
            if (s.settings != null) {
                s.settings.randomDistancePx *= avg;
                s.settings.normalize();
            }
        }
        m.screenWidth = t[0];
        m.screenHeight = t[1];
    }
}
