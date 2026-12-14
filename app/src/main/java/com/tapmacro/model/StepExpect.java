package com.tapmacro.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 탭·스와이프 단계의 기대 화면 (학습 및 정확도 향상).
 * 단계를 마치고 다음 단계 전에 화면을 한 장 찍어 pixels와 비교한다. 맞지 않으면 onFail.
 */
public class StepExpect {

    public enum OnFail {
        /** 이 단계를 다시 실행 (기본) */
        RETRY,
        /** gotoStepId 단계로 */
        GOTO,
        /** 무시하고 계속 */
        IGNORE,
        /** 정지 */
        STOP
    }

    /** 단계당 학습 점 수: 기본·최소·최대 (매크로 실행 설정에서 고름) */
    public static final int DEFAULT_LEARN_PIXELS = 12;
    public static final int MIN_LEARN_PIXELS = 4;
    public static final int MAX_LEARN_PIXELS = 64;
    /** 직접 넣는 점 최대 */
    public static final int MAX_MANUAL_PIXELS = 24;
    /** 저장하는 점 최대 (학습 + 직접) */
    public static final int MAX_PIXELS = MAX_LEARN_PIXELS + MAX_MANUAL_PIXELS;
    /** 같은 색으로 보는 채널별 차이 */
    public static final int TOLERANCE = 24;
    /** 확정: 이만큼 이상 보고 */
    public static final int CONFIRM_SEEN = 3;
    /** 확정: 같은 색 비율 이상 (%) */
    public static final int CONFIRM_PERCENT = 85;
    /** 이만큼 본 뒤 같은 색 비율이 이보다 낮으면 흔들리는 픽셀로 보고 버린다 (%) */
    public static final int DROP_PERCENT = 60;
    /** 검사 통과: 확정 픽셀 중 이 비율 이상 맞으면 (%) */
    public static final int PASS_PERCENT = 75;
    /** 같은 단계에서 연속으로 이만큼 틀리면 정지 */
    public static final int MAX_RETRIES = 3;

    public List<ExpectPixel> pixels = new ArrayList<>();
    public OnFail onFail = OnFail.RETRY;
    public String gotoStepId;
    /** 이 단계만의 부분 학습 범위. null이면 매크로 전체 범위. */
    public LearnArea area;
    /**
     * 학습·검사에서 뺌. 화면이 나오는 시간이 매번 달라 찍는 순간의 화면이 일정하지 않은 단계용.
     * 쌓아 둔 학습 점은 지우지 않는다 (풀면 다시 쓰임). 매크로 구조라서 공유 파일에도 남긴다.
     */
    public boolean excluded;
    /**
     * 학습에서 본 화면 장수와, 그중 대부분의 점이 평소와 달랐던 장수.
     * 많이 다르면 타이밍이 일정하지 않은 단계로 보고 제외를 권한다. 화면 색 기록이라 공유 파일에서는 뺀다.
     */
    public int shots, oddShots;
    /** 이만큼 본 뒤 */
    public static final int UNSTABLE_MIN_SHOTS = 5;
    /** 다른 장이 이 비율(%) 이상이면 불안정 */
    public static final int UNSTABLE_PERCENT = 15;

    public StepExpect copy() {
        StepExpect e = new StepExpect();
        if (pixels != null) for (ExpectPixel p : pixels) if (p != null) e.pixels.add(p.copy());
        e.onFail = onFail;
        e.gotoStepId = gotoStepId;
        e.area = area != null ? area.copy() : null;
        e.excluded = excluded;
        e.shots = shots;
        e.oddShots = oddShots;
        return e;
    }

    public void normalize() {
        List<ExpectPixel> clean = new ArrayList<>();
        int manual = 0, learned = 0;
        if (pixels != null) {
            for (ExpectPixel p : pixels) {
                if (p == null || !Float.isFinite(p.x) || !Float.isFinite(p.y)) continue;
                if (p.manual ? manual >= MAX_MANUAL_PIXELS : learned >= MAX_LEARN_PIXELS) continue;
                if (p.manual) manual++;
                else learned++;
                p.color &= 0xFFFFFF;
                p.altColor &= 0xFFFFFF;
                p.seen = Math.max(0, p.seen);
                p.same = Math.max(0, Math.min(p.seen, p.same));
                p.altCount = Math.max(0, Math.min(p.seen, p.altCount));
                clean.add(p);
            }
        }
        pixels = clean;
        area = LearnArea.clean(area);
        shots = Math.max(0, shots);
        oddShots = Math.max(0, Math.min(shots, oddShots));
        if (onFail == null) onFail = OnFail.RETRY;
        if (onFail == OnFail.GOTO && (gotoStepId == null || gotoStepId.isEmpty())) onFail = OnFail.RETRY;
    }

    public boolean isEmpty() {
        return (pixels == null || pixels.isEmpty()) && area == null && !excluded;
    }

