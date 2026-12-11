package com.tapmacro.editor;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.tapmacro.model.Step;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

/**
 * 되돌리기·다시 하기. 단계 목록이 바뀔 때마다 그 상태를 JSON 문자열로 기록한다.
 * 이전으로 최대 MAX_UNDO번, 되돌린 만큼 다시 하기.
 */
final class EditHistory {

    static final int MAX_UNDO = 5;
    private static final Gson GSON = new Gson();
    private static final Type LIST = new TypeToken<ArrayList<Step>>() { }.getType();

    /** 상태들. cursor가 지금 상태 */
    private final List<String> states = new ArrayList<>();
    private int cursor = -1;

    /** 처음 상태 (편집기를 열 때) */
    void reset(List<Step> steps) {
        states.clear();
        states.add(GSON.toJson(steps));
        cursor = 0;
    }

    /** 바뀐 뒤 부른다. 지난 상태와 같으면 무시. */
    void record(List<Step> steps) {
        String now = GSON.toJson(steps);
        if (cursor >= 0 && states.get(cursor).equals(now)) return;
        // 되돌린 뒤 새로 고치면 다시 하기 기록은 버린다
        while (states.size() > cursor + 1) states.remove(states.size() - 1);
        states.add(now);
        while (states.size() > MAX_UNDO + 1) states.remove(0);
        cursor = states.size() - 1;
    }

    boolean canUndo() {
        return cursor > 0;
    }

    boolean canRedo() {
        return cursor >= 0 && cursor < states.size() - 1;
    }

    /** 이전 상태의 단계 목록 (없으면 null) */
    List<Step> undo() {
        if (!canUndo()) return null;
        cursor--;
        return GSON.fromJson(states.get(cursor), LIST);
    }

    List<Step> redo() {
        if (!canRedo()) return null;
        cursor++;
        return GSON.fromJson(states.get(cursor), LIST);
    }
}
