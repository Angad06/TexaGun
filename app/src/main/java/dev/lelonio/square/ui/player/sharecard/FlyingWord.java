package dev.lelonio.square.ui.player.sharecard;

import android.graphics.Bitmap;

/**
 * A word in flight: its look in the lyrics list and on the card, and both places.
 * Ported from amarinne/spicy-ex (AGPL-3.0).
 */
final class FlyingWord {
    int order;
    Bitmap source;
    float sourceSize, sourceOriginX, sourceBaseline;
    float fromX, fromBaseline, fromScreenSize;
    Bitmap card;
    float cardSize, cardOriginX, cardBaseline;
    float toX, toBaseline, toScreenSize;
}
