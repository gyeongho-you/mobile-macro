package com.tapmacro.editor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

import com.tapmacro.R;
import com.tapmacro.ScreenInfo;

/**
 * 스포이드: 화면을 한 장 찍어 멈춘 채로 보여 주고, 손가락으로 짚은 점의 위치와 색을 고른다.
 * 손가락에 가리지 않게 위쪽에 확대경(8배)을 띄우고 색 코드·좌표를 바로 보여 준다.
 * 멈춘 사진에서 읽으므로 고르는 동안 화면을 다시 찍지 않는다.
 */
final class EyedropperSession {

    interface Result {
        void picked(int x, int y, int rgb);

        void cancelled();

        /** 화면을 찍을 수 없음 (Android 10 이하 등) */
        default void unavailable() {
            cancelled();
        }
    }

    private static final int ZOOM = 8;
    /** 끌 때 손가락 이동 대비 점 이동 비율 1/SLOW */
    private static final float SLOW = 4f;
    /** 지금 점에서 이 거리(dp)보다 멀리 짚으면 그 위치로 바로 옮김 */
    private static final int JUMP_DP = 72;

    private final Context context;
    private final WindowManager wm;
    private final Bitmap shot;
    private final Result result;
    private final PickView view;
    private final WindowManager.LayoutParams params;
    private final OverlayBar bar;
    private final TextView info;
    private int px, py;
    private boolean closed;

    EyedropperSession(Context themed, WindowManager wm, Bitmap shot, float startX, float startY, Result result) {
        this.context = themed;
        this.wm = wm;
        this.shot = shot;
        this.result = result;
        px = clampX(Math.round(startX));
        py = clampY(Math.round(startY));
        ScreenInfo screen = ScreenInfo.of(themed);
        view = new PickView(themed);
        params = Overlays.fullScreen(screen.width, screen.height);
        bar = new OverlayBar(themed, wm, Overlays.dp(themed, 16), Overlays.dp(themed, 96));
        bar.addButton(R.drawable.ic_close, themed.getString(R.string.cancel), v -> finish(false));
        info = bar.addText();
        info.setVisibility(View.VISIBLE);
        ImageView ok = bar.addButton(R.drawable.ic_check, themed.getString(R.string.eyedropper_ok), v -> finish(true));
        bar.setActive(ok, true);
        // 미세 조정: 누를 때마다 1픽셀, 누르고 있으면 계속
        bar.newRow();
        addNudge(180, R.string.nudge_left, -1, 0);
        addNudge(270, R.string.nudge_up, 0, -1);
        addNudge(90, R.string.nudge_down, 0, 1);
        addNudge(0, R.string.nudge_right, 1, 0);
        updateInfo();
    }

