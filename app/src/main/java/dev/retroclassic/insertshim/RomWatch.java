package dev.retroclassic.insertshim;

import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Knows which ROM was opened most recently. With root it runs Android's file watcher (inotifyd)
 * on the ROM folders, so every open of a game file is reported the instant it happens: by Cocoon
 * just before a launch, and by RetroArch while loading. Emulators read a ROM in milliseconds,
 * too fast to catch by checking open files.
 */
final class RomWatch {
    private static final String STORAGE = "/storage/emulated/0";
    private static final String LOWER = "/data/media/0"; // same files, below the storage layer
    private static final String[] ROOTS = {"Rom Saves", "ROMs", "Roms", "roms", "Games", "Emulation"};
    private static final long RESCAN_MS = 10 * 60 * 1000; // pick up new system folders
    private static final int MAX_DIRS = 300;

    private static final class Open {
        final long time;
        final String path;
        Open(long time, String path) { this.time = time; this.path = path; }
    }

    private final ArrayDeque<Open> recent = new ArrayDeque<>();
    private volatile boolean stopping;
    private volatile Process proc;

    void start() {
        Thread t = new Thread(this::loop, "RomWatch");
        t.setDaemon(true);
        t.start();
    }

    void stop() {
        stopping = true;
        Process p = proc;
        if (p != null) p.destroy();
    }

    /**
     * The ROM opened at or after `since` (RetroArch loading it), else the latest one opened
     * shortly before (Cocoon touching it just before launching). Null if none.
     */
    String romSince(long since, long lookBackMs) {
        synchronized (recent) {
            String before = null;
            for (Open o : recent) {
                if (o.time >= since) return o.path;
                if (o.time >= since - lookBackMs) before = o.path;
            }
            return before;
        }
    }

    private void record(String path) {
        long now = SystemClock.uptimeMillis();
        synchronized (recent) {
            recent.addLast(new Open(now, path));
            while (recent.size() > 40) recent.removeFirst();
            Iterator<Open> it = recent.iterator();
            while (it.hasNext()) if (now - it.next().time > 60000) it.remove(); else break;
        }
    }

    static List<String> romDirs() {
        List<String> dirs = new ArrayList<>();
        for (String root : ROOTS) {
            File r = new File(STORAGE, root);
            if (!r.isDirectory()) continue;
            addDirs(r, 0, dirs);
        }
        return dirs;
    }

    private static void addDirs(File dir, int depth, List<String> out) {
        if (out.size() >= MAX_DIRS) return;
        out.add(dir.getPath());
        if (depth >= 2) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (k.isDirectory() && !k.getName().startsWith(".")
                    && !k.getName().equalsIgnoreCase("media")) addDirs(k, depth + 1, out);
        }
    }

    private static String shellQuote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    private void loop() {
        while (!stopping) {
            List<String> dirs = romDirs();
            Diag.log("ROM folders found: " + dirs.size() + (dirs.isEmpty() ? " (is All files access on?)" : " e.g. " + dirs.get(0)));
            if (dirs.isEmpty()) {
                SystemClock.sleep(60000);
                continue;
            }
            StringBuilder cmd = new StringBuilder("exec inotifyd -");
            for (String d : dirs) {
                String lower = d.startsWith(STORAGE) ? LOWER + d.substring(STORAGE.length()) : d;
                cmd.append(' ').append(shellQuote(lower + ":r"));
            }
            Process p = null;
            long started = SystemClock.uptimeMillis();
            try {
                p = Root.start(cmd.toString());
                proc = p;
                final Process watching = p;
                Thread timer = new Thread(() -> {
                    SystemClock.sleep(RESCAN_MS);
                    watching.destroy();
                }, "RomWatchRescan");
                timer.setDaemon(true);
                timer.start();
                BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
                Diag.log("file watch started");
                String line;
                int other = 0;
                while (!stopping && (line = in.readLine()) != null) {
                    // "r<TAB>/data/media/0/Rom Saves/snes<TAB>Kirby Super Star (USA).sfc"
                    String[] f = line.split("\t");
                    if (f.length < 3 || f[2].isEmpty()) {
                        if (other++ < 5) Diag.log("file watch said: " + line);
                        continue;
                    }
                    String path = ShimLogic.normalizeStoragePath(f[1] + "/" + f[2]);
                    if (ShimLogic.isRomCandidate(path)) {
                        record(path);
                        Diag.log("opened: " + path);
                    }
                }
                Diag.log("file watch ended after " + (SystemClock.uptimeMillis() - started) / 1000 + " s");
            } catch (Exception e) {
                Diag.log("file watch failed: " + e);
            } finally {
                if (p != null) p.destroy();
            }
            // Ended by the rescan timer: restart now. Failed quickly: back off.
            if (!stopping && SystemClock.uptimeMillis() - started < 5000) SystemClock.sleep(30000);
        }
    }
}
