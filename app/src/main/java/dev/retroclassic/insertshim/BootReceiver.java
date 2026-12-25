package dev.retroclassic.insertshim;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Marks that the device just booted. The watcher (already running if the shim is on) reads this
 * a few seconds later, once Cocoon is up, and shows the boot message if it is enabled.
 */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String a = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(a)
                || "android.intent.action.QUICKBOOT_POWERON".equals(a)) {
            ShimConfig.setBootPending(context, true);
        }
    }
}
