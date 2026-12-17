package dev.retroclassic.insertshim;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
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

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        running = true;
        stopping = false;
        Diag.init(this);
        Diag.log("watcher started");
        romWatch = new RomWatch();
        romWatch.start();
        Thread t = new Thread(this::logLoop, "InsertShimWatch");
        t.setDaemon(true);
        t.start();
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

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override public void onInterrupt() { }

    private void shutdown() {
        running = false;
        stopping = true;
        Process p = logcat;
        if (p != null) p.destroy();
        if (romWatch != null) romWatch.stop();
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
