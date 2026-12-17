package dev.retroclassic.insertshim;

import android.app.Activity;
import android.graphics.Bitmap;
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
    private boolean done;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        game = GameRequest.from(this, getIntent());
        if (!game.preview && !game.hasGame()) {
            Toast.makeText(this, "Insert Shim: no game was received.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        Bitmap art = ArtFinder.find(game.path, game.artPath, 220);
        sounds = new InsertSounds();
        view = new InsertView(this, ShimLogic.styleFor(game.platform), game.title, art, this);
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
        if (!game.preview) {
            try {
                Launcher.start(this, game);
            } catch (Launcher.LaunchError e) {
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
