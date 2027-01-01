package dev.retroclassic.insertshim;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Everything that differs between people's handhelds: ROM folders, artwork folders, extra
 * system-folder names and per-system emulators. Detected on first run; editable in the app;
 * exportable as InsertShim/settings.json so a setup can be copied to another device or shared.
 */
final class ShimConfig {
    private ShimConfig() {}

    static final String FILE_NAME = "settings.json";

    /** Folder names people use for a ROM collection (checked at the top of every storage). */
    private static final String[] ROM_ROOT_NAMES = {
            "Rom Saves", "ROMs", "Roms", "roms", "ROM", "Games", "games", "Emulation", "emulation",
            "Emulation/roms", "ES-DE/ROMs", "RetroGames", "Retro"};
    /** Artwork folders of the frontends we know (relative to the top of a storage). */
    private static final String[] MEDIA_NAMES = {
            "Cocoon Data/downloaded_media", "Cocoon/downloaded_media", "Cocoon/media",
            "ES-DE/downloaded_media", "Daijishou/media", "Daijisho/media", "media"};

    static List<String> romFolders = new ArrayList<>();
    static List<String> mediaFolders = new ArrayList<>();
    /** Extra folder name -> system id (gba, snes, …), on top of the built-in names. */
    static Map<String, String> aliases = new LinkedHashMap<>();
    /** System id -> emulator ("retroarch:mgba", "duckstation", "pico8"), for the old player mode. */
    static Map<String, String> emulators = new LinkedHashMap<>();
    private static boolean loaded;

    // ------------------------------------------------------------------ load / save

    static synchronized void load(Context c) {
        if (loaded) return;
        SharedPreferences p = prefs(c);
        String json = p.getString("config", null);
        boolean ok = false;
        if (json != null) {
            try {
                fromJson(new JSONObject(json));
                ok = true;
            } catch (Exception e) {
                Diag.log("settings unreadable, detecting again: " + e);
            }
        }
        if (!ok) {
            detect(c);
            save(c);
        }
        apply();
        loaded = true;
    }

    static synchronized void save(Context c) {
        try {
            prefs(c).edit().putString("config", toJson().toString(2)).apply();
        } catch (Exception e) {
            Diag.log("settings not saved: " + e);
        }
        apply();
    }

