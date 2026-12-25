package dev.retroclassic.insertshim;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;

/**
 * One launch: a black cover goes up the moment the emulator starts (before its white start screen),
 * the game is identified, the cartridge animation plays on top while the emulator loads underneath,
 * then everything fades into the game.
 */
final class LaunchCover implements InsertView.Listener {
    private static final long FADE_MS = 320;
    private static final long MAX_LIFE_MS = 12000;
    private static final long PID_WAIT_MS = 2500;

    private final Context context;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final String pkg;
    private int pid; // -1 until the process has started (early cover)
    private final long t0;

    private View cover;
    private InsertView anim;
    private InsertSounds sounds;
    private String platform;
    private boolean ended, fading;

    private final RomWatch romWatch;

    LaunchCover(Context context, RomWatch romWatch, String pkg, int pid, long t0) {
        this.context = context;
        this.romWatch = romWatch;
        this.wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        this.pkg = pkg;
        this.pid = pid;
        this.t0 = t0;
    }

    private WindowManager.LayoutParams params() {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        return lp;
    }

    /** Main thread. */
    void start() {
        if (wm == null) return;
        cover = new View(context);
        cover.setBackgroundColor(Color.BLACK);
        try {
            wm.addView(cover, params());
        } catch (RuntimeException e) {
            cover = null;
            return;
        }
        main.postDelayed(this::end, MAX_LIFE_MS);
        if (pid >= 0) {
            identify(); // pid 0: no-root mode, identify from the ROM opened (no process id)
        } else {
            // Early cover: if no process start follows, it was a resume after all.
            main.postDelayed(() -> {
                if (this.pid < 0 && !ended) {
                    Diag.log("no process start followed: lifting the early cover");
                    fadeOut(0);
                }
            }, PID_WAIT_MS);
        }
    }

    boolean waitingFor(String pkg) {
        return !ended && pid < 0 && this.pkg.equals(pkg);
    }

    /** Main thread: the process for an early cover has started. */
    void attachPid(int pid) {
        if (ended || this.pid > 0) return;
        this.pid = pid;
        identify();
    }

    private void identify() {
        Thread t = new Thread(() -> {
            Identify.Result r = Identify.run(romWatch, pid, t0);
            String plat = ShimLogic.inferPlatform(r.rom);
            if (plat == null) plat = ShimLogic.platformForCore(r.core);
            if (plat == null && Launcher.DUCKSTATION_PACKAGE.equals(pkg) && r.rom != null) plat = "psx";
            ArtFinder.Art art = r.rom != null ? ArtFinder.find(r.rom, null, 250) : new ArtFinder.Art();
            String title = r.rom != null ? ShimLogic.titleFromPath(r.rom) : "";
            boolean isGame = r.rom != null || r.core != null;
            final String p = plat;
            main.post(() -> show(isGame, p, title, art));
            if (isGame && r.rom == null) fillLabelFromHistory();
        }, "Identify");
        t.setDaemon(true);
        t.start();
    }

    /** Background thread: RetroArch's History playlist names the game once it has loaded. */
    private void fillLabelFromHistory() {
        long wallT0 = System.currentTimeMillis() - (SystemClock.uptimeMillis() - t0);
        String rom = History.waitForEntry(wallT0, 4000);
        Diag.log("history: " + (rom != null ? rom : "nothing new") + " at " + (SystemClock.uptimeMillis() - t0) + " ms");
        if (rom == null) return;
        ArtFinder.Art art = ArtFinder.find(rom, null, 250);
        String title = ShimLogic.titleFromPath(rom);
        main.post(() -> {
            if (!ended && anim != null) {
                anim.setLabel(title, art.picture, art.logo);
                anim.setLogoArt(art.logoArt);
            }
        });
    }

    private void show(boolean isGame, String plat, String title, ArtFinder.Art art) {
        if (ended) return;
        if (!isGame) {
            // The emulator was opened on its own (no game): just lift the cover.
            fadeOut(120);
            return;
        }
        platform = plat;
        Diag.log("animation: system " + plat + ", title '" + title + "', art " + (art.picture != null ? "yes" : "no")
                + (art.logo != null ? " + logo" : "") + (art.logoArt != null ? ", logo art " + art.logoPath : ", no logo art")
                + ", " + (SystemClock.uptimeMillis() - t0) + " ms after start");
        sounds = new InsertSounds();
        anim = new InsertView(context, ShimLogic.styleFor(plat), title, art.picture, art.logo, this);
        anim.setLogoArt(art.logoArt);
        anim.setHoldAfterInsert(true);
        try {
            wm.addView(anim, params());
        } catch (RuntimeException e) {
            anim = null;
            fadeOut(0);
            return;
        }
        anim.begin();
    }

    @Override public void onLand() {
        if (!ended && sounds != null) sounds.playTick();
    }

    @Override public void onInsert() {
        if (ended) return;
        if (sounds != null) sounds.playClunk();
        long now = SystemClock.uptimeMillis();
        long readyAt = t0 + loadMs(platform);
        long fadeAt = Math.max(now + 600, readyAt);
        main.postDelayed(() -> fadeOut(0), fadeAt - now);
    }

    @Override public void onFinished() { }

    /** Rough time from process start until the game is on screen. */
    private static long loadMs(String platform) {
        if (platform == null) return 3000;
        switch (platform) {
            case "psx": case "n64": case "nds": case "dreamcast": return 4200;
            default: return 3200;
        }
    }

    private void fadeOut(long delay) {
        if (ended || fading) return;
        fading = true;
        main.postDelayed(() -> {
            if (ended) return;
            View top = anim != null ? anim : cover;
            if (anim != null && cover != null) removeView(cover); // anim covers the screen fully
            if (top == null) {
                end();
                return;
            }
            top.animate().alpha(0f).setDuration(FADE_MS).withEndAction(this::end).start();
        }, delay);
    }

    /** Removes everything now. Safe to call more than once. */
    void end() {
        if (ended) return;
        ended = true;
        main.removeCallbacksAndMessages(null);
        removeView(anim);
        removeView(cover);
        anim = null;
        cover = null;
        if (sounds != null) {
            final InsertSounds s = sounds;
            sounds = null;
            new Handler(Looper.getMainLooper()).postDelayed(s::release, 600); // let the clunk finish
        }
    }

    private void removeView(View v) {
        if (v == null) return;
        try {
            wm.removeView(v);
        } catch (RuntimeException ignored) {
            // already gone
        }
    }
}
