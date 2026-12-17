package dev.retroclassic.insertshim;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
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
 * Opening the app from the launcher shows setup status and previews.
 * If Cocoon's custom player points at the app rather than the activity, a game sent here
 * is forwarded to InsertActivity unchanged.
 */
public class MainActivity extends Activity {
    private TextView status;
    private Boolean rootOk; // null until tested

    private static final String[][] PREVIEWS = {
            {"nes", "NES"}, {"snes", "SNES"}, {"gb", "Game Boy"}, {"gbc", "Game Boy Color"},
            {"gba", "Game Boy Advance"}, {"genesis", "Genesis"}, {"neogeo", "Neo Geo"},
            {"n64", "N64"}, {"nds", "DS"}, {"psx", "PlayStation"}, {"dreamcast", "Dreamcast"},
            {"pico8", "PICO-8"},
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        boolean fromLauncherOrCocoon = !GameRequest.from(this, getIntent()).hasGame();
        if (fromLauncherOrCocoon && savedInstanceState == null && Session.resumeRunning(this)) {
            // Cocoon's "back to game": a game is still running, so show it instead of this screen.
            finish();
            overridePendingTransition(0, 0);
            return;
        }

        if (!fromLauncherOrCocoon) {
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

        Button grant = new Button(this);
        grant.setText("Grant all files access");
        grant.setOnClickListener(v -> {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            try {
                startActivity(i);
            } catch (RuntimeException e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        });
        col.addView(grant);

        Button root = new Button(this);
        root.setText("Allow root (closes RetroArch between games)");
        root.setOnClickListener(v -> new Thread(() -> {
            boolean ok = AppCloser.run("id");
            // With root, also allow the black cover that hides RetroArch's white start screen.
            if (ok) AppCloser.run("appops set " + getPackageName() + " SYSTEM_ALERT_WINDOW allow");
            runOnUiThread(() -> {
                rootOk = ok;
                Toast.makeText(this, ok ? "Root allowed. RetroArch will be closed before each new game, and its white start screen covered."
                        : "Root wasn't granted. Allow Insert Shim in Magisk, then try again.", Toast.LENGTH_LONG).show();
                refreshStatus();
            });
        }).start());
        col.addView(root);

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
        grant.requestFocus();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private void refreshStatus() {
        if (status == null) return;
        PackageManager pm = getPackageManager();
        String ra = Launcher.installedRetroArch(pm);
        StringBuilder s = new StringBuilder();
        s.append("All files access: ").append(Environment.isExternalStorageManager() ? "granted" : "NOT granted (box art and DuckStation hand-off need it)").append('\n');
        s.append("RetroArch: ").append(ra != null ? ra : "not found").append('\n');
        s.append("DuckStation: ").append(Launcher.isInstalled(pm, Launcher.DUCKSTATION_PACKAGE) ? "installed" : "not found").append('\n');
        s.append("Root: ").append(rootOk == null ? "not tested yet" : (rootOk ? "allowed" : "not allowed")).append('\n');
        s.append("White-flash cover: ").append(Cover.allowed(this) ? "on" : "off (tap Allow root)").append('\n');
        s.append("PICO-8 wrapper: ").append(Launcher.isInstalled(pm, Launcher.PICO8_PACKAGE) ? "installed" : "not found").append('\n');
        s.append("\nIn Cocoon: Settings > Library & data > Platforms > Custom players, press Y, "
                + "pick the system and Insert Shim, and send the game as a path.");
        status.setText(s);
    }
}
