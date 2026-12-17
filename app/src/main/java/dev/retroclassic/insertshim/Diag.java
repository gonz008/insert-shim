package dev.retroclassic.insertshim;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** A short detection log, shown on Insert Shim's screen so problems can be diagnosed from a screenshot. */
final class Diag {
    private Diag() {}

    private static File file;

    static synchronized void init(Context c) {
        file = new File(c.getFilesDir(), "detection.log");
    }

    static synchronized void log(String msg) {
        if (file == null) return;
        try {
            if (file.length() > 64 * 1024) trim(120);
            String line = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(new Date()) + " " + msg + "\n";
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write(line.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
            // logging must never break anything
        }
    }

    private static void trim(int keep) throws Exception {
        List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
        int from = Math.max(0, lines.size() - keep);
        Files.write(file.toPath(), lines.subList(from, lines.size()), StandardCharsets.UTF_8);
    }

    static synchronized String tail(Context c, int n) {
        File f = new File(c.getFilesDir(), "detection.log");
        try {
            List<String> lines = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
            int from = Math.max(0, lines.size() - n);
            return String.join("\n", lines.subList(from, lines.size()));
        } catch (Exception e) {
            return "(no log yet)";
        }
    }
}
