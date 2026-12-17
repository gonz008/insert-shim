package dev.retroclassic.insertshim;

import android.content.Context;
import android.content.SharedPreferences;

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
                .putLong("time", System.currentTimeMillis())
                .apply();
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
