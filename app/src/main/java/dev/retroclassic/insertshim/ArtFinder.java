package dev.retroclassic.insertshim;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.SystemClock;

import java.io.File;
import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Best-effort box art lookup: an explicit ART path, then Cocoon's downloaded media,
 * then ES-DE's. Matches files named after the ROM. Gives up quickly so launches stay fast.
 */
final class ArtFinder {
    private ArtFinder() {}

    private static final String[] ROOTS = {
            "/storage/emulated/0/Cocoon/downloaded_media",
            "/storage/emulated/0/Cocoon/media",
            "/storage/emulated/0/ES-DE/downloaded_media",
    };
    private static final int MAX_DEPTH = 6;
    private static final int MAX_ENTRIES = 6000;

    static Bitmap find(String romPath, String explicitArt, long budgetMs) {
        if (explicitArt != null) {
            Bitmap b = decode(new File(explicitArt));
            if (b != null) return b;
        }
        if (romPath == null) return null;
        String base = ShimLogic.baseName(romPath).toLowerCase(Locale.ROOT);
        if (base.isEmpty()) return null;

        long deadline = SystemClock.uptimeMillis() + budgetMs;
        File best = null;
        int bestScore = Integer.MIN_VALUE;
        int seen = 0;

        // Also look beside the ROM folder (e.g. "Rom Saves/nes/media/covers").
        File romDir = new File(romPath).getParentFile();
        String[] roots = romDir == null ? ROOTS : append(ROOTS, new File(romDir, "media").getPath());

        for (String root : roots) {
            ArrayDeque<File> dirs = new ArrayDeque<>();
            ArrayDeque<Integer> depths = new ArrayDeque<>();
            File r = new File(root);
            if (!r.isDirectory()) continue;
            dirs.add(r);
            depths.add(0);
            while (!dirs.isEmpty()) {
                if (SystemClock.uptimeMillis() > deadline || seen > MAX_ENTRIES) break;
                File dir = dirs.poll();
                int depth = depths.poll();
                File[] children = dir.listFiles();
                if (children == null) continue;
                for (File f : children) {
                    seen++;
                    if (f.isDirectory()) {
                        if (depth < MAX_DEPTH) {
                            dirs.add(f);
                            depths.add(depth + 1);
                        }
                        continue;
                    }
                    String name = f.getName().toLowerCase(Locale.ROOT);
                    int dot = name.lastIndexOf('.');
                    if (dot <= 0) continue;
                    String ext = name.substring(dot + 1);
                    if (!(ext.equals("png") || ext.equals("jpg") || ext.equals("jpeg") || ext.equals("webp"))) continue;
                    if (!name.substring(0, dot).equals(base)) continue;
                    int score = score(f.getPath().toLowerCase(Locale.ROOT));
                    if (score > bestScore) {
                        bestScore = score;
                        best = f;
                    }
                }
                if (bestScore >= 3) break;
            }
            if (bestScore >= 3) break;
        }
        return best == null ? null : decode(best);
    }

    private static String[] append(String[] a, String s) {
        String[] out = new String[a.length + 1];
        System.arraycopy(a, 0, out, 0, a.length);
        out[a.length] = s;
        return out;
    }

    private static int score(String p) {
        int s = 0;
        if (p.contains("cover") || p.contains("box")) s += 3;
        if (p.contains("2d")) s += 1;
        if (p.contains("3d")) s -= 1;
        String[] bad = {"screenshot", "snap", "titlescreen", "marquee", "wheel", "logo", "fanart",
                "video", "background", "hero", "physical", "miximage"};
        for (String b : bad) if (p.contains(b)) s -= 2;
        return s;
    }

    private static Bitmap decode(File f) {
        if (f == null || !f.isFile()) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int sample = 1;
            while (o.outWidth / (sample * 2) >= 512 && o.outHeight / (sample * 2) >= 512) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            return BitmapFactory.decodeFile(f.getPath(), o2);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }
}