    public static boolean isExcluded(Step s) {
        return s != null && s.expect != null && s.expect.excluded;
    }

    /** 학습할 때 화면이 자주 달랐음 (찍는 순간이 일정하지 않음) */
    public boolean unstable() {
        return shots >= UNSTABLE_MIN_SHOTS && (long) oddShots * 100 >= (long) shots * UNSTABLE_PERCENT;
    }

    /**
     * 학습 기록 한 장(위치 xs·ys에서 읽은 colors)이 지금 기대값과 비교해 "다른 화면"이었는지 세어 둔다.
     * 지금 남은 학습 점이 3개 미만이면 판단하지 않는다.
     */
    public void countShot(int[] xs, int[] ys, int[] colors) {
        int total = 0, same = 0;
        for (int i = 0; i < xs.length && i < colors.length; i++) {
            ExpectPixel p = find(xs[i], ys[i]);
            if (p == null || p.manual) continue;
            total++;
            if (close(colors[i], p.color, TOLERANCE)) same++;
        }
        if (total < 3) return;
        shots++;
        if ((long) same * 100 < (long) total * PASS_PERCENT) oddShots++;
    }

    /** 이 단계에 쓰는 범위: 부분 범위, 없으면 매크로 범위 (null = 화면 전체) */
    public LearnArea areaOr(LearnArea macroArea) {
        return area != null ? area : macroArea;
    }

    /** 단계가 없거나 기대값이 없을 때도 쓸 수 있게 */
    public static LearnArea areaFor(StepExpect e, LearnArea macroArea) {
        return e != null ? e.areaOr(macroArea) : macroArea;
    }

    // ---- 판정 ----

    public static boolean close(int a, int b, int tolerance) {
        return Math.abs(((a >> 16) & 0xFF) - ((b >> 16) & 0xFF)) <= tolerance
                && Math.abs(((a >> 8) & 0xFF) - ((b >> 8) & 0xFF)) <= tolerance
                && Math.abs((a & 0xFF) - (b & 0xFF)) <= tolerance;
    }

    public static boolean confirmed(ExpectPixel p) {
        return p.manual || (p.seen >= CONFIRM_SEEN && p.same * 100 >= p.seen * CONFIRM_PERCENT);
    }

    /** 학습 점을 믿을 만한 순서로 (확정된 것 먼저, 그다음 같은 색 비율, 그다음 본 횟수) */
    public List<ExpectPixel> learnedByQuality() {
        List<ExpectPixel> out = new ArrayList<>();
        if (pixels != null) for (ExpectPixel p : pixels) if (!p.manual) out.add(p);
        out.sort((a, b) -> {
            boolean ca = confirmed(a), cb = confirmed(b);
            if (ca != cb) return ca ? -1 : 1;
            long ra = (long) a.same * Math.max(1, b.seen), rb = (long) b.same * Math.max(1, a.seen);
            if (ra != rb) return Long.compare(rb, ra);
            return Integer.compare(b.seen, a.seen);
        });
        return out;
    }

    /**
     * 지금 설정에서 쓰는 학습 점: 범위 안에 있는 것 중 믿을 만한 것부터 limit개.
     * macroArea는 매크로 전체 범위 (이 단계에 부분 범위가 있으면 그것을 씀, 둘 다 null이면 화면 전체).
     */
    public List<ExpectPixel> activeLearned(int limit, LearnArea macroArea) {
        LearnArea a = areaOr(macroArea);
        List<ExpectPixel> all = learnedByQuality();
        if (a != null) all.removeIf(p -> !a.contains(p.x, p.y));
        return all.size() > limit ? new ArrayList<>(all.subList(0, limit)) : all;
    }

    /** 검사에 쓸 픽셀 (직접 넣은 것 + 쓰는 학습 점 중 확정된 것). 직접 넣은 점은 범위와 상관없이 쓴다. */
    public List<ExpectPixel> checkable(int limit, LearnArea macroArea) {
        List<ExpectPixel> out = new ArrayList<>();
        if (pixels != null) for (ExpectPixel p : pixels) if (p.manual) out.add(p);
        for (ExpectPixel p : activeLearned(limit, macroArea)) if (confirmed(p)) out.add(p);
        return out;
    }

    /** 검사 가능한 단계인지: 직접 넣은 픽셀이 있거나, 쓰는 학습 점 중 확정이 3개 이상 */
    public boolean ready(int limit, LearnArea macroArea) {
        if (pixels == null) return false;
        for (ExpectPixel p : pixels) if (p.manual) return true;
        int learned = 0;
        for (ExpectPixel p : activeLearned(limit, macroArea)) if (confirmed(p)) learned++;
        return learned >= 3;
    }

