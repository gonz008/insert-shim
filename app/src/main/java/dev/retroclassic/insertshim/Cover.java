package dev.retroclassic.insertshim;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;

/**
 * A black screen held over the emulator for a moment while it starts.
 * Android shows each app's own start screen in that app's colours, and RetroArch's is white,
 * so after the black fade it flashes. An app can't change another app's start screen,
 * but with "display over other apps" it can cover it.
 */
final class Cover {
    private Cover() {}

    static final long HOLD_MS = 850;
    private static final long FADE_MS = 220;

    static boolean allowed(Context c) {
        return Settings.canDrawOverlays(c);
    }

    /** Shows the cover now and removes it after HOLD_MS. Does nothing without the permission. */
    static void show(Context context) {
        Context app = context.getApplicationContext();
        if (!allowed(app)) return;
        WindowManager wm = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;

        View v = new View(app);
        v.setBackgroundColor(Color.BLACK);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        try {
            wm.addView(v, lp);
        } catch (RuntimeException e) {
            return;
        }
        Runnable remove = () -> {
            try {
                wm.removeView(v);
            } catch (RuntimeException ignored) {
                // already gone
            }
        };
        Handler h = new Handler(Looper.getMainLooper());
        h.postDelayed(() -> v.animate().alpha(0f).setDuration(FADE_MS).withEndAction(remove).start(), HOLD_MS);
        h.postDelayed(remove, HOLD_MS + FADE_MS + 1000); // safety net
    }
}
