package dev.lelonio.square.ui.player.sharecard;

import android.graphics.Bitmap;
import android.graphics.Rect;

/**
 * Parsed Spotify Code logo and bar geometry used by {@link CodeView} for the Spicy EX wave reveal.
 */
public final class CodeArt {
    public final Bitmap ink;
    public final Rect logo;
    public final float[] barLeft, barRight, barTop, barBottom;
    public final float midY, tallest;
    public final int color;

    public CodeArt(Bitmap ink, Rect logo, float[] barLeft, float[] barRight,
            float[] barTop, float[] barBottom, int color) {
        this.ink = ink;
        this.logo = logo;
        this.barLeft = barLeft;
        this.barRight = barRight;
        this.barTop = barTop;
        this.barBottom = barBottom;
        this.color = color;
        this.midY = logo == null ? ink.getHeight() / 2f : logo.exactCenterY();
        float max = 0f;
        for (int i = 0; i < barTop.length; i++) max = Math.max(max, barBottom[i] - barTop[i]);
        this.tallest = max;
    }
}