    private void addNudge(float rotation, int label, int dx, int dy) {
        ImageView b = bar.addButton(R.drawable.ic_chevron, context.getString(label), null);
        b.setRotation(rotation);
        b.setOnTouchListener(new View.OnTouchListener() {
            final Runnable repeat = new Runnable() {
                @Override
                public void run() {
                    nudge(dx, dy);
                    b.postDelayed(this, 60);
                }
            };

            @SuppressLint("ClickableViewAccessibility")
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        v.setPressed(true);
                        nudge(dx, dy);
                        v.postDelayed(repeat, 400); // 길게 누르면 반복
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.setPressed(false);
                        v.removeCallbacks(repeat);
                        return true;
                    default:
                        return true;
                }
            }
        });
    }

    private void nudge(int dx, int dy) {
        if (closed) return;
        px = clampX(px + dx);
        py = clampY(py + dy);
        updateInfo();
        view.invalidate();
    }

    void show() {
        wm.addView(view, params);
        bar.show(); // 사진 창보다 위
    }

    /** 편집기가 닫힐 때: 창과 사진만 치우고 결과는 알리지 않는다 */
    void dismiss() {
        if (closed) return;
        closed = true;
        Overlays.remove(wm, view);
        bar.hide();
        shot.recycle();
    }

    private void finish(boolean ok) {
        if (closed) return;
        closed = true;
        Overlays.remove(wm, view);
        bar.hide();
        int rgb = colorAt(px, py);
        shot.recycle();
        if (ok) result.picked(px, py, rgb);
        else result.cancelled();
    }

    private int colorAt(int x, int y) {
        return shot.getPixel(clampX(x), clampY(y)) & 0xFFFFFF;
    }

    private int clampX(int x) {
        return Math.max(0, Math.min(shot.getWidth() - 1, x));
    }

    private int clampY(int y) {
        return Math.max(0, Math.min(shot.getHeight() - 1, y));
    }

    private void updateInfo() {
        info.setText(context.getString(R.string.eyedropper_info, colorAt(px, py), px, py));
    }

    @SuppressLint("ViewConstructor")
    private final class PickView extends View {
        private final int[] offset = new int[2];
        private final Paint pixel = new Paint(); // 확대할 때 흐리게 보간하지 않음
        private final Paint ringWhite = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringBlack = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint swatch = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelText = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();
        private final Rect src = new Rect();
        private final RectF dst = new RectF();
        private final RectF labelRect = new RectF();
        private int labelRgb = -1;
        private String labelStr = "";

        PickView(Context c) {
            super(c);
            pixel.setFilterBitmap(false);
            ringWhite.setStyle(Paint.Style.STROKE);
            ringWhite.setColor(0xFFFFFFFF);
            ringWhite.setStrokeWidth(Overlays.dp(c, 3));
            ringBlack.setStyle(Paint.Style.STROKE);
            ringBlack.setColor(0xFF000000);
            ringBlack.setStrokeWidth(Overlays.dp(c, 1));
            labelBg.setColor(0xE01C1C21);
            labelText.setColor(0xFFFFFFFF);
            labelText.setTextSize(Overlays.dp(c, 14));
            labelText.setFakeBoldText(true);
            labelText.setTextAlign(Paint.Align.CENTER);
        }

        // 느리게 끌기: 손가락이 움직인 거리의 1/SLOW만큼만 점이 움직인다
        private float downX, downY;
        private int anchorX, anchorY;

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    // 지금 점에서 멀리 짚으면 그곳으로 바로 옮기고, 가까이 짚으면 그 자리에서 미세하게 끈다
                    if (Math.hypot(downX - px, downY - py) > Overlays.dp(getContext(), JUMP_DP)) {
                        px = clampX(Math.round(downX));
                        py = clampY(Math.round(downY));
                    }
                    anchorX = px;
                    anchorY = py;
                    break;
                case MotionEvent.ACTION_MOVE:
                    px = clampX(anchorX + Math.round((e.getRawX() - downX) / SLOW));
                    py = clampY(anchorY + Math.round((e.getRawY() - downY) / SLOW));
                    break;
                default:
                    return true;
            }
            updateInfo();
            invalidate();
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            getLocationOnScreen(offset);
            canvas.save();
            canvas.translate(-offset[0], -offset[1]); // 화면 좌표로
            canvas.drawBitmap(shot, 0, 0, null);

            // 짚은 점 표시
            float mark = Overlays.dp(getContext(), 14);
            canvas.drawCircle(px, py, mark, ringWhite);
            canvas.drawCircle(px, py, mark + Overlays.dp(getContext(), 2), ringBlack);
            canvas.drawCircle(px, py, mark - Overlays.dp(getContext(), 2), ringBlack);

            // 확대경: 손가락 위쪽, 화면 위 끝이면 아래쪽
            float r = Overlays.dp(getContext(), 64);
            float gap = Overlays.dp(getContext(), 110);
            float cx = Math.max(r, Math.min(shot.getWidth() - r, px));
            float cy = py - gap - r > 0 ? py - gap : py + gap;
            int half = Math.max(1, Math.round(r / ZOOM));
            src.set(px - half, py - half, px + half + 1, py + half + 1);
            float cell = r / (half + 0.5f);
            dst.set(cx - cell * (half + 0.5f), cy - cell * (half + 0.5f),
                    cx + cell * (half + 0.5f), cy + cell * (half + 0.5f));
            canvas.save();
            clip.reset();
            clip.addCircle(cx, cy, r, Path.Direction.CW);
            canvas.clipPath(clip);
            canvas.drawColor(0xFF000000);
            canvas.drawBitmap(shot, src, dst, pixel);
            canvas.restore();
            canvas.drawCircle(cx, cy, r, ringWhite);
            canvas.drawCircle(cx, cy, r + Overlays.dp(getContext(), 2), ringBlack);
            // 가운데 픽셀 테두리
            float hc = cell / 2f;
            canvas.drawRect(cx - hc, cy - hc, cx + hc, cy + hc, ringBlack);

            // 색 견본 + 코드
            int rgb = colorAt(px, py);
            if (rgb != labelRgb) {
                labelRgb = rgb;
                labelStr = String.format("#%06X", rgb);
            }
            String text = labelStr;
            float tw = labelText.measureText(text);
            float lh = Overlays.dp(getContext(), 30);
            float sw = Overlays.dp(getContext(), 18);
            float lw = tw + sw + Overlays.dp(getContext(), 28);
            float ly = cy + r + Overlays.dp(getContext(), 8);
            RectF lab = labelRect;
            lab.set(cx - lw / 2, ly, cx + lw / 2, ly + lh);
            canvas.drawRoundRect(lab, lh / 2, lh / 2, labelBg);
            swatch.setColor(0xFF000000 | rgb);
            float sx = lab.left + Overlays.dp(getContext(), 10) + sw / 2;
            canvas.drawCircle(sx, lab.centerY(), sw / 2, swatch);
            canvas.drawCircle(sx, lab.centerY(), sw / 2, ringBlack);
            canvas.drawText(text, sx + sw / 2 + Overlays.dp(getContext(), 6) + tw / 2,
                    lab.centerY() - (labelText.descent() + labelText.ascent()) / 2, labelText);
            canvas.restore();
        }
    }
}
