package dev.retroclassic.insertshim;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * What this pad actually sends.
 *
 * Worth having because the two input paths are not the same. A focused screen like this one gets
 * both key events and motion events, so a D-pad reported as a hat axis shows up here. An
 * accessibility service only ever receives key events, so anything arriving as a hat axis is
 * invisible to it — which is the likeliest reason the old cheat code saw the face buttons but
 * never the D-pad.
 *
 * Press everything once and read the two lists: whatever appears under KEY can be used globally,
 * whatever appears under MOTION cannot, at least not without reading /dev/input as root.
 */
public class InputTestActivity extends Activity {

    private TextView out;
    private final List<String> lines = new ArrayList<>();
    private final java.util.LinkedHashSet<String> seenKeys = new java.util.LinkedHashSet<>();
    private final java.util.LinkedHashSet<String> seenMotion = new java.util.LinkedHashSet<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF101216);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        col.setPadding(pad, pad, pad, pad);

        TextView head = new TextView(this);
        head.setText("Input test");
        head.setTextColor(Color.WHITE);
        head.setTextSize(22);
        head.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(head);

        TextView note = new TextView(this);
        note.setText("Press every button and push the D-pad in all four directions.\n\n"
                + "KEY = a real key event. These can be caught anywhere on the device.\n"
                + "MOTION = an axis (a hat). These never reach an accessibility service, so they "
                + "can't be used for a global shortcut.\n\n"
                + "Press Back twice to leave.");
        note.setTextColor(0xCCFFFFFF);
        note.setTextSize(13);
        note.setPadding(0, pad / 2, 0, pad / 2);
        col.addView(note);

        out = new TextView(this);
        out.setTextColor(0xFFB8E0B8);
        out.setTextSize(13);
        out.setTypeface(android.graphics.Typeface.MONOSPACE);
        col.addView(out);

        sv.addView(col);
        setContentView(sv);
        render();
    }

    private void add(String s) {
        lines.add(0, s);
        while (lines.size() > 18) lines.remove(lines.size() - 1);
        render();
    }

    private void render() {
        StringBuilder sb = new StringBuilder();
        sb.append("KEYS SEEN: ").append(seenKeys.isEmpty() ? "(none yet)" : String.join(", ", seenKeys));
        sb.append("\n\nAXES SEEN: ").append(seenMotion.isEmpty() ? "(none yet)" : String.join(", ", seenMotion));
        sb.append("\n\n--- recent ---\n");
        for (String l : lines) sb.append(l).append('\n');
        out.setText(sb);
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK) return super.onKeyDown(code, e);
        String name = KeyEvent.keyCodeToString(code);
        seenKeys.add(name.replace("KEYCODE_", "") + "(" + code + ")");
        add("KEY down  " + code + "  " + name + "  from " + source(e.getDeviceId()));
        return true;
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK) return super.onKeyUp(code, e);
        add("KEY up    " + code + "  " + KeyEvent.keyCodeToString(code));
        return true;
    }

    /** Hat axes and sticks arrive here, not as key events. */
    @Override public boolean onGenericMotionEvent(MotionEvent e) {
        int[] axes = {MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y,
                MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ};
        String[] names = {"HAT_X", "HAT_Y", "X", "Y", "Z", "RZ"};
        for (int i = 0; i < axes.length; i++) {
            float v = e.getAxisValue(axes[i]);
            if (Math.abs(v) > 0.45f) {
                seenMotion.add(names[i]);
                add("MOTION    " + names[i] + " = " + String.format("%.2f", v)
                        + "   (a hat/stick, not a key)");
            }
        }
        return true;
    }

    private String source(int deviceId) {
        try {
            InputDevice d = InputDevice.getDevice(deviceId);
            return d == null ? "?" : d.getName();
        } catch (Exception e) {
            return "?";
        }
    }
}
