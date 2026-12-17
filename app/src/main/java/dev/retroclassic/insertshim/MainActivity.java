package dev.retroclassic.insertshim;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Setup and status. The watcher (WatchService) plays the animation whenever RetroArch starts a
 * game, so Cocoon launches RetroArch directly. If a game is sent here (the older "custom player"
 * setup), it's still forwarded to InsertActivity.
 */
public class MainActivity extends Activity {
    private TextView status;
    private TextView log;

    private static final String[][] PREVIEWS = {
            {"nes", "NES"}, {"snes", "SNES"}, {"gb", "Game Boy"}, {"gbc", "Game Boy Color"},
            {"gba", "Game Boy Advance"}, {"genesis", "Genesis"}, {"neogeo", "Neo Geo"},
            {"n64", "N64"}, {"nds", "DS"}, {"psx", "PlayStation"}, {"dreamcast", "Dreamcast"},
            {"pico8", "PICO-8"},
    };

    private String serviceId() {
        return getPackageName() + "/" + WatchService.class.getName();
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Older setup: Cocoon's custom player sends the game here.
        if (GameRequest.from(this, getIntent()).hasGame()) {
            Intent forward = new Intent(getIntent());
            forward.setClass(this, InsertActivity.class);
            forward.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivity(forward);
            } catch (SecurityException e) {
                forward.removeFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(forward);
            }
            finish();
            overridePendingTransition(0, 0);
            return;
        }

        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, pad, pad, pad);
        col.setBackgroundColor(0xFF15161E);

        TextView heading = new TextView(this);
        heading.setText("Insert Shim");
        heading.setTextColor(Color.WHITE);
        heading.setTextSize(24);
        col.addView(heading);

        status = new TextView(this);
        status.setTextColor(0xFFCCCCD6);
        status.setTextSize(15);
        status.setPadding(0, pad / 2, 0, pad / 2);
        col.addView(status);

        Button on = new Button(this);
        on.setText("Turn on (uses root)");
        on.setOnClickListener(v -> runSetup(true));
        col.addView(on);

        Button off = new Button(this);
        off.setText("Turn off");
        off.setOnClickListener(v -> runSetup(false));
        col.addView(off);

        TextView logHeading = new TextView(this);
        logHeading.setText("Detection log (newest at the bottom)");
        logHeading.setTextColor(Color.WHITE);
        logHeading.setTextSize(18);
        logHeading.setPadding(0, pad, 0, pad / 3);
        col.addView(logHeading);

        log = new TextView(this);
        log.setTextColor(0xFFB8E0B8);
        log.setTextSize(11);
        log.setTypeface(android.graphics.Typeface.MONOSPACE);
        col.addView(log);

        Button refresh = new Button(this);
        refresh.setText("Refresh log");
        refresh.setOnClickListener(v -> refreshStatus());
        col.addView(refresh);

        TextView previewHeading = new TextView(this);
        previewHeading.setText("Preview the animation");
        previewHeading.setTextColor(Color.WHITE);
        previewHeading.setTextSize(18);
        previewHeading.setPadding(0, pad, 0, pad / 3);
        col.addView(previewHeading);

        for (String[] p : PREVIEWS) {
            Button b = new Button(this);
            b.setText(p[1]);
            b.setGravity(Gravity.CENTER);
            b.setOnClickListener(v -> {
                Intent i = new Intent(this, InsertActivity.class);
                i.putExtra(GameRequest.EXTRA_PREVIEW, true);
                i.putExtra(GameRequest.EXTRA_PLATFORM, p[0]);
                i.putExtra(GameRequest.EXTRA_TITLE, "Sample " + p[1] + " Game");
                startActivity(i);
            });
            col.addView(b);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF15161E);
        scroll.addView(col);
        setContentView(scroll);
        on.requestFocus();
    }

    /** Turns the watcher on or off with root: file access plus the accessibility service. */
    private void runSetup(boolean enable) {
        String pkg = getPackageName();
        String svc = serviceId();
        String script = enable
                ? "appops set " + pkg + " MANAGE_EXTERNAL_STORAGE allow\n"
                + "SVC='" + svc + "'\n"
                + "cur=$(settings get secure enabled_accessibility_services)\n"
                + "case \"$cur\" in\n"
                + "  *\"$SVC\"*) ;;\n"
                + "  ''|null) settings put secure enabled_accessibility_services \"$SVC\" ;;\n"
                + "  *) settings put secure enabled_accessibility_services \"$cur:$SVC\" ;;\n"
                + "esac\n"
                + "settings put secure accessibility_enabled 1\n"
                + "echo DONE"
                : "SVC='" + svc + "'\n"
                + "cur=$(settings get secure enabled_accessibility_services)\n"
                + "new=$(echo \"$cur\" | tr ':' '\\n' | grep -v -x -F \"$SVC\" | paste -s -d: -)\n"
                + "settings put secure enabled_accessibility_services \"$new\"\n"
                + "echo DONE";
        new Thread(() -> {
            String out = Root.run(script, 15000);
            boolean ok = out != null && out.contains("DONE");
            runOnUiThread(() -> {
                Toast.makeText(this, ok
                        ? (enable ? "Insert Shim is on. Launch a game from Cocoon." : "Insert Shim is off.")
                        : "Root wasn't granted. Allow Insert Shim in Magisk, then try again.",
                        Toast.LENGTH_LONG).show();
                status.postDelayed(this::refreshStatus, 800);
            });
        }).start();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private void refreshStatus() {
        if (status == null) return;
        PackageManager pm = getPackageManager();
        String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        boolean on = enabled != null && enabled.contains(serviceId());
        String ra = Launcher.installedRetroArch(pm);
        StringBuilder s = new StringBuilder();
        s.append("Insert Shim: ").append(on ? (WatchService.running ? "ON, watching for games" : "on (starting…)") : "OFF").append('\n');
        s.append("All files access: ").append(Environment.isExternalStorageManager() ? "granted" : "not granted").append('\n');
        s.append("RetroArch: ").append(ra != null ? ra : "not found").append('\n');
        s.append("DuckStation: ").append(Launcher.isInstalled(pm, Launcher.DUCKSTATION_PACKAGE) ? "installed" : "not found").append('\n');
        s.append("\nSetup: in Cocoon, set each system's Default player back to RetroArch "
                + "(for example RetroArch · Snes9x for SNES). Insert Shim plays the animation by itself "
                + "whenever RetroArch starts a game. Returning to a running game skips it.");
        status.setText(s);
        if (log != null) log.setText(Diag.tail(this, 30));
    }
}
