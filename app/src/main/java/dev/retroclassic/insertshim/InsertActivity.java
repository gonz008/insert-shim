package dev.retroclassic.insertshim;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Toast;

import java.lang.ref.WeakReference;

/**
 * Cocoon launches this as the game's player. It plays the animation, then starts the real emulator.
 *
 * Overlay mode (when "display over other apps" is allowed): the animation is drawn in an overlay
 * window. The emulator starts at the "clunk" and loads underneath while the powered-on console
 * stays on screen, then the overlay fades straight into the game, with no black or grey screens.
 *
 * The activity is kept alive in the background afterwards, so Cocoon still sees its player as
 * running and its "back to game" (double-press Home) reaches the shim, which hands off to the
 * emulator.
 */
public class InsertActivity extends Activity implements InsertView.Listener {
    private static WeakReference<InsertActivity> current = new WeakReference<>(null);

    private GameRequest game;
    private InsertView view;
    private InsertSounds sounds;
    private boolean done, cancelled, launched;
    private AppCloser closer;

    private boolean overlay;
    private WindowManager wm;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ShimConfig.load(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        // Only one kept-alive session at a time.
        InsertActivity old = current.get();
        if (old != null && old != this) old.finishQuietly();
        current = new WeakReference<>(this);

        game = GameRequest.from(this, getIntent());
        if (!game.preview && !game.hasGame()) {
            done = true;
            if (Session.resumeRunning(this)) {
                finish();
                overridePendingTransition(0, 0);
                return;
            }
            Toast.makeText(this, "Insert Shim: no game was received.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        if (!game.preview) {
            String pkg = Launcher.packageFor(getPackageManager(), game.target);

            // The same game again while it's still running: bring it back, no animation, no restart.
            if (pkg != null && Session.isResume(this, game, pkg)) {
                try {
                    Launcher.start(this, game, true);
                    Session.remember(this, game);
                } catch (Launcher.LaunchError e) {
                    Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                }
                done = true;
                launched = true;
                moveTaskToBack(true);
                return;
            }

            // A new game: close the emulator's previous session while the animation plays.
            if (pkg != null) closer = new AppCloser(pkg);
        }

        ArtFinder.Art art = ArtFinder.find(game.path, game.artPath, 220);
        sounds = new InsertSounds();
        view = new InsertView(this, ShimLogic.styleFor(game.platform), game.title, art.picture, art.logo, this);
        view.setLogoArt(art.logoArt);

        overlay = !game.preview && Cover.allowed(this) && addOverlay(view);
        if (overlay) {
            view.setHoldAfterInsert(true);
            View black = new View(this);
            black.setBackgroundColor(Color.BLACK);
            setContentView(black);
        } else {
            setContentView(view);
        }
        hideSystemBars();
        view.begin();
    }

    private boolean addOverlay(View v) {
        wm = (WindowManager) getApplicationContext().getSystemService(WINDOW_SERVICE);
        if (wm == null) return false;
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
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void removeOverlay() {
        if (!overlay || view == null || wm == null) return;
        try {
            wm.removeView(view);
        } catch (RuntimeException ignored) {
            // already removed
        }
        overlay = false;
    }

    /** How long the console stays up while the emulator loads, before fading into the game. */
    private long loadHoldMs() {
        String p = game.platform == null ? "" : game.platform;
        switch (p) {
            case "psx": case "n64": case "nds": case "dreamcast": return 3600;
            default: return 2600;
        }
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    private void hideSystemBars() {
        WindowInsetsController c = getWindow().getInsetsController();
        if (c == null) return;
        c.hide(WindowInsets.Type.systemBars());
        c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }

    // A / Start / tap: skip to the game. B / Back: cancel and go back to Cocoon.
    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_BUTTON_START:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER:
                if (view != null) view.skip();
                if (overlay) launchSoon();
                return true;
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BACK:
                if (launched) return super.onKeyDown(keyCode, event);
                done = true;
                cancelled = true;
                removeOverlay();
                finish();
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP && view != null && !launched) {
            view.skip();
            if (overlay) launchSoon();
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override public void onLand() {
        if (!done && sounds != null) sounds.playTick();
    }

    @Override public void onInsert() {
        if (cancelled) return;
        if (sounds != null) sounds.playClunk();
        if (overlay) launchSoon();
    }

    /** Activity mode: the animation has faded to black. */
    @Override public void onFinished() {
        if (done) return;
        done = true;
        if (game.preview) {
            finish();
            overridePendingTransition(0, 0);
            return;
        }
        if (closer != null) closer.whenDone(this::launchNow);
        else launchNow();
    }

    /** Overlay mode: start the emulator now, underneath the animation. */
    private void launchSoon() {
        if (done) return;
        done = true;
        if (closer != null) closer.whenDone(this::launchNow);
        else launchNow();
    }

    private void launchNow() {
        if (cancelled || launched || isFinishing() || isDestroyed()) return;
        if (!overlay) Cover.show(this); // activity mode: hide the emulator's start screen
        try {
            Launcher.start(this, game);
            Session.remember(this, game);
            launched = true;
        } catch (Launcher.LaunchError e) {
            Session.forget(this);
            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            removeOverlay();
            finish();
            return;
        }
        if (overlay && view != null) {
            final View v = view;
            handler.postDelayed(() -> v.animate().alpha(0f).setDuration(350)
                    .withEndAction(this::removeOverlay).start(), loadHoldMs());
            handler.postDelayed(this::removeOverlay, loadHoldMs() + 2000); // safety net
        }
        // Stay alive in the background so Cocoon still sees the game as running.
        moveTaskToBack(true);
        overridePendingTransition(0, 0);
    }

    /** Cocoon brought the shim back ("back to game"): hand straight off to the running emulator. */
    @Override protected void onRestart() {
        super.onRestart();
        if (!launched) return;
        if (Session.resumeRunning(this)) {
            moveTaskToBack(true);
        } else {
            finishQuietly(); // the game has ended
        }
    }

    void finishQuietly() {
        cancelled = true;
        removeOverlay();
        finish();
        overridePendingTransition(0, 0);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        removeOverlay();
        if (sounds != null) sounds.release();
        if (current.get() == this) current = new WeakReference<>(null);
    }
}
