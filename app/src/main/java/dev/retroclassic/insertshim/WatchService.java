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

    private int lastPid = -1;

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
            Process p = null;
            try {
                p = Root.start("exec logcat -b main,system,events -v brief -T 1 -s ActivityManager:I am_proc_start:I");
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

    private void handle(String line) {
        Matcher m;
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
        Diag.log("emulator start: " + pkg + " pid " + pid);
        long t0 = SystemClock.uptimeMillis();
        main.post(() -> {
            // The old "custom player" setup already played the animation for this launch.
            if (Session.launchedWithin(this, 6000)) {
                Diag.log("skipped: old player setup already animated this launch");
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
        main.post(() -> {
            // The old "custom player" setup already played the animation for this launch.
            if (Session.launchedWithin(this, 6000)) {
                Diag.log("skipped: old player setup already animated this launch");
                return;
            }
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
