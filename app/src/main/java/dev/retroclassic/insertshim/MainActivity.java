package dev.retroclassic.insertshim;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.Gravity;
import android.app.AlertDialog;
import android.net.Uri;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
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
    private EditText romsBox, mediaBox, aliasBox, emuBox;

    private static final String[][] PREVIEWS = {
            {"nes", "NES"}, {"snes", "SNES"}, {"gb", "Game Boy"}, {"gbc", "Game Boy Color"},
            {"gba", "Game Boy Advance"}, {"genesis", "Genesis"}, {"neogeo", "Neo Geo"},
            {"n64", "N64"}, {"nds", "DS"}, {"psx", "PlayStation"}, {"dreamcast", "Dreamcast"},
            {"pico8", "PICO-8"},
    };

    /** Set once we've sent the user to Accessibility, so we can check on the way back. */
    private boolean askedAccessibility;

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

        ShimConfig.load(this);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, pad, pad, pad);
        col.setBackgroundColor(0xFF15161E);

        TextView heading = new TextView(this);
        heading.setText("Insert Shim");
        heading.setTextColor(Color.WHITE);
        heading.setTextSize(24);
        // Hidden way in to the boot-message settings (the cheat code is the usual route).
        heading.setOnLongClickListener(v -> {
            startActivity(new Intent(this, BootSettingsActivity.class));
            return true;
        });
        col.addView(heading);

        status = new TextView(this);
        status.setTextColor(0xFFCCCCD6);
        status.setTextSize(15);
        status.setPadding(0, pad / 2, 0, pad / 2);
        col.addView(status);

        Button on = new Button(this);
        on.setText("Turn on");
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

        TextView setHeading = new TextView(this);
        setHeading.setText("Settings (your folders and systems)");
        setHeading.setTextColor(Color.WHITE);
        setHeading.setTextSize(18);
        setHeading.setPadding(0, pad, 0, pad / 3);
        col.addView(setHeading);
        romsBox = box(col, "ROM folders, one per line. The system comes from each game's folder name (gba, snes, …).",
                ShimConfig.foldersText(ShimConfig.romFolders));
        mediaBox = box(col, "Artwork folders, one per line (Cocoon: Cocoon Data/downloaded_media).",
                ShimConfig.foldersText(ShimConfig.mediaFolders));
        aliasBox = box(col, "Extra folder names, one per line as  folder name = system  (e.g.  Game Boy Advance = gba).",
                ShimConfig.mapText(ShimConfig.aliases));
        emuBox = box(col, "Emulator per system, only for the old custom-player setup (e.g.  gba = retroarch:mgba,  psx = duckstation).",
                ShimConfig.mapText(ShimConfig.emulators));
        LinearLayout setRow1 = new LinearLayout(this);
        setRow1.addView(small("Save settings", v -> saveSettings()));
        setRow1.addView(small("Detect folders again", v -> {
            String r = ShimConfig.detect(this);
            ShimConfig.save(this);
            romsBox.setText(ShimConfig.foldersText(ShimConfig.romFolders));
            mediaBox.setText(ShimConfig.foldersText(ShimConfig.mediaFolders));
            message("Folders detected", r + "\nTurn the watcher off and on to use them.");
        }));
        col.addView(setRow1);
        LinearLayout setRow2 = new LinearLayout(this);
        setRow2.addView(small("Export settings", v -> message("Export", ShimConfig.exportTo(this))));
        setRow2.addView(small("Import settings", v -> {
            String r = ShimConfig.importFrom(this);
            romsBox.setText(ShimConfig.foldersText(ShimConfig.romFolders));
            mediaBox.setText(ShimConfig.foldersText(ShimConfig.mediaFolders));
            aliasBox.setText(ShimConfig.mapText(ShimConfig.aliases));
            emuBox.setText(ShimConfig.mapText(ShimConfig.emulators));
            message("Import", r);
        }));
        col.addView(setRow2);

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
        if (ShimConfig.firstRun(this)) {
            message("Welcome to Insert Shim", "Found on this device:\n\n" + ShimConfig.detect(this)
                    + "\nCheck the Settings section (fix or add folders), then press Turn on. "
                    + "Then launch any game from Cocoon: the animation should play, and the detection "
                    + "log shows what was recognised.");
            ShimConfig.save(this);
            romsBox.setText(ShimConfig.foldersText(ShimConfig.romFolders));
            mediaBox.setText(ShimConfig.foldersText(ShimConfig.mediaFolders));
        }
    }

    private EditText box(LinearLayout col, String label, String value) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(0xFFCCCCD6);
        t.setTextSize(13);
        t.setPadding(0, 12, 0, 4);
        col.addView(t);
        EditText e = new EditText(this);
        e.setText(value);
        e.setTextColor(Color.WHITE);
        e.setTextSize(13);
        e.setTypeface(android.graphics.Typeface.MONOSPACE);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setMinLines(2);
        col.addView(e);
        return e;
    }

    private Button small(String text, android.view.View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(l);
        return b;
    }

    private void message(String title, String text) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton("OK", null).show();
    }

    private void saveSettings() {
        ShimConfig.romFolders = ShimConfig.parseFolders(romsBox.getText().toString());
        ShimConfig.mediaFolders = ShimConfig.parseFolders(mediaBox.getText().toString());
        java.util.Map<String, String> al = new java.util.LinkedHashMap<>(), em = new java.util.LinkedHashMap<>();
        String bad = ShimConfig.parseMap(aliasBox.getText().toString(), al, false)
                + ShimConfig.parseMap(emuBox.getText().toString(), em, true);
        ShimConfig.aliases = al;
        ShimConfig.emulators = em;
        StringBuilder missing = new StringBuilder();
        for (String f : ShimConfig.romFolders) if (!new java.io.File(f).isDirectory()) missing.append("  ").append(f).append('\n');
        for (String f : ShimConfig.mediaFolders) if (!new java.io.File(f).isDirectory()) missing.append("  ").append(f).append('\n');
        ShimConfig.save(this);
        String msg = "Saved. Turn the watcher off and on to use the new folders.";
        if (missing.length() > 0) msg += "\n\nThese folders don't exist (check the spelling):\n" + missing;
        if (!bad.isEmpty()) msg += "\n\nLines skipped:\n" + bad;
        message("Settings", msg);
    }

    /** No root: the user switches the service on in Android's Accessibility settings. */
    private void noRootSetup() {
        if (!Environment.isExternalStorageManager()) {
            Toast.makeText(this, "First allow All files access for Insert Shim, then press Turn on again.", Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
            return;
        }
        // Without root this is the permission that lets the shim draw over a game and start the
        // boot message from the background. Nothing works properly until it's on.
        if (!Settings.canDrawOverlays(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("Allow Display over other apps")
                    .setMessage("Insert Shim draws the animation and the boot message over "
                            + "whatever is on screen, so it needs \"Display over other apps\". "
                            + "It's off at the moment.\n\n"
                            + "Turn it on for Insert Shim, come back, then press Turn on again.")
                    .setPositiveButton("Open", (d, w) -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Exception e) {
                            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        askedAccessibility = true;
        new AlertDialog.Builder(this)
                .setTitle("Turn on without root")
                .setMessage(ACCESSIBILITY_STEPS
                        + "\n\nWithout root the cover goes up a moment later, so RetroArch's white start "
                        + "screen may flash briefly. Everything else works the same.")
                .setPositiveButton("Open settings", (d, w) -> openAccessibilitySettings())
                .setNeutralButton("Use a computer", (d, w) -> adbSetup())
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** The steps, written for what Android actually shows; also kept on the main screen while it's off. */
    static final String ACCESSIBILITY_STEPS =
            "1. Press Open settings and look for Insert Shim in the Accessibility list. Tap it, "
                    + "turn on the switch, tap Allow.\n\n"
                    + "2. Greyed out, saying \"Restricted setting\"? Go to Settings > Apps > "
                    + "Insert Shim, open the ⋮ menu at the top right, tap Allow restricted "
                    + "settings, then try step 1 again.\n\n"
                    + "3. No Insert Shim anywhere in that list? Some builds, this Retroid "
                    + "included, don't list installed apps there at all, so there is no switch "
                    + "to find and no amount of scrolling helps.\n\n"
                    + "Then the quickest fix by far is to root the device: one Magisk prompt, "
                    + "about five seconds, and you get the better mode as well (no white flash). "
                    + "Failing that, Use a computer sets the same thing over ADB, but it needs "
                    + "the platform-tools and USB debugging, and it has to be redone after a "
                    + "factory reset.\n\n"
                    + "Come back here afterwards — this screen will say ON.";

    private void openAccessibilitySettings() {
        openAccessibilitySettings("Turn on the switch at the top, then tap Allow.");
    }

    /** Opens the Insert Shim entry itself where Android allows it, not just the Accessibility list. */
    private void openAccessibilitySettings(String hint) {
        android.content.ComponentName svc =
                new android.content.ComponentName(this, WatchService.class);
        // Newer Android can open the one service's own page, where the switch is right at the top.
        // Only if Settings really handles it: otherwise it lands on some other page (on this
        // Retroid build it opened Accessibility shortcuts, which is not what we want).
        Intent details = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(Intent.EXTRA_COMPONENT_NAME, svc.flattenToString());
        if (getPackageManager().resolveActivity(details, 0) != null) {
            try {
                startActivity(details);
                Toast.makeText(this, hint, Toast.LENGTH_LONG).show();
                return;
            } catch (Exception ignored) {
            }
        }
        // Otherwise the plain list, with no extras at all: the highlight keys send some builds
        // to the wrong screen.
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            Toast.makeText(this, "Look for Insert Shim in the list. Not there? Use Enable with a computer.",
                    Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't open Accessibility settings.", Toast.LENGTH_LONG).show();
        }
    }

    /** The service's id, as `settings put secure` wants it. */
    private String adbCommands() {
        return "adb shell settings put secure enabled_accessibility_services "
                + serviceId() + "\n"
                + "adb shell settings put secure accessibility_enabled 1";
    }

    /**
     * Some builds (this Retroid among them) have no list of installed accessibility services at
     * all, so the switch simply isn't reachable. ADB sets the same value the switch would.
     */
    private void adbSetup() {
        new AlertDialog.Builder(this)
                .setTitle("Enable with a computer")
                .setMessage("Worth saying first: rooting is less work than this. One Magisk "
                        + "prompt against the setup below, and it gives the better mode too.\n\n"
                        + "If you'd rather not root: this device's Accessibility screen has no "
                        + "list of installed apps, so there's no switch to find. These two "
                        + "commands set exactly what that switch would:\n\n"
                        + adbCommands() + "\n\n"
                        + "You need: the Android platform-tools on a computer, and USB debugging "
                        + "on this device (Settings > System > Developer options; tap Build "
                        + "number seven times if that menu isn't there). Plug in and accept the "
                        + "Allow USB debugging prompt.\n\n"
                        + "The first command replaces any other accessibility service already "
                        + "on; on a fresh unit there usually isn't one. This has to be redone "
                        + "after a factory reset, and whoever ends up with the device can't "
                        + "switch the shim off and on again without a computer.")
                .setPositiveButton("Copy commands", (d, w) -> {
                    try {
                        android.content.ClipboardManager cb = (android.content.ClipboardManager)
                                getSystemService(CLIPBOARD_SERVICE);
                        cb.setPrimaryClip(android.content.ClipData.newPlainText("adb", adbCommands()));
                        Toast.makeText(this, "Copied.", Toast.LENGTH_SHORT).show();
                    } catch (Exception e) {
                        Toast.makeText(this, "Couldn't copy.", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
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
                if (!ok && enable) {
                    noRootSetup();
                    return;
                }
                if (!ok) {
                    openAccessibilitySettings("Turn the switch off to stop Insert Shim.");
                    return;
                }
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
        // Came back from Accessibility without switching it on: say so plainly and offer another go.
        if (askedAccessibility && !serviceEnabled()) {
            askedAccessibility = false;
            new AlertDialog.Builder(this)
                    .setTitle("Not on yet")
                    .setMessage("Insert Shim still isn't switched on in Accessibility.\n\n"
                            + ACCESSIBILITY_STEPS)
                    .setPositiveButton("Try again", (d, w) -> openAccessibilitySettings())
                    .setNeutralButton("Use a computer", (d, w) -> adbSetup())
                    .setNegativeButton("Later", null)
                    .show();
        } else if (askedAccessibility) {
            askedAccessibility = false;
            Toast.makeText(this, "Insert Shim is on.", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean serviceEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return enabled != null && enabled.contains(serviceId());
    }

    private void refreshStatus() {
        if (status == null) return;
        PackageManager pm = getPackageManager();
        boolean on = serviceEnabled();
        String ra = Launcher.installedRetroArch(pm);
        StringBuilder s = new StringBuilder();
        s.append("Insert Shim: ").append(on ? (WatchService.running ? "ON, watching for games" : "on (starting…)") : "OFF").append('\n');
        if (on && WatchService.running) s.append("Mode: ").append(WatchService.noRoot
                ? "no root (game starts seen from window changes)" : "root (fastest cover)").append('\n');
        s.append("ROM folders: ").append(ShimConfig.romFolders.size()).append(", artwork folders: ")
                .append(ShimConfig.mediaFolders.size()).append('\n');
        s.append("All files access: ").append(Environment.isExternalStorageManager() ? "granted" : "not granted").append('\n');
        s.append("Display over other apps: ").append(Settings.canDrawOverlays(this) ? "allowed" : "NOT allowed").append('\n');
        if (on) s.append("Cheat code: key filtering ")
                .append(WatchService.keyFilter ? "granted" : "NOT granted — turn the service off and on")
                .append(", keys seen: ").append(WatchService.keysSeen).append('\n');
        s.append("RetroArch: ").append(ra != null ? ra : "not found").append('\n');
        s.append("DuckStation: ").append(Launcher.isInstalled(pm, Launcher.DUCKSTATION_PACKAGE) ? "installed" : "not found").append('\n');
        if (!on) s.append("\nTo switch it on without root:\n").append(ACCESSIBILITY_STEPS).append('\n');
        s.append("\nSetup: in Cocoon, set each system's Default player back to RetroArch "
                + "(for example RetroArch · Snes9x for SNES). Insert Shim plays the animation by itself "
                + "whenever RetroArch starts a game. Returning to a running game skips it.");
        status.setText(s);
        if (log != null) log.setText(Diag.tail(this, 30));
    }
}
