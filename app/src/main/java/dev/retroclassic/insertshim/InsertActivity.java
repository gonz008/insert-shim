package dev.retroclassic.insertshim;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Toast;

/** Cocoon launches this as the game's player. It plays the animation, then starts the real emulator. */
public class InsertActivity extends Activity implements InsertView.Listener {
    private GameRequest game;
    private InsertView view;
    private InsertSounds sounds;
    private boolean done, cancelled;
    private AppCloser closer;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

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

            // Cocoon's resume (double-press Home) relaunches the shim with the same game:
            // bring the running game back, with no animation and no restart.
            if (pkg != null && Session.isResume(this, game, pkg)) {
                try {
                    Launcher.start(this, game, true);
                    Session.remember(this, game);
                } catch (Launcher.LaunchError e) {
                    Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                }
                done = true;
                finish();
                overridePendingTransition(0, 0);
                return;
            }

            // A new game: close the emulator's previous session while the animation plays.
            if (pkg != null) closer = new AppCloser(pkg);
        }

        ArtFinder.Art art = ArtFinder.find(game.path, game.artPath, 220);
        sounds = new InsertSounds();
        view = new InsertView(this, ShimLogic.styleFor(game.platform), game.title, art.picture, art.logo, this);
        setContentView(view);
        hideSystemBars();
        view.begin();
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
                return true;
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BACK:
                done = true;
                cancelled = true;
                finish();
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP && view != null) {
            view.skip();
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override public void onLand() {
        if (!done && sounds != null) sounds.playTick();
    }

    @Override public void onInsert() {
        if (!done && sounds != null) sounds.playClunk();
    }

    @Override public void onFinished() {
        if (done) return;
        done = true;
        if (closer != null) closer.whenDone(this::launchAndFinish);
        else launchAndFinish();
    }

    private void launchAndFinish() {
        if (cancelled || isFinishing() || isDestroyed()) return;
        if (!game.preview) {
            Cover.show(this); // hides the emulator's white start screen
            try {
                Launcher.start(this, game);
                Session.remember(this, game);
            } catch (Launcher.LaunchError e) {
                Session.forget(this);
                Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
        finish();
        overridePendingTransition(0, 0);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (sounds != null) sounds.release();
    }
}
