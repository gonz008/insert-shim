package dev.retroclassic.insertshim;

import android.os.FileObserver;
import android.os.SystemClock;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Knows which ROM was opened most recently. It watches the ROM folders, so every open of a game
 * file is reported the instant it happens: by Cocoon just before a launch, and by RetroArch while
 * loading. Emulators read a ROM in milliseconds,
 * too fast to catch by checking open files.
 */
final class RomWatch {
    private static final long RESCAN_MS = 10 * 60 * 1000; // pick up new system folders
    private static final int MAX_DIRS = 300;

    private static final class Open {
        final long time;
        final String path;
        Open(long time, String path) { this.time = time; this.path = path; }
    }

    private final ArrayDeque<Open> recent = new ArrayDeque<>();
    private volatile boolean stopping;

    private final List<FileObserver> observers = new ArrayList<>();

    void start() {
        Thread t = new Thread(this::loop, "RomWatch");
        t.setDaemon(true);
        t.start();
    }

    void stop() {
        stopping = true;
        synchronized (observers) {
            for (FileObserver o : observers) o.stopWatching();
            observers.clear();
        }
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

    /** Newest ROM opened after `after` (uptime ms), or null. Used by the no-root mode. */
    String romAfter(long after) {
        synchronized (recent) {
            String found = null;
            for (Open o : recent) if (o.time > after) found = o.path;
            return found;
        }
    }

    /** Uptime of the newest ROM open, or 0. */
    long lastOpenTime() {
        synchronized (recent) {
            return recent.isEmpty() ? 0 : recent.getLast().time;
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
        for (String root : ShimConfig.romFolders) {
            File r = new File(root);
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

    /**
     * Android's FileObserver on the normal storage path (the same view Cocoon and RetroArch use).
     * Watching the lower /data/media path with inotifyd fails on this device ("Invalid argument").
     */
    private void loop() {
        while (!stopping) {
            List<String> dirs = romDirs();
            Diag.log("ROM folders found: " + dirs.size() + (dirs.isEmpty() ? " (is All files access on?)" : " e.g. " + dirs.get(0)));
            synchronized (observers) {
                for (FileObserver o : observers) o.stopWatching();
                observers.clear();
                for (String d : dirs) {
                    final File dir = new File(d);
                    FileObserver o = new FileObserver(dir, FileObserver.OPEN) {
                        @Override public void onEvent(int event, String name) {
                            if (name == null || name.isEmpty()) return;
                            String path = dir.getPath() + "/" + name;
                            if (ShimLogic.isRomCandidate(path)) {
                                record(path);
                                Diag.log("opened: " + path);
                            }
                        }
                    };
                    o.startWatching();
                    observers.add(o);
                }
            }
            Diag.log("file watch started on " + dirs.size() + " folders");
            SystemClock.sleep(RESCAN_MS);
        }
    }
}
