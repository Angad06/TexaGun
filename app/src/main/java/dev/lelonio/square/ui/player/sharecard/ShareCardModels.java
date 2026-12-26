package dev.lelonio.square.ui.player.sharecard;

import android.content.ComponentName;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Data models for the lyric share-card studio, ported from amarinne/spicy-ex (AGPL-3.0).
 */
enum TextAlign { AUTO, START, CENTER, END }

enum TextPos { AUTO, TOP, MIDDLE, BOTTOM }

final class TextStyle {
    final TextAlign align;
    final TextPos pos;

    TextStyle(TextAlign align, TextPos pos) {
        this.align = align;
        this.pos = pos;
    }
}

final class TextBox {
    final float left, top, width, height;
    final int color, subColor;
    final Layout.Alignment align;
    final Typeface face;
    final float maxSize;

    TextBox(float left, float top, float width, float height, int color, int subColor, boolean center) {
        this(left, top, width, height, color, subColor, center, null);
    }

    TextBox(float left, float top, float width, float height, int color, int subColor, boolean center,
            Typeface face) {
        this.left = left;
        this.top = top;
        this.width = width;
        this.height = height;
        this.color = color;
        this.subColor = subColor;
        this.align = center ? Layout.Alignment.ALIGN_CENTER : Layout.Alignment.ALIGN_NORMAL;
        this.face = face;
        this.maxSize = ShareCardCanvasRenderer.MAX_TEXT;
    }

    private TextBox(TextBox from, float left, float top, float height, Layout.Alignment align,
                    float maxSize) {
        this.left = left;
        this.top = top;
        this.width = from.width;
        this.height = height;
        this.color = from.color;
        this.subColor = from.subColor;
        this.align = align;
        this.face = from.face;
        this.maxSize = maxSize;
    }

    TextBox moved(float left, float top, float height) {
        return new TextBox(this, left, top, height, align, maxSize);
    }

    TextBox aligned(Layout.Alignment align) {
        return new TextBox(this, left, top, height, align, maxSize);
    }

    TextBox capped(float size) {
        return new TextBox(this, left, top, height, align, Math.max(ShareCardCanvasRenderer.MIN_TEXT, size));
    }
}

final class Fitted {
    final List<StaticLayout> main = new ArrayList<>();
    final List<StaticLayout> sub = new ArrayList<>();
    float height;
}

final class Piece {
    final int id;
    final Bitmap bitmap;
    final float x;
    final float y;
    final float size;
    final float[] lineLeft, lineRight, lineTop, lineBottom;

    Piece(int id, Bitmap bitmap, float x, float y, float size, List<float[]> lines) {
        this.id = id;
        this.bitmap = bitmap;
        this.x = x;
        this.y = y;
        this.size = size;
        int n = lines.size();
        lineLeft = new float[n];
        lineRight = new float[n];
        lineTop = new float[n];
        lineBottom = new float[n];
        for (int i = 0; i < n; i++) {
            float[] line = lines.get(i);
            lineLeft[i] = line[0];
            lineRight[i] = line[1];
            lineTop[i] = line[2];
            lineBottom[i] = line[3];
        }
    }
}

final class LineSlide {
    final View host;
    final List<View> strips;
    Runnable reveal;

    LineSlide(View host, List<View> strips) {
        this.host = host;
        this.strips = strips;
    }
}

final class DirectTarget {
    final ComponentName component;
    final Drawable icon;
    final String label;

    DirectTarget(ComponentName component, Drawable icon, String label) {
        this.component = component;
        this.icon = icon;
        this.label = label;
    }
}

final class CardRecipe {
    interface Maker {
        Bitmap make(boolean rounded) throws Exception;
    }

    private final Maker make;
    private Bitmap square;

    CardRecipe(Maker make) {
        this.make = make;
    }

    synchronized Bitmap get() throws Exception {
        if (square == null) square = make.make(false);
        return square;
    }
}

final class CodeSlot {
    final float right, centreY, width;
    final boolean paper;

    CodeSlot(float right, float centreY, float width, boolean paper) {
        this.right = right;
        this.centreY = centreY;
        this.width = width;
        this.paper = paper;
    }

    RectF frame(Bitmap code) {
        float height = width * code.getHeight() / Math.max(1f, code.getWidth());
        return new RectF(right - width, centreY - height / 2f, right, centreY + height / 2f);
    }
}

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
