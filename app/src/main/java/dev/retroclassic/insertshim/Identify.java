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
                    return r;
                }
                if (SystemClock.uptimeMillis() >= deadline) break;
                SystemClock.sleep(25);
            }
            r.rom = watch.romSince(t0 - 150, LOOK_BACK_MS);
            if (r.rom != null) return r;
        }
        // No ROM seen: at least find the system from the core RetroArch loaded.
        String out = Root.run("grep -m1 -o '/[^ ]*_libretro_android\\.so' /proc/" + pid + "/maps 2>/dev/null", 1500);
        if (out != null && out.trim().endsWith(".so")) r.core = out.trim();
        return r;
    }
}
