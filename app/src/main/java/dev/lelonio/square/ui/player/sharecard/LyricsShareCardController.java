package dev.lelonio.square.ui.player.sharecard;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import dev.lelonio.square.R;
import dev.lelonio.square.data.LyricLine;
import dev.lelonio.square.data.Lyrics;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import timber.log.Timber;

import static dev.lelonio.square.ui.player.sharecard.ShareCardCanvasRenderer.H;
import static dev.lelonio.square.ui.player.sharecard.ShareCardCanvasRenderer.W;
import static dev.lelonio.square.ui.player.sharecard.ShareCardCanvasRenderer.blurIfCached;
import static dev.lelonio.square.ui.player.sharecard.ShareCardCanvasRenderer.cachedBlur;
import static dev.lelonio.square.ui.player.sharecard.ShareCardCanvasRenderer.codeSlot;
import static dev.lelonio.square.ui.player.sharecard.ShareCardCanvasRenderer.creditLift;
import static dev.lelonio.square.ui.player.sharecard.ShareCardCanvasRenderer.layoutLyrics;
import static dev.lelonio.square.ui.player.sharecard.ShareCardCanvasRenderer.lyricBox;
import static dev.lelonio.square.ui.player.sharecard.ShareCardCanvasRenderer.onPaper;
import static dev.lelonio.square.ui.player.sharecard.ShareCardCanvasRenderer.quotePieces;
import static dev.lelonio.square.ui.player.sharecard.ShareCardCanvasRenderer.quoteTop;
import static dev.lelonio.square.ui.player.sharecard.ShareCardCanvasRenderer.renderCard;
import static dev.lelonio.square.ui.player.sharecard.ShareCardCanvasRenderer.renderCardScaled;
import static dev.lelonio.square.ui.player.sharecard.ShareCardCanvasRenderer.textBox;
import static dev.lelonio.square.ui.player.sharecard.ShareCardExporter.codeArt;
import static dev.lelonio.square.ui.player.sharecard.ShareCardPolicy.displayTranslation;
import static dev.lelonio.square.ui.player.sharecard.ShareCardPolicy.isBlank;
import static dev.lelonio.square.ui.player.sharecard.ShareCardPolicy.isSpotifyTrackUri;
import static dev.lelonio.square.ui.player.sharecard.ShareCardPolicy.safe;
import static dev.lelonio.square.ui.player.sharecard.ShareCardPolicy.trackWebUrl;

/**
 * Lyric share card studio: a preview sheet over the player, and the image it shares.
 *
 * Eight designs (Glass, Classic, Minimal, Polaroid, Poster, Vinyl, Ticket, Spotlight),
 * two backdrops (blurred artwork, lyrics background gradient), optional Spotify Code,
 * translation toggle, text alignment and position controls, multi-line picker sheet,
 * swipe gestures, and direct chat app share row.
 *
 * Ported and adapted from amarinne/spicy-ex (AGPL-3.0).
 */
public final class LyricsShareCardController {
    private static final String TAG = "LyricsShareCard";

    private static final String PREFS = "square_share_card";
    private static final String PREF_DESIGN = "share_card_design";
    private static final String PREF_BACKDROP = "share_card_backdrop";
    private static final String PREF_CODE = "share_card_spotify_code";
    private static final String PREF_ALIGN = "share_card_text_align";
    private static final String PREF_POS = "share_card_text_pos";

    public static final class ShareTrack {
        public final String uri;
        public final String title;
        public final String artist;

        public ShareTrack(String uri, String title, String artist) {
            this.uri = safe(uri);
            this.title = safe(title);
            this.artist = safe(artist);
        }
    }

    public interface BackgroundSnapshot {
        Bitmap render(int width, int height);
    }

    public interface StateListener {
        void onShowingChanged(boolean showing);
    }

    /** Screen-space bounds and typography of the held lyric line for the fly-in animation. */
    public static final class ShareLineOrigin {
        public final float screenX;
        public final float screenY;
        public final float widthPx;
        public final float heightPx;
        public final float textSizePx;
        public final int textColor;
        public final boolean bold;
        public final boolean alignEnd;

        public ShareLineOrigin(float screenX, float screenY, float widthPx, float heightPx,
                               float textSizePx, int textColor, boolean bold, boolean alignEnd) {
            this.screenX = screenX;
            this.screenY = screenY;
            this.widthPx = widthPx;
            this.heightPx = heightPx;
            this.textSizePx = textSizePx;
            this.textColor = textColor;
            this.bold = bold;
            this.alignEnd = alignEnd;
        }
    }

    enum Design { GLASS, CLASSIC, MINIMAL, POLAROID, POSTER, VINYL, TICKET, SPOTLIGHT }
    enum Backdrop { BLUR, COLOR }
    private enum Transition { SLIDE_LEFT, SLIDE_RIGHT, SLIDE_UP, SLIDE_DOWN, FADE, TEXT, ALIGN }

