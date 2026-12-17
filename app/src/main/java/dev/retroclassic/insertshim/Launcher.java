package dev.retroclassic.insertshim;

import android.app.Activity;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;

/**
 * Builds the same launch intents Cocoon's catalogue uses
 * (inssekt/CocoonFE android/retroarch.yaml "standard", psx.yaml DuckStation, pico8.yaml).
 */
final class Launcher {
    private Launcher() {}

    static final String[] RETROARCH_PACKAGES = {"com.retroarch.aarch64", "com.retroarch", "com.retroarch.ra32"};
    static final String RETROARCH_ACTIVITY = "com.retroarch.browser.retroactivity.RetroActivityFuture";
    static final String DUCKSTATION_PACKAGE = "com.github.stenzek.duckstation";
    static final String DUCKSTATION_ACTIVITY = "com.github.stenzek.duckstation.EmulationActivity";
    static final String PICO8_PACKAGE = "io.wip.pico8";
    static final String PICO8_ACTIVITY = "com.godot.game.GodotAppLauncher";

    private static final int CLEAR = Intent.FLAG_ACTIVITY_NEW_TASK
            | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP;

    static final class LaunchError extends Exception {
        LaunchError(String message) { super(message); }
    }

    static void start(Activity activity, GameRequest game) throws LaunchError {
        start(activity, game, false);
    }

    /**
     * resume = true: bring the emulator's existing task to the front instead of starting fresh.
     * With FLAG_ACTIVITY_NEW_TASK alone, Android brings a running task forward unchanged, and
     * starts the game normally if it isn't running, so this is safe either way.
     */
    static void start(Activity activity, GameRequest game, boolean resume) throws LaunchError {
        flags = resume ? Intent.FLAG_ACTIVITY_NEW_TASK : CLEAR;
        try {
            startImpl(activity, game);
        } finally {
            flags = CLEAR;
        }
    }

    private static int flags = CLEAR;

    private static void startImpl(Activity activity, GameRequest game) throws LaunchError {
        ShimLogic.Target t = game.target;
        if (t == null) {
            throw new LaunchError("Unknown system for this game. Put it in a system folder such as "
                    + "Rom Saves/nes, or add the extra PLATFORM to the Cocoon player.");
        }
        switch (t.kind) {
            case RETROARCH: startRetroArch(activity, game, t.core); break;
            case DUCKSTATION: startUriPlayer(activity, game, DUCKSTATION_PACKAGE, DUCKSTATION_ACTIVITY, true); break;
            case PICO8: startUriPlayer(activity, game, PICO8_PACKAGE, PICO8_ACTIVITY, false); break;
        }
    }

    /** The emulator package a target opens, or null if it isn't installed. */
    static String packageFor(PackageManager pm, ShimLogic.Target t) {
        if (t == null) return null;
        switch (t.kind) {
            case RETROARCH: return installedRetroArch(pm);
            case DUCKSTATION: return isInstalled(pm, DUCKSTATION_PACKAGE) ? DUCKSTATION_PACKAGE : null;
            case PICO8: return isInstalled(pm, PICO8_PACKAGE) ? PICO8_PACKAGE : null;
            default: return null;
        }
    }

    static String installedRetroArch(PackageManager pm) {
        for (String p : RETROARCH_PACKAGES) {
            if (isInstalled(pm, p)) return p;
        }
        return null;
    }

    static boolean isInstalled(PackageManager pm, String pkg) {
        try {
            pm.getApplicationInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static void startRetroArch(Activity activity, GameRequest game, String core) throws LaunchError {
        PackageManager pm = activity.getPackageManager();
        String pkg = installedRetroArch(pm);
        if (pkg == null) throw new LaunchError("RetroArch isn't installed.");
        if (game.path == null) {
            throw new LaunchError("RetroArch needs a file path, and this game arrived as a URI the shim "
                    + "can't turn into one. In Cocoon, send the game as a path.");
        }
        String apk = "/data/app/" + pkg + "-1/base.apk";
        try {
            ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
            if (info.sourceDir != null) apk = info.sourceDir;
        } catch (PackageManager.NameNotFoundException ignored) {
            // keep the catalogue default
        }
        String external = "/storage/emulated/0/Android/data/" + pkg + "/files";
        Intent i = new Intent();
        i.setComponent(new ComponentName(pkg, RETROARCH_ACTIVITY));
        i.putExtra("ROM", game.path);
        i.putExtra("LIBRETRO", "/data/data/" + pkg + "/cores/" + core + "_libretro_android.so");
        i.putExtra("CONFIGFILE", external + "/retroarch.cfg");
        i.putExtra("IME", "com.android.inputmethod.latin/.LatinIME");
        i.putExtra("DATADIR", "/data/data/" + pkg);
        i.putExtra("APK", apk);
        i.putExtra("SDCARD", "/storage/emulated/0");
        i.putExtra("EXTERNAL", external);
        i.addFlags(flags);
        launch(activity, i, pkg);
    }

    /**
     * DuckStation takes the game as a URI string in "bootPath"; the PICO-8 wrapper takes it as data.
     * The received URI is forwarded first. If the grant can't be passed on, the shim serves the
     * file itself through FileShareProvider.
     */
    private static void startUriPlayer(Activity activity, GameRequest game, String pkg, String cls,
                                       boolean duckstation) throws LaunchError {
        if (!isInstalled(activity.getPackageManager(), pkg)) {
            throw new LaunchError((duckstation ? "DuckStation" : "The PICO-8 wrapper") + " isn't installed.");
        }
        Uri first = game.uri != null ? game.uri
                : (game.path != null ? FileShareProvider.uriFor(game.path) : null);
        if (first == null) throw new LaunchError("No game file was received.");
        try {
            launch(activity, uriIntent(pkg, cls, first, duckstation), pkg);
        } catch (SecurityException e) {
            if (game.uri == null || game.path == null) {
                throw new LaunchError("Android blocked passing the game on: " + e.getMessage());
            }
            launch(activity, uriIntent(pkg, cls, FileShareProvider.uriFor(game.path), duckstation), pkg);
        }
    }

    private static Intent uriIntent(String pkg, String cls, Uri u, boolean duckstation) {
        Intent i = new Intent();
        i.setComponent(new ComponentName(pkg, cls));
        if (duckstation) {
            i.putExtra("bootPath", u.toString());
            i.putExtra("resumeState", false);
            i.addFlags(flags);
        } else {
            i.setData(u);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        // A grant only travels with data or ClipData, not with a string extra.
        i.setClipData(ClipData.newRawUri("game", u));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return i;
    }

    private static void launch(Activity activity, Intent i, String pkg) throws LaunchError {
        try {
            activity.startActivity(i);
        } catch (android.content.ActivityNotFoundException e) {
            throw new LaunchError("Couldn't open " + pkg + ". Is it installed and up to date?");
        }
    }
}
