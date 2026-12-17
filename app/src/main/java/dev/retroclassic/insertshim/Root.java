package dev.retroclassic.insertshim;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Starts a root shell running a script fed through stdin (no shell quoting of arguments). */
final class Root {
    private Root() {}

    static Process start(String script) throws Exception {
        Process p = new ProcessBuilder("su").redirectErrorStream(true).start();
        try (OutputStream out = p.getOutputStream()) {
            out.write((script + "\nexit\n").getBytes(StandardCharsets.UTF_8));
        }
        return p;
    }

    /** Runs a script and returns its output, or null if root isn't available. */
    static String run(String script, long timeoutMs) {
        Process p = null;
        try {
            p = start(script);
            StringBuilder sb = new StringBuilder();
            byte[] buf = new byte[4096];
            long deadline = System.currentTimeMillis() + timeoutMs;
            java.io.InputStream in = p.getInputStream();
            while (System.currentTimeMillis() < deadline) {
                if (in.available() > 0) {
                    int n = in.read(buf);
                    if (n < 0) break;
                    sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                } else if (!p.isAlive()) {
                    int n;
                    while ((n = in.read(buf)) > 0) sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                    break;
                } else {
                    Thread.sleep(20);
                }
            }
            return p.isAlive() ? null : sb.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (p != null) p.destroy();
        }
    }
}
