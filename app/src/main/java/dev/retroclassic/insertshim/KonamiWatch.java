package dev.retroclassic.insertshim;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The hidden cheat code: Up Up Down Down Left Right Left Right B A, then Start or Select, opens
 * the boot-message settings. Keys are observed globally by {@link WatchService#onKeyEvent}.
 *
 * Until the fifth correct press they pass straight through, so a stray tap does nothing. Once the
 * banner is up, the combo keys are SWALLOWED — they no longer reach Cocoon or a game, so you can't
 * nudge a menu or back out of the app while finishing the code. The banner stays put (frozen)
 * until you finish it, mistype, or pause for a while.
 *
 * Each correct press turns green; a wrong press briefly shows the button you actually pressed in
 * red on the slot you missed, then lets you retry that slot.
 */
final class KonamiWatch {

    /** Acceptable key codes for each step (several so a keyboard works, and B often maps to Back). */
    private static final int[][] SEQ = {
            {KeyEvent.KEYCODE_DPAD_UP}, {KeyEvent.KEYCODE_DPAD_UP},
            {KeyEvent.KEYCODE_DPAD_DOWN}, {KeyEvent.KEYCODE_DPAD_DOWN},
            {KeyEvent.KEYCODE_DPAD_LEFT}, {KeyEvent.KEYCODE_DPAD_RIGHT},
            {KeyEvent.KEYCODE_DPAD_LEFT}, {KeyEvent.KEYCODE_DPAD_RIGHT},
            {KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_B, KeyEvent.KEYCODE_BACK},
            {KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER},
            {KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT,
                    KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_SPACE},
    };
    private static final String[] LABELS = {"\u2191", "\u2191", "\u2193", "\u2193",
            "\u2190", "\u2192", "\u2190", "\u2192", "B", "A", "Start"};
    private static final int BANNER_AT = 5;      // show the banner (and start swallowing) at this many presses
    private static final long ABANDON_MS = 3500; // give up a half-typed code before the banner is up
    private static final long FROZEN_MS = 15000; // safety: release the frozen banner after this idle gap
    private static final int GREEN = 0xFF34D058, RED = 0xFFFF4D4D, NEXT = 0xFFFFFFFF, DIM = 0x66FFFFFF;

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable resetRun = this::resetAll;
    private final Runnable dbgHide = this::hideDebug;

    private int idx;
    private boolean armed;          // banner is up and we're swallowing combo keys
    private boolean showingError;    // mid red-flash; pause sequence logic but keep swallowing
    private WindowManager wm;
    private LinearLayout banner;
    private TextView[] chips;
    private TextView debugChip;

    KonamiWatch(Context c) { ctx = c; }

    /**
     * Returns true to SWALLOW the event (keep it from the app). Call from the service's
     * onKeyEvent, on the main thread.
     */
    boolean onKey(KeyEvent e) {
        if (e == null) return false;
        final int code = e.getKeyCode();
        final boolean freshDown =
                e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0;

        // Volume always passes through, even while armed.
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN
                || code == KeyEvent.KEYCODE_VOLUME_MUTE) return false;

        if (freshDown && ShimConfig.konamiDebug(ctx)) showDebug(code);

        // While the banner is up, eat every combo-vocabulary key (down, up and repeats) so the
        // app underneath can't act on it or back out.
        final boolean consume = armed && isVocab(code);

        if (freshDown && !showingError) handleDown(code);

        return consume;
    }

    private void handleDown(int code) {
        if (matches(idx, code)) {
            idx++;
            if (idx >= SEQ.length) { success(); return; }
            if (idx >= BANNER_AT) showBanner(-1);
            rearmTimer();
        } else if (armed) {
            // Wrong press while the banner is up: flash the slot red, then let them retry it.
            showingError = true;
            showBanner(code);
            main.removeCallbacks(resetRun);
            main.postDelayed(() -> {
                showingError = false;
                if (armed) { showBanner(-1); rearmTimer(); }
            }, 900);
        } else {
            idx = matches(0, code) ? 1 : 0;   // silently re-seed before the banner shows
            if (idx == 1) rearmTimer();
        }
    }

    private void rearmTimer() {
        main.removeCallbacks(resetRun);
        main.postDelayed(resetRun, armed ? FROZEN_MS : ABANDON_MS);
    }

    private static boolean matches(int step, int code) {
        if (step < 0 || step >= SEQ.length) return false;
        for (int k : SEQ[step]) if (k == code) return true;
        return false;
    }

    /** Keys we swallow while armed: anything that could move a cursor or exit the app. */
    private static boolean isVocab(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_DPAD_UP_LEFT: case KeyEvent.KEYCODE_DPAD_UP_RIGHT:
            case KeyEvent.KEYCODE_DPAD_DOWN_LEFT: case KeyEvent.KEYCODE_DPAD_DOWN_RIGHT:
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BUTTON_X: case KeyEvent.KEYCODE_BUTTON_Y:
            case KeyEvent.KEYCODE_BUTTON_L1: case KeyEvent.KEYCODE_BUTTON_R1:
            case KeyEvent.KEYCODE_BUTTON_L2: case KeyEvent.KEYCODE_BUTTON_R2:
            case KeyEvent.KEYCODE_BUTTON_THUMBL: case KeyEvent.KEYCODE_BUTTON_THUMBR:
            case KeyEvent.KEYCODE_BUTTON_START: case KeyEvent.KEYCODE_BUTTON_SELECT:
            case KeyEvent.KEYCODE_BUTTON_MODE:
            case KeyEvent.KEYCODE_A: case KeyEvent.KEYCODE_B:
            case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_SPACE: case KeyEvent.KEYCODE_BACK:
                return true;
            default:
                return false;
        }
    }

    private void success() {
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
        armed = false;
        showingError = false;
        main.removeCallbacks(resetRun);
        hideBanner();
    }

    // ------------------------------------------------------------------ banner

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                ctx.getResources().getDisplayMetrics()));
    }

    private WindowManager wm() {
        if (wm == null) wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        return wm;
    }

    private void ensureBanner() {
        if (banner != null) return;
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
            t.setTypeface(t.getTypeface(), Typeface.BOLD);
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
            wm().addView(banner, lp);
        } catch (Exception e) {
            Diag.log("konami banner failed: " + e);
            banner = null;
            chips = null;
        }
    }

    /** Paints progress. wrongCode >= 0 marks the current slot red with that key's label. */
    private void showBanner(int wrongCode) {
        ensureBanner();
        if (banner == null) return;
        armed = true;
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
        banner.setVisibility(View.VISIBLE);
    }

    private void hideBanner() {
        armed = false;
        if (banner == null) return;
        try {
            wm().removeView(banner);
        } catch (Exception ignored) {
        }
        banner = null;
        chips = null;
    }

    // ------------------------------------------------------------------ key-code debug readout

    private void showDebug(int code) {
        try {
            if (debugChip == null) {
                debugChip = new TextView(ctx);
                debugChip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                debugChip.setTypeface(debugChip.getTypeface(), Typeface.BOLD);
                debugChip.setTextColor(0xFFFFE08A);
                int p = dp(9);
                debugChip.setPadding(p, dp(5), p, dp(5));
                GradientDrawable d = new GradientDrawable();
                d.setColor(0xE6101317);
                d.setCornerRadius(dp(10));
                debugChip.setBackground(d);
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                lp.y = dp(40);
                wm().addView(debugChip, lp);
            }
            debugChip.setText("key " + code + "   " + nameFor(code));
            main.removeCallbacks(dbgHide);
            main.postDelayed(dbgHide, 1600);
        } catch (Exception e) {
            Diag.log("konami debug chip failed: " + e);
            debugChip = null;
        }
    }

    private void hideDebug() {
        if (debugChip == null) return;
        try {
            wm().removeView(debugChip);
        } catch (Exception ignored) {
        }
        debugChip = null;
    }

    private static String labelFor(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: return "\u2191";
            case KeyEvent.KEYCODE_DPAD_DOWN: return "\u2193";
            case KeyEvent.KEYCODE_DPAD_LEFT: return "\u2190";
            case KeyEvent.KEYCODE_DPAD_RIGHT: return "\u2192";
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_A: return "A";
            case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_B: return "B";
            case KeyEvent.KEYCODE_BACK: return "Bk";
            case KeyEvent.KEYCODE_BUTTON_X: return "X";
            case KeyEvent.KEYCODE_BUTTON_Y: return "Y";
            case KeyEvent.KEYCODE_BUTTON_START: return "St";
            case KeyEvent.KEYCODE_BUTTON_SELECT: return "Se";
            default: return "\u2715";
        }
    }

    /** Readable name for the debug readout. */
    private static String nameFor(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: return "DPAD_UP";
            case KeyEvent.KEYCODE_DPAD_DOWN: return "DPAD_DOWN";
            case KeyEvent.KEYCODE_DPAD_LEFT: return "DPAD_LEFT";
            case KeyEvent.KEYCODE_DPAD_RIGHT: return "DPAD_RIGHT";
            case KeyEvent.KEYCODE_DPAD_CENTER: return "DPAD_CENTER";
            case KeyEvent.KEYCODE_BUTTON_A: return "BUTTON_A";
            case KeyEvent.KEYCODE_BUTTON_B: return "BUTTON_B";
            case KeyEvent.KEYCODE_BUTTON_X: return "BUTTON_X";
            case KeyEvent.KEYCODE_BUTTON_Y: return "BUTTON_Y";
            case KeyEvent.KEYCODE_BUTTON_L1: return "L1";
            case KeyEvent.KEYCODE_BUTTON_R1: return "R1";
            case KeyEvent.KEYCODE_BUTTON_L2: return "L2";
            case KeyEvent.KEYCODE_BUTTON_R2: return "R2";
            case KeyEvent.KEYCODE_BUTTON_START: return "START";
            case KeyEvent.KEYCODE_BUTTON_SELECT: return "SELECT";
            case KeyEvent.KEYCODE_BUTTON_MODE: return "MODE";
            case KeyEvent.KEYCODE_BUTTON_THUMBL: return "THUMBL";
            case KeyEvent.KEYCODE_BUTTON_THUMBR: return "THUMBR";
            case KeyEvent.KEYCODE_BACK: return "BACK";
            case KeyEvent.KEYCODE_ENTER: return "ENTER";
            case KeyEvent.KEYCODE_SPACE: return "SPACE";
            case KeyEvent.KEYCODE_A: return "A (kbd)";
            case KeyEvent.KEYCODE_B: return "B (kbd)";
            default: return KeyEvent.keyCodeToString(code);
        }
    }

    void destroy() {
        main.removeCallbacksAndMessages(null);
        hideBanner();
        hideDebug();
    }
}
