package dev.retroclassic.insertshim;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;

/**
 * Remembers the last game handed off, so a "resume" from Cocoon (which now resumes the shim,
 * not the emulator) brings the running game back instead of restarting it.
 */
final class Session {
    private Session() {}

    private static final String PREFS = "session";
    private static final long MAX_AGE_MS = 12L * 60 * 60 * 1000;

    static String key(GameRequest g) {
        String game = g.path != null ? g.path : (g.uri != null ? g.uri.toString() : "");
        return game + "|" + g.target;
    }

    static void remember(Context c, GameRequest g) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("key", key(g))
                .putString("path", g.path)
                .putString("uri", g.uri != null ? g.uri.toString() : null)
                .putString("platform", g.platform)
                .putString("target", g.target != null ? g.target.toString() : null)
                .putLong("time", System.currentTimeMillis())
                .apply();
    }

    /**
     * Cocoon's "back to game" (double-press Home while in Cocoon) reopens the shim with no game.
     * If the last game's emulator is still running, rebuild that game so it can be brought forward.
     */
    static GameRequest runningGame(Context c, PackageManager pm) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (System.currentTimeMillis() - p.getLong("time", 0) > MAX_AGE_MS) return null;
        GameRequest g = new GameRequest();
        g.path = p.getString("path", null);
        String uri = p.getString("uri", null);
        g.uri = uri != null ? Uri.parse(uri) : null;
        g.platform = p.getString("platform", null);
        g.target = ShimLogic.parseTarget(p.getString("target", null));
        if (!g.hasGame() || g.target == null) return null;
        String pkg = Launcher.packageFor(pm, g.target);
        if (pkg == null) return null;
        Boolean running = AppCloser.isRunning(pkg);
        return (running == null || running) ? g : null;
    }

    /** Brings the running game forward. True if it did. */
    static boolean resumeRunning(android.app.Activity a) {
        GameRequest g = runningGame(a, a.getPackageManager());
        if (g == null) return false;
        try {
            Launcher.start(a, g, true);
            return true;
        } catch (Launcher.LaunchError e) {
            return false;
        }
    }

    /** True if the shim itself launched an emulator in the last ms milliseconds (old player setup). */
    static boolean launchedWithin(Context c, long ms) {
        long t = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("time", 0);
        return System.currentTimeMillis() - t < ms;
    }

    static void forget(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
    }

    /** Same game as last time, recently, and (when root can tell) the emulator is still running. */
    static boolean isResume(Context c, GameRequest g, String pkg) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!key(g).equals(p.getString("key", null))) return false;
        if (System.currentTimeMillis() - p.getLong("time", 0) > MAX_AGE_MS) return false;
        Boolean running = AppCloser.isRunning(pkg);
        return running == null || running;
    }
}
