package dev.retroclassic.insertshim;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The hidden cheat code: Up Up Down Down Left Right Left Right B A, then Start or Select, opens
 * the boot-message settings. Keys are observed globally by {@link WatchService#onKeyEvent} and
 * always passed through, never consumed, so games and Cocoon keep every button.
 *
 * Once the fifth correct press is in, a banner at the top shows the rest of the combo: each
 * correct press turns green, and a wrong press shows the button you actually pressed in red.
 */
final class KonamiWatch {

    /** Acceptable key codes for each step (several so a keyboard works for testing too). */
    private static final int[][] SEQ = {
            {KeyEvent.KEYCODE_DPAD_UP}, {KeyEvent.KEYCODE_DPAD_UP},
            {KeyEvent.KEYCODE_DPAD_DOWN}, {KeyEvent.KEYCODE_DPAD_DOWN},
            {KeyEvent.KEYCODE_DPAD_LEFT}, {KeyEvent.KEYCODE_DPAD_RIGHT},
            {KeyEvent.KEYCODE_DPAD_LEFT}, {KeyEvent.KEYCODE_DPAD_RIGHT},
            {KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_B},
            {KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER},
            {KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT,
                    KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_SPACE},
    };
    private static final String[] LABELS = {"\u2191", "\u2191", "\u2193", "\u2193",
            "\u2190", "\u2192", "\u2190", "\u2192", "B", "A", "Start"};
    private static final int BANNER_AT = 5;   // show the banner once this many correct presses are in
    private static final int GREEN = 0xFF34D058, RED = 0xFFFF4D4D, NEXT = 0xFFFFFFFF, DIM = 0x66FFFFFF;

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable resetRun = this::resetAll;

    private int idx;
    private boolean showingError;
    private WindowManager wm;
    private LinearLayout banner;
    private TextView[] chips;

    KonamiWatch(Context c) { ctx = c; }

    /** Always returns false (pass-through). Call from the service's onKeyEvent, on the main thread. */
    boolean onKey(KeyEvent e) {
        if (e == null || e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() > 0) return false;
        if (showingError) return false;             // wait for the red to clear before accepting more
        int code = e.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN
                || code == KeyEvent.KEYCODE_VOLUME_MUTE) return false;

        if (matches(idx, code)) {
            idx++;
            main.removeCallbacks(resetRun);
            if (idx >= SEQ.length) { success(); return false; }
            if (idx >= BANNER_AT) showBanner(-1);
            main.postDelayed(resetRun, 3500);       // give up if they pause
        } else if (idx >= BANNER_AT) {
            showingError = true;                     // show the wrong key in red, then start over
            showBanner(code);
            main.removeCallbacks(resetRun);
            main.postDelayed(() -> { showingError = false; resetAll(); }, 1300);
        } else {
            idx = matches(0, code) ? 1 : 0;          // silently re-seed before the banner shows
        }
        return false;
    }

    private static boolean matches(int step, int code) {
        if (step < 0 || step >= SEQ.length) return false;
        for (int k : SEQ[step]) if (k == code) return true;
        return false;
    }

    private void success() {
        main.removeCallbacks(resetRun);
        resetAll();
        try {
            ctx.startActivity(new Intent(ctx, BootSettingsActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        } catch (Exception ex) {
            Diag.log("konami: couldn't open boot settings: " + ex);
        }
    }

    private void resetAll() {
        idx = 0;
        hideBanner();
    }

    // ------------------------------------------------------------------ banner

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                ctx.getResources().getDisplayMetrics()));
    }

    private void ensureBanner() {
        if (banner != null) return;
        wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        banner = new LinearLayout(ctx);
        banner.setOrientation(LinearLayout.HORIZONTAL);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(10);
        banner.setPadding(pad, dp(8), pad, dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE6101317);
        bg.setCornerRadius(dp(14));
        banner.setBackground(bg);
        chips = new TextView[LABELS.length];
        for (int i = 0; i < LABELS.length; i++) {
            TextView t = new TextView(ctx);
            t.setText(LABELS[i]);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
            t.setGravity(Gravity.CENTER);
            int mh = dp(5), mv = dp(2);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(30), dp(30));
            lp.setMargins(mh, mv, mh, mv);
            banner.addView(t, lp);
            chips[i] = t;
        }
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(24);
        try {
            wm.addView(banner, lp);
        } catch (Exception e) {
            Diag.log("konami banner failed: " + e);
            banner = null;
        }
    }

    /** Paints progress. wrongCode >= 0 marks the current slot red with that key's label. */
    private void showBanner(int wrongCode) {
        ensureBanner();
        if (banner == null) return;
        for (int i = 0; i < chips.length; i++) {
            TextView t = chips[i];
            GradientDrawable d = new GradientDrawable();
            d.setCornerRadius(dp(7));
            if (i < idx) {
                t.setText(LABELS[i]); t.setTextColor(0xFF08140B); d.setColor(GREEN);
            } else if (i == idx && wrongCode >= 0) {
                t.setText(labelFor(wrongCode)); t.setTextColor(0xFF1A0505); d.setColor(RED);
            } else if (i == idx) {
                t.setText(LABELS[i]); t.setTextColor(0xFF101317); d.setColor(NEXT);
            } else {
                t.setText(LABELS[i]); t.setTextColor(DIM); d.setColor(0x22FFFFFF);
            }
            t.setBackground(d);
        }
        banner.setVisibility(android.view.View.VISIBLE);
    }

    private void hideBanner() {
        if (banner == null) return;
        try {
            wm.removeView(banner);
        } catch (Exception ignored) {
        }
        banner = null;
        chips = null;
    }

    private static String labelFor(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: return "\u2191";
            case KeyEvent.KEYCODE_DPAD_DOWN: return "\u2193";
            case KeyEvent.KEYCODE_DPAD_LEFT: return "\u2190";
            case KeyEvent.KEYCODE_DPAD_RIGHT: return "\u2192";
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_A: return "A";
            case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_B: return "B";
            case KeyEvent.KEYCODE_BUTTON_X: return "X";
            case KeyEvent.KEYCODE_BUTTON_Y: return "Y";
            case KeyEvent.KEYCODE_BUTTON_START: return "St";
            case KeyEvent.KEYCODE_BUTTON_SELECT: return "Se";
            default: return "\u2715";
        }
    }

    void destroy() {
        main.removeCallbacksAndMessages(null);
        hideBanner();
    }
}
