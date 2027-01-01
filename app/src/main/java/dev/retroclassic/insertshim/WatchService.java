package dev.retroclassic.insertshim;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Background watcher. Cocoon launches RetroArch directly (so its game tracking, Home "back to
 * game" and playtime all work), and this service plays the insert animation over each fresh
 * start. It reads Android's log with root and reacts to "Start proc <pid>:<emulator>", which
 * appears before the emulator draws anything. Returning to a running game starts no new
 * process, so it gets no animation.
 *
 * It's an accessibility service only so that it stays running and can draw an overlay;
 * it reads no screen content.
 */
public class WatchService extends AccessibilityService {
    static volatile boolean running;

    // System log: "Start proc 5678:com.retroarch.aarch64/u0a115 for next-top-activity {...}"
    private static final Pattern START_PROC =
            Pattern.compile("Start proc (\\d+):([A-Za-z0-9_.]+)(:[^/\\s]+)?/");
    // Events log: "am_proc_start( 1234): [0,5678,10115,com.retroarch.aarch64,next-top-activity,{...}]"
    private static final Pattern AM_PROC_START =
            Pattern.compile("am_proc_start.*?\\[\\d+,(\\d+),\\d+,([A-Za-z0-9_.]+)(:[^,]+)?,");
    // Earliest signal, before the process exists or its start screen is drawn:
    // "START u0 {flg=... cmp=com.retroarch.aarch64/com.retroarch...RetroActivityFuture (has extras)} ..."
    private static final Pattern START_ACTIVITY =
            Pattern.compile("START u\\d+ \\{[^}]*cmp=([A-Za-z0-9_.]+)/");
    // Ends of an emulator process.
    private static final Pattern AM_PROC_DIED =
            Pattern.compile("am_proc_died.*?\\[\\d+,(\\d+),([A-Za-z0-9_.]+)[,\\]]");
    private static final Pattern KILLING =
            Pattern.compile("Killing (\\d+):([A-Za-z0-9_.]+)/");
    private static final Pattern FORCE_STOP =
            Pattern.compile("Force stopping ([A-Za-z0-9_.]+) ");

    private int lastPid = -1;
    private final RootShell shell = new RootShell();
    private int rawLogged = 0;
    /** Emulator packages with a live process, kept up to date from the log (log thread only). */
    private final java.util.Set<String> alive = new java.util.HashSet<>();

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean stopping;
    private volatile Process logcat;
    private LaunchCover current;
    private RomWatch romWatch;
    private BroadcastReceiver screenReceiver;
    private long lastBootShow;
    private boolean waitingForUnlock;
    /** Set on a real boot: we're waiting for the launcher to appear so its film can play first. */
    private boolean awaitingFilm;
    private boolean filmScheduled;
    private long filmStart;
    /** When the audio first went quiet, or 0 while it's playing. */
    private long quietSince;

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        running = true;
        stopping = false;
        Diag.init(this);
        ShimConfig.load(this);
        Diag.log("watcher started");
        // If the device just booted, wait for the launcher to come up and play its film first.
        main.postDelayed(this::armBootMessage, 5_000);
        // Debug option: also show it each time the screen wakes. The lock screen sits on top of
        // everything, so if it's up we hold the message back until the swipe (USER_PRESENT).
        screenReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                final boolean unlocked = Intent.ACTION_USER_PRESENT.equals(i.getAction());
                main.post(() -> { if (unlocked) onUnlocked(); else maybeShowOnWake(); });
            }
        };
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_USER_PRESENT);
            registerReceiver(screenReceiver, f);
        } catch (Exception e) {
            Diag.log("screen receiver failed: " + e);
        }
        romWatch = new RomWatch();
        romWatch.start();
        Thread t = new Thread(() -> {
            noRoot = !hasRootNow();
            Diag.log(noRoot ? "mode: no root (game starts seen from window changes)" : "mode: root (system log)");
            if (!noRoot) logLoop();
        }, "InsertShimWatch");
        t.setDaemon(true);
        t.start();
    }

    /** True when the root shell answered (checked once at start). */
    private static boolean hasRootNow() {
        String out = Root.run("echo ROOT_OK", 8000);
        return out != null && out.contains("ROOT_OK");
    }

    // ------------------------------------------------------------------ no-root mode

    /** Set when root isn't available: game starts come from accessibility window events. */
    static volatile boolean noRoot;
    /** Uptime of the last ROM open we animated, so one launch gives one animation. */
    private long lastAnimatedOpen;
    private long lastEventAt;

    /**
     * Without root we can't read the system log or ask whether the emulator is running. A fresh
     * game launch always opens a ROM file (Cocoon touches it, then the emulator reads it); going
     * back to a running game doesn't. So: an emulator window appears + a ROM was opened within
     * the last few seconds that we haven't animated yet = a new game.
     */
    private void onEmulatorWindow(String pkg) {
        long now = SystemClock.uptimeMillis();
        if (now - lastEventAt < 400) return; // several window events per launch
        lastEventAt = now;
        long since = Math.max(lastAnimatedOpen, now - 8000);
        String rom = romWatch != null ? romWatch.romAfter(since) : null;
        if (rom != null) {
            startNoRoot(pkg, now);
            return;
        }
        // The emulator may read the ROM a moment after its window shows.
        main.postDelayed(() -> {
            String late = romWatch != null ? romWatch.romAfter(Math.max(lastAnimatedOpen, now - 8000)) : null;
            if (late != null) startNoRoot(pkg, now);
            else Diag.log("emulator window, no new ROM opened: treated as a resume");
        }, 1200);
    }

    private long lastStartAt = -100_000;

    private void startNoRoot(String pkg, long t0) {
        lastAnimatedOpen = romWatch.lastOpenTime();
        // One launch opens the ROM twice (frontend, then emulator) and fires several window
        // events: animate once per 10 s.
        if (t0 - lastStartAt < 10_000) return;
        lastStartAt = t0;
        Diag.log("no-root: new game in " + pkg);
        if (Session.launchedWithin(this, 6000)) return;
        if (current != null) current.end();
        current = new LaunchCover(this, romWatch, pkg, 0, t0);
        current.start();
    }

    private void logLoop() {
        while (!stopping) {
            seedAlive();
            Process p = null;
            try {
                p = Root.start("exec logcat -b main,system,events -v brief -T 1 -s "
                        + "ActivityTaskManager:I ActivityManager:I am_proc_start:I am_proc_died:I");
                logcat = p;
                Diag.log("log reader started");
                BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
                in.readLine(); // -T 1 replays one old line: ignore it
                String line;
                while (!stopping && (line = in.readLine()) != null) handle(line);
            } catch (Exception e) {
                Diag.log("log reader failed: " + e);
            } finally {
                if (p != null) p.destroy();
            }
            if (!stopping) SystemClock.sleep(3000);
        }
    }

    /** Which emulators are running right now (once, when the log reader starts). */
    private void seedAlive() {
        alive.clear();
        StringBuilder script = new StringBuilder();
        for (String p : Launcher.RETROARCH_PACKAGES) script.append("pidof ").append(p).append(" >/dev/null && echo ").append(p).append('\n');
        script.append("pidof ").append(Launcher.DUCKSTATION_PACKAGE).append(" >/dev/null && echo ").append(Launcher.DUCKSTATION_PACKAGE).append('\n');
        String out = Root.run(script.toString(), 4000);
        if (out == null) return;
        for (String l : out.split("\n")) if (isEmulator(l.trim())) alive.add(l.trim());
        Diag.log("running emulators: " + (alive.isEmpty() ? "none" : alive.toString()));
    }

    private void handle(String line) {
        Matcher m;

        // Diagnostics: keep a few raw system lines about emulators, to check their wording.
        if (rawLogged < 60 && (line.contains("retroarch") || line.contains("duckstation"))) {
            rawLogged++;
            Diag.log("raw: " + (line.length() > 170 ? line.substring(0, 170) : line));
        }

        if (line.contains("START u")) {
            m = START_ACTIVITY.matcher(line);
            if (!m.find()) return;
            String pkg = m.group(1);
            if (!isEmulator(pkg)) return;
            // Ask directly whether it's running (the log doesn't always say when it closed).
            Boolean running = shell.isRunning(pkg);
            if (running == null) running = alive.contains(pkg);
            if (running) {
                alive.add(pkg);
                return; // already running: a resume, no cover
            }
            alive.remove(pkg);
            long t0 = SystemClock.uptimeMillis();
            Diag.log("emulator requested (not running): " + pkg + ", cover up early");
            main.post(() -> {
                if (Session.launchedWithin(this, 6000)) return; // old player setup animates itself
                if (current != null) current.end();
                current = new LaunchCover(this, romWatch, pkg, -1, t0);
                current.start();
            });
            return;
        }

        if (line.contains("am_proc_died") || line.contains("Killing ") || line.contains("Force stopping ")) {
            m = line.contains("am_proc_died") ? AM_PROC_DIED.matcher(line)
                    : line.contains("Killing ") ? KILLING.matcher(line) : FORCE_STOP.matcher(line);
            if (!m.find()) return;
            String pkg = line.contains("Force stopping ") ? m.group(1) : m.group(2);
            if (isEmulator(pkg) && alive.remove(pkg)) Diag.log("emulator closed: " + pkg);
            return;
        }

        if (line.contains("Start proc")) m = START_PROC.matcher(line);
        else if (line.contains("am_proc_start")) m = AM_PROC_START.matcher(line);
        else return;
        if (!m.find() || m.group(3) != null) return; // ignore sub-processes like ":service"
        String pkg = m.group(2);
        if (!isEmulator(pkg)) return;
        int pid;
        try {
            pid = Integer.parseInt(m.group(1));
        } catch (NumberFormatException e) {
            return;
        }
        if (pid == lastPid) return; // both logs report the same start
        lastPid = pid;
        alive.add(pkg);
        Diag.log("emulator start: " + pkg + " pid " + pid);
        long t0 = SystemClock.uptimeMillis();
        main.post(() -> {
            // The old "custom player" setup already played the animation for this launch.
            if (Session.launchedWithin(this, 6000)) {
                Diag.log("skipped: old player setup already animated this launch");
                return;
            }
            // The early cover for this launch is already up: give it the process.
            if (current != null && current.waitingFor(pkg)) {
                current.attachPid(pid);
                return;
            }
            if (current != null) current.end();
            current = new LaunchCover(this, romWatch, pkg, pid, t0);
            current.start();
        });
    }

    static boolean isEmulator(String pkg) {
        for (String p : Launcher.RETROARCH_PACKAGES) if (p.equals(pkg)) return true;
        return Launcher.DUCKSTATION_PACKAGE.equals(pkg);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence p = event.getPackageName();
        if (p == null) return;
        String pkg = p.toString();
        // The launcher coming to the front on a fresh boot means its film is starting now.
        if (awaitingFilm) onLauncherWindow(pkg);
        // Emulator detection is the no-root path's job; with root, logcat handles it.
        if (!noRoot) return;
        if (!isEmulator(pkg)) return;
        onEmulatorWindow(pkg);
    }

    /**
     * On a fresh boot, don't show anything yet — wait for the launcher's window, then let its
     * intro film run to the end before the welcome appears. The owner asked for the film to
     * finish first rather than be stopped and replayed.
     */
    private void armBootMessage() {
        if (!ShimConfig.bootPending(this)) return;
        ShimConfig.setBootPending(this, false);
        if (!ShimConfig.bootEnabled(this) || ShimConfig.welcomeSeen(this)) return;  // once only
        awaitingFilm = true;
        Diag.log("welcome: booted, waiting for the launcher's film");
        // Safety net: if the launcher never shows up (not installed, or we can't see it), don't
        // swallow the welcome run — show it anyway rather than never.
        main.postDelayed(() -> {
            if (!awaitingFilm) return;
            Diag.log("welcome: no launcher window seen in 45s, showing anyway");
            awaitingFilm = false;
            showAfterFilm();
        }, 45_000);
    }

    /**
     * The launcher's window appeared, so its film is starting. Rather than guess a length, listen:
     * Cocoon's splash has sound, so we wait for the audio to stop.
     *
     * A fixed wait can't be right. Cocoon's splash is a 7s intro, then a ~13s loop that repeats
     * FOR AS LONG AS THE LIBRARY TAKES TO LOAD, then a 1s ending — so its real length moves with
     * library size and how warm the cache is. Watching the audio tracks whatever it actually does.
     * The setting is now a ceiling rather than the answer, so this can never hang.
     */
    private void onLauncherWindow(String pkg) {
        if (filmScheduled) return;
        String launcher = Cocoon.launcherPackage(this);
        if (launcher == null || !launcher.equals(pkg)) return;
        filmScheduled = true;
        awaitingFilm = false;
        filmStart = SystemClock.elapsedRealtime();
        quietSince = 0;
        Diag.log("welcome: launcher " + pkg + " is up, listening for the film's audio to finish"
                + " (giving up after " + ShimConfig.filmSeconds(this) + "s)");
        main.postDelayed(this::pollFilm, 1000);
    }

    /**
     * Cocoon's splash, measured exactly from the 3.13 APK's own resources (ffprobe):
     *   oF.mp4  intro    7.067s   1920x1080, AAC
     *   hr.mp4  loop    12.967s   repeats for as long as the library takes to load
     *   Kk.mp4  ending   0.950s
     * So the film is 7.067 + (n x 12.967) + 0.950 — it only ever ends at one of those points:
     *   8.017s (no loop pass), 20.983s, 33.950s, 46.917s, 59.883s ...
     * All three carry audio, which is why listening for silence is a sound way to find the end.
     */
    private static final double INTRO_S = 7.067, LOOP_S = 12.967, END_S = 0.950;

    /** Never show before the shortest the film can possibly be (8.017s), whatever the audio says. */
    private static final long MIN_FILM_MS = 8100;
    /** The audio must be quiet this long before we call the film finished. */
    private static final long QUIET_MS = 1500;

    /**
     * The give-up point, snapped DOWN to a moment the film could actually end. If the audio never
     * goes quiet (muted splash, background music left on) we can't hear the end — but we do know
     * when the film started, so cut where a loop pass finishes rather than part-way through one.
     */
    private long filmCeilingMs() {
        final double cap = ShimConfig.filmSeconds(this);
        final double base = INTRO_S + END_S;          // the film with no loop pass at all
        if (cap <= base) return (long) (base * 1000);
        final int passes = (int) ((cap - base) / LOOP_S);
        return (long) ((base + passes * LOOP_S) * 1000);
    }

    private void pollFilm() {
        if (!running) return;
        final long now = SystemClock.elapsedRealtime();
        final long elapsed = now - filmStart;
        final long cap = filmCeilingMs();

        boolean playing = false;
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            playing = am != null && am.isMusicActive();
        } catch (Exception ignored) {
            // No read on the audio: fall back to the ceiling, below.
        }
        if (playing) quietSince = 0;
        else if (quietSince == 0) quietSince = now;

        if (elapsed >= cap) {
            Diag.log("welcome: audio never went quiet; cutting at the " + (cap / 1000f)
                    + "s loop boundary (film plays " + ShimConfig.filmSeconds(this) + "s at most)");
            showAfterFilm();
            return;
        }
        if (elapsed >= MIN_FILM_MS && quietSince != 0 && now - quietSince >= QUIET_MS) {
            // Report where the film actually ended, against the boundaries above — so a bad
            // reading (ending mid-loop) is obvious in the log rather than invisible.
            double ended = (quietSince - filmStart) / 1000.0;
            double off = (ended - INTRO_S - END_S) / LOOP_S;
            Diag.log(String.format(java.util.Locale.US,
                    "welcome: film's audio stopped at %.1fs (%.2f loop passes), showing now", ended, off));
            showAfterFilm();
            return;
        }
        main.postDelayed(this::pollFilm, 500);
    }

    private void showAfterFilm() {
        if (ShimConfig.welcomeSeen(this)) return;
        if (locked()) { waitingForUnlock = true; return; }   // wait for the swipe
        showBootMessage("boot");
    }

    /** Debug option: show the boot message when the screen wakes (power button). */
    private void maybeShowOnWake() {
        if (!ShimConfig.bootOnWake(this) || !ShimConfig.bootEnabled(this)) return;
        if (locked()) { waitingForUnlock = true; return; }   // the lock screen would cover it
        showBootMessage("wake");
    }

    /** The lock screen has just been dismissed. */
    private void onUnlocked() {
        boolean held = waitingForUnlock;
        waitingForUnlock = false;
        if (ShimConfig.bootEnabled(this) && (held || ShimConfig.bootOnWake(this))) {
            showBootMessage("unlock");
            return;
        }
        main.postDelayed(this::nagTailscale, 2500);   // give Wi-Fi a moment to come back
    }

    /**
     * The private-network step is the one that matters, so until it's done the page comes back
     * every time the console wakes with Wi-Fi. Only the owner's settings can call it off.
     */
    private void nagTailscale() {
        if (!ShimConfig.tailscaleRequired(this)) return;
        if (Tailscale.isUp()) {                       // joined: stop asking, and let the invite go
            ShimConfig.setTailscaleDone(this, true);
            Invite.maybeSend(this);
            return;
        }
        if (ShimConfig.tailscaleDone(this)) return;
        if (!Tailscale.onWifi(this)) return;           // no point asking with no connection
        long now = SystemClock.uptimeMillis();
        if (now - lastBootShow < 4000) return;
        lastBootShow = now;
        try {
            startActivity(new Intent(this, WelcomeActivity.class)
                    .putExtra(WelcomeActivity.EXTRA_ONLY, "tailscale")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Diag.log("private network: asked again on wake");
        } catch (Exception e) {
            Diag.log("private network prompt failed: " + e);
        }
    }

    private boolean locked() {
        try {
            android.app.KeyguardManager km =
                    (android.app.KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isKeyguardLocked();
        } catch (Exception e) {
            return false;
        }
    }

    private void showBootMessage(String why) {
        long now = SystemClock.uptimeMillis();
        if (now - lastBootShow < 4000) return;   // don't stack up
        lastBootShow = now;
        try {
            startActivity(new Intent(this, WelcomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Diag.log("boot message shown (" + why + ")");
        } catch (Exception e) {
            Diag.log("boot message failed: " + e);
        }
    }

    @Override public void onInterrupt() { }

    private void shutdown() {
        running = false;
        stopping = true;
        Process p = logcat;
        if (p != null) p.destroy();
        if (romWatch != null) romWatch.stop();
        if (screenReceiver != null) {
            try { unregisterReceiver(screenReceiver); } catch (Exception ignored) { }
            screenReceiver = null;
        }
        shell.close();
        main.post(() -> {
            if (current != null) current.end();
            current = null;
        });
    }

    @Override public boolean onUnbind(Intent intent) {
        shutdown();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        shutdown();
        super.onDestroy();
    }
}
