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

    private static String held;

    private Cocoon() { }

    /** The Home launcher's package, ignoring ourselves and Android's fallback resolver. */
    static String launcherPackage(Context c) {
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
                i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            }
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Diag.log("welcome: released " + pkg);
        } catch (Exception e) {
            Diag.log("welcome: couldn't start " + pkg + ": " + e);
        }
    }
}