    private static final ExecutorService RENDER = Executors.newSingleThreadExecutor();
    private static final ExecutorService THUMBS = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_LESS_FAVORABLE);
            runnable.run();
        }, "SquareShareThumbs");
        thread.setDaemon(true);
        return thread;
    });
    private static final ExecutorService NETWORK = Executors.newSingleThreadExecutor();

    private static final int THUMB_W_DP = 58;
    private static final int THUMB_H_DP = 72;
    private static final int R_ICON_ANIMATOR = 0x7F5EC0DE;
    private static final Map<String, Bitmap> SPOTIFY_CODES = new LinkedHashMap<>();
    private static final Bitmap PENDING_CODE = Bitmap.createBitmap(4, 1, Bitmap.Config.ARGB_8888);

    private final Activity activity;
    private final OkHttpClient httpClient;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;

    private View overlay;
    private volatile int sheetSession;
    private FrameLayout cardHost;
    private FrameLayout currentCard;
    private ImageView currentBase;
    private FrameLayout currentTextLayer;
    private Map<Integer, ImageView> pieceViews = new HashMap<>();
    private Map<Integer, Piece> pieceData = new HashMap<>();

    private ImageView peekPrev;
    private ImageView peekNext;
    private int peekGeneration;
    private volatile CardRecipe currentRecipe;
    private Bitmap currentCode;
    private CodeView currentCodeView;
    private boolean codeFailed;
    private boolean codePlayed;
    private int cardWidthPx;
    private final Map<String, Boolean> fitCache = new HashMap<>();

    private TextView hint;
    private final List<TextView> backdropChips = new ArrayList<>();
    private TextView codeChip;
    private TextView translationChip;
    private TextView designLabel;
    private TextView designCounter;
    private final List<TextView> tabChips = new ArrayList<>();
    private final List<ImageView> alignButtons = new ArrayList<>();
    private final List<ImageView> posButtons = new ArrayList<>();
    private View alignGroup;
    private TextView autoChip;

    private HorizontalScrollView designStrip;
    private final List<ImageView> designThumbs = new ArrayList<>();
    private final List<View> designFrames = new ArrayList<>();
    private final List<TextView> designNames = new ArrayList<>();
    private volatile int thumbGeneration;

    private Lyrics document;
    private final TreeSet<Integer> picked = new TreeSet<>();
    private boolean showTranslation = true;
    private ShareTrack track;
    private Bitmap artwork;
    private ViewGroup root;
    private Design design;
    private Backdrop backdrop;
    private boolean spotifyCode;
    private TextStyle textStyle;
    private volatile int generation;
    private BackgroundSnapshot backgroundSnapshot;
    private Bitmap lyricsBackground;
    private StateListener stateListener;
    private ShareLineOrigin sourceOrigin;
    private View carouselView;
    private FlightView currentFlight;
    private ValueAnimator flightAnimator;
    private boolean quoteFlying;
    private Runnable pendingHandOff;

    private View teaseFinger;
    private View teasePill;
    private ValueAnimator teaseClock;

    private View picker;
    private TextView pickCount;
    private final Map<Integer, View> pickRows = new LinkedHashMap<>();
    private final Map<Integer, LineSlide> lineSlides = new HashMap<>();

    public LyricsShareCardController(Activity activity, OkHttpClient httpClient) {
        this.activity = activity;
        this.httpClient = httpClient;
        this.prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.design = enumOr(Design.class, prefs.getString(PREF_DESIGN, null), Design.GLASS);
        this.backdrop = enumOr(Backdrop.class, prefs.getString(PREF_BACKDROP, null), Backdrop.BLUR);
        this.spotifyCode = prefs.getBoolean(PREF_CODE, false);
        this.textStyle = new TextStyle(
                enumOr(TextAlign.class, prefs.getString(PREF_ALIGN, null), TextAlign.AUTO),
                enumOr(TextPos.class, prefs.getString(PREF_POS, null), TextPos.AUTO));
    }

    public void setBackgroundSnapshot(BackgroundSnapshot snapshot) {
        backgroundSnapshot = snapshot;
    }

    public void setStateListener(StateListener listener) {
        stateListener = listener;
    }

    public boolean isShowing() {
        return overlay != null;
    }

    /** Handles system Back: closes the line picker if open, otherwise dismisses the studio. */
    public boolean handleBack() {
        if (closePickerIfOpen()) return true;
        if (isShowing()) {
            dismiss();
            return true;
        }
        return false;
    }

    public void showForLine(ViewGroup root, Lyrics lyrics, ShareTrack track, Bitmap art, int index) {
        showForLine(root, lyrics, track, art, index, null);
    }

    public void showForLine(ViewGroup root, Lyrics lyrics, ShareTrack track, Bitmap art, int index,
                            ShareLineOrigin origin) {
        if (activity == null || root == null || track == null || lyrics == null) return;
        if (lyrics.getLines().isEmpty()) return;
        this.root = root;
        this.document = lyrics;
        this.track = track;
        this.artwork = art;
        this.picked.clear();
        int clamped = Math.max(0, Math.min(index, lyrics.getLines().size() - 1));
        if (!isBlankLine(clamped)) {
            this.picked.add(clamped);
        } else {
            int next = nextLyric(clamped, lyrics.getLines().size() - 1);
            if (next >= 0) this.picked.add(next);
            else {
                int prev = previousLyric(clamped, 0);
                if (prev >= 0) this.picked.add(prev);
            }
        }
        if (this.picked.isEmpty()) return;
        this.showTranslation = true;
        show(origin);
    }

    private void show(ShareLineOrigin origin) {
        if (activity == null || root == null || track == null) return;
        dismiss();
        sourceOrigin = origin;
        lyricsBackground = null;
        fitCache.clear();
        codePlayed = false;
        codeFailed = false;
        overlay = buildPreview();
        final View expectedOverlay = overlay;
        final int expectedSession = ++sheetSession;
        overlay.setElevation(dp(64));
        root.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (stateListener != null) stateListener.onShowingChanged(true);

        if (origin != null) {
            expectedOverlay.post(() -> {
                if (overlay != expectedOverlay || sheetSession != expectedSession) return;
                flyWordsIn(origin, expectedOverlay, expectedSession);
            });
        }

        BackgroundSnapshot snapshot = backgroundSnapshot;
        if (snapshot != null) {
            RENDER.execute(() -> {
                if (sheetSession != expectedSession) return;
                Bitmap frame = snapshot.render(W, H);
                main.post(() -> {
                    if (frame == null) return;
                    if (overlay != expectedOverlay || sheetSession != expectedSession) {
                        frame.recycle();
                        return;
                    }
                    lyricsBackground = frame;
                    if (backdrop == Backdrop.COLOR) {
                        render(Transition.FADE);
                        renderThumbs();
                    }
                });
            });
        }
        render(Transition.FADE);
        renderThumbs();
        if (codeEnabled()) fetchSpotifyCode();
        if (document != null && !picked.isEmpty() && hintPasses() > 0) {
            View teaseHost = overlay;
            long delay = origin != null ? 1150L : 650L;
            teaseHost.postDelayed(() -> {
                if (overlay == teaseHost) teaseNextLine();
            }, delay);
        }
    }

    private boolean codeEnabled() {
        return spotifyCode && track != null && isSpotifyTrackUri(track.uri);
    }

    public void dismiss() {
        boolean wasShowing = overlay != null;
        generation++;
        sheetSession++;
        if (flightAnimator != null) {
            flightAnimator.removeAllListeners();
            flightAnimator.cancel();
            flightAnimator = null;
        }
        pendingHandOff = null;
        quoteFlying = false;
        final FlightView leavingFlight = currentFlight;
        currentFlight = null;
        sourceOrigin = null;
        carouselView = null;
        if (overlay != null && overlay.getParent() instanceof ViewGroup) {
            View leaving = overlay;
            leaving.animate().alpha(0f).setDuration(180).withLayer()
                    .withEndAction(() -> {
                        if (leaving.getParent() instanceof ViewGroup) {
                            ((ViewGroup) leaving.getParent()).removeView(leaving);
                        }
                        if (leavingFlight != null) leavingFlight.recycleBitmaps();
                    }).start();
        } else if (leavingFlight != null) {
            leavingFlight.recycleBitmaps();
        }
        overlay = null;
        cardHost = null;
        currentCard = null;
        currentBase = null;
        thumbGeneration++;
        designThumbs.clear();
        designFrames.clear();
        designNames.clear();
        designStrip = null;
        designLabel = null;
        translationChip = null;
        codeChip = null;
        designCounter = null;
        autoChip = null;
        alignGroup = null;
        alignButtons.clear();
        posButtons.clear();
        backdropChips.clear();
        tabChips.clear();
        peekPrev = null;
        peekNext = null;
        currentTextLayer = null;
        currentCode = null;
        currentCodeView = null;
        lineSlides.clear();
        if (teaseClock != null) {
            teaseClock.removeAllListeners();
            teaseClock.cancel();
            teaseClock = null;
        }
        teasePill = null;
        teaseFinger = null;
        lyricsBackground = null;
        currentRecipe = null;
        picker = null;
        pickRows.clear();
        pickCount = null;
        pieceViews = new HashMap<>();
        pieceData = new HashMap<>();
        if (wasShowing && stateListener != null) stateListener.onShowingChanged(false);
    }

    public void dismissImmediately() {
        boolean wasShowing = overlay != null;
        generation++;
        sheetSession++;
        if (flightAnimator != null) {
            flightAnimator.removeAllListeners();
            flightAnimator.cancel();
            flightAnimator = null;
        }
        pendingHandOff = null;
        quoteFlying = false;
        FlightView leavingFlight = currentFlight;
        currentFlight = null;
        sourceOrigin = null;
        carouselView = null;
        if (overlay != null && overlay.getParent() instanceof ViewGroup) {
            ((ViewGroup) overlay.getParent()).removeView(overlay);
        }
        if (leavingFlight != null) leavingFlight.recycleBitmaps();
        overlay = null;
        cardHost = null;
        currentCard = null;
        currentBase = null;
        if (teaseClock != null) {
            teaseClock.removeAllListeners();
            teaseClock.cancel();
            teaseClock = null;
        }
        lyricsBackground = null;
        currentRecipe = null;
        picker = null;
        if (wasShowing && stateListener != null) stateListener.onShowingChanged(false);
    }

    // ---------------------------------------------------------------- word fly-in (Spicy EX)

    private void handOff(Runnable run) {
        if (currentCard != null) run.run();
        else pendingHandOff = run;
    }

    private void flyWordsIn(ShareLineOrigin origin, View expectedOverlay, int expectedSession) {
        try {
            if (!(expectedOverlay instanceof ViewGroup) || cardHost == null || cardHost.getWidth() <= 0) return;
            if (origin.widthPx <= 0f || origin.textSizePx <= 0f) return;
            List<String> quotes = collectQuotes(selection());
            if (quotes.isEmpty()) return;
            String quote = quotes.get(0);
            if (quote == null || quote.trim().isEmpty()) return;

            TextPaint srcPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            srcPaint.setTextSize(origin.textSizePx);
            srcPaint.setColor(origin.textColor);
            srcPaint.setTypeface(origin.bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            Paint.FontMetrics srcMetrics = srcPaint.getFontMetrics();
            int srcWidth = Math.max(1, Math.round(origin.widthPx));
            Layout.Alignment srcAlign = origin.alignEnd ? Layout.Alignment.ALIGN_OPPOSITE : Layout.Alignment.ALIGN_NORMAL;
            StaticLayout from = StaticLayout.Builder.obtain(quote, 0, quote.length(), srcPaint, srcWidth)
                    .setAlignment(srcAlign)
                    .setIncludePad(false)
                    .setLineSpacing(0f, 1.12f)
                    .build();

            TextBox box = lyricBox(design, textStyle, layoutCode(design) != null,
                    ShareCardPolicy.creditText(document, false));
            Fitted fitted = layoutLyrics(quotes, collectTranslations(selection()), box, false);
            if (fitted.main.size() != quotes.size() || fitted.main.isEmpty()) return;
            StaticLayout target = fitted.main.get(0);
            float targetSize = target.getPaint().getTextSize();
            TextPaint cardPaint = new TextPaint(target.getPaint());
            cardPaint.setColor(box.color);
            Paint.FontMetrics cardMetrics = cardPaint.getFontMetrics();

            float cardScale = cardHost.getWidth() / (float) W;
            float quoteTop = quoteTop(design, textStyle, box, fitted.height);
            int[] overlayLoc = new int[2];
            int[] cardLoc = new int[2];
            expectedOverlay.getLocationOnScreen(overlayLoc);
            cardHost.getLocationOnScreen(cardLoc);
            // The card is still rising into place; aim for where it comes to rest.
            float settle = carouselView == null ? 0f : carouselView.getTranslationY();

            // Vertically center the reconstructed source layout inside the Compose line box.
            float srcTopOffset = Math.max(0f, (origin.heightPx - from.getHeight()) / 2f);
            float srcBaseX = origin.screenX - overlayLoc[0];
            float srcBaseY = origin.screenY - overlayLoc[1] + srcTopOffset;

            List<FlyingWord> flying = new ArrayList<>();
            BreakIterator words = BreakIterator.getWordInstance();
            words.setText(quote);
            int order = 0;
            for (int start = words.first(), end = words.next(); end != BreakIterator.DONE;
                 start = end, end = words.next()) {
                if (quote.substring(start, end).trim().isEmpty()) continue;
                boolean any = false;
                int partStart = start;
                for (int k = start + 1; k <= end; k++) {
                    boolean split = k == end
                            || target.getLineForOffset(k) != target.getLineForOffset(k - 1)
                            || from.getLineForOffset(k) != from.getLineForOffset(k - 1);
                    if (!split) continue;
                    String part = quote.substring(partStart, k);
                    if (!part.trim().isEmpty()) {
                        int srcLine = from.getLineForOffset(partStart);
                        int dstLine = target.getLineForOffset(partStart);
                        int srcPad = Math.max(2, Math.round(origin.textSizePx * 0.25f));
                        int srcW = Math.max(1, Math.round(srcPaint.measureText(part)) + srcPad * 2);
                        int srcH = Math.max(1, Math.round(srcMetrics.bottom - srcMetrics.top) + srcPad * 2);
                        Bitmap srcBmp = Bitmap.createBitmap(srcW, srcH, Bitmap.Config.ARGB_8888);
                        new Canvas(srcBmp).drawText(part, srcPad, srcPad - srcMetrics.top, srcPaint);

                        int dstPad = Math.max(2, Math.round(targetSize * 0.25f));
                        int dstW = Math.max(1, Math.round(cardPaint.measureText(part)) + dstPad * 2);
                        int dstH = Math.max(1, Math.round(cardMetrics.bottom - cardMetrics.top) + dstPad * 2);
                        Bitmap dstBmp = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888);
                        new Canvas(dstBmp).drawText(part, dstPad, dstPad - cardMetrics.top, cardPaint);

                        FlyingWord w = new FlyingWord();
                        w.order = order;
                        w.source = srcBmp;
                        w.sourceSize = origin.textSizePx;
                        w.sourceOriginX = srcPad;
                        w.sourceBaseline = srcPad - srcMetrics.top;
                        w.fromX = srcBaseX + from.getPrimaryHorizontal(partStart);
                        w.fromBaseline = srcBaseY + from.getLineBaseline(srcLine);
                        w.fromScreenSize = origin.textSizePx;

                        w.card = dstBmp;
                        w.cardSize = targetSize;
                        w.cardOriginX = dstPad;
                        w.cardBaseline = dstPad - cardMetrics.top;
                        w.toX = cardLoc[0] - overlayLoc[0]
                                + (box.left + target.getPrimaryHorizontal(partStart)) * cardScale;
                        w.toBaseline = cardLoc[1] - settle - overlayLoc[1]
                                + (quoteTop + target.getLineBaseline(dstLine)) * cardScale;
                        w.toScreenSize = targetSize * cardScale;
                        flying.add(w);
                        any = true;
                    }
                    partStart = k;
                }
                if (any) order++;
            }
            if (flying.isEmpty()) return;
            orderAlongTravel(flying);

            FlightView flight = new FlightView(activity, flying, dp(14));
            flight.setElevation(dp(70));
            ((ViewGroup) expectedOverlay).addView(flight, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            quoteFlying = true;
            currentFlight = flight;
            if (currentTextLayer != null) currentTextLayer.setAlpha(0f);

            int n = order;
            long stagger = n <= 1 ? 0 : Math.min(40L, 420L / (n - 1));
            long total = FlightView.FLIGHT_MS + stagger * Math.max(0, n - 1);
            flight.stagger = stagger;
            ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(total);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(a -> flight.setElapsed(a.getAnimatedFraction() * total));
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (flightAnimator == animator) flightAnimator = null;
                    if (overlay != expectedOverlay || sheetSession != expectedSession) {
                        if (flight.getParent() instanceof ViewGroup) {
                            ((ViewGroup) flight.getParent()).removeView(flight);
                        }
                        flight.recycleBitmaps();
                        return;
                    }
                    quoteFlying = false;
                    handOff(() -> {
                        if (currentFlight == flight) currentFlight = null;
                        if (currentTextLayer != null) {
                            currentTextLayer.animate().alpha(1f).setDuration(120).start();
                        }
                        flight.animate().alpha(0f).setStartDelay(60).setDuration(160).withEndAction(() -> {
                            if (flight.getParent() instanceof ViewGroup) {
                                ((ViewGroup) flight.getParent()).removeView(flight);
                            }
                            flight.recycleBitmaps();
                        }).start();
                    });
                }
            });
            flightAnimator = animator;
            animator.start();
        } catch (Throwable error) {
            Timber.tag(TAG).w(error, "word fly-in skipped");
            quoteFlying = false;
            if (currentTextLayer != null) currentTextLayer.setAlpha(1f);
        }
    }

    private static void orderAlongTravel(List<FlyingWord> flying) {
        float travel = 0f;
        for (FlyingWord w : flying) travel += w.toBaseline - w.fromBaseline;
        if (travel <= 0f) return;
        Map<Integer, float[]> starts = new HashMap<>();
        for (FlyingWord w : flying) {
            float[] at = starts.get(w.order);
            if (at == null || w.fromBaseline < at[0] - 1f
                    || (Math.abs(w.fromBaseline - at[0]) <= 1f && w.fromX < at[1])) {
                starts.put(w.order, new float[]{w.fromBaseline, w.fromX, w.fromScreenSize});
            }
        }
        List<Integer> byHeight = new ArrayList<>(starts.keySet());
        Collections.sort(byHeight, (a, b) -> Float.compare(starts.get(a)[0], starts.get(b)[0]));
        Map<Integer, Integer> lineOf = new HashMap<>();
        int line = -1;
        float lineBaseline = Float.NaN;
        for (int word : byHeight) {
            float[] at = starts.get(word);
            float tolerance = Math.max(4f, at[2] * 0.5f);
            if (line < 0 || at[0] - lineBaseline > tolerance) {
                line++;
                lineBaseline = at[0];
            }
            lineOf.put(word, line);
        }
        List<Integer> words = new ArrayList<>(starts.keySet());
        Collections.sort(words, (a, b) -> {
            int la = lineOf.get(a);
            int lb = lineOf.get(b);
            if (la != lb) return Integer.compare(lb, la);
            return Float.compare(starts.get(a)[1], starts.get(b)[1]);
        });
        Map<Integer, Integer> rank = new HashMap<>();
        for (int i = 0; i < words.size(); i++) rank.put(words.get(i), i);
        for (FlyingWord w : flying) w.order = rank.get(w.order);
    }

    // ---------------------------------------------------------------- gesture hint

    private void teaseNextLine() {
        if (document == null || cardHost == null || !(cardHost.getParent() instanceof FrameLayout)) return;
        if (picked.isEmpty()) return;
        int next = nextLyric(picked.last(), document.getLines().size() - 1);
        if (next < 0) return;
        TreeSet<Integer> candidate = new TreeSet<>(picked);
        candidate.add(next);
        if (!selectionFits(candidate)) return;
        if (!(overlay instanceof FrameLayout)) return;
        FrameLayout host = (FrameLayout) overlay;
        int passes = consumeHintPasses();
        if (passes <= 0) return;

        LinearLayout chip = new LinearLayout(activity);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(14), dp(9), dp(18), dp(9));
        GradientDrawable bg = glass(dp(20), 0, 50);
        bg.setColor(Color.argb(205, 22, 22, 26));
        chip.setBackground(bg);
        chip.setElevation(dp(30));
        chip.setMinimumWidth(Math.max(dp(190), Math.min(dp(280), cardHost.getWidth() - dp(40))));
        ImageView arrow = new ImageView(activity);
        arrow.setImageDrawable(new ShareCardIcon(ShareCardIcon.Kind.ARROW_UP, Color.WHITE));
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(dp(18), dp(18));
        arrowLp.rightMargin = dp(10);
        chip.addView(arrow, arrowLp);
        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        int maxText = Math.max(dp(120), cardHost.getWidth() - dp(70));
        TextView instruction = new TextView(activity);
        instruction.setText(str(R.string.share_card_hint_swipe_up, "Swipe up for the next line"));
        instruction.setTextColor(Color.WHITE);
        instruction.setTextSize(14);
        instruction.setTypeface(Typeface.DEFAULT_BOLD);
        instruction.setSingleLine(true);
        instruction.setEllipsize(TextUtils.TruncateAt.END);
        instruction.setMaxWidth(maxText);
        texts.addView(instruction);
        TextView preview = new TextView(activity);
        preview.setText("\u201C" + safe(document.getLines().get(next).getText()) + "\u201D");
        preview.setTextColor(Color.argb(170, 255, 255, 255));
        preview.setTextSize(12);
        preview.setSingleLine(true);
        preview.setEllipsize(TextUtils.TruncateAt.END);
        preview.setMaxWidth(maxText);
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        previewLp.topMargin = dp(2);
        texts.addView(preview, previewLp);
        texts.setGravity(Gravity.CENTER_HORIZONTAL);
        chip.setGravity(Gravity.CENTER);
        chip.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        int[] hostAt = new int[2];
        int[] cardAt = new int[2];
        host.getLocationOnScreen(hostAt);
        cardHost.getLocationOnScreen(cardAt);
        float cardTop = cardAt[1] - hostAt[1] - cardHost.getTranslationY();
        float cardBottom = cardTop + cardHost.getHeight();
        float cardCenterX = cardAt[0] - hostAt[0] + cardHost.getWidth() / 2f;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = Math.round(cardBottom + dp(10));
        host.addView(chip, lp);
        teasePill = chip;

        View finger = new View(activity);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(Color.argb(110, 255, 255, 255));
        dot.setStroke(dp(2), Color.argb(230, 255, 255, 255));
        finger.setBackground(dot);
        finger.setElevation(dp(32));
        int fingerSize = dp(46);
        FrameLayout.LayoutParams fingerLp = new FrameLayout.LayoutParams(fingerSize, fingerSize,
                Gravity.TOP | Gravity.START);
        float fingerStartY = cardBottom - cardHost.getHeight() * 0.22f - fingerSize / 2f;
        fingerLp.leftMargin = Math.round(cardCenterX - fingerSize / 2f);
        fingerLp.topMargin = Math.round(fingerStartY);
        host.addView(finger, fingerLp);
        finger.setAlpha(0f);
        teaseFinger = finger;

        View card = cardHost;
        card.setPivotX(card.getWidth() / 2f);
        card.setPivotY(card.getHeight());
        card.setCameraDistance(8000f * activity.getResources().getDisplayMetrics().density);
        float lift = dp(26);
        float tilt = 4f;
        float travel = Math.min(dp(130), cardHost.getHeight() * 0.35f);
        chip.setAlpha(0f);
        TextView hintText = hint;
        final float pass = 1650f;
        final float total = passes * pass + 450f;
        ValueAnimator clock = ValueAnimator.ofFloat(0f, 1f);
        clock.setDuration((long) total);
        clock.setInterpolator(null);
        clock.addUpdateListener(a -> {
            float t = a.getAnimatedFraction() * total;
            float chipIn = Math.min(1f, t / 350f);
            float chipOut = Math.max(0f, Math.min(1f, (t - (total - 350f)) / 350f));
            float chipEase = 1f - (float) Math.pow(1f - chipIn, 3);
            chip.setAlpha(chipIn * (1f - chipOut));
            chip.setTranslationY(dp(14) * (1f - chipEase) - dp(10) * chipOut);
            if (hintText != null) hintText.setAlpha(1f - Math.min(1f, t / 200f) * (1f - chipOut));

            float local = t % pass;
            boolean active = t < passes * pass;
            float y = 0f;
            float rot = 0f;
            float fingerAlpha = 0f;
            float fingerScale = 1f;
            float fingerY = 0f;
            if (active && local < 280f) {
                float p = local / 280f;
                fingerAlpha = p;
                fingerScale = 1.25f - 0.35f * p;
            } else if (active && local < 1000f) {
                float p = (local - 280f) / 720f;
                float e = p < 0.5f ? 4f * p * p * p : 1f - (float) Math.pow(-2f * p + 2f, 3) / 2f;
                fingerAlpha = 1f;
                fingerScale = 0.9f;
                fingerY = -travel * e;
                y = -lift * e;
                rot = tilt * e;
                arrow.setTranslationY(-dp(3) * (float) Math.sin(Math.PI * p * 2f));
            } else if (active && local < 1350f) {
                float u = local - 1000f;
                float p = u / 350f;
                fingerAlpha = 1f - p;
                fingerScale = 0.9f + 0.3f * p;
                fingerY = -travel - dp(10) * p;
                float spring = (float) (Math.exp(-u / 110f) * Math.cos(u / 62f));
                y = -lift * spring;
                rot = tilt * spring;
                arrow.setTranslationY(0f);
            }
            finger.setAlpha(fingerAlpha);
            finger.setScaleX(fingerScale);
            finger.setScaleY(fingerScale);
            finger.setTranslationY(fingerY);
            card.setTranslationY(y);
            card.setRotationX(rot);
            float scale = 1f - 0.012f * Math.min(1f, Math.abs(y) / lift);
            card.setScaleX(scale);
            card.setScaleY(scale);
        });
        clock.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (teasePill == chip) teasePill = null;
                if (teaseFinger == finger) teaseFinger = null;
                if (teaseClock == animation) teaseClock = null;
                card.setTranslationY(0f);
                card.setRotationX(0f);
                card.setScaleX(1f);
                card.setScaleY(1f);
                if (chip.getParent() instanceof ViewGroup) ((ViewGroup) chip.getParent()).removeView(chip);
                if (finger.getParent() instanceof ViewGroup) ((ViewGroup) finger.getParent()).removeView(finger);
                if (hintText != null) hintText.setAlpha(1f);
            }
        });
        teaseClock = clock;
        clock.start();
    }

    private int hintPasses() {
        return hintShownCount() < 3 ? 2 : 0;
    }

    private int consumeHintPasses() {
        int passes = hintPasses();
        if (passes <= 0) return 0;
        try {
            hintPrefs().edit().putInt("swipe_up_shown", hintShownCount() + 1).apply();
        } catch (Throwable ignored) {
        }
        return passes;
    }

    private int hintShownCount() {
        try {
            return hintPrefs().getInt("swipe_up_shown", 0);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private SharedPreferences hintPrefs() {
        return activity.getSharedPreferences("square_share_hint", Context.MODE_PRIVATE);
    }

    private void endTease(View chip) {
        ValueAnimator clock = teaseClock;
        teaseClock = null;
        if (clock != null) {
            clock.removeAllListeners();
            clock.cancel();
        }
        if (teasePill == chip) teasePill = null;
        View finger = teaseFinger;
        teaseFinger = null;
        if (finger != null) {
            finger.animate().alpha(0f).setDuration(140).withEndAction(() -> {
                if (finger.getParent() instanceof ViewGroup) ((ViewGroup) finger.getParent()).removeView(finger);
            }).start();
        }
        if (cardHost != null) {
            cardHost.animate().translationY(0f).rotationX(0f).scaleX(1f).scaleY(1f).setDuration(260)
                    .setInterpolator(new PathInterpolator(0.2f, 0.9f, 0.2f, 1f)).start();
        }
        if (hint != null) hint.animate().alpha(1f).setDuration(200).start();
        if (chip == null || chip.getParent() == null) return;
        chip.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(160)
                .withEndAction(() -> {
                    if (chip.getParent() instanceof ViewGroup) ((ViewGroup) chip.getParent()).removeView(chip);
                }).start();
    }

    // ---------------------------------------------------------------- preview UI

    private View buildPreview() {
        FrameLayout scrim = new FrameLayout(activity);
        scrim.setOnClickListener(v -> dismiss());
        FrameLayout ground = new FrameLayout(activity);
        ground.setBackgroundColor(Color.BLACK);
        ground.setAlpha(0f);
        scrim.addView(ground, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (artwork != null) {
            ImageView ambience = new ImageView(activity);
            ambience.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Bitmap ready = blurIfCached(artwork);
            if (ready != null) {
                ambience.setImageBitmap(ready);
            } else {
                Bitmap source = artwork;
                ambience.setAlpha(0f);
                RENDER.execute(() -> {
                    Bitmap blurred;
                    try {
                        blurred = cachedBlur(source);
                    } catch (Throwable error) {
                        Timber.tag(TAG).w(error, "blur failed");
                        return;
                    }
                    main.post(() -> {
                        if (!ambience.isAttachedToWindow()) return;
                        ambience.setImageBitmap(blurred);
                        ambience.animate().alpha(1f).setDuration(200).start();
                    });
                });
            }
            ColorMatrix saturate = new ColorMatrix();
            saturate.setSaturation(1.4f);
            ambience.setColorFilter(new ColorMatrixColorFilter(saturate));
            ground.addView(ambience, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        View shade = new View(activity);
        shade.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.argb(150, 0, 0, 0), Color.argb(120, 0, 0, 0), Color.argb(215, 0, 0, 0)}));
        ground.addView(shade, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        android.util.DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
        int screenW = root.getWidth() > 0 ? root.getWidth() : metrics.widthPixels;
        int screenH = root.getHeight() > 0 ? root.getHeight() : metrics.heightPixels;
        int insetTop = 0;
        int insetBottom = 0;
        int insetLeft = 0;
        int insetRight = 0;
        WindowInsets insets = root.getRootWindowInsets();
        if (insets != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                insetTop = bars.top;
                insetBottom = bars.bottom;
                insetLeft = bars.left;
                insetRight = bars.right;
            } else {
                insetTop = insets.getSystemWindowInsetTop();
                insetBottom = insets.getSystemWindowInsetBottom();
                insetLeft = insets.getSystemWindowInsetLeft();
                insetRight = insets.getSystemWindowInsetRight();
            }
        }
        boolean landscape = screenW > screenH;

        PullSheet page = new PullSheet(activity);
        page.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        page.setPadding(insetLeft, insetTop, insetRight, insetBottom);
        page.onProgress = progress -> ground.setAlpha(1f - 0.7f * progress);
        page.onEmptyTap = this::dismiss;
        page.onDismiss = velocity -> {
            ground.animate().alpha(0f).setDuration(220).start();
            page.slideAway(velocity, this::dismiss);
        };

        int panelW = landscape ? Math.min(dp(400), Math.round(screenW * 0.46f)) : screenW - insetLeft - insetRight;
        View panel = buildPanel(landscape);
        int panelH = 0;
        if (!landscape) {
            panel.measure(View.MeasureSpec.makeMeasureSpec(panelW - dp(24), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            panelH = panel.getMeasuredHeight() + dp(12);
        }

        LinearLayout stageColumn = new LinearLayout(activity);
        stageColumn.setOrientation(LinearLayout.VERTICAL);
        stageColumn.setClipChildren(false);
        stageColumn.setClipToPadding(false);
        page.setClipChildren(false);
        page.setClipToPadding(false);
        stageColumn.addView(topBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(60)));

        int availW = landscape ? screenW - panelW - insetLeft - insetRight : screenW;
        int availH = screenH - insetTop - insetBottom - dp(60 + 30 + 12) - panelH;
        int cardWidthPx = Math.round(Math.min(availW * (landscape ? 0.84f : 0.82f),
                Math.max(dp(160), availH) * (float) W / H));
        int cardHeightPx = cardWidthPx * H / W;
        this.cardWidthPx = cardWidthPx;

        FrameLayout stage = new FrameLayout(activity);
        stage.setClipChildren(false);
        stage.setClipToPadding(false);
        FrameLayout carousel = new FrameLayout(activity);
        carouselView = carousel;
        carousel.setClipChildren(false);
        carousel.setClipToPadding(false);
        float peekOffset = cardWidthPx + dp(16);
        peekPrev = peekView(-peekOffset);
        peekNext = peekView(peekOffset);
        peekPrev.setOnClickListener(v -> stepDesign(-1));
        peekNext.setOnClickListener(v -> stepDesign(1));
        carousel.addView(peekPrev, new FrameLayout.LayoutParams(cardWidthPx, cardHeightPx, Gravity.CENTER));
        carousel.addView(peekNext, new FrameLayout.LayoutParams(cardWidthPx, cardHeightPx, Gravity.CENTER));
        cardHost = new FrameLayout(activity);
        cardHost.setAlpha(0f);
        cardHost.setClipChildren(true);
        cardHost.setElevation(dp(18));
        cardHost.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                        view.getWidth() * 64f / W);
            }
        });
        carousel.addView(cardHost, new FrameLayout.LayoutParams(cardWidthPx, cardHeightPx, Gravity.CENTER));
        stage.addView(carousel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, cardHeightPx, Gravity.CENTER));
        stageColumn.addView(stage, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        installPreviewGestures(cardHost);
        page.excluded = cardHost;

        hint = new TextView(activity);
        hint.setTextColor(Color.argb(130, 255, 255, 255));
        hint.setTextSize(12);
        hint.setGravity(Gravity.CENTER);
        hint.setText(str(R.string.share_card_hint, "Swipe up to add lyrics \u00B7 Tap to toggle translation"));
        hint.setVisibility(document == null ? View.INVISIBLE : View.VISIBLE);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.topMargin = dp(8);
        hintLp.bottomMargin = dp(8);
        stageColumn.addView(hint, hintLp);

        if (landscape) {
            page.addView(stageColumn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(panelW, ViewGroup.LayoutParams.MATCH_PARENT);
            lp.setMargins(0, dp(12), dp(12), dp(12));
            page.addView(panel, lp);
        } else {
            page.addView(stageColumn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(12), 0, dp(12), dp(12));
            page.addView(panel, lp);
        }
        scrim.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        updateDesignChrome(false);
        updateTextControls();

        PathInterpolator ease = new PathInterpolator(0.2f, 0.9f, 0.2f, 1f);
        carousel.setTranslationY(dp(40));
        stageColumn.setAlpha(0f);
        panel.setAlpha(0f);
        if (landscape) panel.setTranslationX(dp(60));
        else panel.setTranslationY(dp(80));
        scrim.post(() -> {
            ground.animate().alpha(1f).setDuration(220).withLayer().start();
            stageColumn.animate().alpha(1f).setDuration(200).start();
            carousel.animate().translationY(0f).setDuration(420).setInterpolator(ease).start();
            panel.animate().translationX(0f).translationY(0f).alpha(1f).setStartDelay(60)
                    .setDuration(460).setInterpolator(ease).start();
        });
        return scrim;
    }

    private View topBar() {
        FrameLayout bar = new FrameLayout(activity);
        ImageView close = iconButton(ShareCardIcon.Kind.CLOSE, dp(40));
        close.setContentDescription(str(R.string.share_card_close, "Close"));
        close.setOnClickListener(v -> dismiss());
        FrameLayout.LayoutParams closeLp = new FrameLayout.LayoutParams(dp(40), dp(40),
                Gravity.START | Gravity.CENTER_VERTICAL);
        closeLp.leftMargin = dp(16);
        bar.addView(close, closeLp);

        LinearLayout title = new LinearLayout(activity);
        title.setOrientation(LinearLayout.VERTICAL);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        designLabel = new TextView(activity);
        designLabel.setTextColor(Color.WHITE);
        designLabel.setTextSize(16);
        designLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        designLabel.setGravity(Gravity.CENTER);
        title.addView(designLabel);
        designCounter = new TextView(activity);
        designCounter.setTextColor(Color.argb(140, 255, 255, 255));
        designCounter.setTextSize(11);
        designCounter.setGravity(Gravity.CENTER);
        title.addView(designCounter);
        bar.addView(title, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        if (document != null) {
            TextView pick = new TextView(activity);
            pick.setText(str(R.string.share_card_pick_lines, "Lyrics"));
            pick.setTextSize(13);
            pick.setTextColor(Color.WHITE);
            pick.setTypeface(Typeface.DEFAULT_BOLD);
            pick.setGravity(Gravity.CENTER_VERTICAL);
            pick.setPadding(dp(12), 0, dp(14), 0);
            pick.setCompoundDrawablePadding(dp(6));
            ShareCardIcon icon = new ShareCardIcon(ShareCardIcon.Kind.LYRICS, Color.WHITE);
            icon.setBounds(0, 0, dp(18), dp(18));
            pick.setCompoundDrawablesRelative(icon, null, null, null);
            pick.setBackground(glass(dp(20), 34, 26));
            pick.setOnClickListener(v -> openPicker());
            FrameLayout.LayoutParams pickLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(40), Gravity.END | Gravity.CENTER_VERTICAL);
            pickLp.rightMargin = dp(16);
            bar.addView(pick, pickLp);
        }
        return bar;
    }

    private ImageView iconButton(ShareCardIcon.Kind kind, int size) {
        ImageView button = new ImageView(activity);
        button.setImageDrawable(new ShareCardIcon(kind, Color.WHITE));
        int pad = Math.round(size * 0.27f);
        button.setPadding(pad, pad, pad, pad);
        button.setBackground(glass(size / 2f, 34, 26));
        return button;
    }

    private GradientDrawable glass(float radius, int fillAlpha, int edgeAlpha) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radius);
        bg.setColor(Color.argb(fillAlpha, 255, 255, 255));
        if (edgeAlpha > 0) bg.setStroke(Math.max(1, dp(1) / 2 + 1), Color.argb(edgeAlpha, 255, 255, 255));
        return bg;
    }

    private View buildPanel(boolean landscape) {
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(12), 0, dp(14));

        String[] tabs = {
                str(R.string.share_card_tab_design, "Design"),
                str(R.string.share_card_tab_background, "Background"),
                str(R.string.share_card_tab_text, "Text"),
        };
        FrameLayout pages = new FrameLayout(activity);
        View[] pageViews = {designPage(), backgroundPage(), textPage()};
        for (int i = 0; i < pageViews.length; i++) {
            pageViews[i].setVisibility(i == 0 ? View.VISIBLE : View.GONE);
            pages.addView(pageViews[i], new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL));
        }
        LinearLayout tabRow = segmented(tabs, tabChips, 0, index -> {
            for (int i = 0; i < pageViews.length; i++) {
                View pageView = pageViews[i];
                if (i == index) {
                    pageView.setAlpha(0f);
                    pageView.setVisibility(View.VISIBLE);
                    pageView.animate().alpha(1f).setDuration(180).start();
                } else {
                    pageView.setVisibility(View.GONE);
                }
            }
        });
        for (TextView tab : tabChips) {
            tab.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tabLp.setMargins(dp(12), 0, dp(12), 0);
        content.addView(tabRow, tabLp);
        LinearLayout.LayoutParams pagesLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(108));
        pagesLp.topMargin = dp(6);
        content.addView(pages, pagesLp);

        View divider = new View(activity);
        divider.setBackgroundColor(Color.argb(26, 255, 255, 255));
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2 + 1));
        divLp.setMargins(dp(16), dp(4), dp(16), dp(12));
        content.addView(divider, divLp);

        HorizontalScrollView targetsScroll = new HorizontalScrollView(activity);
        targetsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout targets = new LinearLayout(activity);
        targets.setPadding(dp(8), 0, dp(8), 0);
        if (!isBlank(webLink(track))) {
            targets.addView(shareTarget(null, ShareCardIcon.Kind.LINK,
                    str(R.string.share_card_copy_link, "Copy link"), v -> copyLink()));
        }
        targets.addView(shareTarget(null, ShareCardIcon.Kind.DOWNLOAD,
                str(R.string.share_card_save, "Save"), v -> saveOnly()));
        int directAt = targets.getChildCount();
        targets.addView(shareTarget(null, ShareCardIcon.Kind.MORE,
                str(R.string.share_card_more, "More"), v -> shareCard(null)));
        targetsScroll.addView(targets);
        THUMBS.execute(() -> {
            List<DirectTarget> direct = ShareCardExporter.findDirectTargets(activity);
            if (direct.isEmpty()) return;
            main.post(() -> {
                if (!targets.isAttachedToWindow()) return;
                for (int i = 0; i < direct.size(); i++) {
                    DirectTarget target = direct.get(i);
                    View item = shareTarget(target.icon, null, target.label, v -> shareCard(target.component));
                    item.setAlpha(0f);
                    targets.addView(item, directAt + i);
                    item.animate().alpha(1f).setStartDelay(40L * i).setDuration(220).start();
                }
            });
        });
        content.addView(targetsScroll);

        GradientDrawable bg = glass(dp(28), 0, 30);
        bg.setColor(Color.argb(150, 20, 20, 24));
        if (landscape) {
            ScrollView scroll = new ScrollView(activity);
            scroll.setFillViewport(true);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setBackground(bg);
            scroll.setClickable(true);
            scroll.setClipToOutline(true);
            content.setGravity(Gravity.CENTER_VERTICAL);
            scroll.addView(content, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return scroll;
        }
        content.setBackground(bg);
        content.setClickable(true);
        return content;
    }

    private View designPage() {
        designStrip = new HorizontalScrollView(activity);
        designStrip.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = new LinearLayout(activity);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(dp(10), 0, dp(10), 0);
        designThumbs.clear();
        designFrames.clear();
        designNames.clear();
        for (Design d : Design.values()) {
            LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(
                    dp(THUMB_W_DP + 16), ViewGroup.LayoutParams.WRAP_CONTENT);
            strip.addView(designItem(d), itemLp);
        }
        designStrip.addView(strip);
        return designStrip;
    }

    private View backgroundPage() {
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        String[] backdropLabels = {
                str(R.string.share_card_backdrop_blur, "Blurred artwork"),
                str(R.string.share_card_backdrop_lyrics, "Lyrics background"),
        };
        LinearLayout backdrops = segmented(backdropLabels, backdropChips, backdrop.ordinal(), index -> {
            Backdrop next = Backdrop.values()[index];
            if (next == backdrop) return;
            backdrop = next;
            prefs.edit().putString(PREF_BACKDROP, backdrop.name()).apply();
            render(Transition.FADE);
            renderThumbs();
        });
        page.addView(centredScroll(backdrops));

        LinearLayout toggles = new LinearLayout(activity);
        toggles.setGravity(Gravity.CENTER);
        boolean canShowCode = track != null && isSpotifyTrackUri(track.uri);
        if (canShowCode) {
            codeChip = toggleChip(ShareCardIcon.Kind.CODE,
                    str(R.string.share_card_spotify_code, "Spotify Code"), spotifyCode);
            codeChip.setOnClickListener(v -> {
                spotifyCode = !spotifyCode;
                prefs.edit().putBoolean(PREF_CODE, spotifyCode).apply();
                styleToggle(codeChip, spotifyCode, spotifyCode);
                if (spotifyCode) {
                    codePlayed = false;
                    codeFailed = false;
                }
                trimSelectionToFit();
                render(Transition.FADE);
                if (spotifyCode) fetchSpotifyCode();
            });
            toggles.addView(codeChip);
        }
        if (hasAnyTranslation()) {
            translationChip = toggleChip(ShareCardIcon.Kind.GLOBE,
                    str(R.string.share_card_translation, "Translation"), showTranslation);
            translationChip.setOnClickListener(v -> toggleTranslation());
            LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (canShowCode) trLp.leftMargin = dp(8);
            toggles.addView(translationChip, trLp);
        }
        if (toggles.getChildCount() > 0) {
            LinearLayout.LayoutParams togglesLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            togglesLp.topMargin = dp(10);
            page.addView(toggles, togglesLp);
        }
        return page;
    }

    private View textPage() {
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER);
        alignGroup = iconSegmented(
                new ShareCardIcon.Kind[]{ShareCardIcon.Kind.ALIGN_START, ShareCardIcon.Kind.ALIGN_CENTER,
                        ShareCardIcon.Kind.ALIGN_END},
                alignButtons,
                index -> setTextStyle(new TextStyle(TextAlign.values()[index + 1], textStyle.pos)));
        row.addView(labelled(str(R.string.share_card_text_align, "Align"), alignGroup));
        View posGroup = iconSegmented(
                new ShareCardIcon.Kind[]{ShareCardIcon.Kind.POS_TOP, ShareCardIcon.Kind.POS_MIDDLE,
                        ShareCardIcon.Kind.POS_BOTTOM},
                posButtons,
                index -> setTextStyle(new TextStyle(textStyle.align, TextPos.values()[index + 1])));
        LinearLayout.LayoutParams posLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        posLp.leftMargin = dp(18);
        row.addView(labelled(str(R.string.share_card_text_position, "Position"), posGroup), posLp);
        page.addView(row);

        autoChip = new TextView(activity);
        autoChip.setText(str(R.string.share_card_text_auto, "Design default"));
        autoChip.setTextSize(12);
        autoChip.setGravity(Gravity.CENTER);
        autoChip.setPadding(dp(14), dp(6), dp(14), dp(6));
        autoChip.setOnClickListener(v -> setTextStyle(new TextStyle(TextAlign.AUTO, TextPos.AUTO)));
        LinearLayout.LayoutParams autoLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        autoLp.topMargin = dp(10);
        page.addView(autoChip, autoLp);
        return page;
    }

    // ---------------------------------------------------------------- line picker

    public boolean closePickerIfOpen() {
        if (picker == null) return false;
        closePicker(0f);
        return true;
    }

    private void openPicker() {
        if (!(overlay instanceof FrameLayout) || document == null || picker != null) return;
        FrameLayout host = (FrameLayout) overlay;
        FrameLayout layer = new FrameLayout(activity);
        layer.setElevation(dp(80));
        View dim = new View(activity);
        dim.setBackgroundColor(Color.argb(110, 0, 0, 0));
        dim.setOnClickListener(v -> closePicker(0f));
        layer.addView(dim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        PullSheet sheet = new PullSheet(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClickable(true);
        sheet.onProgress = progress -> dim.setAlpha(1f - progress);
        sheet.onDismiss = this::closePicker;
        GradientDrawable bg = new GradientDrawable();
        float r = dp(28);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        bg.setColor(Color.argb(246, 22, 22, 26));
        sheet.setBackground(bg);
        int insetBottom = 0;
        WindowInsets insets = host.getRootWindowInsets();
        if (insets != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insetBottom = insets.getInsets(WindowInsets.Type.systemBars()).bottom;
            } else {
                insetBottom = insets.getSystemWindowInsetBottom();
            }
        }
        sheet.setPadding(0, dp(10), 0, insetBottom);

        View grip = new View(activity);
        grip.setBackground(glass(dp(3), 70, 0));
        LinearLayout.LayoutParams gripLp = new LinearLayout.LayoutParams(dp(36), dp(5));
        gripLp.gravity = Gravity.CENTER_HORIZONTAL;
        sheet.addView(grip, gripLp);

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(10), dp(14), dp(8));
        LinearLayout titles = new LinearLayout(activity);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(activity);
        title.setText(str(R.string.share_card_pick_title, "Choose lyrics"));
        title.setTextSize(17);
        title.setTextColor(Color.WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titles.addView(title);
        pickCount = new TextView(activity);
        pickCount.setTextSize(12);
        pickCount.setTextColor(Color.argb(150, 255, 255, 255));
        titles.addView(pickCount);
        header.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView done = new TextView(activity);
        done.setText(str(R.string.share_card_done, "Done"));
        done.setTextSize(14);
        done.setTextColor(Color.BLACK);
        done.setTypeface(Typeface.DEFAULT_BOLD);
        done.setGravity(Gravity.CENTER);
        done.setPadding(dp(18), dp(8), dp(18), dp(8));
        done.setBackground(glass(dp(18), 255, 0));
        done.setOnClickListener(v -> closePicker(0f));
        header.addView(done);
        sheet.addView(header);

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(10), dp(4), dp(10), dp(16));
        list.setClipChildren(false);
        list.setClipToPadding(false);
        pickRows.clear();
        for (int i = 0; i < document.getLines().size(); i++) {
            if (isBlankLine(i)) continue;
            View row = pickRow(i);
            pickRows.put(i, row);
            list.addView(row);
        }
        scroll.addView(list);
        sheet.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        sheet.scroller = scroll;

        int height = Math.round((host.getHeight() > 0 ? host.getHeight()
                : activity.getResources().getDisplayMetrics().heightPixels) * 0.6f);
        layer.addView(sheet, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height,
                Gravity.BOTTOM));
        host.addView(layer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        picker = layer;
        updatePicker();

        scroll.post(() -> {
            View first = picked.isEmpty() ? null : pickRows.get(picked.first());
            if (first != null) scroll.scrollTo(0, Math.max(0, first.getTop() - dp(56)));
        });
        dim.setAlpha(0f);
        dim.animate().alpha(1f).setDuration(200).start();
        sheet.setTranslationY(height);
        sheet.animate().translationY(0f).setDuration(360)
                .setInterpolator(new PathInterpolator(0.2f, 0.9f, 0.2f, 1f)).start();
    }

    private void closePicker(float velocity) {
        View layer = picker;
        picker = null;
        pickRows.clear();
        pickCount = null;
        if (!(layer instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) layer;
        View dim = group.getChildAt(0);
        View sheet = group.getChildAt(1);
        dim.animate().alpha(0f).setDuration(200).start();
        Runnable remove = () -> {
            if (layer.getParent() instanceof ViewGroup) ((ViewGroup) layer.getParent()).removeView(layer);
        };
        if (sheet instanceof PullSheet) {
            ((PullSheet) sheet).slideAway(velocity, remove);
        } else {
            sheet.animate().translationY(sheet.getHeight()).setDuration(260).withEndAction(remove).start();
        }
    }

    private interface FloatListener {
        void on(float value);
    }

    private static final TimeInterpolator SHEET_EASE = new PathInterpolator(0.32f, 0.72f, 0f, 1f);

    private final class PullSheet extends LinearLayout {
        private static final int DISMISS_VELOCITY_DP = 900;
        private static final float DISMISS_FRACTION = 0.25f;
        private final int touchSlop;
        View scroller;
        View excluded;
        FloatListener onProgress;
        FloatListener onDismiss;
        Runnable onEmptyTap;
        private boolean childTook;
        private final VelocitySlot<VelocityTracker> velocity =
                new VelocitySlot<>(VelocityTracker::obtain, VelocityTracker::recycle);
        private float downRawX, downRawY, lastRawY, pull;
        private boolean dragging, fromOutsideList, blocked, childLocked, disallowRequested;

        PullSheet(Context context) {
            super(context);
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        }

        @Override
        protected void onDetachedFromWindow() {
            velocity.recycle();
            super.onDetachedFromWindow();
        }

        @Override
        public void requestDisallowInterceptTouchEvent(boolean disallow) {
            if (disallow) disallowRequested = true;
            super.requestDisallowInterceptTouchEvent(disallow);
        }

        private boolean inside(View view, float rawX, float rawY) {
            if (view == null || !view.isShown()) return false;
            int[] at = new int[2];
            view.getLocationOnScreen(at);
            return rawX >= at[0] && rawX < at[0] + view.getWidth() * view.getScaleX()
                    && rawY >= at[1] && rawY < at[1] + view.getHeight() * view.getScaleY();
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            float rawY = event.getRawY();
            boolean endTouch = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
            trackVelocity(event, action == MotionEvent.ACTION_DOWN);
            try {
                if (action == MotionEvent.ACTION_DOWN) {
                    dragging = false;
                    pull = 0f;
                    downRawX = event.getRawX();
                    downRawY = lastRawY = rawY;
                    blocked = inside(excluded, event.getRawX(), rawY);
                    fromOutsideList = !inside(scroller, event.getRawX(), rawY);
                    disallowRequested = false;
                    childTook = super.dispatchTouchEvent(event);
                    childLocked = disallowRequested;
                    return true;
                }
                if (action == MotionEvent.ACTION_UP && !dragging && !childTook && onEmptyTap != null
                        && Math.hypot(event.getRawX() - downRawX, rawY - downRawY) < touchSlop) {
                    velocity.recycle();
                    onEmptyTap.run();
                    return true;
                }
                float dy = rawY - lastRawY;
                lastRawY = rawY;
                if (dragging) {
                    if (action == MotionEvent.ACTION_MOVE) {
                        setTranslationY(Math.max(0f, getTranslationY() + dy));
                        progress();
                    } else if (endTouch) {
                        dragging = false;
                        float releaseVel = action == MotionEvent.ACTION_UP ? releaseVelocity() : 0f;
                        velocity.recycle();
                        settle(releaseVel);
                    }
                    return true;
                }
                if (action == MotionEvent.ACTION_MOVE && !blocked && !childLocked) {
                    boolean listAtTop = scroller == null || !scroller.canScrollVertically(-1);
                    if ((fromOutsideList || listAtTop) && dy > 0f) {
                        pull += dy;
                    } else if (dy < 0f || !listAtTop) {
                        pull = 0f;
                    }
                    float sideways = Math.abs(event.getRawX() - downRawX);
                    if (pull > touchSlop && sideways < Math.abs(rawY - downRawY)) {
                        dragging = true;
                        animate().cancel();
                        MotionEvent cancel = MotionEvent.obtain(event);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                        return true;
                    }
                }
                return super.dispatchTouchEvent(event);
            } finally {
                if (endTouch) velocity.recycle();
            }
        }

        private float travel() {
            return Math.max(dp(120), getHeight());
        }

        private void progress() {
            if (onProgress != null) onProgress.on(Math.min(1f, getTranslationY() / travel()));
        }

        private void settle(float velocityPxPerSec) {
            boolean dismiss = velocityPxPerSec > dp(DISMISS_VELOCITY_DP)
                    || (velocityPxPerSec > -dp(DISMISS_VELOCITY_DP) / 3f
                        && getTranslationY() > travel() * DISMISS_FRACTION);
            if (dismiss && onDismiss != null) {
                onDismiss.on(velocityPxPerSec);
            } else {
                moveTo(0f, velocityPxPerSec, null);
            }
        }

        void slideAway(float velocityPxPerSec, Runnable end) {
            moveTo(travel(), velocityPxPerSec, end);
        }

        private void moveTo(float target, float velocityPxPerSec, Runnable end) {
            animate().cancel();
            float distance = Math.abs(target - getTranslationY());
            long duration = 340L;
            float speed = Math.abs(velocityPxPerSec);
            if (speed > 1f) duration = Math.round(1000f * 2.3f * distance / speed);
            duration = Math.max(160L, Math.min(360L, duration));
            animate().translationY(target).setDuration(duration).setInterpolator(SHEET_EASE)
                    .setUpdateListener(a -> progress())
                    .withEndAction(end).start();
        }

        private void trackVelocity(MotionEvent event, boolean reset) {
            VelocityTracker tracker = velocity.obtain();
            if (reset) tracker.clear();
            MotionEvent screen = MotionEvent.obtain(event);
            screen.setLocation(event.getRawX(), event.getRawY());
            tracker.addMovement(screen);
            screen.recycle();
        }

        private float releaseVelocity() {
            VelocityTracker tracker = velocity.peek();
            if (tracker == null) return 0f;
            tracker.computeCurrentVelocity(1000);
            return tracker.getYVelocity();
        }
    }

    private static final class VelocitySlot<T> {
        private final Supplier<T> obtainFn;
        private final Consumer<T> recycleFn;
        private T active;

        VelocitySlot(Supplier<T> obtainFn, Consumer<T> recycleFn) {
            this.obtainFn = obtainFn;
            this.recycleFn = recycleFn;
        }

        T obtain() {
            if (active == null) active = obtainFn.get();
            return active;
        }

        T peek() {
            return active;
        }

        void recycle() {
            T current = active;
            if (current != null) {
                active = null;
                recycleFn.accept(current);
            }
        }
    }

    private View pickRow(int index) {
        LyricLine line = document.getLines().get(index);
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(14), dp(10));
        ImageView tick = new ImageView(activity);
        int pad = dp(3);
        tick.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams tickLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        tickLp.rightMargin = dp(14);
        row.addView(tick, tickLp);
        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView text = new TextView(activity);
        text.setText(safe(line.getText()));
        text.setTextSize(16);
        texts.addView(text);
        String translated = displayTranslation(line.getText(), line.getTranslation());
        if (!isBlank(translated)) {
            TextView sub = new TextView(activity);
            sub.setText(translated);
            sub.setTextSize(12);
            sub.setTextColor(Color.argb(120, 255, 255, 255));
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = dp(2);
            texts.addView(sub, subLp);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.setTag(new Object[]{tick, text});
        row.setOnClickListener(v -> togglePicked(index, row));
        pressable(row);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(2);
        row.setLayoutParams(lp);
        return row;
    }

    private void togglePicked(int index, View row) {
        TreeSet<Integer> next = new TreeSet<>(picked);
        if (next.contains(index)) {
            if (next.size() <= 1) {
                nudge(row);
                return;
            }
            next.remove(index);
        } else {
            next.add(index);
            if (!selectionFits(next)) {
                nudge(row);
                Toast.makeText(activity, str(R.string.share_card_full, "No room for more lines on this card"),
                        Toast.LENGTH_SHORT).show();
                return;
            }
        }
        setPicked(next);
        render(Transition.TEXT);
        renderThumbs();
    }

    private void nudge(View view) {
        ObjectAnimator shake = ObjectAnimator.ofFloat(view,
                View.TRANSLATION_X, 0f, dp(6), -dp(5), dp(3), -dp(2), 0f);
        shake.setDuration(380);
        shake.setInterpolator(null);
        shake.start();
    }

    private void updatePicker() {
        if (picker == null) return;
        if (pickCount != null) {
            String format = str(R.string.share_card_pick_count, "%1$d selected");
            String count;
            try {
                count = String.format(Locale.getDefault(), format, picked.size());
            } catch (Throwable error) {
                count = picked.size() + " selected";
            }
            pickCount.setText(count);
        }
        for (Map.Entry<Integer, View> entry : pickRows.entrySet()) {
            boolean on = picked.contains(entry.getKey());
            View row = entry.getValue();
            Object[] parts = (Object[]) row.getTag();
            ImageView tick = (ImageView) parts[0];
            TextView text = (TextView) parts[1];
            row.setBackground(on ? glass(dp(14), 26, 0) : null);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            if (on) {
                circle.setColor(Color.rgb(30, 215, 96));
                tick.setImageDrawable(new ShareCardIcon(ShareCardIcon.Kind.CHECK, Color.BLACK));
            } else {
                circle.setStroke(dp(2), Color.argb(110, 255, 255, 255));
                tick.setImageDrawable(null);
            }
            tick.setBackground(circle);
            text.setTextColor(on ? Color.WHITE : Color.argb(170, 255, 255, 255));
            text.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    private View labelled(String label, View control) {
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView text = new TextView(activity);
        text.setText(label);
        text.setTextSize(11);
        text.setTextColor(Color.argb(130, 255, 255, 255));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        column.addView(text, lp);
        column.addView(control, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return column;
    }

    private HorizontalScrollView centredScroll(View child) {
        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        LinearLayout inner = new LinearLayout(activity);
        inner.setGravity(Gravity.CENTER_HORIZONTAL);
        inner.setPadding(dp(12), 0, dp(12), 0);
        inner.addView(child);
        scroll.addView(inner, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private void setTextStyle(TextStyle style) {
        textStyle = style;
        prefs.edit().putString(PREF_ALIGN, style.align.name()).putString(PREF_POS, style.pos.name()).apply();
        updateTextControls();
        render(Transition.ALIGN);
        renderThumbs();
    }

    private void updateTextControls() {
        if (alignButtons.isEmpty() || posButtons.isEmpty()) return;
        TextAlign align = textStyle.align;
        if (align == TextAlign.AUTO) {
            Layout.Alignment own = textBox(design, true).align;
            align = own == Layout.Alignment.ALIGN_CENTER ? TextAlign.CENTER
                    : own == Layout.Alignment.ALIGN_OPPOSITE ? TextAlign.END : TextAlign.START;
        }
        TextPos pos = textStyle.pos;
        if (pos == TextPos.AUTO) pos = design == Design.POSTER ? TextPos.BOTTOM : TextPos.MIDDLE;
        for (int i = 0; i < alignButtons.size(); i++) styleIconSegment(alignButtons.get(i), i == align.ordinal() - 1);
        for (int i = 0; i < posButtons.size(); i++) styleIconSegment(posButtons.get(i), i == pos.ordinal() - 1);
        if (autoChip != null) {
            boolean auto = textStyle.align == TextAlign.AUTO && textStyle.pos == TextPos.AUTO;
            autoChip.setBackground(auto ? glass(dp(16), 60, 0) : glass(dp(16), 0, 60));
            autoChip.setTextColor(auto ? Color.WHITE : Color.argb(190, 255, 255, 255));
        }
    }

    private LinearLayout iconSegmented(ShareCardIcon.Kind[] kinds, List<ImageView> buttons, IndexListener listener) {
        LinearLayout group = new LinearLayout(activity);
        group.setPadding(dp(3), dp(3), dp(3), dp(3));
        group.setBackground(glass(dp(20), 30, 0));
        buttons.clear();
        for (int i = 0; i < kinds.length; i++) {
            ImageView button = new ImageView(activity);
            button.setImageDrawable(new ShareCardIcon(kinds[i], Color.WHITE));
            button.setPadding(dp(10), dp(7), dp(10), dp(7));
            final int index = i;
            button.setOnClickListener(v -> listener.onPick(index));
            buttons.add(button);
            group.addView(button, new LinearLayout.LayoutParams(dp(44), dp(34)));
        }
        return group;
    }

    private void styleIconSegment(ImageView button, boolean selected) {
        button.setBackground(selected ? glass(dp(17), 255, 0) : null);
        if (button.getDrawable() instanceof ShareCardIcon) {
            ((ShareCardIcon) button.getDrawable()).setColor(selected ? Color.BLACK : Color.argb(210, 255, 255, 255));
        }
    }

    private View designItem(Design d) {
        LinearLayout item = new LinearLayout(activity);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout frame = new FrameLayout(activity);
        frame.setPadding(dp(3), dp(3), dp(3), dp(3));
        ImageView thumb = new ImageView(activity);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(glass(dp(9), 30, 0));
        thumb.setClipToOutline(true);
        frame.addView(thumb, new FrameLayout.LayoutParams(dp(THUMB_W_DP), dp(THUMB_H_DP)));
        item.addView(frame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView name = new TextView(activity);
        name.setText(designName(d));
        name.setTextSize(11);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameLp.topMargin = dp(5);
        item.addView(name, nameLp);
        item.setOnClickListener(v -> selectDesign(d));
        designThumbs.add(thumb);
        designFrames.add(frame);
        designNames.add(name);
        return item;
    }

    private String designName(Design d) {
        switch (d) {
            case GLASS: return str(R.string.share_card_design_glass, "Glass");
            case CLASSIC: return str(R.string.share_card_design_classic, "Classic");
            case MINIMAL: return str(R.string.share_card_design_minimal, "Minimal");
            case POLAROID: return str(R.string.share_card_design_polaroid, "Polaroid");
            case POSTER: return str(R.string.share_card_design_poster, "Poster");
            case VINYL: return str(R.string.share_card_design_vinyl, "Vinyl");
            case TICKET: return str(R.string.share_card_design_ticket, "Ticket");
            case SPOTLIGHT: return str(R.string.share_card_design_spotlight, "Spotlight");
            default: return d.name();
        }
    }

    private void updateDesignChrome(boolean animate) {
        if (designLabel != null) designLabel.setText(designName(design));
        if (designCounter != null) {
            designCounter.setText((design.ordinal() + 1) + " / " + Design.values().length);
        }
        for (int i = 0; i < designFrames.size(); i++) {
            boolean selected = i == design.ordinal();
            View frame = designFrames.get(i);
            if (selected) {
                GradientDrawable ring = new GradientDrawable();
                ring.setCornerRadius(dp(12));
                ring.setStroke(dp(2), Color.WHITE);
                frame.setBackground(ring);
            } else {
                frame.setBackground(null);
            }
            frame.animate().scaleX(selected ? 1f : 0.92f).scaleY(selected ? 1f : 0.92f)
                    .alpha(selected ? 1f : 0.72f).setDuration(animate ? 200 : 0).start();
            TextView name = designNames.get(i);
            name.setTextColor(selected ? Color.WHITE : Color.argb(130, 255, 255, 255));
            name.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        updateTextControls();
        HorizontalScrollView strip = designStrip;
        int index = design.ordinal();
        if (strip == null || index >= designFrames.size()) return;
        strip.post(() -> {
            View item = (View) designFrames.get(Math.min(index, designFrames.size() - 1)).getParent();
            if (item == null) return;
            int x = item.getLeft() + item.getWidth() / 2 - strip.getWidth() / 2;
            if (animate) strip.smoothScrollTo(Math.max(0, x), 0);
            else strip.scrollTo(Math.max(0, x), 0);
        });
    }

    private void renderThumbs() {
        if (designThumbs.isEmpty() || track == null) return;
        int token = ++thumbGeneration;
        List<String> quotes = collectQuotes(selection());
        List<String> translations = collectTranslations(selection());
        TextStyle style = textStyle;
        Backdrop b = backdrop;
        Bitmap art = artwork;
        Bitmap lyricsBg = lyricsBackground;
        ShareTrack t = track;
        String credit = ShareCardPolicy.creditText(document, false);
        float scale = thumbScale();
        List<Design> order = new ArrayList<>();
        int n = Design.values().length;
        order.add(design);
        for (int step = 1; order.size() < n; step++) {
            Design after = designAt(design.ordinal() + step);
            if (!order.contains(after)) order.add(after);
            Design before = designAt(design.ordinal() - step);
            if (!order.contains(before)) order.add(before);
        }
        THUMBS.execute(() -> {
            for (Design d : order) {
                if (token != thumbGeneration) return;
                Bitmap small;
                try {
                    small = renderCardScaled(d, style, b, art, null, lyricsBg, quotes, translations,
                            safe(t.title), safe(t.artist), credit, scale);
                } catch (Throwable error) {
                    Timber.tag(TAG).w(error, "thumbnail %s failed", d);
                    continue;
                }
                int index = d.ordinal();
                main.post(() -> {
                    if (token != thumbGeneration || index >= designThumbs.size()) return;
                    designThumbs.get(index).setImageBitmap(small);
                });
            }
        });
    }

    private float thumbScale() {
        return Math.min(1f, dp(THUMB_H_DP) * 2f / H);
    }

    private static Bitmap shrink(Bitmap full, float scale) {
        return Bitmap.createScaledBitmap(full, Math.max(1, Math.round(W * scale)),
                Math.max(1, Math.round(full.getHeight() * W * scale / full.getWidth())), true);
    }

    private void setThumb(Design d, Bitmap small) {
        if (small != null && d.ordinal() < designThumbs.size()) designThumbs.get(d.ordinal()).setImageBitmap(small);
    }

    private boolean hasAnyTranslation() {
        if (document == null) return false;
        for (LyricLine line : document.getLines()) {
            String t = line.getText();
            if (!isBlank(t) && !t.trim().equals("\u266A")
                    && !isBlank(displayTranslation(t, line.getTranslation()))) {
                return true;
            }
        }
        return false;
    }

    private void toggleTranslation() {
        if (document == null) return;
        showTranslation = !showTranslation;
        if (translationChip != null) styleToggle(translationChip, showTranslation, showTranslation);
        render(Transition.TEXT);
    }

    private interface IndexListener {
        void onPick(int index);
    }

    private LinearLayout segmented(String[] labels, List<TextView> segments, int selected,
                                   IndexListener listener) {
        LinearLayout group = new LinearLayout(activity);
        group.setPadding(dp(3), dp(3), dp(3), dp(3));
        group.setBackground(glass(dp(20), 30, 0));
        segments.clear();
        for (int i = 0; i < labels.length; i++) {
            TextView segment = new TextView(activity);
            segment.setText(labels[i]);
            segment.setTextSize(13);
            segment.setSingleLine(true);
            segment.setGravity(Gravity.CENTER);
            segment.setPadding(dp(14), dp(7), dp(14), dp(7));
            styleSegment(segment, i == selected);
            final int index = i;
            segment.setOnClickListener(v -> {
                for (int j = 0; j < segments.size(); j++) styleSegment(segments.get(j), j == index);
                listener.onPick(index);
            });
            segments.add(segment);
            group.addView(segment);
        }
        return group;
    }

    private void styleSegment(TextView segment, boolean selected) {
        segment.setBackground(selected ? glass(dp(17), 255, 0) : null);
        segment.setTextColor(selected ? Color.BLACK : Color.argb(200, 255, 255, 255));
        segment.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    private TextView toggleChip(ShareCardIcon.Kind icon, String label, boolean on) {
        TextView chip = new TextView(activity);
        chip.setText(label);
        chip.setTag(icon);
        chip.setTextSize(13);
        chip.setSingleLine(true);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(12), dp(8), dp(14), dp(8));
        chip.setCompoundDrawablePadding(dp(6));
        styleToggle(chip, on, false);
        return chip;
    }

    private void styleToggle(TextView chip, boolean on, boolean play) {
        GradientDrawable bg = glass(dp(20), on ? 255 : 30, 0);
        if (on) bg.setColor(Color.rgb(30, 215, 96));
        chip.setBackground(bg);
        int color = on ? Color.BLACK : Color.argb(220, 255, 255, 255);
        final ShareCardIcon icon = new ShareCardIcon((ShareCardIcon.Kind) chip.getTag(), color);
        icon.setBounds(0, 0, dp(16), dp(16));
        chip.setCompoundDrawablesRelative(icon, null, null, null);
        chip.setTextColor(color);
        chip.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        Object running = chip.getTag(R_ICON_ANIMATOR);
        if (running instanceof Animator) ((Animator) running).cancel();
        if (!play) return;
        ValueAnimator motion = ValueAnimator.ofFloat(0f, 1f);
        motion.setDuration(icon.kind == ShareCardIcon.Kind.GLOBE ? 1100 : 1300);
        motion.setInterpolator(new LinearInterpolator());
        motion.addUpdateListener(a -> icon.setPhase((float) a.getAnimatedValue()));
        chip.setTag(R_ICON_ANIMATOR, motion);
        motion.start();
    }

    private View shareTarget(Drawable appIcon, ShareCardIcon.Kind kind, String label,
                             View.OnClickListener onClick) {
        LinearLayout item = new LinearLayout(activity);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setPadding(dp(4), dp(2), dp(4), dp(2));
        ImageView button;
        if (appIcon != null) {
            button = new ImageView(activity);
            button.setImageDrawable(appIcon);
            button.setScaleType(ImageView.ScaleType.FIT_CENTER);
            GradientDrawable round = new GradientDrawable();
            round.setShape(GradientDrawable.OVAL);
            round.setColor(Color.TRANSPARENT);
            button.setBackground(round);
            button.setClipToOutline(true);
        } else {
            button = iconButton(kind, dp(52));
        }
        item.addView(button, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView name = new TextView(activity);
        name.setText(label);
        name.setTextSize(11);
        name.setTextColor(Color.argb(200, 255, 255, 255));
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        name.setWidth(dp(70));
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameLp.topMargin = dp(6);
        item.addView(name, nameLp);
        item.setOnClickListener(onClick);
        item.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                button.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                button.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
            }
            return false;
        });
        return item;
    }

    // ---------------------------------------------------------------- gestures

    private static final int DRAG_STEP_DP = 64;
    private float dragDownX, dragDownY, dragAnchorY;
    private boolean dragging, dragStepped, dragHitEdge, flingHandled, dragHeld, cardPressed;
    private long dragDownAt, dragStartAt;
    private static final long HOLD_MS = 180L;
    private static final long DELIBERATE_MS = 320L;

    private void installPreviewGestures(View view) {
        GestureDetector detector = new GestureDetector(activity, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                toggleTranslation();
                return true;
            }

            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
                if (e1 == null || e2 == null) return false;
                float dx = e2.getX() - e1.getX();
                float dy = e2.getY() - e1.getY();
                if (Math.abs(dx) > Math.abs(dy) * 1.2f) {
                    stepDesign(dx < 0 ? 1 : -1);
                    return true;
                }
                if (document == null || picked.isEmpty()) return false;
                if (dragStepped) return true;
                flingHandled = true;
                if (!expandSelection(dy < 0)) bounceText(dy < 0);
                return true;
            }
        });
        int touchSlop = ViewConfiguration.get(activity).getScaledTouchSlop();
        view.setOnTouchListener((v, event) -> {
            detector.onTouchEvent(event);
            handleDrag(event, touchSlop);
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && teasePill != null) {
                endTease(teasePill);
            }
            pressCard(event);
            return true;
        });
    }

    private void handleDrag(MotionEvent event, int touchSlop) {
        if (document == null || picked.isEmpty()) return;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragDownX = event.getX();
                dragDownY = event.getY();
                dragAnchorY = event.getY();
                dragging = false;
                dragStepped = false;
                dragHitEdge = false;
                flingHandled = false;
                dragDownAt = event.getEventTime();
                break;
            case MotionEvent.ACTION_MOVE: {
                float totalX = event.getX() - dragDownX;
                float totalY = event.getY() - dragDownY;
                if (!dragging) {
                    if (Math.abs(totalY) > touchSlop && Math.abs(totalY) > Math.abs(totalX) * 1.2f) {
                        dragging = true;
                        dragAnchorY = event.getY();
                        dragStartAt = event.getEventTime();
                        dragHeld = dragStartAt - dragDownAt >= HOLD_MS;
                    } else {
                        break;
                    }
                }
                float dy = event.getY() - dragAnchorY;
                boolean steps = dragHeld || event.getEventTime() - dragStartAt >= DELIBERATE_MS;
                if (steps && Math.abs(dy) >= dp(DRAG_STEP_DP) && !dragHitEdge) {
                    boolean up = dy < 0;
                    if (expandSelection(up)) {
                        dragStepped = true;
                        dragAnchorY = event.getY();
                        dy = 0f;
                    } else {
                        dragHitEdge = true;
                    }
                }
                followDrag(rubber(dy, dragHitEdge ? dp(26) : dp(40)));
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    float travelled = event.getY() - dragDownY;
                    if (dragHitEdge) {
                        bounceText(event.getY() - dragAnchorY < 0);
                    } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                            && !dragStepped && !flingHandled && Math.abs(travelled) >= dp(40)) {
                        if (!expandSelection(travelled < 0)) bounceText(travelled < 0);
                    } else {
                        settleText();
                    }
                }
                dragging = false;
                break;
            default:
                break;
        }
    }

    private void pressCard(MotionEvent event) {
        View card = cardHost;
        if (card == null) return;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            cardPressed = true;
            card.setPivotX(card.getWidth() / 2f);
            card.setPivotY(card.getHeight() / 2f);
            card.animate().scaleX(0.96f).scaleY(0.96f).setDuration(160)
                    .setInterpolator(new DecelerateInterpolator(1.6f)).start();
        } else if (cardPressed && (action == MotionEvent.ACTION_UP
                || action == MotionEvent.ACTION_CANCEL
                || (action == MotionEvent.ACTION_MOVE && dragging))) {
            cardPressed = false;
            springBack(card);
        }
    }

    private static void springBack(View view) {
        view.animate().scaleX(1f).scaleY(1f).setDuration(460)
                .setInterpolator(new OvershootInterpolator(2.2f)).start();
    }

    private static void pressable(View view) {
        view.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(140)
                        .setInterpolator(new DecelerateInterpolator(1.6f)).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                springBack(v);
            }
            return false;
        });
    }

    private static float rubber(float distance, float limit) {
        float sign = Math.signum(distance);
        float x = Math.abs(distance);
        return sign * limit * (1f - 1f / (x / limit * 0.55f + 1f));
    }

    private void followDrag(float offset) {
        if (currentTextLayer == null) return;
        currentTextLayer.animate().cancel();
        currentTextLayer.setTranslationY(offset);
    }

    private void settleText() {
        if (currentTextLayer == null) return;
        currentTextLayer.animate().translationY(0f).setDuration(320)
                .setInterpolator(new PathInterpolator(0.2f, 0.9f, 0.2f, 1f)).start();
    }

    private void bounceText(boolean up) {
        if (currentTextLayer == null) return;
        FrameLayout layer = currentTextLayer;
        float reach = (up ? -1f : 1f) * dp(22);
        float from = layer.getTranslationY();
        layer.animate().cancel();
        layer.animate().translationY(Math.abs(from) > Math.abs(reach) ? from : reach)
                .setDuration(140).setInterpolator(new PathInterpolator(0.3f, 0f, 0.4f, 1f))
                .withEndAction(() -> layer.animate().translationY(0f).setDuration(520)
                        .setInterpolator(new OvershootInterpolator(2.2f)).start())
                .start();
    }

    private ImageView peekView(float offsetX) {
        ImageView view = new ImageView(activity);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setTranslationX(offsetX);
        view.setScaleX(0.9f);
        view.setScaleY(0.9f);
        view.setAlpha(0.45f);
        return view;
    }

    private static Design designAt(int ordinal) {
        int n = Design.values().length;
        return Design.values()[((ordinal % n) + n) % n];
    }

    private void stepDesign(int direction) {
        applyDesign(designAt(design.ordinal() + direction), direction);
    }

    private void selectDesign(Design next) {
        if (next == design) return;
        applyDesign(next, next.ordinal() > design.ordinal() ? 1 : -1);
    }

    private void applyDesign(Design next, int direction) {
        design = next;
        prefs.edit().putString(PREF_DESIGN, design.name()).apply();
        trimSelectionToFit();
        render(direction > 0 ? Transition.SLIDE_LEFT : Transition.SLIDE_RIGHT);
        updateDesignChrome(true);
    }

    private void renderPeeks() {
        if (peekPrev == null || peekNext == null) return;
        int token = ++peekGeneration;
        List<String> quotes = collectQuotes(selection());
        List<String> translations = collectTranslations(selection());
        Design prev = designAt(design.ordinal() - 1);
        Design next = designAt(design.ordinal() + 1);
        TextStyle style = textStyle;
        Backdrop b = backdrop;
        Bitmap art = artwork;
        Bitmap lyricsBg = lyricsBackground;
        ShareTrack t = track;
        String credit = ShareCardPolicy.creditText(document, false);
        float thumbScale = thumbScale();
        float peekScale = Math.max(thumbScale, Math.min(1f, cardWidthPx / (float) W));
        RENDER.execute(() -> {
            Bitmap left;
            Bitmap right;
            Bitmap leftThumb;
            Bitmap rightThumb;
            try {
                left = renderCardScaled(prev, style, b, art, null, lyricsBg, quotes, translations,
                        safe(t.title), safe(t.artist), credit, peekScale);
                right = renderCardScaled(next, style, b, art, null, lyricsBg, quotes, translations,
                        safe(t.title), safe(t.artist), credit, peekScale);
                leftThumb = shrink(left, thumbScale);
                rightThumb = shrink(right, thumbScale);
            } catch (Throwable error) {
                Timber.tag(TAG).w(error, "peek render failed");
                return;
            }
            main.post(() -> {
                if (token != peekGeneration || peekPrev == null) return;
                peekPrev.setImageBitmap(left);
                peekNext.setImageBitmap(right);
                setThumb(prev, leftThumb);
                setThumb(next, rightThumb);
            });
        });
    }

    private boolean expandSelection(boolean down) {
        if (document == null || picked.isEmpty()) return false;
        int line = down ? nextLyric(picked.last(), document.getLines().size() - 1)
                : previousLyric(picked.first(), 0);
        if (line < 0) return false;
        TreeSet<Integer> next = new TreeSet<>(picked);
        next.add(line);
        boolean pushed = false;
        while (next.size() > 1 && !selectionFits(next)) {
            if (down) next.pollFirst();
            else next.pollLast();
            pushed = true;
        }
        setPicked(next);
        render(!pushed ? Transition.TEXT : down ? Transition.SLIDE_UP : Transition.SLIDE_DOWN);
        return true;
    }

    private void setPicked(Collection<Integer> lines) {
        picked.clear();
        picked.addAll(lines);
        updatePicker();
    }

    private List<Integer> selection() {
        return new ArrayList<>(picked);
    }

    static boolean withinLineBudget(List<String> quotes) {
        if (quotes == null || quotes.size() <= 1) return true;
        if (quotes.size() > 7) return false;
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(54f);
        int width = W - 240;
        int visualLines = 0;
        for (String quote : quotes) {
            String text = quote == null ? "" : quote;
            visualLines += Math.max(1, StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                    .build().getLineCount());
        }
        if (quotes.size() <= 5) return visualLines <= 8;
        return visualLines <= quotes.size();
    }

    private boolean selectionFits(Collection<Integer> lines) {
        List<Integer> sorted = new ArrayList<>(new TreeSet<>(lines));
        String key = design.name() + '|' + showTranslation + '|' + sorted;
        Boolean known = fitCache.get(key);
        if (known != null) return known;
        List<String> quotes = collectQuotes(sorted);
        boolean fits = withinLineBudget(quotes) && fits(quotes, collectTranslations(sorted));
        fitCache.put(key, fits);
        return fits;
    }

    private int nextLyric(int from, int limit) {
        for (int i = from + 1; i <= limit; i++) if (!isBlankLine(i)) return i;
        return -1;
    }

    private int previousLyric(int from, int limit) {
        for (int i = from - 1; i >= limit; i--) if (!isBlankLine(i)) return i;
        return -1;
    }

    private void trimSelectionToFit() {
        if (document == null || picked.isEmpty()) return;
        if (picked.size() <= 1 || selectionFits(picked)) return;
        TreeSet<Integer> next = new TreeSet<>(picked);
        while (next.size() > 1 && !selectionFits(next)) next.pollLast();
        setPicked(next);
    }

    private boolean isBlankLine(int index) {
        String text = document.getLines().get(index).getText();
        return isBlank(text) || text.trim().equals("\u266A");
    }

    // ---------------------------------------------------------------- rendering + transitions

    private void render(Transition transition) {
        int token = ++generation;
        currentRecipe = null;
        List<String> quotes = collectQuotes(selection());
        List<String> translations = collectTranslations(selection());
        List<Integer> ids = collectQuoteIds(selection());
        Design d = design;
        TextStyle style = textStyle;
        Backdrop b = backdrop;
        Bitmap code = layoutCode(d);
        boolean wantCode = codeEnabled();
        Bitmap art = artwork;
        Bitmap lyricsBg = lyricsBackground;
        ShareTrack t = track;
        String credit = ShareCardPolicy.creditText(document, false);
        float thumbScale = thumbScale();
        CodeSlot slot = codeSlot(d, !quotes.isEmpty(), creditLift(d, !quotes.isEmpty(), credit));
        CardRecipe recipe = new CardRecipe(rounded -> {
            Bitmap shared = wantCode ? cachedCode(t, onPaper(d)) : null;
            return renderCard(d, style, b, shared, art, null, lyricsBg,
                    quotes, translations, safe(t.title), safe(t.artist), credit, true, true, rounded);
        });
        RENDER.execute(() -> {
            Bitmap base;
            List<Piece> pieces;
            CodeArt codeArt;
            try {
                base = renderCard(d, style, b, code, art, null, lyricsBg, quotes, translations,
                        safe(t.title), safe(t.artist), credit, false, false);
                pieces = quotePieces(d, style, quotes, translations, code != null, ids, credit);
                codeArt = code == null || code == PENDING_CODE ? null : codeArt(code, slot.paper);
            } catch (Throwable error) {
                Timber.tag(TAG).w(error, "render failed");
                return;
            }
            main.post(() -> {
                if (token != generation || cardHost == null) return;
                currentRecipe = recipe;
                boolean textOnly = transition == Transition.SLIDE_UP || transition == Transition.SLIDE_DOWN
                        || transition == Transition.TEXT || transition == Transition.ALIGN;
                Runnable apply = () -> {
                    if (token != generation || cardHost == null) return;
                    if (textOnly && currentCard != null && code == currentCode) {
                        swapText(base, pieces, transition);
                    } else {
                        swapCard(base, pieces, textOnly ? Transition.FADE : transition, code, codeArt, slot);
                    }
                };
                if (cardHost.getWidth() > 0) apply.run();
                else cardHost.post(apply);
            });
            if (token != generation) return;
            Bitmap thumb;
            try {
                thumb = renderCardScaled(d, style, b, art, null, lyricsBg, quotes, translations,
                        safe(t.title), safe(t.artist), credit, thumbScale);
            } catch (Throwable error) {
                Timber.tag(TAG).w(error, "thumbnail failed");
                return;
            }
            main.post(() -> {
                if (token == generation && cardHost != null) setThumb(d, thumb);
            });
        });
        renderPeeks();
    }

    private void swapText(Bitmap base, List<Piece> pieces, Transition transition) {
        if (transition != Transition.ALIGN) settleLineSlides();
        currentBase.setImageBitmap(base);
        FrameLayout old = currentTextLayer;
        Map<Integer, ImageView> oldViews = pieceViews;
        Map<Integer, Piece> oldData = pieceData;
        Map<Integer, ImageView> newViews = new HashMap<>();
        Map<Integer, Piece> newData = new HashMap<>();
        FrameLayout layer = buildTextLayer(pieces, newViews, newData);
        currentCard.addView(layer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        currentTextLayer = layer;
        pieceViews = newViews;
        pieceData = newData;

        PathInterpolator ease = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
        long moveMs = 540L;
        float minTravel = dp(22);
        int oldFirst = Integer.MAX_VALUE;
        int oldLast = Integer.MIN_VALUE;
        for (int id : oldData.keySet()) {
            oldFirst = Math.min(oldFirst, id);
            oldLast = Math.max(oldLast, id);
        }
        int newFirst = Integer.MAX_VALUE;
        int newLast = Integer.MIN_VALUE;
        for (int id : newData.keySet()) {
            newFirst = Math.min(newFirst, id);
            newLast = Math.max(newLast, id);
        }
        boolean translationChange = transition == Transition.TEXT || transition == Transition.ALIGN;
        float cardScale = cardHost.getWidth() / (float) W;
        float oldLean = old != null ? old.getTranslationY() : 0f;
        float shift = 0f;
        int staying = 0;
        for (Piece piece : pieces) {
            Piece before = oldData.get(piece.id);
            ImageView beforeView = oldViews.get(piece.id);
            if (before == null || beforeView == null || piece.id < 0) continue;
            shift += Math.round(piece.y * cardScale)
                    - (Math.round(before.y * cardScale) + beforeView.getTranslationY() + oldLean);
            staying++;
        }
        if (staying > 0) shift /= staying;
        for (Piece piece : pieces) {
            ImageView view = newViews.get(piece.id);
            Piece before = oldData.get(piece.id);
            ImageView beforeView = oldViews.get(piece.id);
            if (view == null) continue;
            if (transition == Transition.ALIGN && before != null && beforeView != null) {
                if (slideLines(layer, piece, view, before, beforeView, cardScale, ease)) continue;
                settleLineSlide(piece.id);
            }
            if (before != null && beforeView != null && piece.id >= 0) {
                float fromY = Math.round(before.y * cardScale) + beforeView.getTranslationY() + oldLean;
                float toY = Math.round(piece.y * cardScale);
                float scale = before.size / Math.max(1f, piece.size);
                view.setPivotX(anchorX(piece) * cardScale);
                beforeView.setPivotX(anchorX(before) * cardScale);
                view.setTranslationY(fromY - toY);
                view.setScaleX(scale);
                view.setScaleY(scale);
                view.animate().translationY(0f).scaleX(1f).scaleY(1f).setDuration(moveMs)
                        .setInterpolator(ease).start();
                if (translationChange) {
                    view.setAlpha(0f);
                    view.animate().alpha(1f);
                    beforeView.animate().translationY(toY - Math.round(before.y * cardScale) - oldLean)
                            .scaleX(1f / scale).scaleY(1f / scale).alpha(0f)
                            .setDuration(moveMs).setInterpolator(ease).start();
                } else {
                    beforeView.setVisibility(View.INVISIBLE);
                }
            } else {
                boolean below = piece.id > oldLast;
                boolean above = piece.id < oldFirst;
                if (below || above) {
                    float from = below ? Math.max(-shift, minTravel) : -Math.max(shift, minTravel);
                    view.setTranslationY(from);
                } else {
                    view.setPivotX(anchorX(piece) * cardScale);
                    view.setScaleX(0.92f);
                    view.setScaleY(0.92f);
                }
                view.setAlpha(0f);
                view.animate().translationY(0f).scaleX(1f).scaleY(1f).setStartDelay(30)
                        .setDuration(moveMs).setInterpolator(ease).start();
                fadeTo(view, 1f, 380L, 90L);
            }
        }
        for (Map.Entry<Integer, ImageView> entry : oldViews.entrySet()) {
            if (newData.containsKey(entry.getKey()) && entry.getKey() >= 0) continue;
            ImageView gone = entry.getValue();
            boolean above = entry.getKey() < newFirst;
            boolean below = entry.getKey() > newLast;
            if (above || below) {
                float by = above ? Math.min(shift, -minTravel) : Math.max(shift, minTravel);
                gone.animate().translationYBy(by).setDuration(moveMs).setInterpolator(ease).start();
            } else {
                gone.animate().scaleX(0.92f).scaleY(0.92f).setDuration(moveMs).setInterpolator(ease).start();
            }
            fadeTo(gone, 0f, 280L, 0L);
        }
        if (old != null) {
            old.postDelayed(() -> {
                if (old.getParent() instanceof ViewGroup) ((ViewGroup) old.getParent()).removeView(old);
            }, 580);
        }
    }

    private boolean slideLines(FrameLayout layer, Piece piece, ImageView view, Piece before,
                               ImageView beforeView, float cardScale, PathInterpolator ease) {
        int n = piece.lineLeft.length;
        if (n == 0 || n != before.lineLeft.length || Math.abs(piece.size - before.size) > 0.5f
                || Math.abs(beforeView.getScaleX() - 1f) > 0.01f) {
            return false;
        }
        Bitmap image = piece.bitmap;
        LineSlide previous = lineSlides.remove(piece.id);
        if (previous != null) previous.host.removeCallbacks(previous.reveal);
        List<View> strips = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            int left = Math.max(0, (int) Math.floor(piece.lineLeft[k]) - 6);
            int right = Math.min(image.getWidth(), (int) Math.ceil(piece.lineRight[k]) + 6);
            int top = Math.max(0, (int) Math.floor(piece.lineTop[k]));
            int bottom = Math.min(image.getHeight(), (int) Math.ceil(piece.lineBottom[k]) + 2);
            if (right <= left || bottom <= top) continue;
            ImageView strip = new ImageView(activity);
            strip.setImageBitmap(Bitmap.createBitmap(image, left, top, right - left, bottom - top));
            strip.setScaleType(ImageView.ScaleType.FIT_XY);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    Math.max(1, Math.round((right - left) * cardScale)),
                    Math.max(1, Math.round((bottom - top) * cardScale)));
            lp.leftMargin = Math.round((piece.x + left) * cardScale);
            lp.topMargin = Math.round((piece.y + top) * cardScale);
            layer.addView(strip, lp);
            View flying = previous != null && k < previous.strips.size() ? previous.strips.get(k) : null;
            if (flying != null && flying.getParent() instanceof View) {
                View oldLayer = (View) flying.getParent();
                FrameLayout.LayoutParams at = (FrameLayout.LayoutParams) flying.getLayoutParams();
                strip.setTranslationX(oldLayer.getX() + at.leftMargin + flying.getTranslationX()
                        - layer.getX() - lp.leftMargin);
                strip.setTranslationY(oldLayer.getY() + at.topMargin + flying.getTranslationY()
                        - layer.getY() - lp.topMargin);
            } else {
                strip.setTranslationX((before.x + before.lineLeft[k] - piece.x - piece.lineLeft[k]) * cardScale
                        + beforeView.getTranslationX());
                strip.setTranslationY((before.y + before.lineTop[k] - piece.y - piece.lineTop[k]) * cardScale
                        + beforeView.getTranslationY());
            }
            strip.animate().translationX(0f).translationY(0f).setStartDelay(28L * k).setDuration(440)
                    .setInterpolator(ease).start();
            strips.add(strip);
        }
        if (previous != null) removeStrips(previous.strips);
        if (strips.isEmpty()) return false;
        beforeView.setVisibility(View.INVISIBLE);
        view.setAlpha(0f);
        LineSlide slide = new LineSlide(view, strips);
        slide.reveal = () -> {
            if (lineSlides.get(piece.id) == slide) lineSlides.remove(piece.id);
            view.setAlpha(1f);
            removeStrips(strips);
        };
        lineSlides.put(piece.id, slide);
        view.postDelayed(slide.reveal, 440L + 28L * (n - 1) + 20L);
        return true;
    }

    private static void removeStrips(List<View> strips) {
        for (View strip : strips) {
            strip.animate().cancel();
            if (strip.getParent() instanceof ViewGroup) ((ViewGroup) strip.getParent()).removeView(strip);
        }
    }

    private void settleLineSlides() {
        for (Integer id : new ArrayList<>(lineSlides.keySet())) settleLineSlide(id);
    }

    private void settleLineSlide(int id) {
        LineSlide slide = lineSlides.remove(id);
        if (slide == null) return;
        slide.host.removeCallbacks(slide.reveal);
        slide.reveal.run();
    }

    private static void fadeTo(View view, float alpha, long duration, long delay) {
        ObjectAnimator fade = ObjectAnimator.ofFloat(view, View.ALPHA, alpha);
        fade.setDuration(duration);
        fade.setStartDelay(delay);
        fade.start();
    }

    private static float anchorX(Piece piece) {
        int n = piece.lineLeft.length;
        if (n == 0) return 0f;
        float width = piece.bitmap.getWidth();
        boolean left = true;
        boolean right = true;
        for (int k = 0; k < n; k++) {
            if (piece.lineLeft[k] > 2f) left = false;
            if (piece.lineRight[k] < width - 3f) right = false;
        }
        if (left) return 0f;
        if (right) return width;
        return width / 2f;
    }

    private FrameLayout buildTextLayer(List<Piece> pieces, Map<Integer, ImageView> views,
                                       Map<Integer, Piece> data) {
        FrameLayout layer = new FrameLayout(activity);
        layer.setClipChildren(false);
        float scale = cardHost.getWidth() / (float) W;
        for (Piece piece : pieces) {
            ImageView view = new ImageView(activity);
            view.setImageBitmap(piece.bitmap);
            view.setScaleType(ImageView.ScaleType.FIT_XY);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    Math.max(1, Math.round(piece.bitmap.getWidth() * scale)),
                    Math.max(1, Math.round(piece.bitmap.getHeight() * scale)));
            lp.leftMargin = Math.round(piece.x * scale);
            lp.topMargin = Math.round(piece.y * scale);
            layer.addView(view, lp);
            view.setPivotX(0f);
            view.setPivotY(0f);
            views.put(piece.id, view);
            data.put(piece.id, piece);
        }
        return layer;
    }

    private void swapCard(Bitmap base, List<Piece> pieces, Transition transition, Bitmap code,
                          CodeArt codeArt, CodeSlot slot) {
        settleLineSlides();
        FrameLayout incoming = new FrameLayout(activity);
        ImageView baseView = new ImageView(activity);
        baseView.setImageBitmap(base);
        baseView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Map<Integer, ImageView> views = new HashMap<>();
        Map<Integer, Piece> data = new HashMap<>();
        FrameLayout textLayer = buildTextLayer(pieces, views, data);
        incoming.addView(baseView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout outgoing = currentCard;
        if (code == PENDING_CODE) {
            Bitmap real = cachedCode(track, slot.paper);
            if (real != null) {
                code = real;
                codeArt = codeArt(real, slot.paper);
            }
        }
        CodeView codeView = null;
        if (code != null) {
            float scale = cardHost.getWidth() / (float) W;
            android.graphics.RectF frame = slot.frame(code);
            codeView = new CodeView(activity, codeArt, slot.paper);
            FrameLayout.LayoutParams codeLp = new FrameLayout.LayoutParams(
                    Math.max(1, Math.round(frame.width() * scale)),
                    Math.max(1, Math.round(frame.height() * scale)));
            codeLp.leftMargin = Math.round(frame.left * scale);
            codeLp.topMargin = Math.round(frame.top * scale);
            incoming.addView(codeView, codeLp);
        }
        currentCode = code;
        currentCodeView = codeView;
        if (outgoing == null && (quoteFlying || pendingHandOff != null)) {
            textLayer.setAlpha(0f);
        }
        incoming.addView(textLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        cardHost.addView(incoming, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        currentCard = incoming;
        currentBase = baseView;
        currentTextLayer = textLayer;
        pieceViews = views;
        pieceData = data;
        if (pendingHandOff != null) {
            Runnable handOffRun = pendingHandOff;
            pendingHandOff = null;
            handOffRun.run();
        }
        PathInterpolator ease = new PathInterpolator(0.2f, 0.9f, 0.2f, 1f);
        float w = cardHost.getWidth() > 0 ? cardHost.getWidth() : dp(300);
        float h = cardHost.getHeight() > 0 ? cardHost.getHeight() : dp(380);
        float fromX = 0f, fromY = 0f, toX = 0f, toY = 0f;
        switch (transition) {
            case SLIDE_LEFT: fromX = w; toX = -w * 0.35f; break;
            case SLIDE_RIGHT: fromX = -w; toX = w * 0.35f; break;
            case SLIDE_UP: fromY = h * 0.18f; toY = -h * 0.12f; break;
            case SLIDE_DOWN: fromY = -h * 0.18f; toY = h * 0.12f; break;
            default: break;
        }
        incoming.setTranslationX(fromX);
        incoming.setTranslationY(fromY);
        incoming.setAlpha(transition == Transition.FADE || fromY != 0f ? 0f : 1f);
        if (outgoing == null) {
            incoming.setScaleX(0.94f);
            incoming.setScaleY(0.94f);
        }
        incoming.animate().translationX(0f).translationY(0f).alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(outgoing == null ? 420 : 360).setInterpolator(ease).withLayer().start();
        if (outgoing != null) {
            outgoing.animate().translationX(toX).translationY(toY)
                    .alpha(0f).scaleX(0.96f).scaleY(0.96f)
                    .setDuration(300).setInterpolator(ease).withLayer()
                    .withEndAction(() -> {
                        if (cardHost != null) cardHost.removeView(outgoing);
                    }).start();
        } else {
            cardHost.animate().alpha(1f).setDuration(260).start();
        }
        if (codeView != null && (!codePlayed || codeArt == null)) {
            codePlayed = true;
            codeView.play(outgoing == null ? 650L : 200L);
        }
    }

    private List<Integer> collectQuoteIds(List<Integer> lines) {
        List<Integer> out = new ArrayList<>();
        if (document == null) return out;
        for (int i : lines) {
            if (i < 0 || i >= document.getLines().size()) continue;
            String text = document.getLines().get(i).getText();
            if (isBlank(text) || text.trim().equals("\u266A")) continue;
            out.add(i);
        }
        return out;
    }

    private List<String> collectQuotes(List<Integer> lines) {
        List<String> out = new ArrayList<>();
        if (document == null) return out;
        for (int i : lines) {
            if (i < 0 || i >= document.getLines().size()) continue;
            String text = document.getLines().get(i).getText();
            if (isBlank(text) || text.trim().equals("\u266A")) continue;
            out.add(text);
        }
        return out;
    }

    private List<String> collectTranslations(List<Integer> lines) {
        List<String> out = new ArrayList<>();
        if (document == null) return out;
        for (int i : lines) {
            if (i < 0 || i >= document.getLines().size()) continue;
            LyricLine line = document.getLines().get(i);
            if (isBlank(line.getText()) || line.getText().trim().equals("\u266A")) continue;
            out.add(showTranslation ? displayTranslation(line.getText(), line.getTranslation()) : "");
        }
        return out;
    }

    private static String webLink(ShareTrack track) {
        String link = trackWebUrl(track == null ? "" : track.uri);
        return isBlank(link) ? "" : link;
    }

    private boolean fits(List<String> quotes, List<String> translations) {
        return ShareCardCanvasRenderer.fits(design, quotes, translations,
                ShareCardPolicy.creditText(document, false));
    }

    // ---------------------------------------------------------------- Spotify Code

    private static Bitmap cachedCode(ShareTrack track, boolean paper) {
        synchronized (SPOTIFY_CODES) {
            return SPOTIFY_CODES.get(safe(track == null ? "" : track.uri) + (paper ? "|paper" : "|dark"));
        }
    }

    private Bitmap layoutCode(Design d) {
        if (!codeEnabled()) return null;
        Bitmap real = cachedCode(track, onPaper(d));
        if (real != null) return real;
        return codeFailed ? null : PENDING_CODE;
    }

    private void fetchSpotifyCode() {
        ShareTrack t = track;
        String uri = safe(t == null ? "" : t.uri);
        if (!isSpotifyTrackUri(uri) || (cachedCode(t, false) != null && cachedCode(t, true) != null)) return;
        NETWORK.execute(() -> {
            boolean ok = true;
            for (boolean paper : new boolean[]{false, true}) {
                if (cachedCode(t, paper) != null) continue;
                String url = "https://scannables.scdn.co/uri/plain/png/"
                        + (paper ? "FFFFFF/black" : "000000/white") + "/640/" + uri;
                if (httpClient == null) {
                    ok = false;
                    continue;
                }
                try (Response response = httpClient.newCall(
                        new Request.Builder().url(url).get().build()).execute()) {
                    Bitmap image = response.isSuccessful() && response.body() != null
                            ? BitmapFactory.decodeStream(response.body().byteStream()) : null;
                    if (image == null) {
                        ok = false;
                        continue;
                    }
                    synchronized (SPOTIFY_CODES) {
                        SPOTIFY_CODES.put(uri + (paper ? "|paper" : "|dark"), image);
                        while (SPOTIFY_CODES.size() > 8) {
                            SPOTIFY_CODES.remove(SPOTIFY_CODES.keySet().iterator().next());
                        }
                    }
                } catch (Throwable error) {
                    ok = false;
                    Timber.tag(TAG).w(error, "spotify code failed");
                }
            }
            boolean fetched = ok;
            CodeArt darkArt = null;
            CodeArt paperArt = null;
            try {
                Bitmap dark = cachedCode(t, false);
                Bitmap paper = cachedCode(t, true);
                if (dark != null) darkArt = codeArt(dark, false);
                if (paper != null) paperArt = codeArt(paper, true);
            } catch (Throwable error) {
                Timber.tag(TAG).w(error, "spotify code parse failed");
            }
            CodeArt darkReady = darkArt;
            CodeArt paperReady = paperArt;
            main.post(() -> {
                if (track != t || overlay == null) return;
                if (!fetched) {
                    Toast.makeText(activity,
                            str(R.string.share_card_code_unavailable, "Spotify Code unavailable"),
                            Toast.LENGTH_SHORT).show();
                }
                if (!codeEnabled()) return;
                boolean paper = onPaper(design);
                Bitmap real = cachedCode(t, paper);
                CodeArt art = paper ? paperReady : darkReady;
                if (real != null && art != null && currentCode == PENDING_CODE && currentCodeView != null) {
                    currentCode = real;
                    currentCodeView.setArt(art);
                    return;
                }
                if (real == null) codeFailed = true;
                render(Transition.FADE);
            });
        });
    }

    // ---------------------------------------------------------------- share / save

    private void saveOnly() {
        CardRecipe recipe = currentRecipe;
        if (recipe == null) return;
        RENDER.execute(() -> {
            Uri uri = null;
            try {
                Bitmap card = recipe.get();
                uri = ShareCardExporter.saveToGallery(activity, card);
            } catch (Throwable error) {
                Timber.tag(TAG).w(error, "save failed");
            }
            Uri saved = uri;
            main.post(() -> Toast.makeText(activity,
                    saved != null
                            ? str(R.string.share_card_saved, "Saved to Pictures/Square")
                            : str(R.string.share_card_save_failed, "Could not save the card"),
                    Toast.LENGTH_SHORT).show());
        });
    }

    private void shareCard(ComponentName target) {
        CardRecipe recipe = currentRecipe;
        if (recipe == null) return;
        ShareTrack t = track;
        if (t == null) return;
        List<String> quotes = collectQuotes(selection());
        Lyrics shareDocument = document;
        RENDER.execute(() -> {
            try {
                Bitmap card = recipe.get();
                Uri cardUri = card == null ? null : ShareCardExporter.shareableUri(activity, card);
                if (card != null && cardUri == null) cardUri = ShareCardExporter.saveToGallery(activity, card);
                String link = webLink(t);
                String quote = TextUtils.join("\n", quotes);
                String text = ShareCardPolicy.sharedText(shareDocument, quote,
                        safe(t.title), safe(t.artist), link);
                Intent send = new Intent(Intent.ACTION_SEND);
                if (cardUri != null) {
                    send.setType("image/png");
                    send.putExtra(Intent.EXTRA_STREAM, cardUri);
                    send.setClipData(ClipData.newRawUri("", cardUri));
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } else {
                    send.setType("text/plain");
                }
                send.putExtra(Intent.EXTRA_TEXT, text);
                Intent launch;
                if (target != null) {
                    send.setComponent(target);
                    if (cardUri != null) {
                        activity.grantUriPermission(target.getPackageName(), cardUri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    }
                    launch = send;
                } else {
                    launch = Intent.createChooser(send, str(R.string.share_card_chooser, "Share lyric"));
                }
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                main.post(() -> {
                    try {
                        activity.startActivity(launch);
                        dismiss();
                    } catch (Throwable error) {
                        Timber.tag(TAG).w(error, "share failed");
                        Toast.makeText(activity,
                                str(R.string.share_card_open_failed, "Could not open the app"),
                                Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Throwable error) {
                Timber.tag(TAG).w(error, "share failed");
                main.post(() -> Toast.makeText(activity,
                        str(R.string.share_card_open_failed, "Could not open the app"),
                        Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void copyLink() {
        String link = webLink(track);
        if (isBlank(link)) return;
        ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText(track.title, link));
        if (Build.VERSION.SDK_INT < 33) {
            Toast.makeText(activity,
                    str(R.string.share_card_link_copied, "Link copied"),
                    Toast.LENGTH_SHORT).show();
        }
    }

    private String str(int resId, String fallback) {
        try {
            return activity.getString(resId);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static <E extends Enum<E>> E enumOr(Class<E> type, String name, E fallback) {
        if (name == null) return fallback;
        try {
            return Enum.valueOf(type, name);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
