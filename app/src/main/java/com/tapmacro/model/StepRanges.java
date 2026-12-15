package com.tapmacro.model;

import java.util.Collection;
import java.util.TreeSet;

/** "5-8, 12" 같은 단계 번호 범위 글자 ↔ 단계 위치(0부터) 모음 */
public final class StepRanges {

    private StepRanges() {
    }

    /**
     * @param text  1부터 센 번호. 쉼표·공백으로 나누고 "a-b"(또는 a~b)는 범위. 빈 글자는 빈 모음.
     * @param count 단계 수 (범위 밖 번호는 잘못된 입력)
     * @return 0부터 센 위치 모음, 잘못된 입력이면 null
     */
    public static TreeSet<Integer> parse(String text, int count) {
        TreeSet<Integer> out = new TreeSet<>();
        if (text == null) return out;
        String t = text.replace('~', '-').replace('〜', '-').replace('～', '-').replace('–', '-')
                .replaceAll("\\s*-\\s*", "-").trim(); // "5 - 8"처럼 띄어 써도 범위
        if (t.isEmpty()) return out;
        for (String part : t.split("[,\\s]+")) {
            if (part.isEmpty()) continue;
            int dash = part.indexOf('-', 1);
            int a, b;
            try {
                if (dash > 0) {
                    a = Integer.parseInt(part.substring(0, dash).trim());
                    b = Integer.parseInt(part.substring(dash + 1).trim());
                } else {
                    a = b = Integer.parseInt(part.trim());
                }
            } catch (NumberFormatException e) {
                return null;
            }
            if (a > b) {
                int x = a;
                a = b;
                b = x;
            }
            if (a < 1 || b > count) return null;
            for (int i = a; i <= b; i++) out.add(i - 1);
        }
        return out;
    }

    /** 0부터 센 위치 → "5-8, 12" (1부터) */
    public static String format(Collection<Integer> indices) {
        StringBuilder sb = new StringBuilder();
        Integer start = null, prev = null;
        for (int i : new TreeSet<>(indices)) {
            if (start == null) {
                start = prev = i;
            } else if (i == prev + 1) {
                prev = i;
            } else {
                append(sb, start, prev);
                start = prev = i;
            }
        }
        if (start != null) append(sb, start, prev);
        return sb.toString();
    }

    private static void append(StringBuilder sb, int a, int b) {
        if (sb.length() > 0) sb.append(", ");
        sb.append(a + 1);
        if (b > a) sb.append('-').append(b + 1);
    }
}
