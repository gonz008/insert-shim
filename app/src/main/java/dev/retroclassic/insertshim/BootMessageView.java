package dev.retroclassic.insertshim;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;

/**
 * The boot greeting: a picture on one side (a quarter to a third of the width, picked from its
 * shape) and a short message beside it, over a dark scrim. The picture is cropped to fill its
 * panel, aligned by the chosen crop. Drawn in code so it needs no layout files.
 */
public class BootMessageView extends View {

    private final Bitmap image;
    private final String message, title;
    private final int side, crop;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public BootMessageView(Context c) {
        super(c);
        Bitmap b = null;
        if (ShimConfig.hasBootImage(c)) b = BitmapFactory.decodeFile(ShimConfig.bootImageFile(c).getPath());
        if (b == null) b = BitmapFactory.decodeResource(getResources(), R.drawable.boot_default);
        image = b;
        String m = ShimConfig.bootText(c);
        message = m == null ? "" : m;
        String t = ShimConfig.bootTitle(c);
        title = t == null ? "" : t.trim();
        side = ShimConfig.bootSide(c);
        crop = ShimConfig.bootCrop(c);
        textPaint.setColor(Color.WHITE);
        titlePaint.setColor(Color.WHITE);
        titlePaint.setTypeface(android.graphics.Typeface.create(
                android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD));
        hintPaint.setColor(0x99FFFFFF);
    }

    /** Width of the image panel: ~1/4 for a tall picture, up to ~1/3 for a wide one. */
    private float panelFraction() {
        if (image == null || image.getHeight() == 0) return 0.28f;
        float ar = image.getWidth() / (float) image.getHeight();
        if (ar <= 0.9f) return 0.25f;
        if (ar >= 1.6f) return 0.33f;
        return 0.25f + (ar - 0.9f) / (1.6f - 0.9f) * (0.33f - 0.25f);
    }

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;

        paint.setColor(0xF2090A0E);                 // scrim
        canvas.drawRect(0, 0, w, h, paint);

        float margin = Math.min(w, h) * 0.06f;
        float panelW = panelFraction() * w;
        boolean left = side == ShimConfig.SIDE_LEFT;
        RectF panel = left
                ? new RectF(margin, margin, margin + panelW, h - margin)
                : new RectF(w - margin - panelW, margin, w - margin, h - margin);

        // image, cropped to cover the panel, aligned by the crop choice along its long axis
        if (image != null) {
            float round = Math.min(panel.width(), panel.height()) * 0.06f;
            canvas.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(panel, round, round, android.graphics.Path.Direction.CW);
            canvas.clipPath(clip);
            Rect src = coverSource(image.getWidth(), image.getHeight(), panel.width(), panel.height());
            canvas.drawBitmap(image, src, panel, paint);
            canvas.restore();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, margin * 0.03f));
            paint.setColor(0x33FFFFFF);
            canvas.drawRoundRect(panel, round, round, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        // headline then message, as one block in the remaining area, vertically centred
        float tx0 = left ? panel.right + margin : margin;
        float tx1 = left ? w - margin : panel.left - margin;
        int tw = Math.max(1, (int) (tx1 - tx0));

        StaticLayout titleLayout = null;
        float gap = 0f;
        if (!title.isEmpty()) {
            fitSize(titlePaint, title, tw, h * 0.30f, 0.20f, 22f, 120f);
            titleLayout = StaticLayout.Builder.obtain(title, 0, title.length(), titlePaint, tw)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).build();
            gap = titlePaint.getTextSize() * 0.36f;
        }
        float used = titleLayout == null ? 0f : titleLayout.getHeight() + gap;
        StaticLayout layout = null;
        if (!message.isEmpty()) {
            fitSize(textPaint, message, tw, Math.max(h * 0.16f, h * 0.62f - used), 0.11f, 16f, 72f);
            layout = StaticLayout.Builder.obtain(message, 0, message.length(), textPaint, tw)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).build();
        }
        float total = used + (layout == null ? 0f : layout.getHeight());
        canvas.save();
        canvas.translate(tx0, (h - total) / 2f);
        if (titleLayout != null) {
            titleLayout.draw(canvas);
            canvas.translate(0, titleLayout.getHeight() + gap);
        }
        if (layout != null) layout.draw(canvas);
        canvas.restore();

        hintPaint.setTextSize(Math.max(12f, h * 0.028f));
        String hint = "Press A to continue";
        float hw = hintPaint.measureText(hint);
        canvas.drawText(hint, (w - hw) / 2f, h - margin * 0.6f, hintPaint);
    }

    /** The sub-rectangle of the image that, scaled, covers the panel; aligned by the crop. */
    private Rect coverSource(int iw, int ih, float pw, float ph) {
        float scale = Math.max(pw / iw, ph / ih);
        float needW = pw / scale, needH = ph / scale;         // in image pixels
        float extraX = iw - needW, extraY = ih - needH;
        float gx = crop == ShimConfig.CROP_START ? 0f : crop == ShimConfig.CROP_END ? 1f : 0.5f;
        float gy = gx;                                         // same gravity on whichever axis has slack
        int l = Math.round(extraX * gx), t = Math.round(extraY * gy);
        return new Rect(l, t, l + Math.round(needW), t + Math.round(needH));
    }

    /** Sets the paint's text size to the largest that fits `text` in `w` by `maxH`. */
    private void fitSize(TextPaint p, String text, int w, float maxH, float base, float min, float max) {
        float size = Math.min(w, (int) maxH) * base;
        size = Math.max(min, Math.min(size, max));
        for (int i = 0; i < 10; i++) {
            p.setTextSize(size);
            StaticLayout l = StaticLayout.Builder.obtain(text.isEmpty() ? " " : text, 0,
                    text.isEmpty() ? 1 : text.length(), p, w)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).build();
            if (l.getHeight() <= maxH || size <= min) break;
            size *= 0.88f;
        }
    }
}
