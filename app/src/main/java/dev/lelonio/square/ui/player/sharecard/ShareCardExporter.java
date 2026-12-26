package dev.lelonio.square.ui.player.sharecard;

import android.app.Activity;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

import timber.log.Timber;

/**
 * Stateless I/O and platform helpers for lyric share-card export and Spotify Code bitmap analysis.
 * Uses Square's existing FileProvider ({@code <package>.reports}, {@code cache/shares/}).
 *
 * Ported and adapted from amarinne/spicy-ex (AGPL-3.0).
 */
public final class ShareCardExporter {
    private static final String TAG = "ShareCardExporter";

    private ShareCardExporter() { }

    private static final Map<Bitmap, CodeArt> CODE_ART = new WeakHashMap<>();

    public static CodeArt codeArt(Bitmap code, boolean paper) {
        synchronized (CODE_ART) {
            CodeArt known = CODE_ART.get(code);
            if (known != null) return known;
        }
        int w = code.getWidth();
        int h = code.getHeight();
        int[] px = new int[w * h];
        code.getPixels(px, 0, w, 0, 0, w, h);
        int rgb = paper ? 0x000000 : 0xFFFFFF;
        int[] colTop = new int[w];
        int[] colBottom = new int[w];
        Arrays.fill(colTop, -1);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = px[y * w + x];
                int lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000;
                int ink = paper ? 255 - lum : lum;
                px[y * w + x] = ((paper ? ink : ink * 230 / 255) << 24) | rgb;
                if (ink > 128) {
                    if (colTop[x] < 0) colTop[x] = y;
                    colBottom[x] = y + 1;
                }
            }
        }
        Bitmap inkBitmap = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
        List<int[]> runs = new ArrayList<>();
        for (int x = 0; x < w; x++) {
            if (colTop[x] < 0) continue;
            int start = x;
            int top = colTop[x];
            int bottom = colBottom[x];
            while (x + 1 < w && colTop[x + 1] >= 0) {
                x++;
                top = Math.min(top, colTop[x]);
                bottom = Math.max(bottom, colBottom[x]);
            }
            runs.add(new int[]{start, x + 1, top, bottom});
        }
        int color = paper ? Color.BLACK : Color.argb(230, 255, 255, 255);
        CodeArt art;
        if (runs.size() < 4) {
            art = new CodeArt(inkBitmap, null, new float[0], new float[0], new float[0], new float[0], color);
        } else {
            int[] logo = runs.get(0);
            int n = runs.size() - 1;
            float[] l = new float[n], r = new float[n], t = new float[n], b = new float[n];
            for (int i = 0; i < n; i++) {
                int[] run = runs.get(i + 1);
                l[i] = run[0];
                r[i] = run[1];
                t[i] = run[2];
                b[i] = run[3];
            }
            art = new CodeArt(inkBitmap, new Rect(logo[0], logo[2], logo[1], logo[3]),
                    l, r, t, b, color);
        }
        synchronized (CODE_ART) {
            CODE_ART.put(code, art);
        }
        return art;
    }

    private static final String[] DIRECT_APPS = {
            "com.kakao.talk", "com.instagram.android", "com.whatsapp", "org.telegram.messenger",
            "jp.naver.line.android", "com.facebook.orca", "com.discord", "com.twitter.android",
            "com.instagram.barcelona", "com.snapchat.android", "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
    };
    private static final int MAX_DIRECT = 6;

    static List<DirectTarget> findDirectTargets(Activity activity) {
        List<DirectTarget> out = new ArrayList<>();
        PackageManager pm = activity.getPackageManager();
        Intent probe = new Intent(Intent.ACTION_SEND);
        probe.setType("image/png");
        List<ResolveInfo> all;
        try {
            all = pm.queryIntentActivities(probe, 0);
        } catch (Throwable error) {
            return out;
        }
        for (String pkg : DIRECT_APPS) {
            if (out.size() >= MAX_DIRECT) break;
            ResolveInfo pick = null;
            for (ResolveInfo info : all) {
                if (info.activityInfo == null || !pkg.equals(info.activityInfo.packageName)) continue;
                String name = info.activityInfo.name == null ? "" : info.activityInfo.name.toLowerCase(Locale.ROOT);
                if (pkg.equals("com.instagram.android")) {
                    if (name.contains("direct")) pick = info;
                    continue;
                }
                pick = info;
                break;
            }
            if (pick == null) continue;
            try {
                String label = pkg.equals("com.instagram.android")
                        ? String.valueOf(pick.loadLabel(pm))
                        : String.valueOf(pick.activityInfo.applicationInfo.loadLabel(pm));
                out.add(new DirectTarget(new ComponentName(pick.activityInfo.packageName,
                        pick.activityInfo.name), pick.loadIcon(pm), label));
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    /** Writes the card into Square's FileProvider cache folder {@code cache/shares/}. */
    static Uri shareableUri(Activity activity, Bitmap card) {
        File dir = new File(activity.getCacheDir(), "shares");
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        File[] old = dir.listFiles((d, name) -> name.startsWith("lyric-"));
        if (old != null) for (File f : old) f.delete();
        String name = "lyric-" + System.currentTimeMillis() + ".png";
        File file = new File(dir, name);
        try (OutputStream out = new FileOutputStream(file)) {
            if (!card.compress(Bitmap.CompressFormat.PNG, 100, out)) return null;
        } catch (Throwable error) {
            Timber.tag(TAG).w(error, "shareable write failed");
            return null;
        }
        return FileProvider.getUriForFile(activity, activity.getPackageName() + ".reports", file);
    }

    static Uri saveToGallery(Activity activity, Bitmap card) {
        Context context = activity.getApplicationContext();
        String name = "square_lyric_" + System.currentTimeMillis() + ".png";
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Square");
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
        }
        Uri collection = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        Uri item = context.getContentResolver().insert(collection, values);
        if (item == null) return null;
        boolean written = false;
        try (OutputStream out = context.getContentResolver().openOutputStream(item)) {
            written = out != null && card.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (Throwable error) {
            Timber.tag(TAG).w(error, "save failed");
        }
        if (!written) {
            try {
                context.getContentResolver().delete(item, null, null);
            } catch (Throwable ignored) {
            }
            return null;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear();
            values.put(MediaStore.Images.Media.IS_PENDING, 0);
            context.getContentResolver().update(item, values, null, null);
        }
        return item;
    }
}
