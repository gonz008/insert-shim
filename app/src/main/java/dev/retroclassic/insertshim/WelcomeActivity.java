package dev.retroclassic.insertshim;

import android.Manifest;
import android.accounts.Account;
import android.accounts.AccountManager;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * The welcome run shown on a new unit: the owner's message, then getting online and the store
 * sign-in. Each page has its picture down the chosen side.
 *
 * The Wi-Fi and Store pages check themselves: if the console is already online, or already signed
 * in, that page is skipped automatically with no button needed. On a page that's still waiting,
 * a short A press (or a screen tap) does nothing but holding A — or tapping the Skip chip — moves
 * on to the next page anyway. The whole run can only be entered once per boot. Cocoon is held back
 * while this runs so its intro film plays afterwards rather than underneath.
 */
public class WelcomeActivity extends Activity {

    /** One page: a picture, a headline, words, and optionally something to go and do. */
    private static class Page {
        final String imageKey, title, body, action, hint;
        final int defaultArt;
        Runnable go;
        Page(String imageKey, int defaultArt, String title, String body, String action, String hint) {
            this.imageKey = imageKey; this.defaultArt = defaultArt;
            this.title = title; this.body = body; this.action = action; this.hint = hint;
        }
    }

    /** Open on one page only — kept for a future re-nag feature; unused while nothing requests it. */
    static final String EXTRA_ONLY = "only_page";
    private static final long HOLD_MS = 5000;   // hold A this long to skip this page
    private static final int REQ_ACCOUNTS = 91;

