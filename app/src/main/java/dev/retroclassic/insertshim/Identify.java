package dev.retroclassic.insertshim;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Works out which game a freshly started emulator is loading, with root:
 * the ROM file it has open (/proc/PID/fd) and the RetroArch core it loaded (/proc/PID/maps).
 */
final class Identify {
    private Identify() {}

    static final class Result {
        String rom;   // absolute path, or null
        String core;  // core file name, or null
    }

    static Result run(int pid, long budgetMs) {
        Result r = new Result();
        int loops = (int) Math.max(1, budgetMs / 50);
        String script = "P=" + pid + "\n"
                + "i=0\n"
                + "while [ $i -lt " + loops + " ] && [ -d /proc/$P ]; do\n"
                + "  ls -l /proc/$P/fd 2>/dev/null | grep -E ' -> /(storage|sdcard|data/media|mnt)/' | sed 's/.* -> /FD /'\n"
                + "  grep -m1 -o '/[^ ]*_libretro_android\\.so' /proc/$P/maps 2>/dev/null | sed 's/^/CORE /'\n"
                + "  i=$((i+1))\n"
                + "  sleep 0.05\n"
                + "done\n"
                + "echo END";
        Process p = null;
        long deadline = System.currentTimeMillis() + budgetMs + 1500;
        try {
            p = Root.start(script);
            BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
            String line;
            while (System.currentTimeMillis() < deadline && (line = in.readLine()) != null) {
                if (line.startsWith("FD ")) {
                    String path = ShimLogic.normalizeStoragePath(line.substring(3).trim());
                    if (ShimLogic.isRomCandidate(path)) {
                        r.rom = path;
                        break;
                    }
                } else if (line.startsWith("CORE ") && r.core == null) {
                    r.core = line.substring(5).trim();
                } else if (line.equals("END")) {
                    break;
                }
            }
        } catch (Exception ignored) {
            // no root: nothing identified
        } finally {
            if (p != null) p.destroy();
        }
        return r;
    }
}