    /** 이 픽셀들로 판정할 수 있는지: 직접 넣은 것이 있거나 학습 점이 3개 이상 */
    public static boolean enoughToCheck(List<ExpectPixel> checked) {
        int learned = 0;
        for (ExpectPixel p : checked) {
            if (p.manual) return true;
            learned++;
        }
        return learned >= 3;
    }

    /**
     * 같은 화면 한 장에서 읽은 색(checkable() 순서)으로 판정.
     * 직접 넣은 픽셀은 모두 맞아야 하고, 학습 픽셀은 PASS_PERCENT 이상 맞으면 통과.
     */
    public static boolean passes(List<ExpectPixel> checked, int[] argb) {
        int learned = 0, learnedOk = 0;
        for (int i = 0; i < checked.size(); i++) {
            ExpectPixel p = checked.get(i);
            boolean ok = i < argb.length && close(argb[i], p.color, TOLERANCE);
            if (p.manual) {
                if (!ok) return false;
            } else {
                learned++;
                if (ok) learnedOk++;
            }
        }
        return learned == 0 || learnedOk * 100 >= learned * PASS_PERCENT;
    }

    // ---- 학습 ----

    /** 픽셀 하나에 이번에 읽은 색을 더한다 (다수결: 두 후보까지 센다) */
    public static void observe(ExpectPixel p, int rgb) {
        rgb &= 0xFFFFFF;
        p.seen++;
        if (close(rgb, p.color, TOLERANCE)) {
            p.same++;
        } else if (p.altCount > 0 && close(rgb, p.altColor, TOLERANCE)) {
            p.altCount++;
        } else if (p.altCount == 0) {
            p.altColor = rgb;
            p.altCount = 1;
        } else {
            p.altCount--;
        }
        if (p.altCount > p.same) {
            int c = p.color, n = p.same;
            p.color = p.altColor;
            p.same = p.altCount;
            p.altColor = c;
            p.altCount = n;
        }
    }

    /**
     * 이번 학습 실행에서 찍은 것들을 더한다. 같은 위치의 학습 픽셀이 있으면 거기에 쌓고, 없으면 새 후보로 넣는다.
     * 직접 넣은 픽셀은 건드리지 않는다. 다 더한 뒤 흔들리는 픽셀을 버린다.
     *
     * @return 새로 확정된 픽셀 수
     */
    public int learn(List<int[]> xs, List<int[]> ys, List<int[]> colors, int limit, LearnArea macroArea) {
        int before = confirmedLearned();
        for (int s = 0; s < xs.size(); s++) {
            int[] x = xs.get(s), y = ys.get(s), c = colors.get(s);
            for (int i = 0; i < x.length && i < c.length; i++) {
                ExpectPixel p = find(x[i], y[i]);
                if (p == null) {
                    // 상한을 넘겨도 일단 넣고, 끝에서 지금 안 쓰는 점부터 정리한다 (새 범위로 옮겨 가며 배울 수 있게)
                    pixels.add(ExpectPixel.learned(x[i], y[i], c[i]));
                } else if (!p.manual) {
                    observe(p, c[i]);
                }
            }
        }
        pixels.removeIf(p -> !p.manual && p.seen >= CONFIRM_SEEN && p.same * 100 < (long) p.seen * DROP_PERCENT);
        // 점 수를 줄였거나 범위 밖이라 지금 안 쓰는 점도 지우지 않는다 (설정을 되돌리면 다시 쓰임).
        // 상한(MAX_LEARN_PIXELS)을 넘을 때만, 지금 안 쓰는 점 중 덜 믿을 만한 것부터 정리.
        int over = learnedCount() - MAX_LEARN_PIXELS;
        if (over > 0) {
            List<ExpectPixel> keep = activeLearned(limit, macroArea);
            List<ExpectPixel> order = learnedByQuality();
            for (int i = order.size() - 1; i >= 0 && over > 0; i--) {
                ExpectPixel p = order.get(i);
                if (keep.contains(p)) continue;
                pixels.remove(p);
                over--;
            }
        }
        return Math.max(0, confirmedLearned() - before);
    }

    private int confirmedLearned() {
        int n = 0;
        for (ExpectPixel p : pixels) if (!p.manual && confirmed(p)) n++;
        return n;
    }

    public int manualCount() {
        int n = 0;
        if (pixels != null) for (ExpectPixel p : pixels) if (p.manual) n++;
        return n;
    }

    public ExpectPixel find(int x, int y) {
        if (pixels == null) return null;
        for (ExpectPixel p : pixels) if (Math.round(p.x) == x && Math.round(p.y) == y) return p;
        return null;
    }

    /** 학습한 픽셀만 지운다 (직접 넣은 것은 남김) */
    public void resetLearned() {
        if (pixels != null) pixels.removeIf(p -> !p.manual);
        shots = 0;
        oddShots = 0;
    }

    public int learnedCount() {
        int n = 0;
        if (pixels != null) for (ExpectPixel p : pixels) if (!p.manual) n++;
        return n;
    }
}
