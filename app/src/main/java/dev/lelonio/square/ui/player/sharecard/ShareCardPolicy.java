package dev.lelonio.square.ui.player.sharecard;

import dev.lelonio.square.data.Lyrics;
import dev.lelonio.square.data.LyricsCredit;

import java.util.Locale;

/**
 * Text formatting, URL conversion, and response-credit helpers for lyric share cards.
 *
 * Ported and adapted from amarinne/spicy-ex (AGPL-3.0).
 */
final class ShareCardPolicy {
    private ShareCardPolicy() { }

    static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    static String safe(String value) {
        return value == null ? "" : value;
    }

    static boolean isSpotifyTrackUri(String uri) {
        return uri != null && (uri.startsWith("spotify:track:") || uri.startsWith("spotify:episode:"));
    }

    static String trackWebUrl(String uri) {
        if (isBlank(uri)) return "";
        if (uri.startsWith("spotify:")) {
            int first = uri.indexOf(':');
            int second = first < 0 ? -1 : uri.indexOf(':', first + 1);
            int third = second < 0 ? -1 : uri.indexOf(':', second + 1);
            if (first < 0 || second < 0) return "";
            String type = uri.substring(first + 1, second);
            String id = third < 0 ? uri.substring(second + 1) : uri.substring(second + 1, third);
            if (isBlank(type) || isBlank(id)) return "";
            return "https://open.spotify.com/" + type + "/" + id;
        }
        if (uri.startsWith("ytmusic:")) {
            String id = uri.substring(uri.lastIndexOf(':') + 1);
            return isBlank(id) ? "" : "https://music.youtube.com/watch?v=" + id;
        }
        return "";
    }

    /** Returns {@code rawTranslation} unless blank or equivalent to {@code mainText}. */
    static String displayTranslation(String mainText, String rawTranslation) {
        if (isBlank(rawTranslation)) return "";
        if (!isBlank(mainText) && sameText(mainText, rawTranslation)) return "";
        return rawTranslation.trim();
    }

    private static boolean sameText(String a, String b) {
        return normalizeForCompare(a).equals(normalizeForCompare(b));
    }

    private static String normalizeForCompare(String s) {
        StringBuilder out = new StringBuilder(s.length());
        int i = 0;
        while (i < s.length()) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (!isIgnoredForComparison(cp)) {
                out.appendCodePoint(Character.toLowerCase(cp));
            }
        }
        return out.toString().toLowerCase(Locale.ROOT);
    }

    private static boolean isIgnoredForComparison(int cp) {
        if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) return true;
        switch (Character.getType(cp)) {
            case Character.CONNECTOR_PUNCTUATION:
            case Character.DASH_PUNCTUATION:
            case Character.START_PUNCTUATION:
            case Character.END_PUNCTUATION:
            case Character.INITIAL_QUOTE_PUNCTUATION:
            case Character.FINAL_QUOTE_PUNCTUATION:
            case Character.OTHER_PUNCTUATION:
            case Character.MATH_SYMBOL:
            case Character.CURRENCY_SYMBOL:
                return true;
            default:
                return false;
        }
    }

    static String creditText(Lyrics lyrics, boolean includeUrls) {
        if (lyrics == null || lyrics.getCredit() == null) return "";
        LyricsCredit credit = lyrics.getCredit();
        String provider = safe(credit.getProvider()).trim();
        if (provider.isEmpty()) return "";
        StringBuilder text = new StringBuilder(provider);
        String uploader = safe(credit.getUploader()).trim();
        String maker = safe(credit.getMaker()).trim();
        String uploaderUrl = safe(credit.getUploaderUrl()).trim();
        String makerUrl = safe(credit.getMakerUrl()).trim();
        if (!uploader.isEmpty()) {
            text.append('\n').append("uploaded by ").append(uploader);
            if (includeUrls && !uploaderUrl.isEmpty()) {
                text.append('\n').append(uploaderUrl);
            }
        }
        if (!maker.isEmpty()) {
            if (!uploader.isEmpty()) {
                text.append(includeUrls ? '\n' : ", ");
            } else {
                text.append('\n');
            }
            text.append("made by ").append(maker);
            if (includeUrls && !makerUrl.isEmpty()) {
                text.append('\n').append(makerUrl);
            }
        }
        return text.toString();
    }

    static String sharedText(Lyrics lyrics, String quote, String title, String artist, String trackLink) {
        StringBuilder text = new StringBuilder();
        if (!isBlank(quote)) {
            text.append('"').append(quote.trim()).append("\"\n");
        }
        text.append(safe(title));
        if (!isBlank(artist)) {
            text.append(" - ").append(artist);
        }
        String credits = creditText(lyrics, true);
        if (!credits.isEmpty()) {
            text.append('\n').append(credits);
        }
        if (!isBlank(trackLink)) {
            text.append('\n').append(trackLink);
        }
        return text.toString();
    }
}
