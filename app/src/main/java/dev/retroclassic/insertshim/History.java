package dev.retroclassic.insertshim;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Backup game detection: RetroArch adds the game to its "History" playlist as soon as it loads it.
 * Read with root, because the playlist may live in RetroArch's private Android/data folder.
 */
final class History {
    private History() {}

    private static final String[] FILES = {
            "/storage/emulated/0/RetroArch/playlists/builtin/content_history.lpl",
            "/storage/emulated/0/RetroArch/playlists/content_history.lpl",
            "/storage/emulated/0/Android/data/com.retroarch.aarch64/files/playlists/builtin/content_history.lpl",
            "/storage/emulated/0/Android/data/com.retroarch.aarch64/files/playlists/content_history.lpl",
            "/storage/emulated/0/Android/data/com.retroarch/files/playlists/builtin/content_history.lpl",
    };

    /** Newest history entry, once the playlist has been written at or after sinceWallMs. Waits up to waitMs. */
    static String waitForEntry(long sinceWallMs, long waitMs) {
        long sinceSec = sinceWallMs / 1000 - 1;
        int loops = (int) Math.max(1, waitMs / 250);
        StringBuilder files = new StringBuilder();
        for (String f : FILES) files.append(" '").append(f).append('\'');
        String script = "S=" + sinceSec + "\n"
                + "i=0\n"
                + "while [ $i -lt " + loops + " ]; do\n"
                + "  for f in" + files + "; do\n"
                + "    if [ -f \"$f\" ] && [ \"$(stat -c %Y \"$f\")\" -ge $S ]; then\n"
                + "      p=$(head -c 16384 \"$f\" | grep -m1 -o '\"path\": *\"[^\"]*\"' | sed 's/^\"path\": *\"//; s/\"$//')\n"
                + "      [ -z \"$p\" ] && p=$(head -n1 \"$f\" | grep '^/')\n"
                + "      if [ -n \"$p\" ]; then echo \"PATH $p\"; exit 0; fi\n"
                + "    fi\n"
                + "  done\n"
                + "  i=$((i+1))\n"
                + "  sleep 0.25\n"
                + "done\n"
                + "echo NONE";
        Process p = null;
        try {
            p = Root.start(script);
            BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
            String line;
            while ((line = in.readLine()) != null) {
                if (line.startsWith("PATH ")) {
                    String path = line.substring(5).trim().replace("\\/", "/");
                    return ShimLogic.normalizeStoragePath(path);
                }
                if (line.equals("NONE")) break;
            }
        } catch (Exception e) {
            Diag.log("history check failed: " + e);
        } finally {
            if (p != null) p.destroy();
        }
        return null;
    }
}
