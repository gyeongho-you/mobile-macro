package com.tapmacro.editor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;

import com.tapmacro.R;
import com.tapmacro.ScreenInfo;

/**
 * 다른 앱 위에 뜨는 어두운 알약 모양 막대 (편집 툴바, 실행 중 조작 막대, 녹화·스포이드 막대 공통).
 * 버튼은 동그란 아이콘(기본 40dp), 길게 누르면 이름 풍선. 맨 앞 손잡이를 끌면 막대가 움직인다.
 * 투명도는 창이 아니라 View 알파로 준다 (일부 기기는 창 알파를 무시함).
 */
public final class OverlayBar {

    public final LinearLayout view;
    public final WindowManager.LayoutParams params;
    private final Context context;
    private final WindowManager wm;
    private final LinearLayout rows;
    private LinearLayout row;
    private int buttonDp = 40;
    private float textSp = 13;
    private ImageView handle;
    private Runnable onMoved;

    public OverlayBar(Context context, WindowManager wm, int x, int y) {
        this.context = context;
        this.wm = wm;
        view = new LinearLayout(context);
        view.setOrientation(LinearLayout.HORIZONTAL);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setBackgroundResource(R.drawable.bg_overlay_bar);
        int pad = Overlays.dp(context, 3);
        view.setPadding(pad, pad, pad, pad);
        view.setElevation(Overlays.dp(context, 6));
        params = Overlays.floating(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, false);
        params.x = x;
        params.y = y;
        // 상태바·내비게이션바 영역까지 갈 수 있게 (없으면 시스템이 그 안쪽으로 밀어 넣어 화면 끝에 못 감)
        params.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode = android.os.Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        addHandle();
        rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        view.addView(rows);
        newRow();
    }

    /** 버튼 크기 (dp). 버튼을 넣기 전에 정한다. */
    public void setButtonSizeDp(int dp) {
        buttonDp = dp;
        if (handle != null) {
            handle.setLayoutParams(new LinearLayout.LayoutParams(Overlays.dp(context, Math.max(18, dp * 0.55f)),
                    Overlays.dp(context, dp)));
            int v = Overlays.dp(context, dp / 4f);
            int p = Overlays.dp(context, 3);
            handle.setPadding(p, v, p, v);
        }
    }

    /** 글자 크기 (sp). 글자를 넣기 전에 정한다. */
    public void setTextSizeSp(float sp) {
        textSp = sp;
    }

    /**
     * 창 크기를 지금 내용 크기로 고정한다 (WRAP_CONTENT면 화면 끝으로 옮길 때 시스템이 남은 폭에 맞춰
     * 줄을 바꿔 세로로 길어지는 일이 있어서). maxWidth를 넘지 않는다.
     */
    public int[] fixSizeToContent(int maxWidth) {
        view.measure(View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.UNSPECIFIED);
        return fixSize(view.getMeasuredWidth(), view.getMeasuredHeight());
    }

    public int[] fixSize(int w, int h) {
        params.width = w;
        params.height = h;
        if (Overlays.isAdded(view)) wm.updateViewLayout(view, params);
        return new int[]{w, h};
    }

    /** 고정 크기 기준으로 화면 안에 들어오게 위치를 다시 맞춘다 */
    public void clampIntoScreen() {
        moveTo(params.x, params.y);
    }

    /** 손잡이와 막대 둘레 여백을 합한 폭 (버튼이 들어갈 수 없는 폭) */
    public int frameWidthPx() {
        int h = handle != null && handle.getLayoutParams() != null ? handle.getLayoutParams().width : 0;
        return h + view.getPaddingLeft() + view.getPaddingRight();
    }

    /**
     * 줄 나누기: 덩어리 폭(px)을 차례로 놓다가 줄에 안 들어가면 다음 줄로. 덩어리는 쪼개지 않는다.
     * 줄에 처음 놓는 덩어리는 넘쳐도 그 줄에 둔다 (한 덩어리가 화면보다 넓은 일은 없게 부르는 쪽이 맞춤).
     * @return i번째 덩어리 앞에서 줄을 바꾸면 true
     */
    public static boolean[] breaks(int[] widths, int available) {
        boolean[] b = new boolean[widths.length];
        int used = 0;
        for (int i = 0; i < widths.length; i++) {
            if (used > 0 && used + widths[i] > available) {
                b[i] = true;
                used = 0;
            }
            used += widths[i];
        }
        return b;
    }

    public int buttonSizePx() {
        return Overlays.dp(context, buttonDp);
    }

    /** 손잡이로 옮기기를 마쳤을 때 */
    public void setOnMoved(Runnable onMoved) {
        this.onMoved = onMoved;
    }

    /** 버튼이 많을 때 다음 줄로 (좁은 화면에서도 툴바가 잘리지 않게) */
    public void newRow() {
        row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        rows.addView(row);
    }

    /** 버튼을 모두 지운다 (툴바 꾸미기 후 다시 만들 때) */
    public void clearButtons() {
        rows.removeAllViews();
        newRow();
    }

