package dev.retroclassic.insertshim;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;

/**
 * One page of the welcome run: a picture down one side, a bold headline, the body text, and up to
 * two tappable chips along the bottom (an action, and Skip). The side and crop follow the owner's
 * settings, so every page is laid out the same way.
 */
class WelcomePageView extends View {

    private Bitmap image;
    private String title = "", body = "", action = "", hint = "";
    private final int side, crop;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint chipText = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    /** Where the chips ended up, so the activity can tell what was tapped. */
    final RectF actionRect = new RectF(), skipRect = new RectF();
    /** 0..1: how far through the hold-to-skip we are. The Skip chip fills up as it goes. */
    float skipProgress;

    WelcomePageView(Context c) {
        super(c);
        side = ShimConfig.bootSide(c);
        crop = ShimConfig.bootCrop(c);
        textPaint.setColor(Color.WHITE);
        titlePaint.setColor(Color.WHITE);
        titlePaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        chipText.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    }

    void setPage(Bitmap image, String title, String body, String action, String hint) {
        this.image = image;
        this.title = title == null ? "" : title.trim();
        this.body = body == null ? "" : body;
        this.action = action == null ? "" : action;
        this.hint = hint == null ? "" : hint;
        invalidate();
    }

    /** Width of the picture panel: ~1/4 for a tall picture, up to ~1/3 for a wide one. */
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
        actionRect.setEmpty();
        skipRect.setEmpty();

        paint.setColor(0xF2090A0E);
        canvas.drawRect(0, 0, w, h, paint);

        float margin = Math.min(w, h) * 0.06f;
        float panelW = panelFraction() * w;
        boolean left = side == ShimConfig.SIDE_LEFT;
        RectF panel = left
                ? new RectF(margin, margin, margin + panelW, h - margin)
                : new RectF(w - margin - panelW, margin, w - margin, h - margin);

        if (image != null) {
            float round = Math.min(panel.width(), panel.height()) * 0.06f;
            canvas.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(panel, round, round, android.graphics.Path.Direction.CW);
            canvas.clipPath(clip);
            canvas.drawBitmap(image,
                    coverSource(image.getWidth(), image.getHeight(), panel.width(), panel.height()),
                    panel, paint);
            canvas.restore();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, margin * 0.03f));
            paint.setColor(0x33FFFFFF);
            canvas.drawRoundRect(panel, round, round, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        float tx0 = left ? panel.right + margin : margin;
        float tx1 = left ? w - margin : panel.left - margin;
        int tw = Math.max(1, (int) (tx1 - tx0));
        float chipsTop = h - margin * 0.5f - chipHeight(h) - margin * 0.5f;

        StaticLayout titleLayout = null;
        float gap = 0f;
        if (!title.isEmpty()) {
            fit(titlePaint, title, tw, h * 0.26f, 0.20f, 22f, 110f);
            titleLayout = layout(title, titlePaint, tw);
            gap = titlePaint.getTextSize() * 0.36f;
        }
        float used = titleLayout == null ? 0f : titleLayout.getHeight() + gap;
        StaticLayout bodyLayout = null;
        if (!body.isEmpty()) {
            fit(textPaint, body, tw, Math.max(h * 0.16f, h * 0.56f - used), 0.085f, 15f, 58f);
            bodyLayout = layout(body, textPaint, tw);
        }
        float total = used + (bodyLayout == null ? 0f : bodyLayout.getHeight());
        float ty = Math.max(margin, (chipsTop - total) / 2f);
        canvas.save();
        canvas.translate(tx0, ty);
        if (titleLayout != null) {
            titleLayout.draw(canvas);
            canvas.translate(0, titleLayout.getHeight() + gap);
        }
        if (bodyLayout != null) bodyLayout.draw(canvas);
        canvas.restore();

        // chips along the bottom of the text column
        float ch = chipHeight(h), cy = h - margin * 0.5f - ch;
        float x = tx0;
        if (!action.isEmpty()) x = chip(canvas, actionRect, x, cy, ch, action, 0xFF2F6BD8, Color.WHITE);
        String skipLabel = skipProgress > 0.02f ? "Keep holding to skip" : "Hold A to skip";
        chip(canvas, skipRect, Math.max(x, tx0), cy, ch, skipLabel, 0x33FFFFFF, 0xCCFFFFFF);
        if (skipProgress > 0f) {                       // the chip fills as the hold goes on
            canvas.save();
            canvas.clipRect(skipRect.left, skipRect.top,
                    skipRect.left + skipRect.width() * Math.min(1f, skipProgress), skipRect.bottom);
            chipPaint.setColor(0xFF2F6BD8);
            canvas.drawRoundRect(skipRect, ch / 2f, ch / 2f, chipPaint);
            chipText.setTextSize(ch * 0.40f);
            chipText.setColor(Color.WHITE);
            Paint.FontMetrics fm2 = chipText.getFontMetrics();
            canvas.drawText(skipLabel, skipRect.left + ch * 0.52f,
                    skipRect.top + ch / 2f - (fm2.ascent + fm2.descent) / 2f, chipText);
            canvas.restore();
        }
        if (!hint.isEmpty()) {
            chipText.setTextSize(Math.max(11f, h * 0.026f));
            chipText.setColor(0x80FFFFFF);
            canvas.drawText(hint, tx0, cy - ch * 0.35f, chipText);
        }
    }

    private float chipHeight(int h) { return Math.max(34f, h * 0.085f); }

    /** Draws one chip, records where it is, and returns the x to carry on from. */
    private float chip(Canvas c, RectF out, float x, float y, float h,
                       String text, int bg, int fg) {
        chipText.setTextSize(h * 0.40f);
        chipText.setColor(fg);
        float padX = h * 0.52f;
        float w = chipText.measureText(text) + padX * 2;
        out.set(x, y, x + w, y + h);
        chipPaint.setColor(bg);
        c.drawRoundRect(out, h / 2f, h / 2f, chipPaint);
        Paint.FontMetrics fm = chipText.getFontMetrics();
        c.drawText(text, x + padX, y + h / 2f - (fm.ascent + fm.descent) / 2f, chipText);
        return out.right + h * 0.32f;
    }

    private StaticLayout layout(String s, TextPaint p, int w) {
        return StaticLayout.Builder.obtain(s, 0, s.length(), p, w)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).build();
    }

    private void fit(TextPaint p, String text, int w, float maxH, float base, float min, float max) {
        float size = Math.min(w, (int) maxH) * base;
        size = Math.max(min, Math.min(size, max));
        for (int i = 0; i < 10; i++) {
            p.setTextSize(size);
            if (layout(text.isEmpty() ? " " : text, p, w).getHeight() <= maxH || size <= min) break;
            size *= 0.88f;
        }
    }

    private Rect coverSource(int iw, int ih, float pw, float ph) {
        float scale = Math.max(pw / iw, ph / ih);
        float needW = pw / scale, needH = ph / scale;
        float extraX = iw - needW, extraY = ih - needH;
        float g = crop == ShimConfig.CROP_START ? 0f : crop == ShimConfig.CROP_END ? 1f : 0.5f;
        int l = Math.round(extraX * g), t = Math.round(extraY * g);
        return new Rect(l, t, l + Math.round(needW), t + Math.round(needH));
    }
}
