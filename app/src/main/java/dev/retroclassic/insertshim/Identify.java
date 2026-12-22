package dev.retroclassic.insertshim;

import android.os.SystemClock;

/** Which game a freshly started emulator is loading: the ROM just opened, else the loaded core. */
final class Identify {
    private Identify() {}

    static final class Result {
        String rom;   // absolute path, or null
        String core;  // core file path, or null
    }

    private static final long WAIT_MS = 1400;       // for RetroArch to open the ROM
    private static final long LOOK_BACK_MS = 8000;  // Cocoon touching the ROM just before launching

    static Result run(RomWatch watch, int pid, long t0) {
        Result r = new Result();
        if (watch != null) {
            long deadline = t0 + WAIT_MS;
            while (true) {
                String rom = watch.romSince(t0 - 150, 0); // opened by the emulator itself
                if (rom != null) {
                    r.rom = rom;
                    Diag.log("identified (emulator opened it) after " + (SystemClock.uptimeMillis() - t0) + " ms: " + rom);
                    return r;
                }
                if (SystemClock.uptimeMillis() >= deadline) break;
                SystemClock.sleep(25);
            }
            r.rom = watch.romSince(t0 - 150, LOOK_BACK_MS);
            if (r.rom != null) {
                Diag.log("identified (opened just before launch): " + r.rom);
                return r;
            }
            Diag.log("no ROM open seen within " + WAIT_MS + " ms");
        }
        // No ROM seen: at least find the system from the core RetroArch loaded (root only).
        if (pid <= 0) {
            Diag.log("no ROM seen and no root: system unknown");
            return r;
        }
        String out = Root.run("grep -m1 -o '/[^ ]*_libretro_android\\.so' /proc/" + pid + "/maps 2>/dev/null", 1500);
        if (out != null && out.trim().endsWith(".so")) r.core = out.trim();
        Diag.log("core: " + (r.core != null ? r.core : "none") + " after " + (SystemClock.uptimeMillis() - t0) + " ms");
        return r;
    }
}
