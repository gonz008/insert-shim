package dev.retroclassic.insertshim;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * The welcome run shown on a new unit: the owner's message, then getting online, the private
 * network, and the store sign-in. Each page has its picture down the chosen side.
 *
 * Every page can be skipped (the Skip chip, or holding any button), and the whole run can only be
 * entered once per boot. Cocoon is held back while this runs so its intro film plays afterwards
 * rather than underneath.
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

    private final List<Page> pages = new ArrayList<>();
    private WelcomePageView view;
    private int at;
    private long downAt;
    private boolean finished;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        buildPages();
        view = new WelcomePageView(this);
        setContentView(view);
        show();
        Cocoon.hold(this);           // keep the launcher's film until we're done
    }

    private void buildPages() {
        String title = ShimConfig.bootTitle(this), msg = ShimConfig.bootText(this);
        pages.add(new Page("welcome", R.drawable.boot_default,
                title.isEmpty() ? "Welcome" : title,
                msg.isEmpty() ? "Everything is set up and ready to play." : msg,
                "", "Tap anywhere, or press A, to carry on"));

        Page wifi = new Page("wifi", R.drawable.wifi_default, "Get online",
                "Join your Wi-Fi so the console can fetch box art, updates and your games library.\n\n"
                        + "You only need to do this once at home.",
                "Open Wi-Fi settings", "Tap anywhere, or press A, to carry on");
        wifi.go = () -> open(new Intent(Settings.ACTION_WIFI_SETTINGS));
        pages.add(wifi);

        Page ts = new Page("tailscale", R.drawable.tailscale_default, "Join the private network",
                "Tailscale puts this console on a private network, so it can reach the home server "
                        + "from anywhere without opening anything to the internet.\n\n"
                        + "Sign in, and an invite will be sent across for you.",
                "Open Tailscale", "Tap anywhere, or press A, to carry on");
        ts.go = () -> {
            Intent i = getPackageManager().getLaunchIntentForPackage("com.tailscale.ipn");
            if (i != null) open(i);
            else open(new Intent(Intent.ACTION_VIEW, Uri.parse("https://tailscale.com/download/android")));
            Invite.request(this);     // placeholder until the server side exists
        };
        pages.add(ts);

        Page store = new Page("store", R.drawable.store_default, "Sign in to the store",
                "Signing in to Google Play lets you install and update apps on your own.\n\n"
                        + "A few apps keep their own separate sign-in as well — Plex is one — so "
                        + "those will ask for their own account the first time you open them.",
                "Open store sign-in", "Tap anywhere, or press A, to finish");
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
    }

    private void next() {
        if (at + 1 < pages.size()) { at++; show(); } else done();
    }

    private void back() {
        if (at > 0) { at--; show(); } else done();
    }

    private void done() {
        if (finished) return;
        finished = true;
        ShimConfig.setWelcomeSeen(this, true);
        Cocoon.release(this);        // now let the launcher come up and play its film
        finish();
        overridePendingTransition(0, android.R.anim.fade_out);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_UP) return true;
        float x = e.getX(), y = e.getY();
        if (view.skipRect.contains(x, y)) { done(); return true; }
        if (view.actionRect.contains(x, y)) {
            Page p = pages.get(at);
            if (p.go != null) { p.go.run(); return true; }
        }
        next();
        return true;
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (e.getRepeatCount() == 0) downAt = android.os.SystemClock.uptimeMillis();
        // holding any button for a moment skips the whole run
        if (android.os.SystemClock.uptimeMillis() - downAt > 1000) { done(); return true; }
        return true;
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        boolean held = android.os.SystemClock.uptimeMillis() - downAt > 1000;
        if (held) { done(); return true; }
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
                next();
                return true;
        }
    }
}
