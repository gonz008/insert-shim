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
    private TextView counter, headCounter, imageState;
    private ImageView preview;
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

        final Switch kdbg = new Switch(this);
        kdbg.setText("  Cheat-code key readout (debug)");
        kdbg.setTextColor(Color.WHITE);
        kdbg.setChecked(ShimConfig.konamiDebug(this));
        kdbg.setOnCheckedChangeListener((v, on) -> ShimConfig.setKonamiDebug(this, on));
        col.addView(kdbg);
        col.addView(note("Flashes each button's key code at the bottom of the screen while pressing, so we can see what the pad actually sends. Turn off before gifting."));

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

        // picture
        col.addView(title("Picture", 16));
        preview = new ImageView(this);
        preview.setAdjustViewBounds(true);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams pv = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(160));
        preview.setLayoutParams(pv);
        preview.setBackgroundColor(0xFF15171C);
        col.addView(preview);
        imageState = note("");
        col.addView(imageState);
        LinearLayout picRow = new LinearLayout(this);
        picRow.setOrientation(LinearLayout.HORIZONTAL);
        Button choose = button("Choose image", v -> pickImage());
        Button useDefault = button("Use default", v -> {
            ShimConfig.clearBootImage(this);
            refreshPreview();
        });
        picRow.addView(choose, rowItem());
        picRow.addView(useDefault, rowItem());
        col.addView(picRow);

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

        // preview + done
        col.addView(space(16));
        col.addView(button("Preview boot message", v ->
                startActivity(new Intent(this, BootMessageActivity.class))));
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

    private void refreshPreview() {
        if (ShimConfig.hasBootImage(this)) {
            preview.setImageBitmap(BitmapFactory.decodeFile(ShimConfig.bootImageFile(this).getPath()));
            imageState.setText("Using your uploaded image.");
        } else {
            preview.setImageResource(R.drawable.boot_default);
            imageState.setText("Using the built-in default. Choose an image to replace it.");
        }
    }

    private void pickImage() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(i, "Pick a boot image"), REQ_IMAGE);
        } catch (Exception e) {
            Toast.makeText(this, "No image picker found", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_IMAGE || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try (InputStream in = getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(ShimConfig.bootImageFile(this))) {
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
            ShimConfig.clearBootImage(this);
        }
        // reject anything that didn't decode as an image
        if (ShimConfig.hasBootImage(this)
                && BitmapFactory.decodeFile(ShimConfig.bootImageFile(this).getPath()) == null) {
            ShimConfig.clearBootImage(this);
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