    /** Pushes aliases and emulator choices into the pure-Java logic. */
    private static void apply() {
        ShimLogic.clearUserConfig();
        for (Map.Entry<String, String> e : aliases.entrySet()) {
            String sys = ShimLogic.canonicalPlatform(e.getValue());
            if (sys != null) ShimLogic.addAlias(e.getKey(), sys);
        }
        for (Map.Entry<String, String> e : emulators.entrySet()) {
            String sys = ShimLogic.canonicalPlatform(e.getKey());
            ShimLogic.Target t = ShimLogic.parseTarget(e.getValue());
            if (sys != null && t != null) ShimLogic.setTargetOverride(sys, t);
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("shim_config", Context.MODE_PRIVATE);
    }

    static boolean firstRun(Context c) {
        SharedPreferences p = prefs(c);
        boolean first = !p.getBoolean("seen", false);
        if (first) p.edit().putBoolean("seen", true).apply();
        return first;
    }

    // ------------------------------------------------------------------ detection

    /** Top of every storage: internal first, then SD cards. */
    static List<File> storages(Context c) {
        List<File> out = new ArrayList<>();
        try {
            StorageManager sm = c.getSystemService(StorageManager.class);
            for (StorageVolume v : sm.getStorageVolumes()) {
                File d = v.getDirectory();
                if (d != null && d.isDirectory() && !out.contains(d)) out.add(d);
            }
        } catch (Throwable ignored) {
        }
        File internal = new File("/storage/emulated/0");
        if (!out.contains(internal)) out.add(0, internal);
        return out;
    }

    /** Finds ROM folders and artwork folders on every storage. Replaces the folder lists. */
    static String detect(Context c) {
        romFolders = new ArrayList<>();
        mediaFolders = new ArrayList<>();
        for (File s : storages(c)) {
            for (String n : ROM_ROOT_NAMES) {
                File f = new File(s, n);
                if (f.isDirectory() && !containsPath(romFolders, f)) romFolders.add(f.getPath());
            }
            // Any other top-level folder holding two or more system folders (gba, snes, …).
            File[] top = s.listFiles();
            if (top != null) for (File t : top) {
                if (!t.isDirectory() || t.getName().startsWith(".") || t.getName().equals("Android")) continue;
                if (containsPath(romFolders, t)) continue;
                if (systemChildren(t) >= 2) romFolders.add(t.getPath());
            }
            for (String n : MEDIA_NAMES) {
                File f = new File(s, n);
                if (f.isDirectory() && (!n.equals("media") || systemChildren(f) >= 1)) mediaFolders.add(f.getPath());
            }
        }
        StringBuilder o = new StringBuilder("ROM folders found: " + romFolders.size() + "\n");
        for (String f : romFolders) o.append("  ").append(f).append('\n');
        o.append("Artwork folders found: ").append(mediaFolders.size()).append('\n');
        for (String f : mediaFolders) o.append("  ").append(f).append('\n');
        if (romFolders.isEmpty()) o.append("No ROM folder found. Add yours under Settings (one folder per line).\n");
        Diag.log(o.toString().trim().replace('\n', ' '));
        return o.toString();
    }

    private static int systemChildren(File dir) {
        File[] kids = dir.listFiles();
        if (kids == null) return 0;
        int n = 0;
        for (File k : kids) {
            if (k.isDirectory() && (ShimLogic.canonicalPlatform(k.getName()) != null || aliases.containsKey(k.getName()))) n++;
        }
        return n;
    }

    private static boolean containsPath(List<String> list, File f) {
        String p = f.getPath().toLowerCase(Locale.ROOT);
        for (String s : list) {
            String q = s.toLowerCase(Locale.ROOT);
            if (q.equals(p) || p.startsWith(q + "/")) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ text form (settings screen)

    static String foldersText(List<String> l) {
        return String.join("\n", l);
    }

    static List<String> parseFolders(String text) {
        List<String> out = new ArrayList<>();
        for (String line : text.split("\n")) {
            String s = line.trim();
            if (s.isEmpty() || s.startsWith("#")) continue;
            if (s.startsWith("/sdcard/")) s = "/storage/emulated/0/" + s.substring(8);
            if (!s.startsWith("/")) s = "/storage/emulated/0/" + s;
            while (s.length() > 1 && s.endsWith("/")) s = s.substring(0, s.length() - 1);
            if (!out.contains(s)) out.add(s);
        }
        return out;
    }

    static String mapText(Map<String, String> m) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) b.append(e.getKey()).append(" = ").append(e.getValue()).append('\n');
        return b.toString().trim();
    }

    /** "name = value" lines. Returns problems found (empty if all fine). */
    static String parseMap(String text, Map<String, String> into, boolean emulatorsMode) {
        into.clear();
        StringBuilder bad = new StringBuilder();
        for (String line : text.split("\n")) {
            String s = line.trim();
            if (s.isEmpty() || s.startsWith("#")) continue;
            int eq = s.indexOf('=');
            if (eq <= 0) {
                bad.append("  not \"name = value\": ").append(s).append('\n');
                continue;
            }
            String k = s.substring(0, eq).trim(), v = s.substring(eq + 1).trim();
            if (emulatorsMode) {
                if (ShimLogic.canonicalPlatform(k) == null) bad.append("  unknown system: ").append(k).append('\n');
                else if (ShimLogic.parseTarget(v) == null) bad.append("  unknown emulator: ").append(v)
                        .append(" (use retroarch:<core>, duckstation or pico8)\n");
                else into.put(k, v);
            } else {
                if (ShimLogic.canonicalPlatform(v) == null) bad.append("  unknown system: ").append(v).append('\n');
                else into.put(k, v);
            }
        }
        return bad.toString();
    }

    // ------------------------------------------------------------------ JSON export / import

    static File exportFile() {
        return new File("/storage/emulated/0/InsertShim", FILE_NAME);
    }

    static JSONObject toJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("about", "Insert Shim settings. Folders are full paths; systems use ids like gba, snes, nes, psx.");
        o.put("romFolders", new JSONArray(romFolders));
        o.put("mediaFolders", new JSONArray(mediaFolders));
        o.put("systemAliases", new JSONObject(aliases));
        o.put("emulators", new JSONObject(emulators));
        return o;
    }

    static void fromJson(JSONObject o) throws Exception {
        List<String> r = new ArrayList<>(), m = new ArrayList<>();
        JSONArray a = o.optJSONArray("romFolders");
        if (a != null) for (int i = 0; i < a.length(); i++) r.add(a.getString(i));
        a = o.optJSONArray("mediaFolders");
        if (a != null) for (int i = 0; i < a.length(); i++) m.add(a.getString(i));
        Map<String, String> al = readMap(o.optJSONObject("systemAliases"));
        Map<String, String> em = readMap(o.optJSONObject("emulators"));
        romFolders = r;
        mediaFolders = m;
        aliases = al;
        emulators = em;
    }

