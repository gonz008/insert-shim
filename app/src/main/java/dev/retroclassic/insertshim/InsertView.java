package dev.retroclassic.insertshim;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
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

    /** How the media goes in: straight down a top slot, flipped into a handheld, or laid into a disc lid. */
    private static final int TOP = 0, FLIP = 1, LID = 3, BACK = 4, GFRONT = 5;
    private final int kind;
    // Timeline (ms): drop in, hold so the label reads, [flip], insert (clunk), fade.
    private final long tLand = 380, tHold, tFlipEnd, tInsert, tFade, tEnd;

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
    private final RectF ovalTmp = new RectF();
    private final RectF labelRect = new RectF();
    private final Path path = new Path();
    private final Path path2 = new Path();
    private final Path path3 = new Path();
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
        if (style.model == ShimLogic.Style.GBA) kind = GBA_SHOW_BACK ? BACK : GFRONT;
        else if (style.handheld()) kind = FLIP;
        else if (style.layout == ShimLogic.Style.DISC_LID) kind = LID;
        else kind = TOP;
        boolean flips = kind == FLIP || kind == GFRONT;
        tHold = flips ? 1000 : 900;
        tFlipEnd = flips ? tHold + 280 : tHold;
        long dur = kind == FLIP ? 330 : kind == LID ? 520 : (kind == BACK || kind == GFRONT) ? 380 : 350;
        tInsert = tFlipEnd + dur;
        tFade = tInsert + 200;
        tEnd = tInsert + 500;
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
        start = SystemClock.uptimeMillis() - (holdAfterInsert ? tInsert + 200 : tEnd);
        postInvalidateOnAnimation();
    }

    // ------------------------------------------------------------------ easing

    /**
     * Sets a shader on `paint` with the paint fully opaque: Android lets the paint's alpha modulate its shader,
     * so a gradient drawn right after a translucent fill would otherwise come out see-through.
     */
    private void sh(Shader s) {
        paint.setColor(0xFF000000);
        paint.setShader(s);
    }

    private static float clamp01(float x) { return x < 0 ? 0 : (x > 1 ? 1 : x); }

    private static float easeOutBack(float x) {
        float c1 = 1.70158f, c3 = c1 + 1;
        float p = x - 1;
        return 1 + c3 * p * p * p + c1 * p * p;
    }

    private static float easeInCubic(float x) { return x * x * x; }

    private static float smooth(float x) { return x * x * (3 - 2 * x); }


    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    // ------------------------------------------------------------------- frame

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        long t = start < 0 ? 0 : SystemClock.uptimeMillis() - start;

        drawBackground(canvas, w, h);

        // Size the media so it takes about 46% of the screen height.
        boolean handheld = style.handheld();
        float unit = (h * (handheld ? 0.40f : 0.46f)) / Math.max(style.height, style.width * 0.75f);
        float mw = style.width * unit, mh = style.height * unit;
        float slotY = h * (handheld ? 0.50f : 0.70f); // a handheld shows its screen and controls
        if (style.model == ShimLogic.Style.GBA) {
            // seen from the back, wide and low, its lower part off the screen; the cart is 40% of its width
            slotY = h * (kind == BACK ? GBA_TOP : GBA_TOP_FRONT);
            mw = GBA_CART_W * gbaUnit(w, h);
            mh = mw * style.height / style.width;
        }
        float cx = w / 2f;

        float restTop = slotY + mh * 0.10f - mh;   // sitting just in the slot
        if (kind == LID) restTop = slotY - mh * 0.95f;            // held above the lid
        if (kind == BACK) restTop = slotY - GBA_SLOT_IN * gbaUnit(w, h) + 3f * gbaUnit(w, h) - mh; // lined up in the slot
        if (kind == GFRONT) restTop = slotY - GBA_BAND * gbaUnit(w, h) + 3f * gbaUnit(w, h) - mh;  // at the slot, behind the top edge
        float top;
        if (t < tLand) {
            top = lerp(-mh - 20, restTop, easeOutBack(clamp01(t / (float) tLand)));
        } else if (t < tHold) {
            top = restTop + (float) Math.sin((t - tLand) / 140.0) * mh * 0.008f;
        } else {
            top = restTop;
        }
        // insert progress 0..1, from the end of the hold (or flip) to the clunk
        float pIns = t < tFlipEnd ? 0 : clamp01((t - tFlipEnd) / (float) (tInsert - tFlipEnd));

        // Screen shake right after the clunk.
        float shake = 0;
        if (t >= tInsert && t < tInsert + 200) {
            float k = 1 - (t - tInsert) / 200f;
            shake = (float) Math.sin((t - tInsert) / 9.0) * h * 0.006f * k;
        }
        canvas.save();
        canvas.translate(0, shake);

        float power = t < tInsert ? 0 : clamp01((t - tInsert) / 160f);
        float ledOn = power;
        if (holdAfterInsert && t > tInsert + 400) {
            ledOn *= 0.78f + 0.22f * (float) Math.sin((t - tInsert) / 170.0); // gentle "loading" pulse
        }

        if (kind == GFRONT) {
            // GBA from the front: the slot is at the back of the top edge and the label faces away, so the
            // cart flips to show its back, then drops in behind the top edge until only its handle shows.
            float u = gbaUnit(w, h), ys = slotY - GBA_BAND * u;   // the slot, at the far edge of the top surface
            float flipX = 1f;
            boolean back = false;
            if (t >= tHold) {
                float pf = clamp01((t - tHold) / (float) (tFlipEnd - tHold));
                flipX = (float) Math.cos(Math.PI * smooth(pf));
                back = flipX < 0;
            }
            float finalTop = ys - GBA_STICK_OUT * u;
            float tp = t >= tFlipEnd ? lerp(top, finalTop, pIns * pIns * pIns) : top;
            canvas.save();
            canvas.clipRect(0, 0, w, ys);
            canvas.translate(cx, 0);
            float fsx = Math.max(Math.abs(flipX), 0.02f);
            canvas.scale(back ? -fsx : fsx, 1f);
            canvas.translate(-cx, 0);
            cartRect.set(cx - mw / 2f, tp, cx + mw / 2f, tp + mh);
            drawCart(canvas, cartRect, back);
            canvas.restore();
            drawHandheld(canvas, w, h, slotY, mw, power, ledOn);
        } else if (kind == BACK) {
            // GBA from the back: the thin cart drops into the snug top slot, label facing us, and goes in
            // until only its top handle shows.
            float u = gbaUnit(w, h), ys = slotY - GBA_SLOT_IN * u;
            float finalTop = ys - GBA_STICK_OUT * u; // only the top handle stays out
            float tp = t >= tFlipEnd ? lerp(top, finalTop, pIns * pIns * pIns) : top;
            drawHandheld(canvas, w, h, slotY, mw, power, ledOn);
            // contact shadow on the body around the slot, so the cart sinks in rather than sitting on top
            float near = Math.max(0f, Math.min(1f, (tp + mh - (ys - 12f * u)) / (12f * u)));
            float sa = near * (0.65f + 0.35f * (t >= tFlipEnd ? pIns : 0f));
            if (sa > 0.01f) {
                float ry = 5f * u, rx = mw / 2f + 2f * u;
                canvas.save();
                canvas.translate(cx + u, slotY + 0.8f * u);
                canvas.scale(rx / ry, 1f);
                sh(new RadialGradient(0, 0, ry,
                        new int[]{((int) (140 * sa)) << 24, ((int) (102 * sa)) << 24, 0},
                        new float[]{0f, 0.65f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawCircle(0, 0, ry, paint);
                paint.setShader(null);
                canvas.restore();
            }
            canvas.save();
            canvas.clipRect(0, 0, w, ys);
            cartRect.set(cx - mw / 2f, tp, cx + mw / 2f, tp + mh);
            drawCart(canvas, cartRect, false);
            // a fine light catch along its top edge, in the cart's own plastic
            stroke.setColor(0x4DFFFFFF);
            stroke.setStrokeWidth(0.5f * u);
            canvas.drawLine(cx - mw / 2f + mw * 0.04f, tp + 0.6f * u, cx + mw / 2f - mw * 0.04f, tp + 0.6f * u, stroke);
            if (t >= tInsert && t < tInsert + 450) { // a light sweep across the cart at the clunk
                float g = (t - tInsert) / 450f, gx = cx - mw * 0.9f + g * mw * 1.8f;
                float corner = style.corner * Math.min(mw, mh) * 2;
                sh(new LinearGradient(gx - mw * 0.25f, tp, gx + mw * 0.25f, tp + mh,
                        new int[]{0x00FFFFFF, 0x38FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(cartRect, corner, corner, paint);
            }
            // shade where it enters the slot
            sh(new LinearGradient(0, ys, 0, ys - 3f * u, 0x73000000, 0x00000000, Shader.TileMode.CLAMP));
            canvas.drawRect(cx - mw / 2f, ys - 3f * u, cx + mw / 2f, ys, paint);
            paint.setShader(null);
            canvas.restore();
        } else if (kind == TOP || kind == FLIP) {

            // Handhelds: the label faces away when the cart goes in, so it flips first.
            float flipX = 1f;
            boolean back = false;
            if (kind == FLIP && t >= tHold) {
                float pf = clamp01((t - tHold) / (float) (tFlipEnd - tHold));
                flipX = (float) Math.cos(Math.PI * smooth(pf));
                back = flipX < 0;
            }
            float inTop = slotY - mh * 0.14f;
            float tp = t >= tFlipEnd ? lerp(top, inTop, pIns * pIns * pIns) : top;
            canvas.save();
            canvas.clipRect(0, 0, w, slotY);              // disappears into the slot
            canvas.save();
            canvas.translate(cx, 0);
            float sx = Math.max(Math.abs(flipX), 0.02f);
            canvas.scale(back ? -sx : sx, 1f);            // mirrored on the back, so the notch swaps sides
            canvas.translate(-cx, 0);
            cartRect.set(cx - mw / 2f, tp, cx + mw / 2f, tp + mh);
            drawCart(canvas, cartRect, back);
            canvas.restore();
            canvas.restore();
            if (handheld) drawHandheld(canvas, w, h, slotY, mw, power, ledOn);
            else drawConsole(canvas, w, h, slotY, mw, ledOn);
        } else {
            // Top-loading disc: lowered flat into the round lid, which then closes.
            drawConsole(canvas, w, h, slotY, mw, ledOn);
            float radius = mh / 2f;
            float e = smooth(pIns);
            float lidH = h * 0.075f, lidW = mw * 1.25f, lidCY = slotY + lidH * 0.55f;
            float ccy = lerp(top + radius, lidCY, e);
            float sx = lerp(1f, (lidW * 0.80f) / (2 * radius), e);
            float sy = lerp(1f, (lidH * 0.80f) / (2 * radius), e);
            float dt = Math.max(0, t - tHold);
            canvas.save();
            canvas.translate(cx, ccy);
            canvas.scale(sx, sy);
            drawDisc(canvas, 0, 0, radius, 0.0012f * dt * dt);
            canvas.restore();
            if (t >= tInsert || pIns > 0.75f) {
                float a = t >= tInsert ? 1f : clamp01((pIns - 0.75f) / 0.25f);
                rect.set(cx - lidW / 2f, lidCY - lidH / 2f, cx + lidW / 2f, lidCY + lidH / 2f);
                int lid = blend(style.consoleTop, 0xFF000000, 0.04f);
                paint.setColor(Color.argb((int) (255 * a), Color.red(lid), Color.green(lid), Color.blue(lid)));
                canvas.drawOval(rect, paint);
            }
        }
        canvas.restore();

        // Fade to black.
        if (!holdAfterInsert && t > tFade) {
            paint.setShader(null);
            paint.setColor(Color.BLACK);
            paint.setAlpha((int) (255 * clamp01((t - tFade) / (float) (tEnd - tFade))));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setAlpha(255);
        }

        fireEvents(t);
        if (!finished) postInvalidateOnAnimation();
    }

    private void fireEvents(long t) {
        if (!landed && t >= tLand) {
            landed = true;
            post(listener::onLand);
        }
        if (!inserted && t >= tInsert) {
            inserted = true;
            post(listener::onInsert);
        }
        if (!holdAfterInsert && !finished && t >= tEnd) {
            finished = true;
            post(listener::onFinished);
        }
    }

    // -------------------------------------------------------------- background

    private void drawBackground(Canvas c, int w, int h) {
        sh(new LinearGradient(0, 0, 0, h, 0xFF1C1E2C, 0xFF09090D, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        sh(new RadialGradient(w / 2f, h * 0.72f, w * 0.45f, 0x332F5BFF, 0x002F5BFF, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
    }

    // ------------------------------------------------------------------ console

    private void drawConsole(Canvas c, int w, int h, float slotY, float mediaWidth, float ledOn) {
        float left = w * 0.10f, right = w * 0.90f;
        float r = h * 0.03f;
        rect.set(left, slotY, right, h * 1.05f);
        sh(new LinearGradient(0, slotY, 0, h, style.consoleTop, style.consoleBottom, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, r, r, paint);
        paint.setShader(null);

        boolean disc = style.layout == ShimLogic.Style.DISC_LID;
        if (disc) {
            // round top-loading lid around the opening
            float lw = mediaWidth * 1.25f, lh = h * 0.075f;
            rect.set(w / 2f - lw / 2f, slotY + lh * 0.55f - lh / 2f, w / 2f + lw / 2f, slotY + lh * 0.55f + lh / 2f);
            paint.setColor(blend(style.consoleTop, 0xFF000000, 0.10f));
            c.drawOval(rect, paint);
            stroke.setColor(0x40000000);
            stroke.setStrokeWidth(Math.max(1.5f, h * 0.003f));
            c.drawOval(rect, stroke);
        } else {
            // recessed deck around the slot
            float deckW = mediaWidth * 1.45f, deckH = h * 0.07f;
            rect.set(w / 2f - deckW / 2f, slotY + h * 0.006f, w / 2f + deckW / 2f, slotY + deckH);
            paint.setColor(blend(style.consoleTop, 0xFF000000, 0.12f));
            c.drawRoundRect(rect, deckH * 0.3f, deckH * 0.3f, paint);
        }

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

        // controls and power light, laid out per system
        switch (style.layout) {
            case ShimLogic.Style.FRONT: // light and two keys on the front band, at the left
                drawLed(c, left + w * 0.07f, slotY + h * 0.215f, h, ledOn);
                for (int i = 0; i < 2; i++) drawKey(c, left + w * 0.12f + i * w * 0.10f, slotY + h * 0.195f, w * 0.075f, h * 0.04f, ShimLogic.Style.RECT, h);
                break;
            case ShimLogic.Style.FLANK: { // a slider at each end of the deck, light beside the left one
                float bw = w * 0.075f, bh = h * 0.026f;
                drawKey(c, left + w * 0.045f, slotY + h * 0.085f, bw, bh, ShimLogic.Style.PILL, h);
                drawKey(c, right - w * 0.045f - bw, slotY + h * 0.085f, bw, bh, ShimLogic.Style.PILL, h);
                drawLed(c, left + w * 0.045f + bw + w * 0.05f, slotY + h * 0.098f, h, ledOn);
                break;
            }
            case ShimLogic.Style.SIDE_RIGHT: // keys on the right, light on the left
                for (int i = 0; i < 2; i++) drawKey(c, right - w * 0.07f - w * 0.065f - i * w * 0.10f, slotY + h * 0.06f, w * 0.065f, h * 0.034f, ShimLogic.Style.RECT, h);
                drawLed(c, left + w * 0.07f, slotY + h * 0.08f, h, ledOn);
                break;
            case ShimLogic.Style.DISC_LID: // round buttons front right, light front left
                for (int i = 0; i < 2; i++) drawKey(c, right - w * 0.08f - i * w * 0.075f, slotY + h * 0.10f, 0, h * 0.022f, ShimLogic.Style.ROUND, h);
                drawLed(c, left + w * 0.07f, slotY + h * 0.10f, h, ledOn);
                break;
            default: // LEFT: keys on the left, light on the right
                for (int i = 0; i < 2; i++) drawKey(c, left + w * 0.07f + i * w * 0.10f, slotY + h * 0.06f, w * 0.065f, h * 0.034f, style.buttonShape, h);
                drawLed(c, right - w * 0.07f, slotY + h * 0.08f, h, ledOn);
                break;
        }

        // top highlight
        paint.setColor(0x40FFFFFF);
        c.drawRect(left + r, slotY, right - r, slotY + Math.max(2, h * 0.004f), paint);

        // slot opening
        float sw = mediaWidth * (disc ? 1.02f : 1.10f), sh = h * (disc ? 0.016f : 0.022f);
        rect.set(w / 2f - sw / 2f, slotY - sh * 0.15f, w / 2f + sw / 2f, slotY + sh);
        paint.setColor(0xFF050507);
        c.drawRoundRect(rect, sh * 0.4f, sh * 0.4f, paint);
    }

    // ----------------------------------------------------------------- handheld

    /** Handheld bodies. The cart goes into the top (back) edge; the screen powers on with the clunk. */
    private void drawHandheld(Canvas c, int w, int h, float slotY, float mediaWidth, float power, float ledOn) {
        float cx = w / 2f;
        int dark = blend(style.consoleTop, 0xFF000000, 0.62f);
        int recess = blend(style.consoleTop, 0xFF000000, 0.18f);
        switch (style.model) {
            case ShimLogic.Style.GB:
            case ShimLogic.Style.GBC: {
                boolean gb = style.model == ShimLogic.Style.GB;
                float bw = h * 0.74f, x0 = cx - bw / 2f, x1 = cx + bw / 2f, y0 = slotY;
                bodyRect(c, x0, y0, x1, h, h * 0.03f);
                // ridges either side of the slot
                paint.setColor(0x2E000000);
                for (int sx = -1; sx <= 1; sx += 2)
                    for (int i = 0; i < 3; i++) {
                        float xx = cx + sx * (mediaWidth * 0.65f + i * h * 0.012f);
                        c.drawRect(xx, y0 + h * 0.004f, xx + h * 0.004f, y0 + h * 0.024f, paint);
                    }
                // screen bezel (the original has a big rounded lower-right corner)
                float bx0 = x0 + bw * 0.08f, by0 = y0 + h * 0.055f, bx1 = x1 - bw * 0.08f, by1 = y0 + h * 0.30f;
                float br = h * 0.022f, brr = gb ? h * 0.07f : br;
                rect.set(bx0, by0, bx1, by1);
                path.reset();
                path.addRoundRect(rect, new float[]{br, br, br, br, brr, brr, br, br}, Path.Direction.CW);
                paint.setColor(style.bezel);
                c.drawPath(path, paint);
                sh(new LinearGradient(0, by0, 0, by1, 0x10FFFFFF, 0x1A000000, Shader.TileMode.CLAMP));
                c.drawPath(path, paint);
                paint.setShader(null);
                if (gb) { // two thin coloured lines across the top of the bezel
                    paint.setColor(0xFF8A2C5A);
                    c.drawRect(bx0 + bw * 0.04f, by0 + h * 0.014f, bx1 - bw * 0.04f, by0 + h * 0.017f, paint);
                    paint.setColor(0xFF2C3C7A);
                    c.drawRect(bx0 + bw * 0.04f, by0 + h * 0.021f, bx1 - bw * 0.04f, by0 + h * 0.024f, paint);
                }
                drawScreen(c, bx0 + bw * 0.19f, by0 + h * 0.035f, bx1 - bw * 0.11f, by1 - h * 0.03f, h, power, h * 0.006f);
                drawLed(c, bx0 + bw * 0.075f, by0 + (by1 - by0) * 0.45f, h, ledOn);
                // D-pad in a round recess; A/B in a slanted capsule; slanted start/select; speaker slots
                drawDpad(c, x0 + bw * 0.23f, y0 + h * 0.395f, h * 0.095f, dark, recess);
                float ang = -25f;
                paint.setColor(recess);
                capsule(c, x1 - bw * 0.25f, y0 + h * 0.385f, bw * 0.30f, h * 0.040f, ang);
                double a = Math.toRadians(ang);
                for (int i = -1; i <= 1; i += 2) {
                    drawFaceButton(c, x1 - bw * 0.25f + i * bw * 0.075f * (float) Math.cos(a),
                            y0 + h * 0.385f + i * bw * 0.075f * (float) Math.sin(a), h * 0.028f, recess);
                }
                for (int i = -1; i <= 1; i += 2) {
                    paint.setColor(recess);
                    capsule(c, cx + i * bw * 0.07f, y0 + h * 0.475f, bw * 0.10f, h * 0.011f, ang);
                    paint.setColor(blend(style.consoleTop, 0xFF000000, 0.40f));
                    capsule(c, cx + i * bw * 0.07f, y0 + h * 0.475f, bw * 0.085f, h * 0.007f, ang);
                }
                paint.setColor(0x47000000);
                for (int i = 0; i < 6; i++) capsule(c, x1 - bw * 0.12f + i * bw * 0.032f, y0 + h * 0.47f, bw * 0.12f, h * 0.006f, -60f);
                break;
            }
            case ShimLogic.Style.GBA: {
                // Drawn once into a bitmap (soft shading needs blur and smooth clipping), then reused each frame.
                float u = gbaUnit(w, h);
                int top = (int) Math.floor(slotY - 12f * u);
                int bw = Math.max(1, (int) Math.ceil(w)), bh = Math.max(1, (int) Math.ceil(h) - top);
                if (gbaBody == null || gbaBody.getWidth() != bw || gbaBody.getHeight() != bh) {
                    if (gbaBody != null) gbaBody.recycle();
                    gbaBody = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                    Canvas bc = new Canvas(gbaBody);
                    bc.translate(0, -top);
                    if (kind == GFRONT) drawGbaFront(bc, cx, slotY, u, mediaWidth);
                    else drawGbaBack(bc, cx, slotY, u, mediaWidth);
                }
                c.drawBitmap(gbaBody, 0, top, bitmapPaint);
                if (kind == GFRONT) drawGbaScreen(c, cx, slotY, u, power);
                break;
            }
            case ShimLogic.Style.GG: {
                float bw = w * 0.94f, x0 = cx - bw / 2f, x1 = cx + bw / 2f, y0 = slotY;
                bodyRect(c, x0, y0, x1, h, h * 0.08f);
                float sw = bw * 0.40f, sx0 = cx - sw / 2f, sx1 = cx + sw / 2f, sy0 = y0 + h * 0.075f, sy1 = y0 + h * 0.33f;
                rect.set(sx0 - bw * 0.06f, sy0 - h * 0.04f, sx1 + bw * 0.06f, sy1 + h * 0.05f);
                paint.setColor(style.bezel);
                c.drawRoundRect(rect, h * 0.025f, h * 0.025f, paint);
                drawScreen(c, sx0, sy0, sx1, sy1, h, power, h * 0.004f);
                int pad = blend(style.consoleTop, 0xFF000000, 0.35f), rec = blend(style.consoleTop, 0xFF000000, 0.10f);
                drawDpad(c, x0 + bw * 0.14f, y0 + h * 0.22f, h * 0.10f, pad, rec);
                drawLed(c, x0 + bw * 0.14f, y0 + h * 0.085f, h, ledOn);
                int brec = blend(style.consoleTop, 0xFF000000, 0.12f);
                for (int i = 0; i < 2; i++) drawFaceButton(c, x1 - bw * 0.20f + i * bw * 0.075f, y0 + h * 0.235f - i * h * 0.02f, h * 0.032f, brec);
                drawFaceButton(c, x1 - bw * 0.14f, y0 + h * 0.11f, h * 0.014f, brec);
                paint.setColor(0x66000000);
                for (int i = 0; i < 4; i++) capsule(c, x0 + bw * 0.09f, y0 + h * 0.36f + i * h * 0.022f, bw * 0.06f, h * 0.005f, 0f);
                break;
            }
            default: { // NDS, closed: the card goes into Slot 1 on the back edge, between the hinge knuckles
                float bw = w * 0.80f, x0 = cx - bw / 2f, x1 = cx + bw / 2f, y0 = slotY + h * 0.012f;
                float r = h * 0.06f;
                bodyRect(c, x0, y0, x1, h, r);
                // lid seam with a soft gloss
                rect.set(x0 + bw * 0.03f, y0 + h * 0.07f, x1 - bw * 0.03f, h * 1.3f);
                sh(new LinearGradient(x0, y0, x1, h,
                        new int[]{0x38FFFFFF, 0x00FFFFFF, 0x14FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP));
                c.drawRoundRect(rect, r * 0.8f, r * 0.8f, paint);
                paint.setShader(null);
                stroke.setColor(0x1A000000);
                stroke.setStrokeWidth(2);
                c.drawRoundRect(rect, r * 0.8f, r * 0.8f, stroke);
                // hinge knuckles at the back corners
                for (int sx = -1; sx <= 1; sx += 2) {
                    float hx0 = sx < 0 ? x0 + bw * 0.04f : x1 - bw * 0.04f - bw * 0.22f;
                    rect.set(hx0, y0 - h * 0.02f, hx0 + bw * 0.22f, y0 + h * 0.05f);
                    sh(new LinearGradient(0, y0 - h * 0.02f, 0, y0 + h * 0.05f,
                            new int[]{blend(style.consoleTop, 0xFFFFFFFF, 0.30f), style.consoleTop, blend(style.consoleTop, 0xFF000000, 0.25f)},
                            null, Shader.TileMode.CLAMP));
                    c.drawRoundRect(rect, h * 0.03f, h * 0.03f, paint);
                    paint.setShader(null);
                }
                drawLed(c, x1 - bw * 0.07f, y0 + h * 0.015f, h, ledOn);
                rect.set(cx - bw * 0.16f, y0 + h * 0.19f, cx + bw * 0.16f, y0 + h * 0.31f);
                paint.setColor(0x0D000000);
                c.drawOval(rect, paint);
                break;
            }
        }
        if (style.model == ShimLogic.Style.GBA) return; // it has its own open bay
        // slot opening on the top edge
        float sw2 = mediaWidth * 1.10f, sh2 = h * 0.022f;
        rect.set(cx - sw2 / 2f, slotY - sh2 * 0.15f, cx + sw2 / 2f, slotY + sh2 * 0.55f);
        paint.setColor(0xFF050507);
        c.drawRoundRect(rect, sh2 * 0.3f, sh2 * 0.3f, paint);
    }

    private static final float K = 0.5523f; // circle-to-bezier constant

    // GBA from the back, in body units: 250 x 143 (1.75:1, like the real unit). Outline like the real part:
    // a trapezoid top (flat across the middle 50%, easing into 15-degree slopes that run about 20% of the
    // width and drop about 9% of H, then a soft turn into the side), sides with a slight outward bow
    // (widest 57% down), and a flat bottom with rounded corners. The rounded ends are the grips (shading
    // only). The shoulder caps (about 4.5% of H thick) start almost where the slope begins, run along it
    // tilted with it, wrap down to about 20% of H, and stick out a little past the outline. The power
    // switch is on the bottom edge of the real one, out of view, so it isn't drawn. A 100-unit (40%) cart sits half-sunk in a slot
    // just behind the back edge; the face's top edge is at 67.5% of the screen height.
    private static final float GBA_BW = 250f, GBA_BH = 143f;
    private static final float GBA_BAND = 4f, GBA_CART_W = 100f, GBA_SLOT_IN = 1.4f, GBA_TOP = 0.675f;
    // The GBA is drawn from the front (screen, controls; the cart flips and goes in behind the top edge).
    // The earlier back view (archived) is still here: set this to true to bring it back.
    private static final boolean GBA_SHOW_BACK = false;
    // the front view's top edge: low enough that the bottom of the screen (where the real one has its logo)
    // is off the screen; about 92 of the body's 143 units show
    private static final float GBA_TOP_FRONT = 0.611f;
    // the real cart is 57.5 x 35 mm and an Advance cart sits almost flush: only its top handle (the grip
    // above the label) stays out, about 11 of its 61 units
    private static final float GBA_STICK_OUT = 11f;
    // generated by gba_geom.py (units, left half; mirrored for the right). GBA_SEAM is the cap's inner
    // edge (on the shell), GBA_OUTER its outer edge (a little past the outline).
    private static final float[] GBA_HALF = {
            125.00f, 0.00f, 121.85f, 0.00f, 118.70f, 0.00f, 115.55f, 0.00f, 112.40f, 0.00f, 109.25f, 0.00f, 106.10f, 0.00f, 102.95f, 0.00f,
            99.80f, 0.00f, 96.65f, 0.00f, 93.50f, 0.00f, 90.35f, 0.00f, 87.20f, 0.00f, 84.04f, 0.00f, 80.89f, 0.00f, 77.74f, 0.00f,
            74.59f, 0.00f, 71.44f, 0.00f, 68.29f, 0.00f, 67.33f, 0.01f, 66.37f, 0.04f, 65.41f, 0.09f, 64.46f, 0.17f, 63.50f, 0.26f,
            62.55f, 0.38f, 61.60f, 0.51f, 60.65f, 0.67f, 59.71f, 0.85f, 58.77f, 1.04f, 57.83f, 1.26f, 56.90f, 1.50f, 53.91f, 2.30f,
            50.92f, 3.10f, 47.92f, 3.91f, 44.93f, 4.71f, 41.94f, 5.51f, 38.94f, 6.31f, 35.95f, 7.11f, 32.96f, 7.92f, 29.96f, 8.72f,
            26.97f, 9.52f, 23.98f, 10.32f, 20.98f, 11.12f, 17.99f, 11.93f, 17.10f, 12.19f, 16.22f, 12.50f, 15.37f, 12.85f, 14.53f, 13.25f,
            13.71f, 13.69f, 12.92f, 14.17f, 12.15f, 14.69f, 11.41f, 15.25f, 10.70f, 15.85f, 10.02f, 16.48f, 9.38f, 17.15f, 8.77f, 17.85f,
            8.20f, 18.58f, 7.66f, 19.34f, 7.17f, 20.13f, 6.72f, 20.94f, 6.30f, 21.77f, 5.94f, 22.62f, 5.61f, 23.49f, 5.34f, 24.38f,
            5.11f, 25.28f, 4.92f, 26.19f, 4.77f, 27.08f, 4.61f, 27.97f, 4.46f, 28.87f, 4.31f, 29.76f, 4.17f, 30.66f, 4.02f, 31.55f,
            3.88f, 32.45f, 3.74f, 33.35f, 3.61f, 34.24f, 3.47f, 35.14f, 3.34f, 36.04f, 3.21f, 36.93f, 3.09f, 37.83f, 2.96f, 38.73f,
            2.84f, 39.63f, 2.72f, 40.53f, 2.61f, 41.43f, 2.49f, 42.33f, 2.38f, 43.23f, 2.27f, 44.13f, 2.17f, 45.03f, 2.06f, 45.93f,
            1.96f, 46.83f, 1.86f, 47.73f, 1.77f, 48.63f, 1.68f, 49.53f, 1.58f, 50.44f, 1.50f, 51.34f, 1.41f, 52.24f, 1.33f, 53.15f,
            1.25f, 54.05f, 1.17f, 54.95f, 1.09f, 55.86f, 1.02f, 56.76f, 0.95f, 57.66f, 0.88f, 58.57f, 0.82f, 59.47f, 0.75f, 60.38f,
            0.69f, 61.28f, 0.63f, 62.19f, 0.58f, 63.09f, 0.53f, 64.00f, 0.48f, 64.90f, 0.43f, 65.81f, 0.38f, 66.71f, 0.34f, 67.62f,
            0.30f, 68.53f, 0.26f, 69.43f, 0.23f, 70.34f, 0.19f, 71.24f, 0.16f, 72.15f, 0.14f, 73.06f, 0.11f, 73.96f, 0.09f, 74.87f,
            0.07f, 75.78f, 0.05f, 76.68f, 0.04f, 77.59f, 0.02f, 78.50f, 0.01f, 79.40f, 0.01f, 80.31f, 0.00f, 81.22f, 0.00f, 82.12f,
            0.00f, 83.03f, 0.00f, 83.94f, 0.01f, 84.84f, 0.02f, 85.75f, 0.03f, 86.66f, 0.04f, 87.56f, 0.06f, 88.47f, 0.07f, 89.38f,
            0.09f, 90.28f, 0.12f, 91.19f, 0.14f, 92.10f, 0.17f, 93.00f, 0.20f, 93.91f, 0.24f, 94.82f, 0.27f, 95.72f, 0.31f, 96.63f,
            0.35f, 97.53f, 0.39f, 98.44f, 0.44f, 99.35f, 0.49f, 100.25f, 0.54f, 101.16f, 0.59f, 102.06f, 0.65f, 102.97f, 0.71f, 103.87f,
            0.77f, 104.78f, 0.83f, 105.68f, 0.90f, 106.59f, 0.97f, 107.49f, 1.04f, 108.39f, 1.11f, 109.30f, 1.19f, 110.20f, 1.27f, 111.10f,
            1.35f, 112.01f, 1.44f, 112.91f, 1.52f, 113.81f, 1.61f, 114.72f, 1.70f, 115.62f, 1.80f, 116.52f, 1.89f, 117.42f, 1.99f, 118.32f,
            2.09f, 119.22f, 2.20f, 120.12f, 2.31f, 121.02f, 2.41f, 121.92f, 2.54f, 122.83f, 2.71f, 123.73f, 2.90f, 124.62f, 3.14f, 125.51f,
            3.40f, 126.38f, 3.70f, 127.25f, 4.03f, 128.10f, 4.39f, 128.94f, 4.79f, 129.77f, 5.21f, 130.58f, 5.67f, 131.37f, 6.16f, 132.15f,
            6.67f, 132.90f, 7.22f, 133.64f, 7.79f, 134.35f, 8.39f, 135.04f, 9.01f, 135.71f, 9.66f, 136.36f, 10.33f, 136.97f, 11.03f, 137.57f,
            11.75f, 138.13f, 12.49f, 138.67f, 13.25f, 139.18f, 14.03f, 139.66f, 14.82f, 140.11f, 15.64f, 140.53f, 16.46f, 140.92f, 17.31f, 141.28f,
            18.16f, 141.60f, 19.03f, 141.89f, 19.91f, 142.15f, 20.79f, 142.37f, 21.69f, 142.57f, 22.59f, 142.72f, 23.50f, 142.84f, 24.41f, 142.93f,
            25.32f, 142.98f, 26.24f, 143.00f, 125.00f, 143.00f
    };

    private static final float[] GBA_SEAM = {
            54.32f, 3.82f, 51.48f, 5.21f, 48.64f, 6.59f, 45.81f, 7.97f, 42.84f, 8.89f, 39.85f, 9.69f, 36.86f, 10.49f, 33.86f, 11.30f,
            30.87f, 12.10f, 27.88f, 12.90f, 24.88f, 13.70f, 21.89f, 14.51f, 18.92f, 15.30f, 18.18f, 15.52f, 17.47f, 15.77f, 16.78f, 16.05f,
            16.11f, 16.37f, 15.45f, 16.73f, 14.81f, 17.12f, 14.19f, 17.54f, 13.59f, 17.99f, 13.02f, 18.47f, 12.48f, 18.98f, 11.96f, 19.52f,
            11.47f, 20.08f, 11.01f, 20.67f, 10.58f, 21.28f, 10.18f, 21.91f, 9.55f, 22.43f, 8.89f, 22.96f, 8.24f, 23.54f, 7.62f, 24.18f,
            7.02f, 24.86f
    };

    private static final float[] GBA_OUTER = {
            53.56f, 1.00f, 50.43f, 1.30f, 47.31f, 1.61f, 44.18f, 1.91f, 41.16f, 2.61f, 38.17f, 3.41f, 35.17f, 4.22f, 32.18f, 5.02f,
            29.19f, 5.82f, 26.19f, 6.62f, 23.20f, 7.42f, 20.21f, 8.23f, 17.20f, 9.03f, 16.17f, 9.34f, 15.15f, 9.70f, 14.15f, 10.11f,
            13.17f, 10.57f, 12.22f, 11.09f, 11.29f, 11.65f, 10.40f, 12.26f, 9.54f, 12.91f, 8.71f, 13.61f, 7.92f, 14.35f, 7.17f, 15.13f,
            6.45f, 15.94f, 5.79f, 16.80f, 5.16f, 17.68f, 4.59f, 18.60f, 4.28f, 19.66f, 4.09f, 20.75f, 3.96f, 21.83f, 3.90f, 22.91f,
            3.90f, 23.97f
    };

    private Bitmap gbaBody;

    /** Pixels per GBA body unit: the body fills 92% of the width, capped for very wide screens. */
    private static float gbaUnit(float w, float h) {
        return Math.min(w * 0.92f / GBA_BW, h * 0.0043f);
    }

    private static float gx(float x0, float u, int side, float a) {
        return side < 0 ? x0 + a * u : x0 + (GBA_BW - a) * u;
    }

    /** GBA outline into `p`, moved down by `dy` px. */
    private void gbaOutline(Path p, float x0, float y0, float u, float dy) {
        float[] e = GBA_HALF;
        int n = e.length / 2;
        p.reset();
        p.moveTo(gx(x0, u, -1, e[0]), y0 + dy + e[1] * u);
        for (int i = 1; i < n; i++) p.lineTo(gx(x0, u, -1, e[2 * i]), y0 + dy + e[2 * i + 1] * u);
        for (int i = n - 1; i >= 0; i--) p.lineTo(gx(x0, u, 1, e[2 * i]), y0 + dy + e[2 * i + 1] * u);
        p.close();
    }

    /** The shoulder cap's seam and outer edge (units, left side), shifted up onto the top surface's edge. */
    private static float[][] gbaCapPoints() {
        int n = GBA_SEAM.length / 2;
        float[] sx = new float[n], sy = new float[n], ox = new float[n], oy = new float[n];
        for (int i = 0; i < n; i++) {
            sx[i] = GBA_SEAM[2 * i];
            sy[i] = GBA_SEAM[2 * i + 1] - GBA_BAND;
            ox[i] = GBA_OUTER[2 * i];
            oy[i] = GBA_OUTER[2 * i + 1] - GBA_BAND;
        }
        return new float[][]{sx, sy, ox, oy};
    }

    /** The cap outline (or, with `seamOnly`, just its seam) into `p`, moved down by `dy` px. */
    private void gbaCap(Path p, float[][] cp, float x0, float y0, float u, int side, boolean seamOnly, float dy) {
        float[] sx = cp[0], sy = cp[1], ox = cp[2], oy = cp[3];
        int n = sx.length;
        p.reset();
        if (seamOnly) {
            p.moveTo(gx(x0, u, side, sx[0]), y0 + sy[0] * u + dy);
            for (int i = 1; i < n; i++) p.lineTo(gx(x0, u, side, sx[i]), y0 + sy[i] * u + dy);
            return;
        }
        p.moveTo(gx(x0, u, side, sx[0]), y0 + sy[0] * u + dy);
        // angled tip at the inner (upper) end: the top edge starts a little further out along the slope
        for (int i = 2; i < n; i++) p.lineTo(gx(x0, u, side, ox[i]), y0 + oy[i] * u + dy);
        for (int i = n - 1; i >= 0; i--) p.lineTo(gx(x0, u, side, sx[i]), y0 + sy[i] * u + dy);
        p.close();
    }

    /** A hole in the plastic: dark inside, shadowed under its top wall, a light lip on its lower rim. */
    private void gbaOpening(Canvas c, float l, float t, float r, float b, float rad) {
        rect.set(l, t + 0.8f, r, b + 0.8f);
        paint.setColor(0x33FFFFFF);
        c.drawRoundRect(rect, rad, rad, paint);
        rect.set(l, t, r, b);
        sh(new LinearGradient(0, t, 0, b, 0xFF05050A, 0xFF1A1A29, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, rad, rad, paint);
        paint.setShader(null);
    }

    /** A tiny noise tile, laid over the shell so its soft gradients don't band. */
    private static Bitmap gbaNoise() {
        int n = 64;
        int[] px = new int[n * n];
        java.util.Random rnd = new java.util.Random(7);
        for (int i = 0; i < px.length; i++) {
            int g = rnd.nextInt(256);
            px[i] = (7 << 24) | (g << 16) | (g << 8) | g;
        }
        return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
    }

    /** The GBA's back with its slot, port, switch, shoulder caps and panel details; `y0` is the face's top edge. */
    private void drawGbaBack(Canvas c, float cx, float y0, float u, float cw) {
        float x0 = cx - GBA_BW * u / 2f, x1 = x0 + GBA_BW * u, yb = y0 + GBA_BH * u;
        int ctop = style.consoleTop, cbot = style.consoleBottom;
        paint.setDither(true);
        // top surface, seen from slightly above: light where it faces up, darker as it turns down into the back
        gbaOutline(path, x0, y0, u, -GBA_BAND * u);
        sh(new LinearGradient(0, y0 - GBA_BAND * u, 0, y0,
                new int[]{blend(ctop, 0xFFFFFFFF, 0.42f), blend(ctop, 0xFFFFFFFF, 0.12f), blend(ctop, 0xFF000000, 0.22f)},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        // the face: one shell, shaded as volume. The rounded ends are the grips: lit on their upper outer
        // area, darker toward the slightly recessed centre and the bottom. No separate shapes, no lines.
        gbaOutline(path, x0, y0, u, 0f);
        sh(new LinearGradient(0, y0, 0, y0 + 103f * u,
                blend(ctop, 0xFF000000, 0.06f), blend(cbot, 0xFF000000, 0.14f), Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        sh(new LinearGradient(x0, 0, x1, 0,
                new int[]{0, 0, 0x1A000000, 0x1A000000, 0, 0}, new float[]{0f, 0.18f, 0.36f, 0.64f, 0.82f, 1f}, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        sh(new RadialGradient(x0 + 22f * u, y0 + 52f * u, 82f * u,
                new int[]{0x42FFFFFF, 0x28FFFFFF, 0x14FFFFFF, 0x06FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        sh(new RadialGradient(x0 + 216f * u, y0 + 52f * u, 82f * u,
                new int[]{0x2EFFFFFF, 0x1CFFFFFF, 0x0EFFFFFF, 0x04FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        sh(new LinearGradient(0, y0 + 0.55f * GBA_BH * u, 0, yb,
                new int[]{0, 0x1A000000, 0x33000000}, null, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        // one light from the upper left: a touch brighter on the left, darker on the right
        sh(new LinearGradient(x0, 0, x1, 0,
                new int[]{0x0DFFFFFF, 0x00FFFFFF, 0x12000000}, null, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        // fine noise so the soft gradients don't band
        sh(new BitmapShader(gbaNoise(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        c.drawPath(path, paint);
        paint.setShader(null);
        // the shell rolls away at the very edge
        c.save();
        c.clipPath(path);
        stroke.setColor(0x33000000);
        stroke.setStrokeWidth(4.5f * u);
        c.drawPath(path, stroke);
        c.restore();
        stroke.setColor(0x1AFFFFFF);
        stroke.setStrokeWidth(1f);
        c.drawPath(path, stroke);

        // a small plain sticker under the slot, four tiny screws, and the battery door: about half the width
        // and almost half the height, in the lower centre
        // (sticker 66.6 x 23.5 units, centred 42 down)
        float kx0 = cx - 33.3f * u, ky0 = y0 + 30.25f * u, kx1 = cx + 33.3f * u, ky1 = y0 + 53.75f * u;
        rect.set(kx0, ky0, kx1, ky1);
        sh(new LinearGradient(kx0, ky0, kx1, ky1,
                blend(ctop, 0xFFFFFFFF, 0.34f), blend(ctop, 0xFFFFFFFF, 0.22f), Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, 2.4f * u, 2.4f * u, paint);
        paint.setShader(null);
        paint.setColor(0x24000000);
        float[] lines = {39.2f, 51f, 31.4f};
        for (int i = 0; i < lines.length; i++) {
            float ly = ky0 + 5f * u + i * 4.5f * u;
            c.drawRect(kx0 + 5f * u, ly, kx0 + (5f + lines[i]) * u, ly + 1.4f * u, paint);
        }
        gbaScrew(c, cx - 44f * u, y0 + 20f * u, 0.85f * u);
        gbaScrew(c, cx + 44f * u, y0 + 20f * u, 0.85f * u);
        gbaScrew(c, cx - 72f * u, y0 + 104f * u, 0.85f * u);
        gbaScrew(c, cx + 72f * u, y0 + 104f * u, 0.85f * u);
        float bx0 = cx - 62.5f * u, bx1 = cx + 62.5f * u, by0 = y0 + 70f * u, by1 = y0 + 135f * u, br = 6f * u;
        for (int pass = 0; pass < 2; pass++) {
            float off = pass == 0 ? 0f : 1f;
            rect.set(bx0, by0 + off, bx1, by1 + off);
            stroke.setColor(pass == 0 ? 0x57000000 : 0x17FFFFFF);
            stroke.setStrokeWidth(pass == 0 ? 1.2f : 1f);
            c.drawRoundRect(rect, br, br, stroke);
        }
        // its latch: a small ridged tab at the top centre
        float lx0 = cx - 9f * u, lx1 = cx + 9f * u, ly0 = by0 + 2f * u, ly1 = by0 + 8f * u;
        rect.set(lx0, ly0, lx1, ly1);
        paint.setColor(0x1A000000);
        c.drawRoundRect(rect, 1.4f * u, 1.4f * u, paint);
        stroke.setStrokeWidth(0.45f * u);
        for (int i = 0; i < 4; i++) {
            float ly = ly0 + 1.4f * u + i * 1.2f * u;
            stroke.setColor(0x38000000);
            c.drawLine(lx0 + 2f * u, ly, lx1 - 2f * u, ly, stroke);
            stroke.setColor(0x12FFFFFF);
            c.drawLine(lx0 + 2f * u, ly + 0.45f * u, lx1 - 2f * u, ly + 0.45f * u, stroke);
        }

        // snug slot and link port: real openings in the plastic
        float ys = y0 - GBA_SLOT_IN * u;
        gbaOpening(c, cx - cw / 2f - 0.8f * u, ys - 1.6f * u, cx + cw / 2f + 0.8f * u, ys + 0.5f * u, 0.6f * u);
        float px0 = cx + cw / 2f + 3f * u, px1 = cx + cw / 2f + 15f * u;
        gbaOpening(c, px0, y0 - 2.4f * u, px1, y0 + 1.6f * u, u);
        rect.set(px0 + 2.2f * u, y0 - 1.2f * u, px1 - 2.2f * u, y0 + 0.2f * u);
        sh(new LinearGradient(0, y0 - 1.2f * u, 0, y0 + 0.2f * u, 0xFF4D4D5C, 0xFF292933, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, 0.4f * u, 0.4f * u, paint);
        paint.setShader(null);
        paint.setColor(0x8CD9B866);
        for (int i = 0; i < 5; i++) {
            float pxi = px0 + 3.4f * u + i * 1.6f * u;
            c.drawRect(pxi, y0 - 0.9f * u, pxi + 0.7f * u, y0 - 0.3f * u, paint);
        }

        gbaCaps(c, x0, y0, u);
    }

    /** Shoulder caps: separate grey parts sitting on the top edge, a soft shadow under each. */
    private void gbaCaps(Canvas c, float x0, float y0, float u) {
        float[][] cp = gbaCapPoints();
        paint.setColor(0x4D000000);
        for (int side = -1; side <= 1; side += 2) {
            gbaCap(path2, cp, x0, y0, u, side, false, 1.4f * u);
            c.drawPath(path2, paint);
        }
        for (int side = -1; side <= 1; side += 2) {
            gbaCap(path2, cp, x0, y0, u, side, false, 0f);
            sh(new LinearGradient(0, y0 - (GBA_BAND + 3f) * u, 0, y0 + 20f * u,
                    0xFFDCDCE4, 0xFF9898A6, Shader.TileMode.CLAMP));
            c.drawPath(path2, paint);
            paint.setShader(null);
            stroke.setColor(0x59000000);
            stroke.setStrokeWidth(Math.max(1f, 0.3f * u));
            c.drawPath(path2, stroke);
            c.save();
            c.clipPath(path2);
            gbaCap(path3, cp, x0, y0, u, side, true, 0f); // darker underside along the seam
            stroke.setColor(0x6B242433);
            stroke.setStrokeWidth(3.2f * u);
            c.drawPath(path3, stroke);
            gbaCap(path3, cp, x0, y0, u, side, true, -5f * u); // light along its top
            stroke.setColor(0x73FFFFFF);
            stroke.setStrokeWidth(0.6f * u);
            c.drawPath(path3, stroke);
            c.restore();
            gbaCap(path3, cp, x0, y0, u, side, true, 0f); // the seam where it meets the shell
            stroke.setColor(0xA6000000);
            stroke.setStrokeWidth(Math.max(1f, 0.45f * u));
            c.drawPath(path3, stroke);
        }
    }

    /**
     * The GBA's front: the same shell as the back (top, slopes, shoulder caps, proportions), flat, with a
     * large dark screen panel, a D-pad on the left wing, two diagonal buttons on the right (the higher one
     * outside), two small stacked buttons under the D-pad and a speaker grille under the right buttons.
     * `y0` is the face's top edge. The screen itself is drawn live by drawGbaScreen so it can power on.
     */
    private void drawGbaFront(Canvas c, float cx, float y0, float u, float cw) {
        float x0 = cx - GBA_BW * u / 2f, x1 = x0 + GBA_BW * u;
        int ctop = style.consoleTop, cbot = style.consoleBottom;
        paint.setDither(true);
        // top surface, seen from slightly above: light where it faces up, darker as it turns down into the face
        gbaOutline(path, x0, y0, u, -GBA_BAND * u);
        sh(new LinearGradient(0, y0 - GBA_BAND * u, 0, y0,
                new int[]{blend(ctop, 0xFFFFFFFF, 0.42f), blend(ctop, 0xFFFFFFFF, 0.12f), blend(ctop, 0xFF000000, 0.22f)},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        // the face: flat, lit from above, a touch brighter on the left
        gbaOutline(path, x0, y0, u, 0f);
        sh(new LinearGradient(0, y0, 0, y0 + 110f * u,
                blend(ctop, 0xFFFFFFFF, 0.04f), blend(cbot, 0xFF000000, 0.06f), Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        sh(new LinearGradient(x0, 0, x1, 0, new int[]{0x0DFFFFFF, 0x00FFFFFF, 0x12000000}, null, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        sh(new BitmapShader(gbaNoise(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        c.drawPath(path, paint);
        paint.setShader(null);
        c.save();
        c.clipPath(path);
        stroke.setColor(0x2E000000); // the shell rolls away at the very edge
        stroke.setStrokeWidth(4.5f * u);
        c.drawPath(path, stroke);
        c.restore();
        stroke.setColor(0x1AFFFFFF);
        stroke.setStrokeWidth(1f);
        c.drawPath(path, stroke);

        // screen panel: large, rounded and dark, about half the width and 63% of the height, a little above centre
        float px0 = cx - 62.5f * u, px1 = cx + 62.5f * u, py0 = y0 + 18f * u, py1 = y0 + 108f * u, pr = 10f * u;
        rect.set(px0 - 1.2f * u, py0 - 1.2f * u, px1 + 1.2f * u, py1 + 1.2f * u);
        stroke.setColor(0x24FFFFFF);
        stroke.setStrokeWidth(0.8f * u);
        c.drawRoundRect(rect, pr + 1.2f * u, pr + 1.2f * u, stroke);
        rect.set(px0, py0, px1, py1);
        sh(new LinearGradient(0, py0, 0, py1, 0xFF2C2B35, 0xFF1D1C24, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, pr, pr, paint);
        sh(new LinearGradient(0, py0, 0, py0 + 6f * u, 0x40000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, pr, pr, paint);
        paint.setShader(null);
        rect.set(px0 + 0.8f * u, py0 + 0.8f * u, px1 - 0.8f * u, py1 - 0.8f * u);
        stroke.setColor(0x12FFFFFF);
        stroke.setStrokeWidth(0.6f * u);
        c.drawRoundRect(rect, pr - 0.8f * u, pr - 0.8f * u, stroke);
        rect.set(cx - 55.5f * u, y0 + 28.5f * u, cx + 55.5f * u, y0 + 104.2f * u); // thin printed frame round the screen
        stroke.setColor(0x1AFFFFFF);
        stroke.setStrokeWidth(0.5f * u);
        c.drawRoundRect(rect, 2f * u, 2f * u, stroke);

        // D-pad on the left wing, about 14% of the width across
        drawDpad(c, x0 + 31f * u, y0 + 50f * u, 35f * u, 0xFF2A2933, 0x14000000);
        // two small stacked buttons under it
        for (int i = 0; i < 2; i++) {
            float bx = x0 + 40f * u, by = y0 + (76f + i * 10f) * u;
            paint.setColor(blend(ctop, 0xFF000000, 0.22f));
            c.drawCircle(bx, by, 4.4f * u, paint);
            sh(new RadialGradient(bx - 0.9f * u, by - 1.1f * u, 4.2f * u, 0xFF8A8996, 0xFF3A3946, Shader.TileMode.CLAMP));
            c.drawCircle(bx, by, 3.4f * u, paint);
            paint.setShader(null);
        }
        // two round buttons on a diagonal, the higher one on the outside
        int rec = blend(ctop, 0xFF000000, 0.20f);
        drawFaceButton(c, x0 + 225f * u, y0 + 44f * u, 8.5f * u, rec);
        drawFaceButton(c, x0 + 203f * u, y0 + 57f * u, 8.5f * u, rec);
        // speaker grille under them: small holes in slanted rows
        paint.setColor(0x8C000000);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 4; col++) {
                float hx = x0 + (204f + col * 4.6f + (1 - row) * 2.3f) * u, hy = y0 + (77f + row * 4.6f) * u;
                c.drawCircle(hx, hy, 1.25f * u, paint);
            }
        }

        // the slot at the far edge of the top surface (the cart goes in behind the face) and the link port
        gbaOpening(c, cx - cw / 2f - 0.8f * u, y0 - GBA_BAND * u - 0.2f * u, cx + cw / 2f + 0.8f * u, y0 - GBA_BAND * u + 2.2f * u, 0.6f * u);
        float lx0 = cx - cw / 2f - 15f * u, lx1 = cx - cw / 2f - 3f * u;
        gbaOpening(c, lx0, y0 - 2.4f * u, lx1, y0 + 1.6f * u, u);
        rect.set(lx0 + 2.2f * u, y0 - 1.2f * u, lx1 - 2.2f * u, y0 + 0.2f * u);
        sh(new LinearGradient(0, y0 - 1.2f * u, 0, y0 + 0.2f * u, 0xFF4D4D5C, 0xFF292933, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, 0.4f * u, 0.4f * u, paint);
        paint.setShader(null);
        paint.setColor(0x8CD9B866);
        for (int i = 0; i < 5; i++) {
            float pxi = lx0 + 3f * u + i * 1.6f * u;
            c.drawRect(pxi, y0 - 0.9f * u, pxi + 0.7f * u, y0 - 0.3f * u, paint);
        }

        gbaCaps(c, x0, y0, u);
    }

    /** The GBA's screen (3:2, the real 61.2 x 40.8 mm): unlit and reflective, warming up after the clunk. */
    private void drawGbaScreen(Canvas c, float cx, float y0, float u, float power) {
        float sx0 = cx - 53f * u, sx1 = cx + 53f * u, sy0 = y0 + 31f * u, sy1 = y0 + 101.7f * u;
        rect.set(sx0 - u, sy0 - u, sx1 + u, sy1 + u);
        paint.setColor(0xFF09090C);
        c.drawRoundRect(rect, 1.2f * u, 1.2f * u, paint);
        rect.set(sx0, sy0, sx1, sy1);
        paint.setColor(blend(0xFF23262B, 0xFF56626A, power));
        c.drawRect(rect, paint);
        if (power > 0) {
            sh(new RadialGradient(cx, (sy0 + sy1) / 2f, 60f * u,
                    Color.argb((int) (46 * power), 220, 230, 240), 0x00DCE6F0, Shader.TileMode.CLAMP));
            c.drawRect(rect, paint);
        }
        sh(new LinearGradient(0, sy0, 0, sy0 + 5f * u, 0x59000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(rect, paint);
        sh(new LinearGradient(sx0, sy0, sx0 + 60f * u, sy0 + 60f * u,
                new int[]{0x14FFFFFF, 0x14FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.5f, 0.52f}, Shader.TileMode.CLAMP));
        c.drawRect(rect, paint);
        paint.setShader(null);
    }

    /** The GBA cart's back (seen when it has flipped, front view): plain shell, a recess, a screw, the handle ledge. */
    private void drawGbaCartBack(Canvas c, RectF r, float w, float h) {
        gbaLedge(c, r, w, h);
        rect.set(r.left + w * 0.10f, r.top + h * 0.30f, r.right - w * 0.10f, r.bottom - h * 0.08f);
        float rr = Math.min(w, h) * 0.04f;
        paint.setColor(blend(style.body, 0xFF000000, 0.07f));
        c.drawRoundRect(rect, rr, rr, paint);
        stroke.setColor(0x40000000);
        stroke.setStrokeWidth(Math.max(1f, h * 0.012f));
        c.drawRoundRect(rect, rr, rr, stroke);
        gbaScrew(c, r.centerX(), r.top + h * 0.62f, w * 0.012f);
    }

    /** The GBA cart's top handle: one ledge across it that rises in a gentle arc in the middle (a finger rest). */
    private void gbaLedge(Canvas c, RectF r, float w, float h) {
        float gy = r.top + h * 0.145f, rise = h * 0.05f, gcx = r.centerX();
        for (int pass = 0; pass < 2; pass++) {
            float dy = pass == 0 ? 0f : -h * 0.02f;
            path2.reset();
            path2.moveTo(r.left + w * 0.04f, gy + dy);
            path2.cubicTo(gcx - w * 0.20f, gy + dy, gcx - w * 0.15f, gy - rise + dy, gcx, gy - rise + dy);
            path2.cubicTo(gcx + w * 0.15f, gy - rise + dy, gcx + w * 0.20f, gy + dy, r.right - w * 0.04f, gy + dy);
            stroke.setColor(pass == 0 ? 0x61000000 : 0x73FFFFFF);
            stroke.setStrokeWidth(Math.max(1f, h * (pass == 0 ? 0.022f : 0.014f)));
            c.drawPath(path2, stroke);
        }
    }

    /** A tri-wing screw head: recessed ring, metal head, three slots. */
    private void gbaScrew(Canvas c, float x, float y, float m) {
        paint.setColor(0x4D000000);
        c.drawCircle(x, y, 2.4f * m, paint);
        sh(new RadialGradient(x - 0.6f * m, y - 0.7f * m, 1.9f * m, 0xFFCCCCD6, 0xFF6B6B7A, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, 1.7f * m, paint);
        paint.setShader(null);
        stroke.setColor(0xA6000000);
        stroke.setStrokeWidth(0.42f * m);
        for (int a = -90; a < 270; a += 120) {
            double r = Math.toRadians(a);
            c.drawLine(x, y, x + (float) Math.cos(r) * 1.25f * m, y + (float) Math.sin(r) * 1.25f * m, stroke);
        }
    }

    /** Handheld body: rounded, lit from the top, running off the bottom of the screen. */
    private void bodyRect(Canvas c, float x0, float y0, float x1, int h, float radius) {
        rect.set(x0, y0, x1, h * 1.3f);
        sh(new LinearGradient(0, y0, 0, h,
                new int[]{blend(style.consoleTop, 0xFFFFFFFF, 0.10f), style.consoleTop, style.consoleBottom},
                new float[]{0f, 0.25f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, radius, radius, paint);
        paint.setShader(null);
        stroke.setColor(0x1AFFFFFF);
        stroke.setStrokeWidth(2);
        c.drawRoundRect(rect, radius, radius, stroke);
    }

    /** A rotated rounded bar in the current paint colour. */
    private void capsule(Canvas c, float cx, float cy, float len, float r, float degrees) {
        c.save();
        c.translate(cx, cy);
        c.rotate(degrees);
        rect.set(-len / 2f, -r, len / 2f, r);
        c.drawRoundRect(rect, r, r, paint);
        c.restore();
    }

    private void drawScreen(Canvas c, float x0, float y0, float x1, float y1, int h, float power, float r) {
        rect.set(x0, y0, x1, y1);
        paint.setColor(blend(style.screenOff, style.screenOn, power));
        c.drawRoundRect(rect, r, r, paint);
        sh(new LinearGradient(x0, y0, x1, y1,
                new int[]{Color.argb((int) (15 + 36 * power), 255, 255, 255), 0x00FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, r, r, paint);
        sh(new LinearGradient(0, y0, 0, y0 + (y1 - y0) * 0.12f, 0x59000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, r, r, paint); // inner shadow at the top
        paint.setShader(null);
    }

    private void drawDpad(Canvas c, float cx, float cy, float s, int color, int recess) {
        paint.setColor(recess);
        c.drawCircle(cx, cy, s * 0.72f, paint);
        float t = s * 0.34f, r = t * 0.18f;
        paint.setColor(color);
        rect.set(cx - t / 2f, cy - s / 2f, cx + t / 2f, cy + s / 2f);
        c.drawRoundRect(rect, r, r, paint);
        rect.set(cx - s / 2f, cy - t / 2f, cx + s / 2f, cy + t / 2f);
        c.drawRoundRect(rect, r, r, paint);
        paint.setColor(0x1AFFFFFF);
        c.drawRect(cx - t / 2f + 1, cy - s / 2f + 1, cx + t / 2f - 1, cy - s / 2f + s * 0.18f, paint);
        paint.setColor(0x40000000);
        c.drawCircle(cx, cy, t * 0.26f, paint);
    }

    /** A round face button with a soft highlight, sitting in a recess. */
    private void drawFaceButton(Canvas c, float x, float y, float r, int recess) {
        paint.setColor(recess);
        c.drawCircle(x, y, r * 1.18f, paint);
        sh(new RadialGradient(x - r * 0.35f, y - r * 0.4f, r * 1.1f,
                blend(style.consoleAccent, 0xFFFFFFFF, 0.30f), style.consoleAccent, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, paint);
        paint.setShader(null);
    }

    /** A console key: PILL slider, RECT key, or ROUND button (h = radius for round). */
    private void drawKey(Canvas c, float x, float y, float bw, float bh, int shape, int screenH) {
        int recess = blend(style.consoleTop, 0xFF000000, 0.30f);
        if (shape == ShimLogic.Style.ROUND) {
            float r = bh;
            paint.setColor(recess);
            c.drawCircle(x, y, r * 1.22f, paint);
            paint.setColor(style.consoleAccent);
            c.drawCircle(x, y, r, paint);
            paint.setColor(0x40FFFFFF);
            c.drawCircle(x - r * 0.3f, y - r * 0.35f, r * 0.35f, paint);
            return;
        }
        float e = screenH * 0.006f;
        float q = shape == ShimLogic.Style.RECT ? bh * 0.18f : bh / 2f;
        rect.set(x - e, y - e, x + bw + e, y + bh + e);
        paint.setColor(recess);
        c.drawRoundRect(rect, q + e, q + e, paint);
        rect.set(x, y, x + bw, y + bh);
        paint.setColor(style.consoleAccent);
        c.drawRoundRect(rect, q, q, paint);
        paint.setColor(0x33FFFFFF);
        c.drawRect(x + bw * 0.15f, y + bh * 0.2f, x + bw * 0.85f, y + bh * 0.35f, paint);
    }

    private void drawLed(Canvas c, float lx, float ly, int h, float ledOn) {
        float lr = h * 0.012f;
        int lc = style.ledColor;
        if (ledOn > 0) {
            sh(new RadialGradient(lx, ly, lr * 6,
                    Color.argb((int) (120 * ledOn), Color.red(lc), Color.green(lc), Color.blue(lc)),
                    Color.argb(0, Color.red(lc), Color.green(lc), Color.blue(lc)), Shader.TileMode.CLAMP));
            c.drawCircle(lx, ly, lr * 6, paint);
            paint.setShader(null);
        }
        paint.setColor(blend(blend(lc, 0xFF000000, 0.78f), lc, ledOn));
        c.drawCircle(lx, ly, lr, paint);
    }

    private static int blend(int a, int b, float t) {
        int ar = Color.red(a), ag = Color.green(a), ab = Color.blue(a);
        int br = Color.red(b), bg = Color.green(b), bb = Color.blue(b);
        return Color.rgb((int) (ar + (br - ar) * t), (int) (ag + (bg - ag) * t), (int) (ab + (bb - ab) * t));
    }

    // -------------------------------------------------------------------- cart

    private void drawCart(Canvas c, RectF r, boolean back) {
        float w = r.width(), h = r.height();
        float corner = style.corner * Math.min(w, h) * 2;

        // drop shadow (not on the GBA's back view: its cart stands in a slot, with a contact shadow instead)
        if (kind != BACK) {
            paint.setColor(0x55000000);
            shadowRect.set(r.left + w * 0.03f, r.top + h * 0.03f, r.right + w * 0.03f, r.bottom + h * 0.03f);
            c.drawRoundRect(shadowRect, corner, corner, paint);
        }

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
        sh(new LinearGradient(r.left, 0, r.right, 0,
                new int[]{0x30FFFFFF, 0x00FFFFFF, 0x28000000}, null, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        paint.setShader(null);

        // edge
        stroke.setColor(style.accent);
        stroke.setStrokeWidth(Math.max(2, w * 0.015f));
        c.drawPath(path, stroke);

        if (back && style.model == ShimLogic.Style.GBA) {
            drawGbaCartBack(c, r, w, h);
            return;
        }
        if (back) {
            // back of the cart: a recessed panel, a screw, grip lines
            rect.set(r.left + w * 0.16f, r.top + h * 0.14f, r.right - w * 0.16f, r.bottom - h * 0.30f);
            paint.setColor(blend(style.body, 0xFF000000, 0.12f));
            c.drawRoundRect(rect, Math.min(w, h) * 0.03f, Math.min(w, h) * 0.03f, paint);
            paint.setColor(blend(style.body, 0xFF000000, 0.35f));
            c.drawCircle(r.centerX(), r.top + h * 0.78f, Math.min(w, h) * 0.035f, paint);
            stroke.setStrokeWidth(Math.max(1.5f, h * 0.008f));
            for (int i = 0; i < 3; i++) {
                float yy = r.bottom - h * (0.10f + i * 0.035f);
                c.drawLine(r.left + w * 0.30f, yy, r.right - w * 0.30f, yy, stroke);
            }
            return;
        }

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
        RectF focus = labelRect, logoArea = labelRect;
        float focusBottomR = lr;
        if ((kind == BACK || kind == GFRONT) && !back) {
            gbaLedge(c, r, w, h); // the GBA cart's top handle, the only part left out once it's in
        }
        if (art != null) {
            c.save();
            path.reset();
            path.addRoundRect(focus, new float[]{lr, lr, lr, lr, focusBottomR, focusBottomR, focusBottomR, focusBottomR}, Path.Direction.CW);
            c.clipPath(path);
            drawCenterCrop(c, art, focus);
            if (logo != null) drawLogo(c, logo, logoArea);
            c.restore();
        } else {
            drawLabelText(c, logoArea, style.pixel ? 0xFFFFF1E8 : 0xFF1A1A1E);
        }
        // label gloss
        sh(new LinearGradient(0, labelRect.top, 0, labelRect.bottom,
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
        sh(new SweepGradient(cx, cy,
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
        sh(new RadialGradient(cxl, cyl, Math.max(lw, lh) * 0.7f, 0x88000000, 0x00000000, Shader.TileMode.CLAMP));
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
