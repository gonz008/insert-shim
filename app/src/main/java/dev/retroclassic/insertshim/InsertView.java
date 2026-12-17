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

    /** How the media goes in: straight down a top slot, flipped into a handheld, into a front door, or into a disc lid. */
    private static final int TOP = 0, FLIP = 1, FRONT_DOOR = 2, LID = 3;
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
    private final RectF doorTmp = new RectF();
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
        if (style.handheld()) kind = FLIP;
        else if (style.layout == ShimLogic.Style.FRONT) kind = FRONT_DOOR;
        else if (style.layout == ShimLogic.Style.DISC_LID) kind = LID;
        else kind = TOP;
        tHold = kind == FLIP ? 1000 : 900;
        tFlipEnd = kind == FLIP ? tHold + 280 : tHold;
        long dur = kind == FLIP ? 330 : kind == FRONT_DOOR ? 480 : kind == LID ? 520 : 350;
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

    private static float clamp01(float x) { return x < 0 ? 0 : (x > 1 ? 1 : x); }

    private static float easeOutBack(float x) {
        float c1 = 1.70158f, c3 = c1 + 1;
        float p = x - 1;
        return 1 + c3 * p * p * p + c1 * p * p;
    }

    private static float easeInCubic(float x) { return x * x * x; }

    private static float smooth(float x) { return x * x * (3 - 2 * x); }

    /** The NES-style front door on the console face. */
    private RectF doorRect(int w, int h, float slotY, float mediaWidth) {
        float dw = mediaWidth * 0.95f;
        doorTmp.set(w / 2f - dw / 2f, slotY + h * 0.045f, w / 2f + dw / 2f, slotY + h * 0.125f);
        return doorTmp;
    }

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
        float cx = w / 2f;

        float restTop = slotY + mh * 0.10f - mh;   // sitting just in the slot
        if (kind == FRONT_DOOR) restTop = slotY - mh - h * 0.02f; // held just above the console
        if (kind == LID) restTop = slotY - mh * 0.95f;            // held above the lid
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

        if (kind == TOP || kind == FLIP) {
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
        } else if (kind == FRONT_DOOR) {
            // Front-loader: the cart slides back into the door, shrinking with distance.
            drawConsole(canvas, w, h, slotY, mw, ledOn);
            float e = smooth(pIns);
            float scale = lerp(1f, 0.34f, e);
            float doorCY = slotY + h * 0.085f;
            float ccy = lerp(top + mh / 2f, doorCY, e);
            int alpha = (int) (255 * (pIns < 0.7f ? 1f : Math.max(0f, 1f - (pIns - 0.7f) / 0.3f)));
            if (alpha > 0) {
                canvas.save();
                if (pIns > 0.55f) canvas.clipRect(doorRect(w, h, slotY, mw)); // inside the door now
                canvas.saveLayerAlpha(0, 0, w, h, alpha);
                canvas.translate(cx, ccy);
                canvas.scale(scale, scale);
                canvas.translate(-cx, -(top + mh / 2f));
                cartRect.set(cx - mw / 2f, top, cx + mw / 2f, top + mh);
                drawCart(canvas, cartRect, false);
                canvas.restore();
                canvas.restore();
            }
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
        paint.setShader(new LinearGradient(0, 0, 0, h, 0xFF1C1E2C, 0xFF09090D, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(new RadialGradient(w / 2f, h * 0.72f, w * 0.45f, 0x332F5BFF, 0x002F5BFF, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
    }

    // ------------------------------------------------------------------ console

    private void drawConsole(Canvas c, int w, int h, float slotY, float mediaWidth, float ledOn) {
        float left = w * 0.10f, right = w * 0.90f;
        float r = h * 0.03f;
        rect.set(left, slotY, right, h * 1.05f);
        paint.setShader(new LinearGradient(0, slotY, 0, h, style.consoleTop, style.consoleBottom, Shader.TileMode.CLAMP));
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

        if (style.layout == ShimLogic.Style.FRONT) {
            // front-loader: a door in the face instead of a slot on top
            RectF d = doorRect(w, h, slotY, mediaWidth);
            float e = h * 0.008f;
            rect.set(d.left - e, d.top - e, d.right + e, d.bottom + e);
            paint.setColor(blend(style.consoleTop, 0xFF000000, 0.25f));
            c.drawRoundRect(rect, h * 0.01f, h * 0.01f, paint);
            paint.setColor(0xFF0A0A0C);
            c.drawRoundRect(d, h * 0.006f, h * 0.006f, paint);
            return;
        }

        // slot opening
        float sw = mediaWidth * (disc ? 1.02f : 1.10f), sh = h * (disc ? 0.016f : 0.022f);
        rect.set(w / 2f - sw / 2f, slotY - sh * 0.15f, w / 2f + sw / 2f, slotY + sh);
        paint.setColor(0xFF050507);
        c.drawRoundRect(rect, sh * 0.4f, sh * 0.4f, paint);
    }

    // ----------------------------------------------------------------- handheld

    /** Upright or wide handheld: the cart goes into the top edge; the screen powers on with the clunk. */
    private void drawHandheld(Canvas c, int w, int h, float slotY, float mediaWidth, float power, float ledOn) {
        float cx = w / 2f;
        boolean upright = style.layout == ShimLogic.Style.PORTRAIT;
        float bw = upright ? h * 0.78f : w * 0.90f;
        float x0 = cx - bw / 2f, x1 = cx + bw / 2f;
        float rad = h * 0.05f;

        rect.set(x0, slotY, x1, h * 1.2f);
        paint.setShader(new LinearGradient(0, slotY, 0, h, style.consoleTop, style.consoleBottom, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, rad, rad, paint);
        paint.setShader(null);
        // ridge along the top edge where the cart goes in
        paint.setColor(0x2E000000);
        c.drawRect(x0 + rad, slotY + h * 0.012f, x1 - rad, slotY + h * 0.012f + Math.max(1.5f, h * 0.004f), paint);

        int dark = blend(style.consoleTop, 0xFF000000, 0.55f);
        if (upright) {
            float bx0 = x0 + bw * 0.09f, by0 = slotY + h * 0.06f, bx1 = x1 - bw * 0.09f, by1 = slotY + h * 0.30f;
            rect.set(bx0, by0, bx1, by1);
            paint.setColor(style.bezel);
            c.drawRoundRect(rect, h * 0.016f, h * 0.016f, paint);
            drawScreen(c, bx0 + bw * 0.17f, by0 + h * 0.025f, bx1 - bw * 0.17f, by1 - h * 0.025f, h, power);
            drawLed(c, bx0 + bw * 0.07f, by0 + (by1 - by0) * 0.42f, h, ledOn);
            drawDpad(c, x0 + bw * 0.24f, slotY + h * 0.39f, h * 0.085f, dark);
            for (int i = 0; i < 2; i++) drawFaceButton(c, x1 - bw * 0.30f + i * bw * 0.13f, slotY + h * 0.40f - i * h * 0.03f, h * 0.026f);
            paint.setColor(blend(style.consoleTop, 0xFF000000, 0.35f));
            for (int i = 0; i < 2; i++) {
                float px = cx - bw * 0.11f + i * bw * 0.13f, py = slotY + h * 0.465f;
                rect.set(px, py, px + bw * 0.09f, py + h * 0.014f);
                c.drawRoundRect(rect, h * 0.007f, h * 0.007f, paint);
            }
        } else {
            float sw = bw * 0.40f;
            float sx0 = cx - sw / 2f, sx1 = cx + sw / 2f, sy0 = slotY + h * 0.07f, sy1 = slotY + h * 0.34f;
            rect.set(sx0 - bw * 0.035f, sy0 - h * 0.025f, sx1 + bw * 0.035f, sy1 + h * 0.025f);
            paint.setColor(style.bezel);
            c.drawRoundRect(rect, h * 0.016f, h * 0.016f, paint);
            drawScreen(c, sx0, sy0, sx1, sy1, h, power);
            drawDpad(c, x0 + bw * 0.14f, slotY + h * 0.22f, h * 0.09f, dark);
            drawLed(c, x0 + bw * 0.14f, slotY + h * 0.10f, h, ledOn);
            for (int i = 0; i < 2; i++) drawFaceButton(c, x1 - bw * 0.17f + i * bw * 0.07f, slotY + h * 0.235f - i * h * 0.035f, h * 0.026f);
        }

        // slot opening on the top edge
        float sw2 = mediaWidth * 1.10f, sh2 = h * 0.022f;
        rect.set(cx - sw2 / 2f, slotY - sh2 * 0.15f, cx + sw2 / 2f, slotY + sh2 * 0.55f);
        paint.setColor(0xFF050507);
        c.drawRoundRect(rect, sh2 * 0.3f, sh2 * 0.3f, paint);
    }

    private void drawScreen(Canvas c, float x0, float y0, float x1, float y1, int h, float power) {
        rect.set(x0, y0, x1, y1);
        float r = h * 0.012f;
        paint.setColor(blend(style.screenOff, style.screenOn, power));
        c.drawRoundRect(rect, r, r, paint);
        if (power > 0) {
            paint.setShader(new LinearGradient(x0, y0, x1, y1,
                    new int[]{Color.argb((int) (46 * power), 255, 255, 255), 0x00FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, r, r, paint);
            paint.setShader(null);
        }
    }

    private void drawDpad(Canvas c, float cx, float cy, float s, int color) {
        float t = s * 0.36f;
        paint.setColor(color);
        c.drawRect(cx - t / 2f, cy - s / 2f, cx + t / 2f, cy + s / 2f, paint);
        c.drawRect(cx - s / 2f, cy - t / 2f, cx + s / 2f, cy + t / 2f, paint);
        paint.setColor(0x14FFFFFF);
        c.drawCircle(cx, cy, t * 0.28f, paint);
    }

    private void drawFaceButton(Canvas c, float x, float y, float r) {
        paint.setColor(blend(style.consoleTop, 0xFF000000, 0.25f));
        c.drawCircle(x, y, r * 1.2f, paint);
        paint.setColor(style.consoleAccent);
        c.drawCircle(x, y, r, paint);
        paint.setColor(0x40FFFFFF);
        c.drawCircle(x - r * 0.3f, y - r * 0.35f, r * 0.35f, paint);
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
            paint.setShader(new RadialGradient(lx, ly, lr * 6,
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
