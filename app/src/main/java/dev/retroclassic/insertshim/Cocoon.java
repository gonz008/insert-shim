package dev.retroclassic.insertshim;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

/**
 * The launcher (Cocoon on these units) plays an intro film when it starts. On a first boot that
 * film was running underneath the welcome pages, so it was over before anyone looked at it.
 *
 * So while the welcome runs we stop the launcher, and start it again at the end — then its film
 * plays to an audience. Needs root; without it we leave the launcher alone and the film plays
 * behind as before.
 */
final class Cocoon {

    /**
     * Cocoon's own package, known directly rather than guessed. "Ask Android for the current
     * default Home app" is only reliable once the owner has gone through the disambiguation
     * dialog and picked Cocoon with "Always" — on a unit where that never happened, the dynamic
     * lookup below can come back with whatever other Home-capable app is installed (the stock
     * Retroid launcher, on this device), and hold()/release() then stop and relaunch the wrong
     * package. Checking this known package first sidesteps that ambiguity entirely.
     */
    private static final String KNOWN_PACKAGE = "rip.moth.cocoonshell";

    private static final Object LOCK = new Object();
    private static String held;
    /** True from the moment hold() starts the force-stop until that root call returns. */
    private static boolean forceStopOngoing;
    /** Set when release() is called while forceStopOngoing is still true. */
    private static boolean pendingRelease;

    private Cocoon() { }

    private static boolean installed(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** The Home launcher's package: the known Cocoon package if it's on this device, else a guess. */
    static String launcherPackage(Context c) {
        if (installed(c, KNOWN_PACKAGE)) return KNOWN_PACKAGE;
        return guessLauncherPackage(c);
    }

    /**
     * Fallback for a device where Cocoon's package isn't present (a different launcher, or it
     * changes name someday): asks Android for the current default Home app, ignoring ourselves
     * and Android's own fallback resolver. This is the part that's ambiguous when no Home app was
     * ever confirmed as default with "Always" — see the note on KNOWN_PACKAGE above.
     */
    private static String guessLauncherPackage(Context c) {
        try {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            PackageManager pm = c.getPackageManager();
            ResolveInfo ri = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null) {
                String pkg = ri.activityInfo.packageName;
                if (pkg != null && !pkg.equals(c.getPackageName())
                        && !pkg.equals("android")
                        && !pkg.contains("fallback")) {
                    return pkg;
                }
            }
            for (ResolveInfo r : pm.queryIntentActivities(home, 0)) {
                String pkg = r.activityInfo.packageName;
                if (!pkg.equals(c.getPackageName()) && !pkg.equals("android")
                        && !pkg.contains("fallback")) {
                    return pkg;
                }
            }
        } catch (Exception e) {
            Diag.log("launcher lookup failed: " + e);
        }
        return null;
    }

    /**
     * Stop the launcher so its film waits for us. Quietly does nothing without root.
     *
     * The force-stop runs on a background thread so it never blocks the caller (the welcome
     * screen's UI thread). That used to be a race: if release() ran before this thread's
     * force-stop had actually completed, release() would start Cocoon fresh, and then the
     * delayed force-stop would land a moment later and kill the Cocoon we'd just started —
     * leaving whatever Home app is next in line (the stock launcher) on screen. Now release()
     * checks forceStopOngoing and, if this is still running, just marks pendingRelease and
     * returns; this method does the actual relaunch itself once the force-stop is confirmed done.
     */
    static void hold(Context c) {
        final boolean known = installed(c, KNOWN_PACKAGE);
        final String pkg = launcherPackage(c);
        if (pkg == null) { Diag.log("welcome: no launcher package found at all"); return; }
        final Context app = c.getApplicationContext();
        synchronized (LOCK) {
            held = pkg;
            forceStopOngoing = true;
            pendingRelease = false;
        }
        Diag.log("welcome: holding " + pkg + (known ? " (known Cocoon package)" : " (guessed \u2014 known package not installed)"));
        new Thread(() -> {
            String out = Root.run("am force-stop " + pkg + "\necho DONE", 4000);
            boolean ok = out != null && out.contains("DONE");
            Diag.log("welcome: held " + pkg + (ok ? "" : " (no root \u2014 force-stop did NOT run)"));
            boolean doIt;
            synchronized (LOCK) {
                forceStopOngoing = false;
                doIt = pendingRelease;
                pendingRelease = false;
            }
            if (doIt) {
                Diag.log("welcome: force-stop finished, running the deferred relaunch of " + pkg);
                doRelease(app, pkg);
            }
        }).start();
    }

    /** Start the launcher again, so it comes up fresh and plays its film. */
    static void release(Context c) {
        final String pkg;
        final boolean stillHolding;
        synchronized (LOCK) {
            pkg = held != null ? held : launcherPackage(c);
            held = null;
            stillHolding = forceStopOngoing;
            if (stillHolding) pendingRelease = true;
        }
        if (pkg == null) { Diag.log("welcome: release() found no launcher package"); return; }
        if (stillHolding) {
            Diag.log("welcome: release() called while force-stop of " + pkg
                    + " is still running \u2014 deferring the relaunch until it finishes");
            return;
        }
        doRelease(c.getApplicationContext(), pkg);
    }

    private static void doRelease(Context c, String pkg) {
        try {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
            Diag.log("welcome: release() target " + pkg + ", getLaunchIntentForPackage "
                    + (i == null ? "null \u2014 using pinned HOME intent" : "found its own launch intent"));
            if (i == null) {
                // Cocoon is a Home app, not necessarily a LAUNCHER one, so getLaunchIntentForPackage
                // can come back null for it. Ask for Home specifically, pinned to this one package
                // so Android can't hand it to some other installed Home app instead.
                i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(pkg);
            }
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Diag.log("welcome: released " + pkg);
        } catch (Exception e) {
            Diag.log("welcome: couldn't start " + pkg + ": " + e);
        }
    }
}
