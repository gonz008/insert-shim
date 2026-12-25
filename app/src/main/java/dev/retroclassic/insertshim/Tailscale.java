package dev.retroclassic.insertshim;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.Enumeration;

/**
 * Whether this console is on the private network yet.
 *
 * There's no need to ask the Tailscale app: a joined device carries an address in the carrier-grade
 * NAT range 100.64.0.0/10 on its tunnel interface, which any app can see. No root, no permissions.
 */
final class Tailscale {

    private Tailscale() { }

    /** True once the console has a tailnet address. */
    static boolean isUp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp()) continue;
                String name = ni.getName() == null ? "" : ni.getName();
                boolean likely = name.startsWith("tailscale") || name.startsWith("tun");
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof Inet4Address)) continue;
                    byte[] b = a.getAddress();
                    int first = b[0] & 0xFF, second = b[1] & 0xFF;
                    // 100.64.0.0 – 100.127.255.255
                    if (first == 100 && second >= 64 && second <= 127) return true;
                    if (likely && first == 100) return true;
                }
            }
        } catch (Exception e) {
            Diag.log("tailscale check failed: " + e);
        }
        return false;
    }

    /** True when there's a usable Wi-Fi connection, so signing in could actually work. */
    static boolean onWifi(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(n);
            return caps != null
                    && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) {
            return false;
        }
    }
}
