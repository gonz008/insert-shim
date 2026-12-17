package dev.retroclassic.insertshim;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/**
 * The insert animation, drawn in code:
 * drop in (0-380 ms) -> hold so the label reads (380-900) -> slide into the slot (900-1250, clunk)
 * -> power light on -> fade to black (1450-1750) -> hand off.
 */
final class InsertView extends View {

    interface Listener {
        void onLand();
        void onInsert();
        void onFinished();
    }

    static final long T_LAND = 380, T_HOLD = 900, T_INSERT = 1250, T_FADE = 1450, T_END = 1750;

    private final ShimLogic.Style style;
    private String title;
    private Bitmap art;
    private Bitmap logo;
    private final Listener listener;

    private long start = -1;
    /** Overlay mode: after the insert, keep showing the powered-on console instead of fading to black. */
    private boolean holdAfterInsert;

    void setHoldAfterInsert(boolean hold) { holdAfterInsert = hold; }
    private boolean landed, inserted, finished;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint labelText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF cartRect = new RectF();
    private final RectF shadowRect = new RectF();
    private final RectF logoDst = new RectF();
    private final RectF labelRect = new RectF();
    private final Path path = new Path();
    private final Rect src = new Rect();

    private StaticLayout labelLayout;
    private float labelLayoutWidth = -1;

    InsertView(Context context, ShimLogic.Style style, String title, Bitmap art, Bitmap logo, Listener listener) {
        super(context);
        this.style = style;
        this.title = title == null ? "" : title;
        this.art = art;
        this.logo = logo;
        this.listener = listener;
        stroke.setStyle(Paint.Style.STROKE);
        labelText.setColor(0xFF1A1A1E);
        labelText.setFakeBoldText(true);
        setKeepScreenOn(true);
    }

    /** Fills in the label after the animation has started (when the game is identified late). */
    void setLabel(String title, Bitmap art, Bitmap logo) {
        this.title = title == null ? "" : title;
        this.art = art;
        this.logo = logo;
        labelLayout = null;
        labelLayoutWidth = -1;
        postInvalidateOnAnimation();
    }

    void begin() {
        start = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    /** Jump straight to the hand-off without playing the sounds. */
    void skip() {
        if (finished) return;
        landed = true;
        inserted = true;
        start = SystemClock.uptimeMillis() - (holdAfterInsert ? T_INSERT + 200 : T_END);
        postInvalidateOnAnimation();
    }

    // ------------------------------------------------------------------ easing

    private static float clamp01(float x) { return x < 0 ? 0 : (x > 1 ? 1 : x); }

    private static float easeOutBack(float x) {
        float c1 = 1.70158f, c3 = c1 + 1;
        float p = x - 1;
        return 1 + c3 * p * p * p + c1 * p * p;
    }

    private static float easeInCubic(float x) { return x * x * x; }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    // ------------------------------------------------------------------- frame

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        long t = start < 0 ? 0 : SystemClock.uptimeMillis() - start;

        drawBackground(canvas, w, h);

        // Size the media so it takes about 46% of the screen height.
        float unit = (h * 0.46f) / Math.max(style.height, style.width * 0.75f);
        float mw = style.width * unit, mh = style.height * unit;
        float slotY = h * 0.70f;
        float cx = w / 2f;

        float restTop = slotY + mh * 0.10f - mh;   // sitting just in the slot
        float inTop = slotY - mh * 0.14f;          // nearly all the way in
        float top;
        if (t < T_LAND) {
            top = lerp(-mh - 20, restTop, easeOutBack(clamp01(t / (float) T_LAND)));
        } else if (t < T_HOLD) {
            float bob = (float) Math.sin((t - T_LAND) / 140.0) * mh * 0.008f;
            top = restTop + bob;
        } else if (t < T_INSERT) {
            top = lerp(restTop, inTop, easeInCubic(clamp01((t - T_HOLD) / (float) (T_INSERT - T_HOLD))));
        } else {
            top = inTop;
        }

        // Screen shake right after the clunk.
        float shake = 0;
        if (t >= T_INSERT && t < T_INSERT + 200) {
            float k = 1 - (t - T_INSERT) / 200f;
            shake = (float) Math.sin((t - T_INSERT) / 9.0) * h * 0.006f * k;
        }
        canvas.save();
        canvas.translate(0, shake);

        // Media, clipped at the slot so it disappears into the console.
        canvas.save();
        canvas.clipRect(0, 0, w, slotY);
        if (style.media == ShimLogic.Media.DISC) {
            // Still while the label is read, then spins up as it goes in.
            float dt = Math.max(0, t - T_HOLD);
            float spin = 0.0012f * dt * dt;
            drawDisc(canvas, cx, top + mh / 2f, mh / 2f, spin);
        } else {
            cartRect.set(cx - mw / 2f, top, cx + mw / 2f, top + mh);
            drawCart(canvas, cartRect);
        }
        canvas.restore();

        float ledOn = t < T_INSERT ? 0 : clamp01((t - T_INSERT) / 160f);
        if (holdAfterInsert && t > T_INSERT + 400) {
            ledOn *= 0.78f + 0.22f * (float) Math.sin((t - T_INSERT) / 170.0); // gentle "loading" pulse
        }
        drawConsole(canvas, w, h, slotY, mw, ledOn);
        canvas.restore();

        // Fade to black.
        if (!holdAfterInsert && t > T_FADE) {
            paint.setShader(null);
            paint.setColor(Color.BLACK);
            paint.setAlpha((int) (255 * clamp01((t - T_FADE) / (float) (T_END - T_FADE))));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setAlpha(255);
        }

        fireEvents(t);
        if (!finished) postInvalidateOnAnimation();
    }

