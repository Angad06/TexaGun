package dev.lelonio.square.ui.player.sharecard;

import android.animation.TimeAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * The Spotify Code building itself on the preview card, like a track starting to play: the logo
 * fades up, then a play-head sweeps left to right and every bar it passes kicks up like a level
 * meter and springs back down onto its real scannable height.
 *
 * Ported from amarinne/spicy-ex (AGPL-3.0).
 */
public final class CodeView extends View {
    private static final long LOGO_MS = 420L;
    private static final long FIRST_SWEEP = 300L;
    private static final long SWEEP_PERIOD = 1350L;
    private static final long SWEEP_SPAN = 640L;
    private static final long RISE_MS = 110L;
    private static final float SPRING_DECAY_MS = 140f;
    private static final float SPRING_PERIOD_MS = 75f;
    private static final long RING_OUT_MS = 900L;
    private static final int STAND_IN_BARS = 23;

    private final int color;
    private CodeArt art;
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint clear = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path arc = new Path();
    private final DecelerateInterpolator soft = new DecelerateInterpolator(1.8f);
    private TimeAnimator animator;
    private boolean playing;
    private float elapsed;
    private float artAt = -1f;

    public CodeView(Context context, CodeArt art, boolean paper) {
        super(context);
        this.art = art;
        this.color = paper ? Color.BLACK : Color.argb(230, 255, 255, 255);
        barPaint.setColor(color);
        clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        clear.setStyle(Paint.Style.STROKE);
        clear.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setArt(CodeArt art) {
        if (art == null) return;
        this.art = art;
        if (playing) {
            artAt = elapsed;
        } else {
            invalidate();
        }
    }

    public void play(long delay) {
        if (animator != null) animator.cancel();
        playing = true;
        elapsed = 0f;
        artAt = art != null ? 0f : -1f;
        invalidate();
        animator = new TimeAnimator();
        animator.setTimeListener((animation, totalTime, deltaTime) -> {
            elapsed = Math.max(0f, totalTime - delay);
            int last = finalSweep();
            if (last >= 0 && elapsed >= hit(last, STAND_IN_BARS - 1) + RISE_MS + RING_OUT_MS) {
                playing = false;
                animation.cancel();
            }
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (animator != null) animator.cancel();
    }

    private int finalSweep() {
        if (artAt < 0f) return -1;
        if (artAt <= FIRST_SWEEP) return 0;
        return (int) Math.ceil((artAt - FIRST_SWEEP) / SWEEP_PERIOD);
    }

    private static float hit(int k, int i) {
        float along = Math.min(1f, i / (float) (STAND_IN_BARS - 1));
        return FIRST_SWEEP + k * SWEEP_PERIOD + along * SWEEP_SPAN;
    }

    private static float smooth(float edge0, float edge1, float x) {
        float t = Math.max(0f, Math.min(1f, (x - edge0) / (edge1 - edge0)));
        return t * t * (3f - 2f * t);
    }

    private static float peakShare(int i) {
        double n = Math.sin(i * 12.9898 + 4.1) * 43758.5453;
        float r = (float) (n - Math.floor(n));
        return 0.55f + 0.45f * r;
    }

    private static float kick(float tau, float from, float peak, float rest) {
        if (tau < RISE_MS) {
            float t = tau / RISE_MS;
            return from + (peak - from) * (1f - (1f - t) * (1f - t));
        }
        float u = tau - RISE_MS;
        return rest + (peak - rest) * (float) (Math.exp(-u / SPRING_DECAY_MS) * Math.cos(u / SPRING_PERIOD_MS));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        boolean real = art != null && art.logo != null;
        if (!playing) {
            if (art == null) return;
            bitmapPaint.setAlpha(255);
            rect.set(0, 0, getWidth(), getHeight());
            canvas.drawBitmap(art.ink, null, rect, bitmapPaint);
            return;
        }
        if (art != null && !real) {
            bitmapPaint.setAlpha(Math.round(255 * smooth(0f, 400f, elapsed - Math.max(0f, artAt))));
            rect.set(0, 0, getWidth(), getHeight());
            canvas.drawBitmap(art.ink, null, rect, bitmapPaint);
            return;
        }
        float unit = getWidth() / 400f;
        float sx = real ? getWidth() / (float) art.ink.getWidth() : 0f;
        float sy = real ? getHeight() / (float) art.ink.getHeight() : 0f;
        float standInMid = 50f * unit;

        float lt = Math.min(1f, elapsed / LOGO_MS);
        if (lt > 0f) {
            float scale = 0.72f + 0.28f * soft.getInterpolation(lt);
            int alpha = Math.round(255 * smooth(0f, 0.6f, lt));
            float cx = real ? art.logo.exactCenterX() * sx : 50f * unit;
            float cy = real ? art.logo.exactCenterY() * sy : standInMid;
            canvas.save();
            canvas.scale(scale, scale, cx, cy);
            if (real) {
                bitmapPaint.setAlpha(alpha);
                rect.set(art.logo.left * sx, art.logo.top * sy, art.logo.right * sx, art.logo.bottom * sy);
                canvas.drawBitmap(art.ink, art.logo, rect, bitmapPaint);
            } else {
                drawStandInLogo(canvas, cx, cy, 31f * unit, alpha);
            }
            canvas.restore();
        }

        int last = finalSweep();
        float loud = real ? art.tallest * sy : 60f * unit;
        float resting = loud * 0.2f;
        int realBars = real ? art.barTop.length : 0;
        int bars = Math.max(STAND_IN_BARS, realBars);
        int baseAlpha = Color.alpha(color);
        for (int i = 0; i < bars; i++) {
            int k = (int) Math.floor((elapsed - hit(0, i)) / SWEEP_PERIOD);
            if (elapsed < hit(0, i)) continue;
            if (last >= 0) k = Math.min(k, last);
            float tau = elapsed - hit(k, i);
            boolean landing = k == last;
            float standInLeft = (100f + Math.min(i, STAND_IN_BARS - 1) * 12.83f) * unit;
            float standInWidth = 6f * unit;
            float peak = Math.min(getHeight(), loud * peakShare(i) * 1.1f);
            float from = k == 0 ? 0f : resting;
            float left, right, height, centre;
            if (landing && i < realBars) {
                float top = art.barTop[i] * sy;
                float bottom = art.barBottom[i] * sy;
                float realLeft = art.barLeft[i] * sx;
                float realRight = art.barRight[i] * sx;
                float glide = k == 0 ? 1f : smooth(0f, RISE_MS + 260f, tau);
                left = standInLeft + (realLeft - standInLeft) * glide;
                right = left + (standInWidth + (realRight - realLeft - standInWidth) * glide);
                float target = bottom - top;
                height = kick(tau, from, Math.max(peak, target * 1.15f), target);
                centre = standInMid + ((top + bottom) / 2f - standInMid) * glide;
            } else if (i < STAND_IN_BARS) {
                left = standInLeft;
                right = left + standInWidth;
                height = kick(tau, from, peak, landing ? 0f : resting);
                centre = standInMid;
                if (landing && tau > RISE_MS + 300f) continue;
            } else {
                continue;
            }
            float width = right - left;
            height = Math.max(width, height);
            rect.set(left, centre - height / 2f, right, centre + height / 2f);
            float appear = k == 0 ? Math.min(1f, tau / 90f) : 1f;
            barPaint.setAlpha(Math.round(baseAlpha * appear));
            canvas.drawRoundRect(rect, width / 2f, width / 2f, barPaint);
        }
    }

    private void drawStandInLogo(Canvas canvas, float cx, float cy, float r, int alpha) {
        int layer = canvas.saveLayer(cx - r - 2, cy - r - 2, cx + r + 2, cy + r + 2, null);
        barPaint.setAlpha(Math.round(Color.alpha(color) * alpha / 255f));
        canvas.drawCircle(cx, cy, r, barPaint);
        float[] ys = {-0.3f, 0.02f, 0.3f};
        float[] widths = {1.18f, 0.98f, 0.78f};
        float[] strokes = {0.17f, 0.14f, 0.12f};
        for (int k = 0; k < 3; k++) {
            float y = cy + ys[k] * r;
            float half = widths[k] * r / 2f;
            arc.reset();
            arc.moveTo(cx - half, y + 0.1f * r);
            arc.quadTo(cx, y - 0.16f * r, cx + half, y + 0.02f * r);
            clear.setStrokeWidth(strokes[k] * r);
            canvas.drawPath(arc, clear);
        }
        canvas.restoreToCount(layer);
    }
}
