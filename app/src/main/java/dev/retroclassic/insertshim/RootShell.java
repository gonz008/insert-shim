package dev.retroclassic.insertshim;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** One root shell kept open, so quick checks take milliseconds instead of starting su each time. */
final class RootShell {
    private static final String END = "__INSERT_SHIM_END__";

    private Process proc;
    private OutputStream in;
    private final LinkedBlockingQueue<String> lines = new LinkedBlockingQueue<>();

    private boolean ensure() {
        if (proc != null && proc.isAlive()) return true;
        try {
            proc = new ProcessBuilder("su").redirectErrorStream(true).start();
            in = proc.getOutputStream();
            final Process p = proc;
            Thread t = new Thread(() -> {
                try {
                    BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
                    String l;
                    while ((l = r.readLine()) != null) lines.offer(l);
                } catch (Exception ignored) {
                    // shell ended
                }
            }, "RootShellReader");
            t.setDaemon(true);
            t.start();
            return true;
        } catch (Exception e) {
            proc = null;
            return false;
        }
    }

    /** Runs a command and returns its output, or null on timeout or without root. */
    synchronized String exec(String command, long timeoutMs) {
        if (!ensure()) return null;
        lines.clear();
        try {
            in.write((command + "\necho " + END + "\n").getBytes(StandardCharsets.UTF_8));
            in.flush();
            StringBuilder out = new StringBuilder();
            long deadline = System.currentTimeMillis() + timeoutMs;
            while (true) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) return null;
                String l = lines.poll(left, TimeUnit.MILLISECONDS);
                if (l == null) return null;
                if (l.equals(END)) return out.toString();
                out.append(l).append('\n');
            }
        } catch (Exception e) {
            close();
            return null;
        }
    }

    /** TRUE/FALSE if root answered in time, else null. */
    Boolean isRunning(String pkg) {
        String out = exec("pidof " + pkg + " >/dev/null && echo Y || echo N", 400);
        if (out == null) return null;
        String t = out.trim();
        return t.endsWith("Y") ? Boolean.TRUE : t.endsWith("N") ? Boolean.FALSE : null;
    }

    synchronized void close() {
        if (proc != null) proc.destroy();
        proc = null;
    }
}
