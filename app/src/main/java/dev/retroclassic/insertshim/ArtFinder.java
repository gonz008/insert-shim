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

    private static final String[] DEFAULT_ROOTS = {
            "/storage/emulated/0/Cocoon Data/downloaded_media",
            "/storage/emulated/0/Cocoon/downloaded_media",
            "/storage/emulated/0/Cocoon/media",
            "/storage/emulated/0/ES-DE/downloaded_media",
    };

    /** Artwork folders from the settings, else the known frontend folders. */
    private static String[] roots() {
        if (ShimConfig.mediaFolders == null || ShimConfig.mediaFolders.isEmpty()) return DEFAULT_ROOTS;
        return ShimConfig.mediaFolders.toArray(new String[0]);
    }
    private static final int MAX_DEPTH = 6;
    private static final int MAX_ENTRIES = 6000;

    /**
     * The picture (hero art first), plus the game's logo when the picture is logo-less hero art; and the logo on
     * its own (`logoArt`, from Cocoon's logo folder): the art on cartridge labels and on a handheld's screen once
     * the cart is in.
     */
    static final class Art {
        Bitmap picture;
        Bitmap logo;
        Bitmap logoArt;
        String logoPath; // where the logo came from, for the detection log
    }

    static Art find(String romPath, String explicitArt, long budgetMs) {
        Art art = new Art();
        File pic = null;
        if (explicitArt != null) art.picture = decode(new File(explicitArt));
        if (art.picture == null) {
            pic = locate(romPath, budgetMs);
            if (pic != null) art.picture = decode(pic);
        }
        File logoFile = locateLogo(romPath, pic);
        Bitmap logo = decode(logoFile);
        if (logo != null) {
            art.logoArt = logo;
            art.logoPath = logoFile.getPath();
        }
        if (art.picture != null && pic != null && pic.getPath().toLowerCase(Locale.ROOT).contains("/hero/")) art.logo = logo;
        return art;
    }

    /**
     * The game's logo. Cocoon keeps one per game in downloaded_media/<platform>/logo/, named after the ROM file.
     * Folders are tried in this order: the ROM's own system (by folder name or detected system), then the folder
     * the picture came from, then every other platform. An exact file-name match anywhere beats a same-title
     * match, so a game with the same title on another system doesn't take its logo.
     */
    static File locateLogo(String romPath, File near) {
        if (romPath == null || ShimLogic.baseName(romPath).isEmpty()) return null;
        File romDir = new File(romPath).getParentFile();
        String sys = romDir == null ? "" : romDir.getName().toLowerCase(Locale.ROOT);
        String plat = ShimLogic.inferPlatform(romPath);
        File nearPlatform = near == null || near.getParentFile() == null ? null : near.getParentFile().getParentFile();
        java.util.ArrayList<File> own = new java.util.ArrayList<>(), beside = new java.util.ArrayList<>(),
                rest = new java.util.ArrayList<>();
        if (romDir != null) {                       // ES-DE style, beside the ROMs
            File d = new File(new File(romDir, "media"), "logo");
            if (d.isDirectory()) own.add(d);
        }
        for (String root : roots()) {
            File[] platforms = new File(root).listFiles();
            if (platforms == null) continue;
            for (File p : platforms) {
                File d = new File(p, "logo");
                if (!d.isDirectory()) continue;
                String n = p.getName().toLowerCase(Locale.ROOT);
                if (n.equals(sys) || n.equals(plat)) own.add(d);
                else if (p.equals(nearPlatform)) beside.add(d);
                else rest.add(d);
            }
        }
        java.util.ArrayList<File> logoDirs = new java.util.ArrayList<>(own);
        logoDirs.addAll(beside);
        logoDirs.addAll(rest);
        for (File d : logoDirs) {
            File f = exactIn(d, romPath);
            if (f != null) return f;
        }
        for (File d : logoDirs) {
            File f = matchIn(d, romPath);
            if (f != null) return f;
        }
        return null;
    }

    /** A picture in one folder with exactly the ROM's file name (any picture extension). */
    private static File exactIn(File dir, String romPath) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        String base = ShimLogic.baseName(romPath).toLowerCase(Locale.ROOT);
        for (File f : files) {
            if (f.isFile() && isPicture(f) && ShimLogic.baseName(f.getName()).toLowerCase(Locale.ROOT).equals(base)) return f;
        }
        return null;
    }

    private static boolean isPicture(File f) {
        String n = f.getName().toLowerCase(Locale.ROOT);
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".webp");
    }

    /** Looks only in one folder, for a file matching the ROM by name or title. */
    private static File matchIn(File dir, String romPath) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        String base = ShimLogic.baseName(romPath).toLowerCase(Locale.ROOT);
        String key = ShimLogic.matchKey(romPath);
        File loose = null;
        for (File f : files) {
            if (!f.isFile() || !isPicture(f)) continue;
            String stem = ShimLogic.baseName(f.getName()).toLowerCase(Locale.ROOT);
            if (stem.equals(base)) return f;
            if (loose == null && ShimLogic.matchKey(f.getName()).equals(key)) loose = f;
        }
        return loose;
    }

    private static File locate(String romPath, long budgetMs) {
        if (romPath == null) return null;
        String base = ShimLogic.baseName(romPath).toLowerCase(Locale.ROOT);
        if (base.isEmpty()) return null;
        String baseKey = ShimLogic.matchKey(romPath);

        long deadline = SystemClock.uptimeMillis() + budgetMs;
        File best = null;
        int bestScore = Integer.MIN_VALUE;
        int seen = 0;

        // Also look beside the ROM folder (e.g. "Rom Saves/nes/media/covers").
        File romDir = new File(romPath).getParentFile();
        String sys = romDir == null ? "" : "/" + romDir.getName().toLowerCase(Locale.ROOT) + "/";
        String plat = "/" + ShimLogic.inferPlatform(romPath) + "/";
        String[] roots = romDir == null ? roots() : append(roots(), new File(romDir, "media").getPath());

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
                    String stem = name.substring(0, dot);
                    int nameScore;
                    if (stem.equals(base)) nameScore = 2;                       // same file name as the ROM
                    else if (ShimLogic.matchKey(stem).equals(baseKey)) nameScore = 1; // same title, different tags
                    else continue;
                    String lp = f.getPath().toLowerCase(Locale.ROOT);
                    int score = score(lp) + nameScore;
                    if (lp.contains(sys) || lp.contains(plat)) score += 1;   // the game's own system first
                    if (score > bestScore) {
                        bestScore = score;
                        best = f;
                    }
                }
                if (bestScore >= 6) break;
            }
            if (bestScore >= 6) break;
        }
        return best;
    }

    private static String[] append(String[] a, String s) {
        String[] out = new String[a.length + 1];
        System.arraycopy(a, 0, out, 0, a.length);
        out[a.length] = s;
        return out;
    }

    /** Cocoon folders: hero (wide art, preferred), icon (box-art style), then title screen. */
    private static int score(String p) {
        int s = 0;
        if (p.contains("/hero/")) s += 4;
        if (p.contains("/icon/")) s += 3;
        if (p.contains("/screenshot_title/")) s += 1;
        if (p.contains("cover") || p.contains("box")) s += 3;
        if (p.contains("2d")) s += 1;
        if (p.contains("3d")) s -= 1;
        String[] bad = {"screenshot", "snap", "titlescreen", "marquee", "wheel", "logo", "fanart",
                "video", "background", "physical", "miximage", "screenshot_gameplay"};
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
