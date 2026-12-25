package dev.lelonio.square.ui.player.sharecard;

/**
 * Vertical room a template gives its credit block: the block hangs from a fixed bottom edge in the
 * template's metadata band, and the lyric box gives up only what the block would otherwise cover.
 *
 * Ported from amarinne/spicy-ex (AGPL-3.0).
 */
final class CreditSpace {
    private CreditSpace() { }

    static String[] rows(String credit) {
        if (credit == null || credit.isEmpty()) return new String[]{"", ""};
        int split = credit.indexOf('\n');
        if (split < 0) return new String[]{credit, ""};
        return new String[]{credit.substring(0, split), credit.substring(split + 1)};
    }

    private static final String UPLOADED = "uploaded by ";
    private static final String MADE = "made by ";

    static int[][] nameSpans(String contributors) {
        if (contributors == null) return new int[0][];
        int length = contributors.length();
        int uploaderStart = contributors.startsWith(UPLOADED) ? UPLOADED.length() : -1;
        if (uploaderStart >= 0) {
            int joint = contributors.indexOf(", " + MADE, uploaderStart);
            int uploaderEnd = joint < 0 ? length : joint;
            int makerStart = joint < 0 ? -1 : joint + 2 + MADE.length();
            return spans(uploaderStart, uploaderEnd, makerStart, length);
        }
        if (contributors.startsWith(MADE)) return spans(MADE.length(), length, -1, length);
        return new int[0][];
    }

    private static int[][] spans(int firstStart, int firstEnd, int secondStart, int secondEnd) {
        boolean first = firstStart < firstEnd;
        boolean second = secondStart >= 0 && secondStart < secondEnd;
        int[][] out = new int[(first ? 1 : 0) + (second ? 1 : 0)][];
        int at = 0;
        if (first) out[at++] = new int[]{firstStart, firstEnd};
        if (second) out[at] = new int[]{secondStart, secondEnd};
        return out;
    }

    static boolean fits(float blockHeight, float room) {
        return blockHeight <= room;
    }

    static float blockTop(float anchorBottom, float blockHeight) {
        return anchorBottom - blockHeight;
    }

    static float lift(float blockHeight, float gap, float bandBottom, float creditBottom) {
        if (blockHeight <= 0f) return 0f;
        return blockHeight + gap + Math.max(0f, bandBottom - creditBottom);
    }

    static float maxBlockHeight(float boxTop, float anchorBottom, float gap, float minLyric) {
        return Math.max(0f, anchorBottom - gap - boxTop - minLyric);
    }

    static float lyricHeight(float boxTop, float boxHeight, float anchorBottom, float blockHeight,
                             float gap, float minLyric) {
        float free = blockTop(anchorBottom, blockHeight) - gap - boxTop;
        return Math.min(boxHeight, Math.max(Math.min(boxHeight, minLyric), free));
    }
}