    private final List<Page> pages = new ArrayList<>();
    private WelcomePageView view;
    private int at;
    private long downAt;
    private boolean holding, finished, nagMode;
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable tick = this::onHoldTick;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        buildPages();
        String only = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_ONLY);
        if (only != null) {
            nagMode = true;
            for (int i = 0; i < pages.size(); i++) {
                if (pages.get(i).imageKey.equals(only)) { at = i; break; }
            }
        }
        view = new WelcomePageView(this);
        setContentView(view);
        // Best-effort: lets the Store page auto-skip when a Google account is already visible.
        // If denied (or never granted), that page just waits for a press like before.
        if (checkSelfPermission(Manifest.permission.GET_ACCOUNTS) != PackageManager.PERMISSION_GRANTED) {
            try {
                requestPermissions(new String[]{Manifest.permission.GET_ACCOUNTS}, REQ_ACCOUNTS);
            } catch (Exception ignored) {
            }
        }
        show();
        // The launcher is no longer held. Its film plays first, in full, and the watcher only
        // starts this run once the film has had its time — see WatchService.onLauncherWindow().
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        if (req == REQ_ACCOUNTS) maybeAutoAdvance();
    }

    /** Pages whose own step has to finish (connect, sign in) before moving on by itself. */
    private static boolean needsCheck(Page p) {
        return "wifi".equals(p.imageKey) || "store".equals(p.imageKey);
    }

    /** Called whenever the page shown might already be done — skips it with no press needed. */
    private void maybeAutoAdvance() {
        if (finished || nagMode) return;
        Page p = pages.get(at);
        if ("wifi".equals(p.imageKey) && hasInternet()) next();
        else if ("store".equals(p.imageKey) && hasGoogleAccount()) next();
    }

    private boolean hasInternet() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(n);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Best-effort: modern Android hides accounts from apps without GET_ACCOUNTS (and can hide them
     * even with it, depending on the account owner's visibility rules). When it can't tell, this
     * just returns false and the page waits for a press, same as before this feature existed.
     */
    private boolean hasGoogleAccount() {
        try {
            if (checkSelfPermission(Manifest.permission.GET_ACCOUNTS) != PackageManager.PERMISSION_GRANTED) return false;
            Account[] a = AccountManager.get(this).getAccountsByType("com.google");
            return a != null && a.length > 0;
        } catch (Exception e) {
            return false;
        }
    }

    /** While A is held, fill the Skip chip; at the end of the hold, skip this one page. */
    private void onHoldTick() {
        if (!holding) return;
        float p = (android.os.SystemClock.uptimeMillis() - downAt) / (float) HOLD_MS;
        view.skipProgress = Math.min(1f, p);
        view.invalidate();
        if (p >= 1f) { holding = false; next(); return; }
        ui.postDelayed(tick, 40);
    }

    private void stopHold() {
        holding = false;
        ui.removeCallbacks(tick);
        view.skipProgress = 0f;
        view.invalidate();
    }

    private void buildPages() {
        String title = ShimConfig.bootTitle(this), msg = ShimConfig.bootText(this);
        pages.add(new Page("welcome", R.drawable.boot_default,
                title.isEmpty() ? "Welcome" : title,
                msg.isEmpty() ? "Everything is set up and ready to play." : msg,
                "", "Tap anywhere, or press A, to carry on"));

        Page wifi = new Page("wifi", R.drawable.wifi_default, "Get online",
                "Join your Wi-Fi so the console can fetch box art, updates and your games library.\n\n"
                        + "You only need to do this once at home. This page moves on by itself "
                        + "once you're connected.",
                "Open Wi-Fi settings", "Connects automatically once you're online, or hold A to skip");
        wifi.go = () -> open(new Intent(Settings.ACTION_WIFI_SETTINGS));
        pages.add(wifi);

        Page store = new Page("store", R.drawable.store_default, "Sign in to the store",
                "Signing in to Google Play lets you install and update apps on your own.\n\n"
                        + "A few apps keep their own separate sign-in as well — Plex is one — so "
                        + "those will ask for their own account the first time you open them.",
                "Open store sign-in", "Moves on automatically once you're signed in, or hold A to skip");
        store.go = () -> {
            Intent i = getPackageManager().getLaunchIntentForPackage("com.android.vending");
            if (i != null) open(i);
            else open(new Intent(Settings.ACTION_ADD_ACCOUNT));
        };
        pages.add(store);
    }

    private void open(Intent i) {
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't open that here.", Toast.LENGTH_SHORT).show();
        }
    }

    private void show() {
        Page p = pages.get(at);
        Bitmap img = null;
        java.io.File f = ShimConfig.pageImage(this, p.imageKey);
        if (f.exists()) img = BitmapFactory.decodeFile(f.getPath());
        if (img == null) img = BitmapFactory.decodeResource(getResources(), p.defaultArt);
        view.setPage(img, p.title, p.body, p.action, p.hint);
        maybeAutoAdvance();
    }

    private void next() {
        if (nagMode) { done(); return; }
        if (at + 1 < pages.size()) { at++; show(); } else done();
    }

    private void back() {
        if (nagMode) { done(); return; }
        if (at > 0) { at--; show(); } else done();
    }

    private void done() {
        if (finished) return;
        finished = true;
        if (!nagMode) {
            ShimConfig.setWelcomeSeen(this, true);
            // Nothing to relaunch: the launcher was never stopped, it's still right behind us.
        }
        finish();
        overridePendingTransition(0, android.R.anim.fade_out);
    }

    /** Coming back from Wi-Fi settings, the Store, or Tailscale: re-check and move on if it's done. */
    @Override protected void onResume() {
        super.onResume();
        stopHold();
        if (Tailscale.isUp()) {
            ShimConfig.setTailscaleDone(this, true);
            Invite.maybeSend(this);
            if (nagMode) { done(); return; }
        }
        show();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_UP) return true;
        float x = e.getX(), y = e.getY();
        Page p = pages.get(at);
        if (view.skipRect.contains(x, y)) { next(); return true; }   // skip this page, not the run
        if (view.actionRect.contains(x, y)) {
            if (p.go != null) { p.go.run(); return true; }
        }
        if (needsCheck(p)) return true;   // tapping elsewhere doesn't skip a page still waiting on its check
        next();
        return true;
    }

    private static boolean isAccept(int code) {
        return code == KeyEvent.KEYCODE_BUTTON_A || code == KeyEvent.KEYCODE_A
                || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                || code == KeyEvent.KEYCODE_SPACE || code == KeyEvent.KEYCODE_BUTTON_START;
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (isAccept(code) && e.getRepeatCount() == 0 && !holding) {
            holding = true;
            downAt = android.os.SystemClock.uptimeMillis();
            ui.postDelayed(tick, 40);
        }
        return true;
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        boolean wasHolding = holding;
        stopHold();
        if (finished) return true;
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_B:
                back();
                return true;
            case KeyEvent.KEYCODE_BUTTON_X:
            case KeyEvent.KEYCODE_BUTTON_Y: {
                Page p = pages.get(at);
                if (p.go != null) { p.go.run(); return true; }
                next();
                return true;
            }
            default:
                if (!isAccept(code)) return true;
                // Debug: on the very first page, a short press can skip the whole run at once.
                if (at == 0 && ShimConfig.skipAllFromFirstPage(this)) { done(); return true; }
                // A short press (wasHolding true, didn't reach the full hold) only advances a page
                // with nothing to wait for; a page with its own check needs that check, or a full
                // hold, which onHoldTick already handled.
                Page p = pages.get(at);
                if (wasHolding && !needsCheck(p)) next();
                return true;
        }
    }
}
