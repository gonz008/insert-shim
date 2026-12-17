package dev.retroclassic.insertshim;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.TimeUnit;

/**
 * Fully closes the emulator before a new game starts, like Cocoon's "Close and launch".
 * Cocoon now launches the shim, so it closes the shim and leaves RetroArch half-open, and the
 * next launch then shows a white screen. Uses root ("am force-stop"). It runs during the
 * animation, so it adds no delay. Without root it does nothing.
 */
final class AppCloser {
    private static final long TIMEOUT_SECONDS = 12; // long enough to answer Magisk's first prompt

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();
    private boolean finished;
    private Runnable pending;

    /** pkg must come from Launcher's own constants, never from the intent. */
    AppCloser(String pkg) {
        Thread t = new Thread(() -> {
            run("am force-stop " + pkg);
            Runnable r;
            synchronized (lock) {
                finished = true;
                r = pending;
                pending = null;
            }
            if (r != null) main.post(r);
        }, "AppCloser");
        t.setDaemon(true);
        t.start();
    }

    /** Runs r on the main thread once the emulator is closed (or closing wasn't possible). */
    void whenDone(Runnable r) {
        synchronized (lock) {
            if (!finished) {
                pending = r;
                return;
            }
        }
        r.run();
    }

    /** True if the command ran as root and succeeded. */
    static boolean run(String command) {
        Process p = null;
        try {
            p = new ProcessBuilder("su", "-c", command).redirectErrorStream(true).start();
            p.getOutputStream().close();
            if (!p.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                p.destroy();
                return false;
            }
            return p.exitValue() == 0;
        } catch (Exception e) {
            return false; // no su binary, or root was denied
        } finally {
            if (p != null) {
                try { p.getInputStream().close(); } catch (Exception ignored) { }
            }
        }
    }
}