    private void fireEvents(long t) {
        if (!landed && t >= T_LAND) {
            landed = true;
            post(listener::onLand);
        }
        if (!inserted && t >= T_INSERT) {
            inserted = true;
            post(listener::onInsert);
        }
        if (!holdAfterInsert && !finished && t >= T_END) {
            finished = true;
            post(listener::onFinished);
        }
    }

    // -------------------------------------------------------------- background

    private void drawBackground(Canvas c, int w, int h) {
        paint.setShader(new LinearGradient(0, 0, 0, h, 0xFF1C1E2C, 0xFF09090D, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(new RadialGradient(w / 2f, h * 0.72f, w * 0.45f, 0x332F5BFF, 0x002F5BFF, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
    }

    private void drawConsole(Canvas c, int w, int h, float slotY, float mediaWidth, float ledOn) {
        float left = w * 0.10f, right = w * 0.90f;
        float r = h * 0.03f;
        rect.set(left, slotY, right, h * 1.05f);
        paint.setShader(new LinearGradient(0, slotY, 0, h, style.consoleTop, style.consoleBottom, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, r, r, paint);
        paint.setShader(null);

        // recessed deck around the slot
        float deckW = mediaWidth * 1.45f, deckH = h * 0.07f;
        rect.set(w / 2f - deckW / 2f, slotY + h * 0.006f, w / 2f + deckW / 2f, slotY + deckH);
        paint.setColor(blend(style.consoleTop, 0xFF000000, 0.12f));
        c.drawRoundRect(rect, deckH * 0.3f, deckH * 0.3f, paint);

        // darker lower band (two-tone consoles)
        if (style.consoleBand != 0) {
            paint.setColor(style.consoleBand);
            c.drawRect(left, slotY + h * 0.16f, right, h * 1.05f, paint);
            paint.setColor(0x22FFFFFF);
            c.drawRect(left, slotY + h * 0.16f, right, slotY + h * 0.16f + Math.max(1.5f, h * 0.003f), paint);
        }

        // a groove across the face
        paint.setColor(blend(style.consoleBottom, 0xFF000000, 0.25f));
        c.drawRect(left + r, slotY + h * 0.135f, right - r, slotY + h * 0.135f + Math.max(2, h * 0.004f), paint);

        // buttons on the left of the face
        int recess = blend(style.consoleTop, 0xFF000000, 0.30f);
        for (int i = 0; i < style.buttons; i++) {
            if (style.buttonShape == ShimLogic.Style.ROUND) {
                float br = h * 0.024f;
                float bx = left + w * 0.09f + i * br * 3.0f, by = slotY + h * 0.085f - i * br * 0.9f;
                paint.setColor(recess);
                c.drawCircle(bx, by, br * 1.22f, paint);
                paint.setColor(style.consoleAccent);
                c.drawCircle(bx, by, br, paint);
                paint.setColor(0x40FFFFFF);
                c.drawCircle(bx - br * 0.3f, by - br * 0.35f, br * 0.35f, paint);
            } else {
                boolean keys = style.buttonShape == ShimLogic.Style.RECT;
                float bw = w * (keys ? 0.065f : 0.075f), bh = h * (keys ? 0.034f : 0.026f);
                float bx = left + w * 0.07f + i * (bw + w * 0.035f), by = slotY + h * (keys ? 0.06f : 0.07f);
                float rr = keys ? bh * 0.18f : bh;
                rect.set(bx - h * 0.006f, by - h * 0.006f, bx + bw + h * 0.006f, by + bh + h * 0.006f);
                paint.setColor(recess);
                c.drawRoundRect(rect, rr, rr, paint);
                rect.set(bx, by, bx + bw, by + bh);
                paint.setColor(style.consoleAccent);
                c.drawRoundRect(rect, keys ? rr : bh / 2f, keys ? rr : bh / 2f, paint);
                paint.setColor(0x33FFFFFF);
                c.drawRect(bx + bw * 0.15f, by + bh * 0.2f, bx + bw * 0.85f, by + bh * 0.35f, paint);
            }
        }

        // top highlight
        paint.setColor(0x40FFFFFF);
        c.drawRect(left + r, slotY, right - r, slotY + Math.max(2, h * 0.004f), paint);

        // slot opening
        float sw = mediaWidth * 1.10f, sh = h * 0.022f;
        rect.set(w / 2f - sw / 2f, slotY - sh * 0.15f, w / 2f + sw / 2f, slotY + sh);
        paint.setColor(0xFF050507);
        c.drawRoundRect(rect, sh * 0.4f, sh * 0.4f, paint);

        // power light
        float lx = right - w * 0.07f, ly = slotY + h * 0.08f, lr = h * 0.012f;
        if (ledOn > 0) {
            int lc = style.ledColor;
            paint.setShader(new RadialGradient(lx, ly, lr * 6,
                    Color.argb((int) (120 * ledOn), Color.red(lc), Color.green(lc), Color.blue(lc)),
                    Color.argb(0, Color.red(lc), Color.green(lc), Color.blue(lc)), Shader.TileMode.CLAMP));
            c.drawCircle(lx, ly, lr * 6, paint);
            paint.setShader(null);
        }
        int on = style.ledColor;
        int off = blend(on, 0xFF000000, 0.78f);
        paint.setColor(blend(off, on, ledOn));
        c.drawCircle(lx, ly, lr, paint);
    }

    private static int blend(int a, int b, float t) {
        int ar = Color.red(a), ag = Color.green(a), ab = Color.blue(a);
        int br = Color.red(b), bg = Color.green(b), bb = Color.blue(b);
        return Color.rgb((int) (ar + (br - ar) * t), (int) (ag + (bg - ag) * t), (int) (ab + (bb - ab) * t));
    }

    // -------------------------------------------------------------------- cart

    private void drawCart(Canvas c, RectF r) {
        float w = r.width(), h = r.height();
        float corner = style.corner * Math.min(w, h) * 2;

        // drop shadow
        paint.setColor(0x55000000);
        shadowRect.set(r.left + w * 0.03f, r.top + h * 0.03f, r.right + w * 0.03f, r.bottom + h * 0.03f);
        c.drawRoundRect(shadowRect, corner, corner, paint);

        // body
        path.reset();
        if (style.notch) {
            // handheld cart: the top-right corner is cut off at an angle
            float cut = Math.min(w, h) * 0.16f;
            path.moveTo(r.left + corner, r.top);
            path.lineTo(r.right - cut, r.top);
            path.lineTo(r.right, r.top + cut);
            path.lineTo(r.right, r.bottom - corner);
            path.quadTo(r.right, r.bottom, r.right - corner, r.bottom);
            path.lineTo(r.left + corner, r.bottom);
            path.quadTo(r.left, r.bottom, r.left, r.bottom - corner);
            path.lineTo(r.left, r.top + corner);
            path.quadTo(r.left, r.top, r.left + corner, r.top);
            path.close();
        } else if (style.roundTop) {
            float top = Math.min(w, h) * 0.22f;
            float[] radii = {top, top, top, top, corner, corner, corner, corner};
            path.addRoundRect(r, radii, Path.Direction.CW);
        } else {
            path.addRoundRect(r, corner, corner, Path.Direction.CW);
        }
        paint.setColor(style.body);
        c.drawPath(path, paint);

        // soft side lighting
        paint.setShader(new LinearGradient(r.left, 0, r.right, 0,
                new int[]{0x30FFFFFF, 0x00FFFFFF, 0x28000000}, null, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        paint.setShader(null);

        // edge
        stroke.setColor(style.accent);
        stroke.setStrokeWidth(Math.max(2, w * 0.015f));
        c.drawPath(path, stroke);

        // grip ridges under the label
        if (style.ridges > 0) {
            float y0 = r.top + h * (style.labelB + 0.06f);
            float y1 = r.bottom - h * 0.06f;
            float gap = (y1 - y0) / (style.ridges + 1);
            stroke.setStrokeWidth(Math.max(2, h * 0.012f));
            stroke.setColor(style.accent);
            for (int i = 1; i <= style.ridges; i++) {
                float y = y0 + gap * i;
                c.drawLine(r.left + w * 0.18f, y, r.right - w * 0.18f, y, stroke);
            }
        }

        // vertical grip grooves on both lower sides
        if (style.sideGrips) {
            stroke.setColor(style.accent);
            stroke.setStrokeWidth(Math.max(2, w * 0.012f));
            float gy0 = r.top + h * (style.labelB + 0.08f), gy1 = r.bottom - h * 0.08f;
            for (int i = 0; i < 4; i++) {
                float gx = r.left + w * (0.05f + i * 0.025f);
                c.drawLine(gx, gy0, gx, gy1, stroke);
                gx = r.right - w * (0.05f + i * 0.025f);
                c.drawLine(gx, gy0, gx, gy1, stroke);
            }
        }

        // label
        if (style.labelWell) {
            float inset = Math.min(w, h) * 0.035f;
            shadowRect.set(r.left + w * style.labelL - inset, r.top + h * style.labelT - inset,
                    r.left + w * style.labelR + inset, r.top + h * style.labelB + inset);
            paint.setColor(style.accent);
            float wr = Math.min(w, h) * 0.05f;
            c.drawRoundRect(shadowRect, wr, wr, paint);
        }
        labelRect.set(r.left + w * style.labelL, r.top + h * style.labelT,
                r.left + w * style.labelR, r.top + h * style.labelB);
        float lr = style.pixel ? 0 : Math.min(w, h) * 0.03f;
        paint.setColor(style.label);
        c.drawRoundRect(labelRect, lr, lr, paint);
        if (art != null) {
            c.save();
            path.reset();
            path.addRoundRect(labelRect, lr, lr, Path.Direction.CW);
            c.clipPath(path);
            drawCenterCrop(c, art, labelRect);
            if (logo != null) drawLogo(c, logo, labelRect);
            c.restore();
        } else {
            drawLabelText(c, labelRect, style.pixel ? 0xFFFFF1E8 : 0xFF1A1A1E);
        }
        // label gloss
        paint.setShader(new LinearGradient(0, labelRect.top, 0, labelRect.bottom,
                0x22FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRoundRect(labelRect, lr, lr, paint);
        paint.setShader(null);
    }

    // -------------------------------------------------------------------- disc

    private void drawDisc(Canvas c, float cx, float cy, float radius, float spinDeg) {
        // shadow
        paint.setColor(0x55000000);
        c.drawCircle(cx + radius * 0.05f, cy + radius * 0.06f, radius, paint);

        paint.setColor(style.body);
        c.drawCircle(cx, cy, radius, paint);

        c.save();
        c.rotate(spinDeg, cx, cy);

        // label ring
        float labelR = radius * 0.94f;
        rect.set(cx - labelR, cy - labelR, cx + labelR, cy + labelR);
        c.save();
        path.reset();
        path.addCircle(cx, cy, labelR, Path.Direction.CW);
        path.addCircle(cx, cy, radius * 0.30f, Path.Direction.CCW);
        c.clipPath(path);
        paint.setColor(style.label);
        c.drawRect(rect, paint);
        if (art != null) {
            drawCenterCrop(c, art, rect);
            if (logo != null) {
                labelRect.set(cx - labelR * 0.62f, cy - labelR * 0.92f, cx + labelR * 0.62f, cy - radius * 0.36f);
                drawLogo(c, logo, labelRect);
            }
        } else {
            labelRect.set(cx - labelR * 0.80f, cy - labelR * 0.95f, cx + labelR * 0.80f, cy - radius * 0.34f);
            drawLabelText(c, labelRect, 0xFF1A1A1E);
        }
        c.restore();

        // rainbow sheen, turning with the disc
        paint.setShader(new SweepGradient(cx, cy,
                new int[]{0x00FFFFFF, 0x3355E0FF, 0x00FFFFFF, 0x33FF66CC, 0x00FFFFFF, 0x33FFE066, 0x00FFFFFF},
                null));
        c.drawCircle(cx, cy, radius, paint);
        paint.setShader(null);
        c.restore();

        // hub and hole
        paint.setColor(0x66BFC3CC);
        c.drawCircle(cx, cy, radius * 0.30f, paint);
        paint.setColor(0xFF0C0C10);
        c.drawCircle(cx, cy, radius * 0.11f, paint);
        stroke.setColor(0x55FFFFFF);
        stroke.setStrokeWidth(Math.max(1.5f, radius * 0.012f));
        c.drawCircle(cx, cy, radius - stroke.getStrokeWidth() / 2, stroke);
    }

    // ----------------------------------------------------------------- helpers

    private void drawCenterCrop(Canvas c, Bitmap b, RectF dst) {
        float bw = b.getWidth(), bh = b.getHeight();
        float scale = Math.max(dst.width() / bw, dst.height() / bh);
        float sw = dst.width() / scale, sh = dst.height() / scale;
        int sx = (int) ((bw - sw) / 2), sy = (int) ((bh - sh) / 2);
        src.set(sx, sy, sx + (int) sw, sy + (int) sh);
        c.drawBitmap(b, src, dst, bitmapPaint);
    }

    /** Logo fitted inside the label, with a soft dark backing so it reads on any art. */
    private void drawLogo(Canvas c, Bitmap b, RectF area) {
        float maxW = area.width() * 0.82f, maxH = area.height() * 0.62f;
        float scale = Math.min(maxW / b.getWidth(), maxH / b.getHeight());
        float lw = b.getWidth() * scale, lh = b.getHeight() * scale;
        float cxl = area.centerX(), cyl = area.centerY();
        paint.setShader(new RadialGradient(cxl, cyl, Math.max(lw, lh) * 0.7f, 0x88000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(area, paint);
        paint.setShader(null);
        logoDst.set(cxl - lw / 2f, cyl - lh / 2f, cxl + lw / 2f, cyl + lh / 2f);
        src.set(0, 0, b.getWidth(), b.getHeight());
        c.drawBitmap(b, src, logoDst, bitmapPaint);
    }

    private void drawLabelText(Canvas c, RectF r, int color) {
        if (title.isEmpty()) return;
        float pad = r.width() * 0.08f;
        int width = (int) Math.max(1, r.width() - pad * 2);
        if (labelLayout == null || labelLayoutWidth != width) {
            labelText.setTextSize(Math.max(10, Math.min(r.height() * 0.20f, r.width() * 0.13f)));
            labelLayout = StaticLayout.Builder.obtain(title, 0, title.length(), labelText, width)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setMaxLines(3)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .build();
            labelLayoutWidth = width;
        }
        labelText.setColor(color);
        c.save();
        c.translate(r.left + pad, r.centerY() - labelLayout.getHeight() / 2f);
        labelLayout.draw(c);
        c.restore();
    }
}