    private static Map<String, String> readMap(JSONObject j) throws Exception {
        Map<String, String> m = new LinkedHashMap<>();
        if (j == null) return m;
        Iterator<String> it = j.keys();
        while (it.hasNext()) {
            String k = it.next();
            m.put(k, j.getString(k));
        }
        return m;
    }

    static String exportTo(Context c) {
        try {
            File f = exportFile();
            f.getParentFile().mkdirs();
            try (FileOutputStream os = new FileOutputStream(f)) {
                os.write(toJson().toString(2).getBytes(StandardCharsets.UTF_8));
            }
            return "Saved to " + f.getPath() + ". Copy it to another device's InsertShim folder and press Import.";
        } catch (Exception e) {
            return "Export failed: " + e.getMessage() + " (is All files access on?)";
        }
    }

    static String importFrom(Context c) {
        File f = exportFile();
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) Math.min(f.length(), 1 << 20)];
            int n = 0, r;
            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
            fromJson(new JSONObject(new String(b, 0, n, StandardCharsets.UTF_8)));
            save(c);
            return "Imported " + f.getPath() + ": " + romFolders.size() + " ROM folders, "
                    + mediaFolders.size() + " artwork folders, " + aliases.size() + " aliases, "
                    + emulators.size() + " emulator choices. Turn the watcher off and on to use them.";
        } catch (java.io.FileNotFoundException e) {
            return "No file at " + f.getPath() + ". Put a settings.json there first (Export makes one).";
        } catch (Exception e) {
            return "Import failed: " + e.getMessage();
        }
    }

    // ------------------------------------------------------------------ welcome flow

    public static final int SIDE_LEFT = 0, SIDE_RIGHT = 1;
    public static final int CROP_START = 0, CROP_CENTER = 1, CROP_END = 2;
    /** The message is capped below 160 characters. */
    public static final int MESSAGE_MAX = 159;

    /**
     * The welcome pages, in order. "welcome" keeps the original file name.
     * The private-network (Tailscale) page is parked for now — see "tailscaleRequired" below —
     * so it's left out of the run; its picture/pref plumbing stays in case it comes back.
     */
    public static final String[] PAGE_KEYS = {"welcome", "wifi", "store"};
    public static final String[] PAGE_NAMES = {"Welcome message", "Wi-Fi", "Store sign-in"};

    /** Where a page's own picture lives, if the owner chose one. */
    static File pageImage(Context c, String key) {
        return new File(c.getFilesDir(), "welcome".equals(key) ? "boot_image" : "page_" + key);
    }
    static boolean hasPageImage(Context c, String key) { return pageImage(c, key).exists(); }
    static void clearPageImage(Context c, String key) {
        File f = pageImage(c, key);
        if (f.exists()) f.delete();
    }

    /** Set once the welcome run has been seen, so it doesn't play again. */
    static boolean welcomeSeen(Context c) { return prefs(c).getBoolean("welcome_seen", false); }
    static void setWelcomeSeen(Context c, boolean v) { prefs(c).edit().putBoolean("welcome_seen", v).apply(); }

    /**
     * The private-network step is parked for now (Jan 2027): the page is out of the welcome run,
     * and this defaults to off so WatchService.nagTailscale() never re-nags on wake either. Left
     * in place, not deleted, in case the Tailscale step comes back later.
     */
    static boolean tailscaleRequired(Context c) { return prefs(c).getBoolean("ts_required", false); }
    static void setTailscaleRequired(Context c, boolean v) { prefs(c).edit().putBoolean("ts_required", v).apply(); }

    static boolean tailscaleDone(Context c) { return prefs(c).getBoolean("ts_done", false); }
    static void setTailscaleDone(Context c, boolean v) { prefs(c).edit().putBoolean("ts_done", v).apply(); }

    /** Set once the invite has actually been sent, so it only goes out once. */
    static boolean inviteSent(Context c) { return prefs(c).getBoolean("invite_sent", false); }
    static void setInviteSent(Context c, boolean v) { prefs(c).edit().putBoolean("invite_sent", v).apply(); }

    /** Placeholder: where to tell the home server that a new owner joined the private network. */
    static String inviteHook(Context c) { return prefs(c).getString("invite_hook", ""); }
    static void setInviteHook(Context c, String s) {
        prefs(c).edit().putString("invite_hook", s == null ? "" : s.trim()).apply();
    }

    static boolean bootEnabled(Context c) { return prefs(c).getBoolean("boot_enabled", false); }
    static void setBootEnabled(Context c, boolean v) { prefs(c).edit().putBoolean("boot_enabled", v).apply(); }

    /** Debug: also show the boot message when the screen wakes (power button), not just on boot. */
    static boolean bootOnWake(Context c) { return prefs(c).getBoolean("boot_on_wake", false); }
    static void setBootOnWake(Context c, boolean v) { prefs(c).edit().putBoolean("boot_on_wake", v).apply(); }

    /**
     * How long the launcher's intro film runs, in seconds. On a real boot the welcome run waits
     * this long after the launcher first appears, so the film plays in full and the welcome
     * follows it instead of landing on top of it.
     *
     * This is a CEILING, not the wait itself. The watcher listens for the splash's audio to stop
     * and shows the welcome then, so it tracks the real length instead of guessing at it.
     *
     * Guessing can't work. Measured exactly from the Cocoon 3.13 APK: a 7.067s intro, a 12.967s
     * loop that repeats FOR AS LONG AS THE LIBRARY TAKES TO LOAD, and a 0.950s ending. So the
     * film only ever ends at 8.017s, 20.983s, 33.950s, 46.917s, 59.883s … and which one depends
     * on library size (this one is ~1,076 games) and how warm the cache is.
     *
     * 60s lets four loop passes finish (59.883s). It only bounds the wait when the audio never
     * goes quiet — muted splash, background music left on, or an unreadable audio state — and
     * the watcher snaps it DOWN to the nearest of those endings rather than cutting mid-loop.
     */
    static int filmSeconds(Context c) { return prefs(c).getInt("film_seconds", 60); }
    static void setFilmSeconds(Context c, int v) {
        prefs(c).edit().putInt("film_seconds", Math.max(0, Math.min(120, v))).apply();
    }

    /** Debug: a short A press on the very first page skips straight to Cocoon. For fast testing. */
    static boolean skipAllFromFirstPage(Context c) { return prefs(c).getBoolean("skip_all_debug", false); }
    static void setSkipAllFromFirstPage(Context c, boolean v) { prefs(c).edit().putBoolean("skip_all_debug", v).apply(); }

    /** The headline above the message, bigger and bold. */
    public static final int TITLE_MAX = 30;
    public static final String TITLE_DEFAULT = "Welcome to Jurassic Park";

    static String bootTitle(Context c) { return prefs(c).getString("boot_title", TITLE_DEFAULT); }
    static void setBootTitle(Context c, String s) {
        if (s == null) s = "";
        if (s.length() > TITLE_MAX) s = s.substring(0, TITLE_MAX);
        prefs(c).edit().putString("boot_title", s).apply();
    }

    static String bootText(Context c) { return prefs(c).getString("boot_text", ""); }
    static void setBootText(Context c, String s) {
        if (s == null) s = "";
        if (s.length() > MESSAGE_MAX) s = s.substring(0, MESSAGE_MAX);
        prefs(c).edit().putString("boot_text", s).apply();
    }

    static int bootSide(Context c) { return prefs(c).getInt("boot_side", SIDE_LEFT); }
    static void setBootSide(Context c, int v) { prefs(c).edit().putInt("boot_side", v).apply(); }

    static int bootCrop(Context c) { return prefs(c).getInt("boot_crop", CROP_CENTER); }
    static void setBootCrop(Context c, int v) { prefs(c).edit().putInt("boot_crop", v).apply(); }

    /** The user's uploaded image, copied into app storage. Absent = use the bundled default. */
    static File bootImageFile(Context c) { return new File(c.getFilesDir(), "boot_image"); }
    static boolean hasBootImage(Context c) { File f = bootImageFile(c); return f.exists() && f.length() > 0; }
    static void clearBootImage(Context c) { bootImageFile(c).delete(); }

    /** Set by BootReceiver on BOOT_COMPLETED, read (and cleared) by the watcher once Cocoon is up. */
    static boolean bootPending(Context c) { return prefs(c).getBoolean("boot_pending", false); }
    static void setBootPending(Context c, boolean v) { prefs(c).edit().putBoolean("boot_pending", v).apply(); }
}
