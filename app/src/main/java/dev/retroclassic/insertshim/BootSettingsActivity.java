package dev.retroclassic.insertshim;

import android.app.Activity;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * The hidden boot-message settings, reached by the cheat code (or a long-press on the Insert Shim
 * title). Turn the greeting on or off, write the message, choose and crop the picture, pick its
 * side, and preview it. Everything saves as you change it.
 */
public class BootSettingsActivity extends Activity {

    private static final int REQ_IMAGE = 71;
    private TextView counter, headCounter;
    private ImageView[] previews;
    private TextView[] states;
    private int pickingFor;
    private Button sideBtn, cropBtn;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF0B0C10);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(18);
        col.setPadding(pad, pad, pad, pad);

        col.addView(title("Boot message", 22));
        col.addView(note("Shown over Cocoon each time the Retroid starts up. Hidden behind the cheat code."));

        final Switch enable = new Switch(this);
        enable.setText("  Show boot message on startup");
        enable.setTextColor(Color.WHITE);
        enable.setChecked(ShimConfig.bootEnabled(this));
        enable.setOnCheckedChangeListener((v, on) -> ShimConfig.setBootEnabled(this, on));
        col.addView(space(10));
        col.addView(enable);

        final Switch wake = new Switch(this);
        wake.setText("  Also show on wake \u2014 power button (debug)");
        wake.setTextColor(Color.WHITE);
        wake.setChecked(ShimConfig.bootOnWake(this));
        wake.setOnCheckedChangeListener((v, on) -> ShimConfig.setBootOnWake(this, on));
        col.addView(wake);
        col.addView(note("Debug helper: with the message on, it also plays each time the screen wakes. Turn off before gifting."));

        final Switch skipAll = new Switch(this);
        skipAll.setText("  Skip all screens \u2014 A on the first screen (debug)");
        skipAll.setTextColor(Color.WHITE);
        skipAll.setChecked(ShimConfig.skipAllFromFirstPage(this));
        skipAll.setOnCheckedChangeListener((v, on) -> ShimConfig.setSkipAllFromFirstPage(this, on));
        col.addView(skipAll);
        col.addView(note("Debug helper: while this is on, a single press of A on the welcome page skips straight to Cocoon, instead of paging through Wi-Fi and the store. Turn off before gifting."));

        // how long to let the launcher's intro film run before the welcome appears
        col.addView(title("Longest wait for Cocoon's intro film", 16));
        final EditText film = new EditText(this);
        film.setTextColor(Color.WHITE);
        film.setHintTextColor(Color.GRAY);
        film.setHint("60");
        film.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        film.setText(String.valueOf(ShimConfig.filmSeconds(this)));
        film.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) {
                try {
                    String t = e.toString().trim();
                    if (!t.isEmpty()) ShimConfig.setFilmSeconds(BootSettingsActivity.this, Integer.parseInt(t));
                } catch (NumberFormatException ignored) { }
            }
        });
        col.addView(film);
        col.addView(note("On a real boot the welcome waits for Cocoon's splash to finish, by listening for "
                + "its sound to stop \u2014 so it follows the real film rather than a guessed length. That "
                + "matters because the splash is a 7s intro, then a loop that keeps going until your library "
                + "has loaded, then a short ending, so it's never the same length twice.\n\n"
                + "Measured from Cocoon 3.13 itself: a 7.1s intro, a 13.0s loop, a 1.0s ending \u2014 so the "
                + "film can only ever end at about 8s, 21s, 34s, 47s or 60s, depending on how many times "
                + "the loop goes round while your library loads.\n\n"
                + "This number is only the longest it will ever wait, for when the sound never stops \u2014 a "
                + "muted splash, or Cocoon's background music left on. It gets rounded down to one of those "
                + "endings, so it never cuts off mid-loop. Doesn't apply to the wake-up toggle."));

        // headline
        col.addView(title("Headline", 16));
        final EditText head = new EditText(this);
        head.setTextColor(Color.WHITE);
        head.setHint(ShimConfig.TITLE_DEFAULT);
        head.setHintTextColor(0x66FFFFFF);
        head.setSingleLine(true);
        head.setFilters(new InputFilter[]{new InputFilter.LengthFilter(ShimConfig.TITLE_MAX)});
        head.setText(ShimConfig.bootTitle(this));
        col.addView(head);
        headCounter = new TextView(this);
        headCounter.setTextColor(0x99FFFFFF);
        headCounter.setGravity(Gravity.END);
        col.addView(headCounter);
        headCounter.setText(head.getText().length() + " / " + ShimConfig.TITLE_MAX);
        head.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                ShimConfig.setBootTitle(BootSettingsActivity.this, s.toString());
                headCounter.setText(s.length() + " / " + ShimConfig.TITLE_MAX);
            }
        });
        col.addView(note("Shown above the message, bigger and bold. Leave empty for no headline."));

        // message
        col.addView(title("Message", 16));
        final EditText msg = new EditText(this);
        msg.setTextColor(Color.WHITE);
        msg.setHint("Happy birthday! Enjoy your Retroid.");
        msg.setHintTextColor(0x66FFFFFF);
        msg.setFilters(new InputFilter[]{new InputFilter.LengthFilter(ShimConfig.MESSAGE_MAX)});
        msg.setText(ShimConfig.bootText(this));
        col.addView(msg);
        counter = new TextView(this);
        counter.setTextColor(0x99FFFFFF);
        counter.setGravity(Gravity.END);
        col.addView(counter);
        updateCounter(msg.getText().length());
        msg.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                ShimConfig.setBootText(BootSettingsActivity.this, s.toString());
                updateCounter(s.length());
            }
        });

        // one picture per page of the welcome run
        col.addView(title("Pictures", 16));
        col.addView(note("Each page of the welcome run has its own picture. Leave one alone to use "
                + "the built-in artwork."));
        previews = new ImageView[ShimConfig.PAGE_KEYS.length];
        states = new TextView[ShimConfig.PAGE_KEYS.length];
        for (int i = 0; i < ShimConfig.PAGE_KEYS.length; i++) {
            final int idx = i;
            col.addView(title(ShimConfig.PAGE_NAMES[i], 14));
            ImageView iv = new ImageView(this);
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120)));
            iv.setBackgroundColor(0xFF15171C);
            col.addView(iv);
            previews[i] = iv;
            states[i] = note("");
            col.addView(states[i]);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.addView(button("Choose", v -> pickImage(idx)), rowItem());
            row.addView(button("Use default", v -> {
                ShimConfig.clearPageImage(this, ShimConfig.PAGE_KEYS[idx]);
                refreshPreview();
            }), rowItem());
            col.addView(row);
        }

        // side + crop
        sideBtn = button("", v -> {
            ShimConfig.setBootSide(this, ShimConfig.bootSide(this) == ShimConfig.SIDE_LEFT
                    ? ShimConfig.SIDE_RIGHT : ShimConfig.SIDE_LEFT);
            refreshSide();
        });
        cropBtn = button("", v -> {
            ShimConfig.setBootCrop(this, (ShimConfig.bootCrop(this) + 1) % 3);
            refreshCrop();
        });
        col.addView(title("Layout", 16));
        col.addView(sideBtn);
        col.addView(cropBtn);
        refreshSide();
        refreshCrop();

        // placeholder: where to tell the home server a new owner joined
        col.addView(title("Invite endpoint (not wired up yet)", 16));
        final EditText hook = new EditText(this);
        hook.setTextColor(Color.WHITE);
        hook.setHint("https://… leave empty for now");
        hook.setHintTextColor(0x66FFFFFF);
        hook.setSingleLine(true);
        hook.setText(ShimConfig.inviteHook(this));
        col.addView(hook);
        hook.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { ShimConfig.setInviteHook(BootSettingsActivity.this, s.toString()); }
        });
        col.addView(note("Placeholder. Nothing is sent yet; the server side still has to be built."));

        // replay + preview + done
        col.addView(space(16));
        col.addView(button("Play the welcome run again at next boot", v -> {
            ShimConfig.setWelcomeSeen(this, false);
            ShimConfig.setBootEnabled(this, true);
            Toast.makeText(this, "It will play on the next boot.", Toast.LENGTH_SHORT).show();
        }));
        col.addView(button("Preview the welcome run", v ->
                startActivity(new Intent(this, WelcomeActivity.class))));
        col.addView(button("Done", v -> finish()));

        refreshPreview();
        scroll.addView(col);
        setContentView(scroll);
    }

    private void updateCounter(int n) {
        counter.setText(n + " / " + ShimConfig.MESSAGE_MAX);
    }

    private void refreshSide() {
        sideBtn.setText("Picture side:  " + (ShimConfig.bootSide(this) == ShimConfig.SIDE_LEFT ? "Left" : "Right"));
    }

    private void refreshCrop() {
        int c = ShimConfig.bootCrop(this);
        String s = c == ShimConfig.CROP_START ? "Start (top/left)" : c == ShimConfig.CROP_END ? "End (bottom/right)" : "Center";
        cropBtn.setText("Crop:  " + s);
    }

    private static final int[] DEFAULT_ART = {
            R.drawable.boot_default, R.drawable.wifi_default, R.drawable.store_default};

    private void refreshPreview() {
        for (int i = 0; i < ShimConfig.PAGE_KEYS.length; i++) {
            String key = ShimConfig.PAGE_KEYS[i];
            if (ShimConfig.hasPageImage(this, key)) {
                previews[i].setImageBitmap(BitmapFactory.decodeFile(ShimConfig.pageImage(this, key).getPath()));
                states[i].setText("Your own picture.");
            } else {
                previews[i].setImageResource(DEFAULT_ART[i]);
                states[i].setText("Built-in artwork.");
            }
        }
    }

    private void pickImage(int idx) {
        pickingFor = idx;
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(i, "Pick a picture"), REQ_IMAGE);
        } catch (Exception e) {
            Toast.makeText(this, "No image picker found", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_IMAGE || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        final String key = ShimConfig.PAGE_KEYS[Math.max(0, Math.min(pickingFor, ShimConfig.PAGE_KEYS.length - 1))];
        try (InputStream in = getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(ShimConfig.pageImage(this, key))) {
            byte[] buf = new byte[8192];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                total += n;
                if (total > 16 * 1024 * 1024) break;        // keep it sane
            }
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't read that image", Toast.LENGTH_SHORT).show();
            ShimConfig.clearPageImage(this, key);
        }
        // reject anything that didn't decode as an image
        if (ShimConfig.hasPageImage(this, key)
                && BitmapFactory.decodeFile(ShimConfig.pageImage(this, key).getPath()) == null) {
            ShimConfig.clearPageImage(this, key);
            Toast.makeText(this, "That file isn't a usable image", Toast.LENGTH_SHORT).show();
        }
        refreshPreview();
    }

    // ---- tiny UI helpers

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView title(String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(sp);
        t.setPadding(0, dp(16), 0, dp(4));
        return t;
    }

    private TextView note(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(0x99FFFFFF);
        t.setTextSize(13);
        return t;
    }

    private TextView space(int h) {
        TextView t = new TextView(this);
        t.setHeight(dp(h));
        return t;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout.LayoutParams rowItem() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(2), 0, dp(2), 0);
        return lp;
    }
}