    /** 아이콘 버튼을 추가하고 돌려준다. */
    public ImageView addButton(int iconRes, String label, View.OnClickListener onClick) {
        ImageView b = new ImageView(context);
        int size = buttonSizePx();
        b.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        int p = Math.round(size * 0.24f);
        b.setPadding(p, p, p, p);
        b.setImageResource(iconRes);
        b.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(context, R.color.overlay_icon)));
        b.setContentDescription(label);
        TooltipCompat.setTooltipText(b, label);
        b.setOnClickListener(onClick);
        b.setBackground(ContextCompat.getDrawable(context, android.R.drawable.list_selector_background));
        row.addView(b);
        return b;
    }

    /** 버튼 사이 얇은 세로 구분선 */
    public void addDivider() {
        View d = new View(context);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Overlays.dp(context, 1), buttonSizePx() / 2);
        lp.leftMargin = lp.rightMargin = Overlays.dp(context, 3);
        d.setLayoutParams(lp);
        d.setBackgroundColor(0x40FFFFFF);
        row.addView(d);
    }

    /** 짧은 글자 표시 (대기 남은 시간 등). 처음에는 숨김. */
    public android.widget.TextView addText() {
        android.widget.TextView t = new android.widget.TextView(context);
        t.setTextColor(ContextCompat.getColor(context, R.color.overlay_icon));
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, textSp);
        int p = Overlays.dp(context, 8);
        t.setPadding(p, 0, p, 0);
        t.setVisibility(View.GONE);
        row.addView(t);
        return t;
    }

    /** 켜짐 상태(통과 모드 등)를 동그란 강조 배경으로 보여준다. */
    public void setActive(ImageView button, boolean active) {
        button.setBackgroundResource(active ? R.drawable.bg_overlay_active
                : android.R.drawable.list_selector_background);
    }

    /** 위험 버튼(정지): 빨간 동그라미 */
    public void setDanger(ImageView button) {
        button.setBackgroundResource(R.drawable.bg_overlay_stop);
    }

    public void show() {
        if (!Overlays.isAdded(view)) wm.addView(view, params);
    }

    /** 막대 전체 진하기 (0~1) */
    public void setRestingAlpha(float alpha) {
        view.setAlpha(alpha);
    }

    /**
     * 투명 모드: 진하기를 alpha로 두고, 켜면 터치를 받지 않는다 (아래 화면이 눌림).
     * 되돌리는 버튼은 막대 바깥의 따로 뜬 작은 창이 맡는다.
     */
    public void setGhost(boolean ghost, float alpha) {
        view.setAlpha(alpha);
        Overlays.setTouchable(wm, view, params, !ghost);
    }

    /** 위치를 옮긴다 (화면 밖으로는 나가지 않게) */
    public void moveTo(int x, int y) {
        ScreenInfo s = ScreenInfo.of(context);
        int w = params.width > 0 ? params.width : view.getWidth(), h = params.height > 0 ? params.height : view.getHeight();
        params.x = Math.max(0, Math.min(s.width - Math.max(1, w), x));
        params.y = Math.max(0, Math.min(s.height - Math.max(1, h), y));
        if (Overlays.isAdded(view)) wm.updateViewLayout(view, params);
    }

    /** 맨 아래 얇은 진행 줄 (실행 중 조작 막대). 0~1000. */
    public android.widget.ProgressBar addProgress() {
        android.widget.ProgressBar p = new android.widget.ProgressBar(context, null,
                android.R.attr.progressBarStyleHorizontal);
        p.setMax(1000);
        p.setProgressTintList(ColorStateList.valueOf(0xFF4CC38A));
        p.setProgressBackgroundTintList(ColorStateList.valueOf(0x33FFFFFF));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Overlays.dp(context, 3));
        lp.topMargin = Overlays.dp(context, 2);
        p.setLayoutParams(lp);
        p.setVisibility(View.GONE);
        rows.addView(p);
        return p;
    }

    public void hide() {
        Overlays.remove(wm, view);
    }

    public boolean isShown() {
        return Overlays.isAdded(view);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void addHandle() {
        handle = new ImageView(context);
        int w = Overlays.dp(context, 22), h = Overlays.dp(context, 40);
        handle.setLayoutParams(new LinearLayout.LayoutParams(w, h));
        int p = Overlays.dp(context, 3);
        handle.setPadding(p, Overlays.dp(context, 10), p, Overlays.dp(context, 10));
        handle.setImageResource(R.drawable.ic_drag);
        handle.setImageTintList(ColorStateList.valueOf(0x99FFFFFF));
        handle.setContentDescription(context.getString(R.string.bar_move));
        handle.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startX, startY;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = params.x;
                        startY = params.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        // 화면 밖으로는 못 나가게 막는다 (밖으로 끌었다가 되돌릴 때 헛도는 구간이 없게)
                        moveTo(startX + Math.round(e.getRawX() - downX), startY + Math.round(e.getRawY() - downY));
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (onMoved != null) onMoved.run();
                        return true;
                    default:
                        return true;
                }
            }
        });
        view.addView(handle);
    }
}
