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
     * package — which is exactly the "stock launcher instead of Cocoon" bug seen on device.
     * Checking this known package first sidesteps that ambiguity entirely.
     */
    private static final String KNOWN_PACKAGE = "rip.moth.cocoonshell";

    private static String held;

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

    /** Stop the launcher so its film waits for us. Quietly does nothing without root. */
    static void hold(Context c) {
        final String pkg = launcherPackage(c);
        if (pkg == null) return;
        held = pkg;
        new Thread(() -> {
            String out = Root.run("am force-stop " + pkg + "\necho DONE", 4000);
            Diag.log("welcome: held " + pkg + (out != null && out.contains("DONE") ? "" : " (no root)"));
        }).start();
    }

    /** Start the launcher again, so it comes up fresh and plays its film. */
    static void release(Context c) {
        final String pkg = held != null ? held : launcherPackage(c);
        held = null;
        if (pkg == null) return;
        try {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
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
