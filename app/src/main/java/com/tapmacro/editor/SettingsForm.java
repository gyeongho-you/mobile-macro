package com.tapmacro.editor;

import com.tapmacro.R;

import android.text.Editable;
import android.view.View;
import android.widget.EditText;

import com.google.android.material.textfield.TextInputLayout;
import com.tapmacro.model.StepSettings;
import com.tapmacro.model.StepType;

/**
 * view_settings_form 레이아웃을 StepSettings와 이어준다.
 * 일괄 수정 모드에서는 빈 칸 = "그대로 둠".
 */
public final class SettingsForm {

    private final TextInputLayout repeat, interval, delay, randomDelay, duration, randomDuration, randomDistance;
    private boolean bulk;

    public SettingsForm(View root) {
        repeat = root.findViewById(R.id.fRepeat);
        interval = root.findViewById(R.id.fInterval);
        delay = root.findViewById(R.id.fDelay);
        randomDelay = root.findViewById(R.id.fRandomDelay);
        duration = root.findViewById(R.id.fDuration);
        randomDuration = root.findViewById(R.id.fRandomDuration);
        randomDistance = root.findViewById(R.id.fRandomDistance);
    }

    /** 터치 시간 칸 이름을 단계 종류에 맞춘다 (스와이프는 "스와이프 시간"). null이면 공통 이름. */
    public void setType(StepType type) {
        duration.setHint(type == StepType.SWIPE ? R.string.f_swipe_duration : R.string.f_duration);
        randomDuration.setHint(type == StepType.SWIPE ? R.string.f_random_swipe_duration : R.string.f_random_duration);
    }

    public void setBulk(boolean bulk) {
        this.bulk = bulk;
        for (TextInputLayout f : all()) {
            f.setPlaceholderText(bulk ? f.getContext().getString(R.string.bulk_keep) : null);
        }
    }

    public void fill(StepSettings s) {
        set(repeat, s.repeatCount);
        set(interval, s.repeatIntervalMs);
        set(delay, s.delayMs);
        set(randomDelay, s.randomDelayMs);
        set(duration, s.durationMs);
        set(randomDuration, s.randomDurationMs);
        set(randomDistance, Math.round(s.randomDistancePx));
        clearErrors();
    }

    public void clear() {
        for (TextInputLayout f : all()) text(f).setText("");
        clearErrors();
    }

    /**
     * 입력값을 target에 쓴다. 일괄 모드에서는 빈 칸을 건너뛴다.
     *
     * @return 입력이 잘못됐으면 false (해당 칸에 오류 표시, target은 바뀌지 않음)
     */
    public boolean readInto(StepSettings target) {
        clearErrors();
        Long[] v = new Long[7];
        TextInputLayout[] fields = all();
        long[] min = {1, 0, 0, 0, 1, 0, 0};
        long[] max = {999_999, 3_600_000, 3_600_000, 3_600_000, 60_000, 60_000, 2_000};
        boolean ok = true;
        for (int i = 0; i < fields.length; i++) {
            Editable e = text(fields[i]).getText();
            String s = e == null ? "" : e.toString().trim();
            if (s.isEmpty()) {
                if (!bulk) {
                    fields[i].setError(fields[i].getContext().getString(R.string.err_required));
                    ok = false;
                }
                continue;
            }
            try {
                long n = Long.parseLong(s);
                if (n < min[i] || n > max[i]) {
                    fields[i].setError(fields[i].getContext().getString(R.string.err_range, min[i], max[i]));
                    ok = false;
                } else {
                    v[i] = n;
                }
            } catch (NumberFormatException ex) {
                fields[i].setError(fields[i].getContext().getString(R.string.err_number));
                ok = false;
            }
        }
        if (!ok) return false;
        if (v[0] != null) target.repeatCount = (int) (long) v[0];
        if (v[1] != null) target.repeatIntervalMs = v[1];
        if (v[2] != null) target.delayMs = v[2];
        if (v[3] != null) target.randomDelayMs = v[3];
        if (v[4] != null) target.durationMs = v[4];
        if (v[5] != null) target.randomDurationMs = v[5];
        if (v[6] != null) target.randomDistancePx = v[6];
        target.normalize();
        return true;
    }

    private TextInputLayout[] all() {
        return new TextInputLayout[]{repeat, interval, delay, randomDelay, duration, randomDuration, randomDistance};
    }

    private void clearErrors() {
        for (TextInputLayout f : all()) f.setError(null);
    }

    private static void set(TextInputLayout f, long value) {
        text(f).setText(String.valueOf(value));
    }

    private static EditText text(TextInputLayout f) {
        return f.getEditText();
    }
}
