package dev.retroclassic.insertshim;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * Shows the boot greeting full-screen over whatever is behind it (usually Cocoon starting up).
 * Any face button, Start/Select, Back or a tap dismisses it, and Cocoon carries on underneath.
 */
public class BootMessageActivity extends Activity {

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        BootMessageView v = new BootMessageView(this);
        v.setOnTouchListener((view, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) finishNow();
            return true;
        });
        setContentView(v);
    }

    private void finishNow() {
        finish();
        overridePendingTransition(0, android.R.anim.fade_out);
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BUTTON_START:
            case KeyEvent.KEYCODE_BUTTON_SELECT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_SPACE:
                finishNow();
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }
}
