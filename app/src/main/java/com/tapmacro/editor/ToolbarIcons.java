package com.tapmacro.editor;

import com.tapmacro.R;
import com.tapmacro.editor.OverlayPrefs.ToolbarItem;

/** 툴바 버튼의 아이콘과 이름 */
public final class ToolbarIcons {

    private ToolbarIcons() {
    }

    public static int icon(ToolbarItem t) {
        switch (t) {
            case ADD_TAP: return R.drawable.ic_tap;
            case ADD_SWIPE: return R.drawable.ic_swipe;
            case ADD_WAIT: return R.drawable.ic_wait;
            case RECORD: return R.drawable.ic_record;
            case UNDO: return R.drawable.ic_undo;
            case REDO: return R.drawable.ic_redo;
            case DELETE: return R.drawable.ic_backspace;
            case TOUCH_MODE: return R.drawable.ic_touch_both;
            case GHOST: return R.drawable.ic_opacity;
            case HIDE_MARKERS: return R.drawable.ic_visibility_off;
            case LIST: return R.drawable.ic_list;
            case DISPLAY: return R.drawable.ic_eye;
            case SAVE: return R.drawable.ic_save;
            case CLEAR_ALL: return R.drawable.ic_clear_all;
            case LEARN: return R.drawable.ic_school;
            default: return R.drawable.ic_close;
        }
    }

    public static int label(ToolbarItem t) {
        switch (t) {
            case ADD_TAP: return R.string.bar_add_tap;
            case ADD_SWIPE: return R.string.bar_add_swipe;
            case ADD_WAIT: return R.string.bar_add_wait;
            case RECORD: return R.string.bar_record;
            case UNDO: return R.string.bar_undo;
            case REDO: return R.string.bar_redo;
            case DELETE: return R.string.bar_delete;
            case TOUCH_MODE: return R.string.bar_touch_mode;
            case GHOST: return R.string.bar_ghost;
            case HIDE_MARKERS: return R.string.bar_hide_markers;
            case LIST: return R.string.bar_list;
            case DISPLAY: return R.string.bar_display;
            case SAVE: return R.string.bar_save;
            case CLEAR_ALL: return R.string.bar_clear_all;
            case LEARN: return R.string.bar_learn;
            default: return R.string.bar_close;
        }
    }
}
