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
 * drop in (0-380 ms) -> hold so the label reads (380-900) -> go in (top slot, handheld flip, disc lid or
 * front door; clunk) -> power light on -> fade to black -> hand off.
 */
final class InsertView extends View {

    interface Listener {
        void onLand();
        void onInsert();
        void onFinished();
    }

    /** How the media goes in: straight down a top slot, flipped into a handheld, laid into a disc lid, or slid through a front door. */
    private static final int TOP = 0, FLIP = 1, LID = 3, BACK = 4, GFRONT = 5, DOOR = 6;
    private final int kind;
    // Timeline (ms): drop in, hold so the label reads, [flip], insert (clunk), fade.
    private final long tLand = 380, tHold, tFlipEnd, tInsert, tFade, tEnd;

    private final ShimLogic.Style style;
    private String title;
    private Bitmap art;
    private Bitmap logo;
    private Bitmap logoArt; // the game's logo (Cocoon's logo folder): cartridge labels, and a handheld's screen once on
    private Bitmap greenLogo;  // the same logo in the original Game Boy's four greens (made once)
    private Bitmap greenFrom;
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
        else if (style.model == ShimLogic.Style.NDS) kind = TOP;  // label up into Slot 1, behind the lower half: no flip
        else if (style.handheld()) kind = FLIP;
        else if (style.layout == ShimLogic.Style.DISC_LID) kind = LID;
        else if (style.model == ShimLogic.Style.NES) kind = DOOR; // front-loader
        else kind = TOP;
        boolean flips = kind == FLIP || kind == GFRONT;
        tHold = flips ? 1000 : 900;
        // a handheld cart flips before it goes in; the front-loader's cart tips onto its back
        tFlipEnd = flips ? tHold + 280 : kind == DOOR ? tHold + 300 : tHold;
        long dur = kind == FLIP ? 330 : kind == LID ? 780 : kind == DOOR ? 640 : (kind == BACK || kind == GFRONT) ? 380 : 350;
        tInsert = tFlipEnd + dur;
        tFade = tInsert + 200;
        tEnd = tInsert + 500;
        stroke.setStyle(Paint.Style.STROKE);
        labelText.setColor(0xFF1A1A1E);
        labelText.setFakeBoldText(true);
        setKeepScreenOn(true);
    }

    /**
     * The game's logo from Cocoon's logo folder: the art on cartridge labels, and what a handheld's screen shows
     * once the cart is in. None: labels fall back to the other art (or the title) and the screen just lights up.
     */
    void setLogoArt(Bitmap b) {
        logoArt = b;
        postInvalidateOnAnimation();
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
        } else if (handheld) {
            // the whole handheld shows, low on the screen; the cart is sized to match it
            mw = handheldGeom(w, h);
            mh = mw * style.height / style.width;
            slotY = hT;
        } else {
            consoleGeom(w, h);  // each console in its own shape; the slot (or lid) is in its top surface
            slotY = cSlot;
            // Carts at their real share of the console: the AES cart is the biggest of all, the N64's about 45%,
            // and a coin is a speck beside a cabinet. A disc is simply its real 120 mm at the console's scale.
            float share = 0f;
            switch (style.model) {
                case ShimLogic.Style.NEOGEO:     share = 0.62f; break;
                case ShimLogic.Style.N64:        share = 0.45f; break;
                case ShimLogic.Style.ATARI2600:  share = 0.355f; break;
                case ShimLogic.Style.ATARI7800:  share = 0.345f; break;
                case ShimLogic.Style.TG16:       share = 0.58f; break;
                case ShimLogic.Style.VIRTUALBOY: share = 0.36f; break;
                case ShimLogic.Style.SEGA32X:    share = 0.72f; break;
                case ShimLogic.Style.ARCADE:     share = 0.21f; break;
                default: break;
            }
            if (style.layout == ShimLogic.Style.DISC_LID) mw = style.width * cs;
            else if (share > 0f) mw = share * cW;
            mh = mw * style.height / style.width;
        }
        float cx = w / 2f;

        float restTop = slotY + mh * 0.10f - mh;   // sitting just in the slot
        if (style.model == ShimLogic.Style.ARCADE) restTop = slotY + mh * 0.12f;  // the coin drops right through
        if (kind == LID) restTop = Math.max(h * 0.03f, slotY - mh * 0.95f); // held above the lid
        if (kind == BACK) restTop = slotY - GBA_SLOT_IN * gbaUnit(w, h) + 3f * gbaUnit(w, h) - mh; // lined up in the slot
        if (kind == GFRONT) restTop = slotY - GBA_BAND * gbaUnit(w, h) + 3f * gbaUnit(w, h) - mh;  // at the slot, behind the top edge
        if (kind == DOOR) restTop = cy(92) - mh;                  // upright, just above the front edge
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
            // how much of the cart is left showing: Game Boy carts stand well out, N64 and AES carts about half
            boolean ds = style.model == ShimLogic.Style.NDS;
            float out = (style.model == ShimLogic.Style.GB || style.model == ShimLogic.Style.GBC) ? 0.35f
                    : (style.model == ShimLogic.Style.N64 || style.model == ShimLogic.Style.NEOGEO) ? 0.50f : 0.14f;
            // the DS card slides down behind the lid and the hinge into Slot 1, ending behind the lower half
            float inTop = ds ? hT + 82f * hs : slotY - mh * out;
            float tp = t >= tFlipEnd ? lerp(top, inTop, pIns * pIns * pIns) : top;
            if (!handheld) drawConsole(canvas, w, h, slotY, mw, ledOn); // the console first: the cart stands in front of its back
            canvas.save();
            if (!ds) canvas.clipRect(0, 0, w, slotY);     // disappears into the slot (the DS just hides the card)
            canvas.save();
            canvas.translate(cx, 0);
            float sx = Math.max(Math.abs(flipX), 0.02f);
            canvas.scale(back ? -sx : sx, 1f);            // mirrored on the back, so the notch swaps sides
            canvas.translate(-cx, 0);
            cartRect.set(cx - mw / 2f, tp, cx + mw / 2f, tp + mh);
            drawCart(canvas, cartRect, back);
            canvas.restore();
            if (!handheld) { // shade where it goes into the slot
                float g = 6f * cs;
                sh(new LinearGradient(0, slotY - g, 0, slotY, 0x00000000, 0x80000000, Shader.TileMode.CLAMP));
                canvas.drawRect(cx - mw / 2f, slotY - g, cx + mw / 2f, slotY, paint);
                paint.setShader(null);
            }
            canvas.restore();
            if (handheld) drawHandheld(canvas, w, h, slotY, mw, power, ledOn);
        } else if (kind == LID) {
            // Top-loading disc: the lid swings up and back on its rear hinge, the disc is lowered flat, label up,
            // straight down onto the spindle, then the lid shuts.
            drawConsole(canvas, w, h, slotY, mw, ledOn);
            float open;                                    // 0 shut .. 1 fully up
            if (t < tLand + 40) open = 0;
            else if (t < tHold) open = smooth(clamp01((t - tLand - 40) / (float) (tHold - tLand - 80)));
            else if (pIns < 0.58f) open = 1;
            else { float q = (pIns - 0.58f) / 0.42f; open = 1 - q * q; }
            if (t >= tInsert) open = 0;
            // up and back, a little short of upright (so it stays on screen)
            float th = open * (float) Math.toRadians(style.model == ShimLogic.Style.DREAMCAST ? 64 : 70);
            float radius = mh / 2f, dry = radius * lidRY / lidRX;
            float hoverY = Math.max(lidY - h * 0.27f, dry + h * 0.05f), seatY = lidY - 1.5f * cs;
            float dcy;
            if (t < tLand) dcy = lerp(-dry - 20, hoverY, easeOutBack(clamp01(t / (float) tLand)));
            else if (t < tHold) dcy = hoverY + (float) Math.sin((t - tLand) / 140.0) * mh * 0.008f;
            else dcy = lerp(hoverY, seatY, smooth(clamp01(pIns / 0.55f)));
            boolean lidOverDisc = t >= tHold && pIns >= 0.56f;  // shutting over it
            if (th > 0.001f || lidOverDisc) discWell(canvas);
            if (!lidOverDisc) drawLidAt(canvas, th);
            // the disc's shadow, firming up as it comes down
            float near = clamp01(1 - (seatY - dcy) / Math.max(1f, seatY - hoverY));
            ovalTmp.set(lidX - radius * (1.08f - 0.10f * near), lidY - dry * (1.08f - 0.10f * near) + 1.5f * cs,
                    lidX + radius * (1.08f - 0.10f * near), lidY + dry * (1.08f - 0.10f * near) + 1.5f * cs);
            paint.setColor(((int) (40 + 80 * near)) << 24);
            canvas.drawOval(ovalTmp, paint);
            canvas.save();
            canvas.translate(lidX, dcy);
            canvas.scale(1f, dry / radius);               // lying flat: the same shape as the lid's opening
            drawDisc(canvas, 0, 0, radius, 0);
            canvas.restore();
            if (lidOverDisc) drawLidAt(canvas, th);
        } else {
            // Front-loader: the door swings up into the console, the cart tips onto its back (label up) and
            // slides in away from us, a little smaller as it goes, then the door shuts and hides it.
            float s = cs, dl = cL + 0.05f * cW, dr = dl + 0.70f * cW, dt = cy(79), db = cy(44), dcx = (dl + dr) / 2f;
            float door;                                    // 0 shut .. 1 open
            if (t < tLand + 100) door = 0;
            else if (t < tHold) door = smooth(clamp01((t - tLand - 100) / (float) (tHold - tLand - 140)));
            else if (pIns < 0.64f) door = 1;
            else { float q = (pIns - 0.64f) / 0.36f; door = 1 - q * q; }
            if (t >= tInsert) door = 0;
            nesDoor = door;
            drawConsole(canvas, w, h, slotY, mw, ledOn);
            final float hl = 64f, thick = 17f;            // lying label up at this height (mm); 17 mm thick
            float zStart = mh / s + 8f, zEnd = -14f;       // its near edge, from just in front of the door to inside
            float alpha = 0, edgeY, sc = 1f;
            boolean sliding = false;
            if (t < tHold) {
                edgeY = top + mh;
            } else if (t < tFlipEnd) {
                float pt = smooth(clamp01((t - tHold) / (float) (tFlipEnd - tHold)));
                alpha = pt * (float) (Math.PI / 2);
                edgeY = lerp(restTop + mh, cy(hl) + zStart * TILT * s, pt);
            } else {
                alpha = (float) (Math.PI / 2);
                float ps = clamp01(pIns / 0.60f);
                float z = lerp(zStart, zEnd, ps * ps * (3 - 2 * ps));
                sc = 1f - 0.14f * (zStart - z) / (zStart - zEnd);
                edgeY = cy(hl) + z * TILT * s;
                sliding = true;
            }
            canvas.save();
            if (sliding) { // once past the face it only shows through the open door
                pPart.reset();
                pPart.addRect(dl, dt, dr, db, Path.Direction.CW);
                pPart.addRect(0, cy(hl), w, h, Path.Direction.CW);
                canvas.clipPath(pPart);
            }
            drawLaidCart(canvas, dcx, edgeY, alpha, sc, mw, mh, thick * s);
            canvas.restore();
            drawNesDoor(canvas, dl, dt, dr, db, door, t >= tFlipEnd);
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

    // Each home console has its own drawing, seen from the front and a little above: its top surface (shown
    // at TILT of its depth, a little narrower at the back) over its front face, standing on the floor. Sizes
    // are millimetres from the real units (`cs` pixels each), so the face proportions follow the real ones.
    // Era-inspired shapes, ports and controls, with no logos or lettering.
    private static final float TILT = 0.30f;
    private float cs, cL, cR, cW, cBot, cSlot, lidX, lidY, lidRX, lidRY, pxu;
    private float nesDoor; // the NES door: 0 shut .. 1 open (set by the DOOR insert)
    private final Path pBody = new Path(), pPart = new Path(), pPort = new Path();

    /** Where the console sits, and so where its slot (or disc lid) is; worked out before the frame is drawn. */
    private void consoleGeom(int w, int h) {
        // real width, shown height and the slot's height above the floor (mm), and the most of the width it takes
        float W, tall, slot, frac, hf = 0.52f;
        switch (style.model) {
            case ShimLogic.Style.NES:       W = 256; tall = 85 + 203 * TILT; slot = 85 + 0.55f * 203 * TILT; frac = 0.80f; break;
            case ShimLogic.Style.SNES:      W = 254; tall = 128;    slot = 105;  frac = 0.80f; break;
            case ShimLogic.Style.N64:       W = 260; tall = 118;    slot = 87;   frac = 0.86f; break;
            case ShimLogic.Style.GENESIS:   W = 280; tall = 139f;   slot = 106;  frac = 0.84f; break;
            case ShimLogic.Style.SMS:       W = 365; tall = 116.5f; slot = 103;  frac = 0.92f; break;
            case ShimLogic.Style.NEOGEO:    W = 325; tall = 60 + 237 * TILT; slot = 60 + 0.55f * 237 * TILT; frac = 0.92f; break;
            case ShimLogic.Style.PICO8:     W = 200; tall = 112;    slot = 92;   frac = 0.70f; break;
            case ShimLogic.Style.PSX:       W = 260; tall = 60 + 185 * TILT; slot = 0; frac = 0.86f; break;
            case ShimLogic.Style.DREAMCAST: W = 190; tall = 78 + 196 * TILT; slot = 0; frac = 0.66f; break;
            // wide and low, the woodgrain front under a black top
            case ShimLogic.Style.ATARI2600: W = 333; tall = 58 + 240 * TILT; slot = 58 + 0.55f * 240 * TILT; frac = 0.92f; break;
            // wider and flatter, a silver stripe across its sloped front
            case ShimLogic.Style.ATARI7800: W = 343; tall = 48 + 180 * TILT; slot = 48 + 0.55f * 180 * TILT; frac = 0.92f; break;
            // the little one: a small pale cube, so it keeps less of the width
            case ShimLogic.Style.TG16:      W = 140; tall = 38 + 140 * TILT; slot = 38 + 0.55f * 140 * TILT; frac = 0.46f; break;
            // a visor up on a stand: the cart goes into the top of the visor
            case ShimLogic.Style.VIRTUALBOY: W = 254; tall = 140 + 110 * TILT; slot = 140 + 0.55f * 110 * TILT; frac = 0.70f; break;
            // the add-on mushroom: narrow, taller than it is wide
            case ShimLogic.Style.SEGA32X:   W = 150; tall = 70 + 130 * TILT; slot = 70 + 0.55f * 130 * TILT; frac = 0.52f; break;
            // disc lids (the lid itself is placed below)
            case ShimLogic.Style.THREEDO:   W = 420; tall = 100 + 290 * TILT; slot = 0; frac = 0.92f; break;
            case ShimLogic.Style.SEGACD:    W = 301; tall = 52 + 212 * TILT; slot = 0; frac = 0.90f; break;
            case ShimLogic.Style.SATURN:    W = 260; tall = 83 + 230 * TILT; slot = 0; frac = 0.80f; break;
            // an upright cabinet: tall, so it may take more of the height than the boxes do
            case ShimLogic.Style.ARCADE:    W = 640; tall = 1320; slot = 530; frac = 0.92f; hf = 0.86f; break;
            default:                        W = 260; tall = 70 + 200 * TILT; slot = 100; frac = 0.84f; break;
        }
        cs = Math.min(frac * w / W, hf * h / tall);
        cBot = h * 0.90f;
        if (style.model == ShimLogic.Style.PICO8) {   // whole pixels, so the blocks stay crisp
            pxu = Math.max(2, Math.round(4f * cs));
            cs = pxu / 4f;
            cBot = Math.round(cBot);
        }
        cW = W * cs;
        cL = style.model == ShimLogic.Style.PICO8 ? Math.round(w / 2f) - 25 * pxu : w / 2f - cW / 2f;
        cR = cL + cW;
        cSlot = cBot - slot * cs;
        if (style.model == ShimLogic.Style.PSX) {
            lidX = w / 2f - 15f * cs; lidY = cBot - 87.75f * cs; lidRX = 70f * cs; lidRY = 70f * TILT * cs;
            cSlot = lidY - lidRY;
        } else if (style.model == ShimLogic.Style.DREAMCAST) {
            lidX = w / 2f; lidY = cBot - 107.4f * cs; lidRX = 66f * cs; lidRY = 66f * TILT * cs;
            cSlot = lidY - lidRY;
        } else if (style.model == ShimLogic.Style.THREEDO) {
            lidX = w / 2f - 40f * cs; lidY = cBot - 127f * cs; lidRX = 78f * cs; lidRY = 78f * TILT * cs;
            cSlot = lidY - lidRY;
        } else if (style.model == ShimLogic.Style.SEGACD) {
            lidX = w / 2f + 28f * cs; lidY = cBot - 78f * cs; lidRX = 72f * cs; lidRY = 72f * TILT * cs;
            cSlot = lidY - lidRY;
        } else if (style.model == ShimLogic.Style.SATURN) {
            lidX = w / 2f; lidY = cBot - 110f * cs; lidRX = 68f * cs; lidRY = 68f * TILT * cs;
            cSlot = lidY - lidRY;
        }
    }

    private void drawConsole(Canvas c, int w, int h, float slotY, float mw, float ledOn) {
        switch (style.model) {
            case ShimLogic.Style.NES: drawNes(c, h, mw, ledOn); break;
            case ShimLogic.Style.SNES: drawSnes(c, h, mw, ledOn); break;
            case ShimLogic.Style.N64: drawN64(c, h, mw, ledOn); break;
            case ShimLogic.Style.GENESIS: drawGenesis(c, h, mw, ledOn); break;
            case ShimLogic.Style.SMS: drawSms(c, mw); break;
            case ShimLogic.Style.NEOGEO: drawNeoGeo(c, mw); break;
            case ShimLogic.Style.PICO8: drawPico(c, mw, ledOn); break;
            case ShimLogic.Style.PSX: drawPsx(c, h, ledOn); break;
            case ShimLogic.Style.DREAMCAST: drawDreamcast(c, h, ledOn); break;
            case ShimLogic.Style.ATARI2600: drawAtari2600(c, mw); break;
            case ShimLogic.Style.ATARI7800: drawAtari7800(c, h, mw, ledOn); break;
            case ShimLogic.Style.TG16: drawTg16(c, h, mw, ledOn); break;
            case ShimLogic.Style.VIRTUALBOY: drawVirtualBoy(c, h, mw, ledOn); break;
            case ShimLogic.Style.SEGA32X: drawSega32x(c, mw); break;
            case ShimLogic.Style.THREEDO: drawThreeDo(c, h, ledOn); break;
            case ShimLogic.Style.SEGACD: drawSegaCd(c, h, ledOn); break;
            case ShimLogic.Style.SATURN: drawSaturn(c, h, ledOn); break;
            case ShimLogic.Style.ARCADE: drawArcade(c, h, mw, ledOn); break;
            default: drawGenericConsole(c, h, mw, ledOn); break;
        }
    }

    /** y of a height above the floor, in mm. */
    private float cy(float mmUp) { return cBot - mmUp * cs; }

    /** x of an offset from the console's centre, in mm. */
    private float cxm(float mm) { return (cL + cR) / 2f + mm * cs; }

    // ---- shared pieces

    private void floorShadow(Canvas c, float l, float r, float y) {
        float rx = (r - l) * 0.60f, ry = Math.max(4f, 10f * cs);
        c.save();
        c.translate((l + r) / 2f, y);
        c.scale(1f, ry / rx);
        sh(new RadialGradient(0, 0, rx, new int[]{0xA6000000, 0x66000000, 0x00000000}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(0, 0, rx, paint);
        paint.setShader(null);
        c.restore();
    }

    private void fillV(Canvas c, Path p, float y0, float y1, int c0, int c1) {
        sh(new LinearGradient(0, y0, 0, y1, c0, c1, Shader.TileMode.CLAMP));
        c.drawPath(p, paint);
        paint.setShader(null);
    }

    /**
     * A console's outline seen from the front and above: the face from `yB` up to `yF`, then the top back
     * to `yT`, `inset` narrower each side at the back. Corners: `rb` at the bottom, `rf` where the face turns
     * into the top, `rk` at the back.
     */
    private void bodyPath(Path p, float l, float r, float yB, float yF, float yT, float inset, float rb, float rf, float rk) {
        float bl = l + inset, br = r - inset, d = Math.max(1f, yF - yT);
        float kf = Math.min(0.45f, rf / d), kk = Math.min(0.45f, rk / d);
        p.reset();
        p.moveTo(l + rb, yB);
        p.lineTo(r - rb, yB);
        p.quadTo(r, yB, r, yB - rb);
        p.lineTo(r, yF + rf);
        p.quadTo(r, yF, lerp(r, br, kf), lerp(yF, yT, kf));
        p.lineTo(lerp(br, r, kk), lerp(yT, yF, kk));
        p.quadTo(br, yT, br - rk, yT);
        p.lineTo(bl + rk, yT);
        p.quadTo(bl, yT, lerp(bl, l, kk), lerp(yT, yF, kk));
        p.lineTo(lerp(l, bl, kf), lerp(yF, yT, kf));
        p.quadTo(l, yF, l, yF + rf);
        p.lineTo(l, yB - rb);
        p.quadTo(l, yB, l + rb, yB);
        p.close();
    }

    /** A top surface alone: wide at its front edge `yF`, `inset` narrower each side at `yT`, back corners `rk`. */
    private void topPath(Path p, float l, float r, float yF, float yT, float inset, float rk) {
        float bl = l + inset, br = r - inset, d = Math.max(1f, yF - yT), kk = Math.min(0.45f, rk / d);
        p.reset();
        p.moveTo(l, yF);
        p.lineTo(lerp(bl, l, kk), lerp(yT, yF, kk));
        p.quadTo(bl, yT, bl + rk, yT);
        p.lineTo(br - rk, yT);
        p.quadTo(br, yT, lerp(br, r, kk), lerp(yT, yF, kk));
        p.lineTo(r, yF);
        p.close();
    }

    /** Fills the outline in `pBody`: the top from `t0` (back) to `t1` (front), the face from `f0` to `f1`. */
    private void shadeBody(Canvas c, float yB, float yF, float yT, int t0, int t1, int f0, int f1) {
        c.save();
        c.clipPath(pBody);
        sh(new LinearGradient(0, yT, 0, yF, t0, t1, Shader.TileMode.CLAMP));
        c.drawRect(cL - 2, yT - 2, cR + 2, yF, paint);
        sh(new LinearGradient(0, yF, 0, yB, f0, f1, Shader.TileMode.CLAMP));
        c.drawRect(cL - 2, yF, cR + 2, yB + 2, paint);
        paint.setShader(null);
        c.restore();
    }

    /** A soft band of light along the edge where the top turns into the face, inside `pBody`. */
    private void edgeGlow(Canvas c, float y, float half, int color) {
        c.save();
        c.clipPath(pBody);
        int clear = color & 0x00FFFFFF;
        sh(new LinearGradient(0, y - half, 0, y + half, new int[]{clear, color, clear}, null, Shader.TileMode.CLAMP));
        c.drawRect(cL - 2, y - half, cR + 2, y + half, paint);
        paint.setShader(null);
        c.restore();
    }

    /** A faint light line round `p`, so dark plastic still reads against the dark background. */
    private void rim(Canvas c, Path p) {
        stroke.setColor(0x2EFFFFFF);
        stroke.setStrokeWidth(Math.max(1f, 0.5f * cs));
        c.drawPath(p, stroke);
    }

    /** Horizontal grooves: a dark line with a lit line under it. */
    private void grooves(Canvas c, float x0, float x1, float y0, float step, int n) {
        float g = Math.max(1f, 1.2f * cs), lit = Math.max(1f, 0.6f * cs);
        for (int i = 0; i < n; i++) {
            float y = y0 + i * step;
            paint.setColor(0x2E000000);
            c.drawRect(x0, y, x1, y + g, paint);
            paint.setColor(0x26FFFFFF);
            c.drawRect(x0, y + g, x1, y + g + lit, paint);
        }
    }

    /** The cart slot in a top surface, its front lip at `cSlot`. */
    private void cartSlot(Canvas c, float mw, int lip) {
        float x = (cL + cR) / 2f, sw = mw * 1.10f, g = Math.max(3f, 5f * cs);
        rect.set(x - sw / 2f - 2.5f * cs, cSlot - g - 2f * cs, x + sw / 2f + 2.5f * cs, cSlot + 1.5f * cs);
        paint.setColor(0x2E000000);
        c.drawRoundRect(rect, 2f * cs, 2f * cs, paint);
        rect.set(x - sw / 2f, cSlot - g, x + sw / 2f, cSlot);
        paint.setColor(0xFF050507);
        c.drawRoundRect(rect, g * 0.3f, g * 0.3f, paint);
        paint.setColor(lip);
        c.drawRect(x - sw / 2f + g * 0.3f, cSlot, x + sw / 2f - g * 0.3f, cSlot + Math.max(1f, 0.7f * cs), paint);
    }

    /** A slide switch on a top surface: a groove with a raised knob, at `pos` (0..1) along it. */
    private void topSlider(Canvas c, float x, float y, float lenMm, float knobMm, int groove, int knob, float pos) {
        float len = lenMm * cs, kw = knobMm * cs, gh = 3.4f * cs;
        rect.set(x - len / 2f, y - gh / 2f, x + len / 2f, y + gh / 2f);
        paint.setColor(groove);
        c.drawRoundRect(rect, gh / 2f, gh / 2f, paint);
        float kx = x - len / 2f + kw / 2f + pos * (len - kw);
        float kh = 3.8f * cs, wall = 2.6f * cs, top = y - (kh + wall) / 2f;
        rect.set(kx - kw / 2f, top, kx + kw / 2f, top + kh + wall);
        paint.setColor(blend(knob, 0xFF000000, 0.40f));
        c.drawRoundRect(rect, kh * 0.45f, kh * 0.45f, paint);
        rect.set(kx - kw / 2f, top, kx + kw / 2f, top + kh);
        sh(new LinearGradient(0, top, 0, top + kh, blend(knob, 0xFFFFFFFF, 0.22f), knob, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, kh * 0.45f, kh * 0.45f, paint);
        paint.setShader(null);
        paint.setColor(0x33000000);
        for (int i = -1; i <= 1; i++) c.drawRect(kx + i * kw * 0.22f - 0.3f * cs, top + kh * 0.25f, kx + i * kw * 0.22f + 0.3f * cs, top + kh * 0.8f, paint);
    }

    /** A rectangular key standing a little proud of a top surface. */
    private void topKey(Canvas c, float x, float y, float wMm, float dMm, int col) {
        float kw = wMm * cs, kd = Math.max(3f * cs, dMm * TILT * cs), wall = 2f * cs, top = y - (kd + wall) / 2f;
        rect.set(x - kw / 2f - cs, top - cs * 0.6f, x + kw / 2f + cs, top + kd + wall + cs * 0.6f);
        paint.setColor(0x33000000);
        c.drawRoundRect(rect, kd * 0.4f, kd * 0.4f, paint);
        rect.set(x - kw / 2f, top, x + kw / 2f, top + kd + wall);
        paint.setColor(blend(col, 0xFF000000, 0.40f));
        c.drawRoundRect(rect, kd * 0.35f, kd * 0.35f, paint);
        rect.set(x - kw / 2f, top, x + kw / 2f, top + kd);
        sh(new LinearGradient(0, top, 0, top + kd, blend(col, 0xFFFFFFFF, 0.22f), col, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, kd * 0.35f, kd * 0.35f, paint);
        paint.setShader(null);
    }

    /** A round push button standing a little proud of a top surface. */
    private void topButton(Canvas c, float x, float y, float rMm, int col) {
        float r = rMm * cs, ry = r * TILT * 1.4f, wall = Math.max(1.5f, r * 0.32f);
        ovalTmp.set(x - r * 1.14f, y - ry * 1.14f, x + r * 1.14f, y + ry * 1.14f + wall);
        paint.setColor(0x38000000);
        c.drawOval(ovalTmp, paint);
        paint.setColor(blend(col, 0xFF000000, 0.38f));
        ovalTmp.set(x - r, y - ry + wall, x + r, y + ry + wall);
        c.drawOval(ovalTmp, paint);
        c.drawRect(x - r, y, x + r, y + wall, paint);
        ovalTmp.set(x - r, y - ry, x + r, y + ry);
        sh(new LinearGradient(0, y - ry, 0, y + ry, blend(col, 0xFFFFFFFF, 0.28f), col, Shader.TileMode.CLAMP));
        c.drawOval(ovalTmp, paint);
        paint.setShader(null);
    }

    /** A rectangular push key on a front face. */
    private void frontKey(Canvas c, float x, float y, float wMm, float hMm, int col) {
        float kw = wMm * cs, kh = hMm * cs, e = Math.max(1f, 1.1f * cs);
        rect.set(x - kw / 2f - e, y - kh / 2f - e, x + kw / 2f + e, y + kh / 2f + e);
        paint.setColor(0xFF060607);
        c.drawRoundRect(rect, e * 1.5f, e * 1.5f, paint);
        rect.set(x - kw / 2f, y - kh / 2f, x + kw / 2f, y + kh / 2f);
        sh(new LinearGradient(0, y - kh / 2f, 0, y + kh / 2f, blend(col, 0xFFFFFFFF, 0.20f), blend(col, 0xFF000000, 0.15f), Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, e, e, paint);
        paint.setShader(null);
        paint.setColor(0x47FFFFFF);
        c.drawRect(x - kw / 2f + e, y - kh / 2f + e * 0.4f, x + kw / 2f - e, y - kh / 2f + e * 1.1f, paint);
    }

    /** A slide switch on a front face. */
    private void frontSlider(Canvas c, float x, float y, float lenMm, int knob) {
        float len = lenMm * cs, gh = 2.6f * cs;
        rect.set(x - len / 2f, y - gh / 2f, x + len / 2f, y + gh / 2f);
        paint.setColor(0xFF040405);
        c.drawRoundRect(rect, gh / 2f, gh / 2f, paint);
        float kx = x - len * 0.22f, kw = 6f * cs, kh = 6.5f * cs;
        rect.set(kx - kw / 2f, y - kh / 2f, kx + kw / 2f, y + kh / 2f);
        sh(new LinearGradient(0, y - kh / 2f, 0, y + kh / 2f, blend(knob, 0xFFFFFFFF, 0.25f), blend(knob, 0xFF000000, 0.2f), Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, cs, cs, paint);
        paint.setShader(null);
    }

    /** A headphone socket. */
    private void jack(Canvas c, float x, float y) {
        paint.setColor(0xFF4E4E55);
        c.drawCircle(x, y, 3.3f * cs, paint);
        paint.setColor(0xFF040405);
        c.drawCircle(x, y, 2.1f * cs, paint);
    }

    /** A slot or hole: dark inside, with a lit lip along its lower edge. */
    private void hole(Canvas c, float l, float t, float r, float b, float rad, int lip) {
        rect.set(l, t, r, b + Math.max(1f, 0.8f * cs));
        paint.setColor(lip);
        c.drawRoundRect(rect, rad, rad, paint);
        rect.set(l, t, r, b);
        sh(new LinearGradient(0, t, 0, b, 0xFF030304, 0xFF1A1A1F, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, rad, rad, paint);
        paint.setShader(null);
    }

    private static final int PORT_NES = 0, PORT_SNES = 1, PORT_N64 = 2, PORT_DE9 = 3, PORT_DA15 = 4, PORT_PSX = 5, PORT_DC = 6;

    /** A controller port on a front face, centred on x, y; `surround` is the plastic around it. */
    private void port(Canvas c, int type, float x, float y, int surround) {
        float s = cs;
        int dark = 0xFF08080A, pin = 0xFF8E8E95;
        Path p = pPort;
        p.reset();
        switch (type) {
            case PORT_NES: { // a grey socket: a tall hole with one corner cut off, seven pins
                rect.set(x - 8.5f * s, y - 10.5f * s, x + 8.5f * s, y + 10.5f * s);
                paint.setColor(surround);
                c.drawRoundRect(rect, 1.6f * s, 1.6f * s, paint);
                paint.setColor(0x38FFFFFF);
                c.drawRect(rect.left + s, rect.top + 0.5f * s, rect.right - s, rect.top + 1.3f * s, paint);
                float hw = 4.8f * s, hh = 7.2f * s, ch = 3f * s;
                p.moveTo(x - hw + ch, y - hh);
                p.lineTo(x + hw, y - hh);
                p.lineTo(x + hw, y + hh);
                p.lineTo(x - hw, y + hh);
                p.lineTo(x - hw, y - hh + ch);
                p.close();
                paint.setColor(dark);
                c.drawPath(p, paint);
                paint.setColor(pin);
                for (int i = 0; i < 4; i++) c.drawCircle(x + 1.9f * s, y - 4.6f * s + i * 3.1f * s, 0.7f * s, paint);
                for (int i = 0; i < 3; i++) c.drawCircle(x - 1.9f * s, y - 1.5f * s + i * 3.1f * s, 0.7f * s, paint);
                break;
            }
            case PORT_SNES: { // a long hole, round at one end and flat at the other
                rect.set(x - 15f * s, y - 7f * s, x + 15f * s, y + 7f * s);
                paint.setColor(surround);
                c.drawRoundRect(rect, 3f * s, 3f * s, paint);
                float hw = 12f * s, hh = 4.6f * s, k = 1.2f * s;
                p.moveTo(x - hw + hh, y - hh);
                p.lineTo(x + hw - k, y - hh);
                p.quadTo(x + hw, y - hh, x + hw, y - hh + k);
                p.lineTo(x + hw, y + hh - k);
                p.quadTo(x + hw, y + hh, x + hw - k, y + hh);
                p.lineTo(x - hw + hh, y + hh);
                ovalTmp.set(x - hw, y - hh, x - hw + 2 * hh, y + hh);
                p.arcTo(ovalTmp, 90, 180, false);
                p.close();
                paint.setColor(dark);
                c.drawPath(p, paint);
                paint.setColor(pin);
                rect.set(x - 7f * s, y - 1.1f * s, x + 9f * s, y + 1.1f * s);
                c.drawRoundRect(rect, s, s, paint);
                break;
            }
            case PORT_N64: { // flat along the top, round underneath
                rect.set(x - 12f * s, y - 9f * s, x + 12f * s, y + 9f * s);
                paint.setColor(surround);
                c.drawRoundRect(rect, 3f * s, 3f * s, paint);
                float hw = 8.5f * s, hh = 6f * s;
                p.moveTo(x - hw, y - hh);
                p.lineTo(x + hw, y - hh);
                p.lineTo(x + hw, y - hh * 0.2f);
                p.cubicTo(x + hw, y + hh * 1.25f, x - hw, y + hh * 1.25f, x - hw, y - hh * 0.2f);
                p.close();
                paint.setColor(dark);
                c.drawPath(p, paint);
                paint.setColor(0xFF55555D);
                rect.set(x - 5f * s, y - hh + 1.2f * s, x + 5f * s, y - hh + 3.2f * s);
                c.drawRoundRect(rect, 0.6f * s, 0.6f * s, paint);
                break;
            }
            case PORT_DE9:
            case PORT_DA15: { // a D-shaped plug shell in a recess, with two rows of pins
                boolean big = type == PORT_DA15;
                float half = big ? 19f : 13f, top = big ? 16f : 9.5f, bot = big ? 14f : 7.5f, hh = 4.6f;
                rect.set(x - half * s, y - 7.5f * s, x + half * s, y + 7.5f * s);
                paint.setColor(surround);
                c.drawRoundRect(rect, 2.5f * s, 2.5f * s, paint);
                for (int pass = 0; pass < 2; pass++) {
                    float in = pass == 0 ? 0 : 1.1f * s;
                    float t = top * s - in, b = bot * s - in, v = hh * s - in;
                    p.reset();
                    p.moveTo(x - t, y - v);
                    p.lineTo(x + t, y - v);
                    p.lineTo(x + b, y + v);
                    p.lineTo(x - b, y + v);
                    p.close();
                    if (pass == 0) sh(new LinearGradient(0, y - v, 0, y + v, 0xFF8A8A92, 0xFF4E4E55, Shader.TileMode.CLAMP));
                    else paint.setColor(dark);
                    c.drawPath(p, paint);
                    paint.setShader(null);
                }
                paint.setColor(pin);
                int n1 = big ? 8 : 5, n2 = big ? 7 : 4;
                float gap = big ? 3.4f : 3.2f;
                for (int i = 0; i < n1; i++) c.drawCircle(x + (i - (n1 - 1) / 2f) * gap * s, y - 1.5f * s, 0.6f * s, paint);
                for (int i = 0; i < n2; i++) c.drawCircle(x + (i - (n2 - 1) / 2f) * gap * s, y + 1.6f * s, 0.6f * s, paint);
                break;
            }
            case PORT_PSX: { // wide, rounder along the bottom, a tongue inside
                rect.set(x - 17f * s, y - 7f * s, x + 17f * s, y + 7f * s);
                paint.setColor(surround);
                c.drawRoundRect(rect, 2.5f * s, 2.5f * s, paint);
                rect.set(x - 14f * s, y - 4.6f * s, x + 14f * s, y + 4.6f * s);
                float a = 1.4f * s, b = 4f * s;
                p.addRoundRect(rect, new float[]{a, a, a, a, b, b, b, b}, Path.Direction.CW);
                paint.setColor(dark);
                c.drawPath(p, paint);
                paint.setColor(0xFF4A4A50);
                rect.set(x - 10f * s, y - 1f * s, x + 10f * s, y + 1.4f * s);
                c.drawRect(rect, paint);
                break;
            }
            default: { // PORT_DC: a rounded trapezoid, wider at the top
                float t = 8.5f * s, b = 6.8f * s, v = 5.6f * s;
                p.moveTo(x - t + s, y - v);
                p.lineTo(x + t - s, y - v);
                p.quadTo(x + t, y - v, x + t - 0.2f * s, y - v + s);
                p.lineTo(x + b, y + v - 1.5f * s);
                p.quadTo(x + b - 0.2f * s, y + v, x + b - 1.6f * s, y + v);
                p.lineTo(x - b + 1.6f * s, y + v);
                p.quadTo(x - b + 0.2f * s, y + v, x - b, y + v - 1.5f * s);
                p.lineTo(x - t + 0.2f * s, y - v + s);
                p.quadTo(x - t, y - v, x - t + s, y - v);
                p.close();
                paint.setColor(dark);
                c.drawPath(p, paint);
                paint.setColor(0xFF5A5D64);
                rect.set(x - 4.5f * s, y - 1.5f * s, x + 4.5f * s, y + 0.8f * s);
                c.drawRect(rect, paint);
                break;
            }
        }
    }

    /** The inside of the drive, seen once the lid is up: dark, with the laser track and the spindle. */
    private void discWell(Canvas c) {
        ovalTmp.set(lidX - lidRX, lidY - lidRY, lidX + lidRX, lidY + lidRY);
        sh(new LinearGradient(0, lidY - lidRY, 0, lidY + lidRY, 0xFF0B0B0D, 0xFF34343B, Shader.TileMode.CLAMP));
        c.drawOval(ovalTmp, paint);
        paint.setShader(null);
        stroke.setColor(0x4DFFFFFF);
        stroke.setStrokeWidth(Math.max(1f, 0.6f * cs));
        c.drawOval(ovalTmp, stroke);
        // the laser's track and lens, beside the spindle
        float tl = lidX + lidRX * 0.20f, tr = lidX + lidRX * 0.74f, tr2 = lidRY * 0.13f;
        rect.set(tl, lidY - tr2, tr, lidY + tr2);
        paint.setColor(0xFF050506);
        c.drawRoundRect(rect, tr2, tr2, paint);
        float lx = lidX + lidRX * 0.46f, lr = 3.2f * cs;
        ovalTmp.set(lx - lr, lidY - lr * TILT * 1.6f, lx + lr, lidY + lr * TILT * 1.6f);
        sh(new RadialGradient(lx - lr * 0.3f, lidY - lr * 0.2f, lr, 0xFF7E8CC8, 0xFF1E2440, Shader.TileMode.CLAMP));
        c.drawOval(ovalTmp, paint);
        paint.setShader(null);
        // the spindle: a short raised hub
        float hr = lidRX * 0.12f, hry = hr * TILT, up = 2.2f * cs;
        paint.setColor(0xFF4A4A52);
        ovalTmp.set(lidX - hr, lidY - hry, lidX + hr, lidY + hry);
        c.drawOval(ovalTmp, paint);
        c.drawRect(lidX - hr, lidY - up, lidX + hr, lidY, paint);
        ovalTmp.set(lidX - hr, lidY - up - hry, lidX + hr, lidY - up + hry);
        sh(new LinearGradient(0, lidY - up - hry, 0, lidY - up + hry, 0xFF9A9AA2, 0xFF6E6E76, Shader.TileMode.CLAMP));
        c.drawOval(ovalTmp, paint);
        paint.setShader(null);
        paint.setColor(0xFF2A2A30);
        ovalTmp.set(lidX - hr * 0.30f, lidY - up - hry * 0.30f, lidX + hr * 0.30f, lidY - up + hry * 0.30f);
        c.drawOval(ovalTmp, paint);
    }

    /**
     * The disc lid, hinged along its rear edge and swung up and back by `th` radians (0 = shut, in the
     * console's own colour). Past about 17 degrees we see its underside: darker, with the disc clamp.
     */
    private void drawLidAt(Canvas c, float th) {
        boolean dc = style.model == ShimLogic.Style.DREAMCAST;
        float cosE = (float) Math.sqrt(1 - TILT * TILT), ct = (float) Math.cos(th), st = (float) Math.sin(th);
        float R = lidRX, tk = (dc ? 1.6f : 4.5f) * cs, hinge = lidY - lidRY;
        float f = TILT * ct - cosE * st;                  // how its front-to-back axis shows on screen
        float by = hinge + R * f;                          // underside centre
        float ty = by - tk * (ct * cosE + st * TILT);      // top face centre
        float ry = Math.max(0.5f, Math.abs(R * f));
        boolean topShows = f > 0;
        float hy = topShows ? by : ty, vy = topShows ? ty : by;
        paint.setColor(dc ? 0xFFB4B7BF : 0xFF94949A);       // the rim: the hidden face joined to the visible one
        ovalTmp.set(lidX - R, hy - ry, lidX + R, hy + ry);
        c.drawOval(ovalTmp, paint);
        c.drawRect(lidX - R, Math.min(hy, vy), lidX + R, Math.max(hy, vy), paint);
        ovalTmp.set(lidX - R, vy - ry, lidX + R, vy + ry);
        float k = dc ? 0.90f : 0.80f;
        stroke.setStrokeWidth(Math.max(1f, 0.6f * cs));
        if (topShows) {
            sh(new LinearGradient(0, vy - ry, 0, vy + ry, dc ? 0xFFF1F2F5 : 0xFFD4D4D7, dc ? 0xFFDCDEE3 : 0xFFBDBDC1, Shader.TileMode.CLAMP));
            c.drawOval(ovalTmp, paint);
            paint.setShader(null);
            stroke.setColor(0x47000000);                   // a ring moulded into the top
            ovalTmp.set(lidX - R * k, vy - ry * k, lidX + R * k, vy + ry * k);
            c.drawOval(ovalTmp, stroke);
            stroke.setColor(0x73FFFFFF);
            ovalTmp.set(lidX - R * k, vy - ry * k + stroke.getStrokeWidth(), lidX + R * k, vy + ry * k + stroke.getStrokeWidth());
            c.drawArc(ovalTmp, 20, 140, false, stroke);
        } else {
            sh(new LinearGradient(0, vy - ry, 0, vy + ry, dc ? 0xFF9A9DA5 : 0xFF6E6E75, dc ? 0xFF7C7F87 : 0xFF54545B, Shader.TileMode.CLAMP));
            c.drawOval(ovalTmp, paint);
            paint.setShader(null);
            stroke.setColor(0x33000000);
            ovalTmp.set(lidX - R * 0.62f, vy - ry * 0.62f, lidX + R * 0.62f, vy + ry * 0.62f);
            c.drawOval(ovalTmp, stroke);
            float cr = R * 0.17f, cry = ry * 0.17f;        // the clamp that holds the disc down
            paint.setColor(dc ? 0xFFC4C7CE : 0xFF8E8E95);
            ovalTmp.set(lidX - cr, vy - cry, lidX + cr, vy + cry);
            c.drawOval(ovalTmp, paint);
            paint.setColor(0x33000000);
            ovalTmp.set(lidX - cr * 0.4f, vy - cry * 0.4f, lidX + cr * 0.4f, vy + cry * 0.4f);
            c.drawOval(ovalTmp, paint);
        }
    }

    /**
     * A cart tipped back by `alpha` (0 upright with its label to us, pi/2 lying label up), its near edge at
     * `edgeY`, scaled by `sc` as it moves away. Its end shows under that edge once it leans back.
     */
    private void drawLaidCart(Canvas c, float x, float edgeY, float alpha, float sc, float mw, float mh, float thick) {
        float cw = mw * sc, ch = mh * sc, ca = (float) Math.cos(alpha), sa = (float) Math.sin(alpha);
        float faceH = ch * (ca + TILT * sa), endH = thick * sc * (sa - TILT * ca);
        c.save();
        c.translate(x, edgeY);
        c.scale(1f, faceH / ch);
        cartRect.set(-cw / 2f, -ch, cw / 2f, 0);
        drawCart(c, cartRect, false);
        c.restore();
        if (endH > 0.5f) {
            float rr = Math.min(endH * 0.3f, cw * 0.025f);
            rect.set(x - cw / 2f, edgeY - 1f, x + cw / 2f, edgeY + endH);
            sh(new LinearGradient(0, edgeY, 0, edgeY + endH, blend(style.body, 0xFF000000, 0.22f), blend(style.body, 0xFF000000, 0.48f), Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, rr, rr, paint);
            paint.setShader(null);
            paint.setColor(0x47FFFFFF);
            c.drawRect(x - cw / 2f + rr, edgeY, x + cw / 2f - rr, edgeY + Math.max(1f, endH * 0.07f), paint);
            paint.setColor(0x26000000);                      // grip ridges along the end
            for (int i = 1; i <= 3; i++) {
                float yy = edgeY + endH * (0.25f + i * 0.17f);
                c.drawRect(x - cw * 0.32f, yy, x + cw * 0.32f, yy + Math.max(1f, endH * 0.05f), paint);
            }
        }
    }

    /**
     * The NES door swinging up and in on its top edge: `open` 0 shut .. 1 flat inside. Drawn over the cart
     * once the cart is going in (`cartIn`), so the shut door hides it.
     */
    private void drawNesDoor(Canvas c, float dl, float dt, float dr, float db, float open, boolean cartIn) {
        if (open <= 0f && !cartIn) return;
        float phi = open * (float) (Math.PI / 2), k = (float) Math.cos(phi) - TILT * (float) Math.sin(phi);
        if (k <= 0.01f) return;
        float pt = dt + 1.6f * cs, pb = pt + (db - pt) * k, dim = 0.45f * (1f - (float) Math.cos(phi));
        c.save();
        c.clipRect(dl, dt, dr, db);
        sh(new LinearGradient(0, pt, 0, pb, blend(0xFFB2B1AC, 0xFF000000, dim), blend(0xFFBEBDB8, 0xFF000000, dim), Shader.TileMode.CLAMP));
        c.drawRect(dl + 0.7f * cs, pt, dr - 0.7f * cs, pb, paint);
        paint.setShader(null);
        paint.setColor(0x80000000);                          // its lower edge, in shadow
        c.drawRect(dl + 0.7f * cs, pb, dr - 0.7f * cs, pb + Math.max(1f, 0.9f * cs), paint);
        c.restore();
    }

    // ---- the consoles

    /** Front-loader: light grey with ribs on top, a door across the upper front, a dark band below. */
    private void drawNes(Canvas c, int h, float mw, float ledOn) {
        float s = cs, L = cL, R = cR, Wp = cW, yB = cBot, yF = cy(85), yT = cy(85 + 203 * TILT), yBand = cy(38);
        floorShadow(c, L, R, yB);
        bodyPath(pBody, L, R, yB, yF, yT, 0.035f * Wp, 1.5f * s, 1.2f * s, 2.5f * s);
        shadeBody(c, yB, yF, yT, 0xFFAEADA8, 0xFFD3D2CD, 0xFFC8C7C2, 0xFFB3B2AD);
        c.save();
        c.clipPath(pBody);
        grooves(c, L, R, yT + 3f * s, 3.6f * s, 6);            // ribs across the back of the top
        sh(new LinearGradient(0, yBand, 0, yB, 0xFF333338, 0xFF1C1C20, Shader.TileMode.CLAMP));
        c.drawRect(L - 2, yBand, R + 2, yB + 2, paint);           // the dark lower band
        paint.setShader(null);
        c.restore();
        edgeGlow(c, yF, 1.2f * s, 0x8CFFFFFF);
        rim(c, pBody);
        // the door: about 70% of the width across the upper front, set in a little (the cart goes in here)
        float dl = L + 0.05f * Wp, dr = dl + 0.70f * Wp, dt = yF + 6f * s, db = yBand - 6f * s;
        rect.set(dl, dt, dr, db);
        paint.setColor(0xFF9C9B96);
        c.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
        if (nesDoor > 0f) { // open: dark inside, the cart tray along the bottom
            sh(new LinearGradient(0, dt, 0, db, 0xFF060607, 0xFF202024, Shader.TileMode.CLAMP));
            c.drawRect(dl + 0.7f * s, dt + 0.6f * s, dr - 0.7f * s, db, paint);
            sh(new LinearGradient(0, cy(52), 0, db, 0xFF1C1C20, 0xFF3A3A40, Shader.TileMode.CLAMP));
            c.drawRect(dl + 0.7f * s, cy(52), dr - 0.7f * s, db, paint);
        } else {
            sh(new LinearGradient(0, dt, 0, db, 0xFFB2B1AC, 0xFFBEBDB8, Shader.TileMode.CLAMP));
            c.drawRect(dl + 0.7f * s, dt + 1.6f * s, dr - 0.7f * s, db, paint);
        }
        paint.setShader(null);
        paint.setColor(0x66FFFFFF);
        c.drawRect(dl, db, dr, db + Math.max(1f, 0.7f * s), paint);
        grooves(c, dr + 5f * s, R - 5f * s, dt + 3f * s, 5.5f * s, 5); // fine grooves beside it
        paint.setColor(0x2EFFFFFF);
        c.drawRect(L, yBand, R, yBand + Math.max(1f, 0.6f * s), paint);
        // on the band: the light, power and reset at the left; the two controller ports mirror them at the right
        float by = (yBand + yB) / 2f;
        drawLed(c, L + 0.07f * Wp, by, h, ledOn);
        frontKey(c, L + 0.155f * Wp, by, 22, 9, 0xFFBDBCB8);
        frontKey(c, L + 0.27f * Wp, by, 22, 9, 0xFFBDBCB8);
        port(c, PORT_NES, R - 0.27f * Wp, by, 0xFFA2A2A6);
        port(c, PORT_NES, R - 0.155f * Wp, by, 0xFFA2A2A6);
    }

    /** US-style: boxy light grey, a narrower raised section at the back (the stepped top), purple switches. */
    private void drawSnes(Canvas c, int h, float mw, float ledOn) {
        float s = cs, L = cL, R = cR, Wp = cW, yB = cBot, yF = cy(40), yL = cy(55), yR = cy(83), yT = cy(128);
        float ui = 0.055f * Wp;
        int purple = 0xFF7C6CB4, groove = 0xFF85858D;
        floorShadow(c, L, R, yB);
        // the base: the low front face and the ledge on top of it
        bodyPath(pBody, L, R, yB, yF, yL - 2f * s, 0.012f * Wp, 3f * s, 2f * s, 2f * s);
        shadeBody(c, yB, yF, yL - 2f * s, 0xFFC4C4CB, 0xFFDADAE0, 0xFFC9C9D0, 0xFFA9A9B1);
        edgeGlow(c, yF, 1f * s, 0x8CFFFFFF);
        rim(c, pBody);
        float fy = (yF + yB) / 2f;
        grooves(c, L + 0.45f * Wp, R - 0.05f * Wp, yF + 7f * s, 6f * s, 5);  // ridges across the right of the face
        drawLed(c, L + 0.065f * Wp, fy, h, ledOn);
        port(c, PORT_SNES, L + 0.18f * Wp, fy, 0xFFB6B6BD);
        port(c, PORT_SNES, L + 0.315f * Wp, fy, 0xFFB6B6BD);
        // the raised section: its front (a riser) and its top, with the slot
        bodyPath(pBody, L + ui, R - ui, yL, yR, yT, 0.03f * Wp, 0, 6f * s, 7f * s);
        shadeBody(c, yL, yR, yT, 0xFFBDBDC5, 0xFFD8D8DE, 0xFFC3C3CA, 0xFFAEAEB6);
        edgeGlow(c, yR, 1f * s, 0x80FFFFFF);
        rim(c, pBody);
        c.save();
        c.clipPath(pBody);
        grooves(c, L + ui, L + ui + 0.17f * Wp, yR + 6f * s, 6f * s, 3);    // ridges at both ends of the riser
        grooves(c, R - ui - 0.17f * Wp, R - ui, yR + 6f * s, 6f * s, 3);
        c.restore();
        cartSlot(c, mw, 0x66FFFFFF);
        // power and reset slide on the ledge, the eject key between them
        float ly = (yL + yF) / 2f;
        topSlider(c, L + 0.13f * Wp, ly, 26, 10, groove, purple, 0.15f);
        topSlider(c, R - 0.13f * Wp, ly, 26, 10, groove, purple, 0.15f);
        topKey(c, (L + R) / 2f, ly, 34, 8, purple);
    }

    /** Charcoal, low and wide: fender humps at both ends, four ports across the front, sliders on top. */
    private void drawN64(Canvas c, int h, float mw, float ledOn) {
        float s = cs, L = cL, R = cR, Wp = cW, yB = cBot;
        float yFm = cy(56), yFe = cy(73), yTm = cy(113), yTe = cy(118), bw = 0.25f * Wp;
        floorShadow(c, L, R, yB);
        // the middle top, lower than the ends, with the slot near its back
        topPath(pBody, L + 0.15f * Wp, R - 0.15f * Wp, yFm + 1f, yTm, 0.02f * Wp, 3f * s);
        fillV(c, pBody, yTm, yFm, 0xFF303037, 0xFF4B4B54);
        rim(c, pBody);
        // the fender humps: rounded tops standing higher than the middle
        for (int sd = -1; sd <= 1; sd += 2) {
            float o = sd < 0 ? L : R, dn = sd < 0 ? 1f : -1f;
            pPart.reset();
            pPart.moveTo(o, yFe + 16f * s);
            pPart.cubicTo(o, yTe + 12f * s, o + dn * 8f * s, yTe, o + dn * 26f * s, yTe);
            pPart.lineTo(o + dn * (bw - 30f * s), yTe);
            pPart.cubicTo(o + dn * (bw - 6f * s), yTe, o + dn * (bw + 4f * s), yTm + 10f * s, o + dn * (bw + 16f * s), yFm - 8f * s);
            pPart.lineTo(o + dn * (bw + 16f * s), yFm + 10f * s);
            pPart.lineTo(o, yFm + 10f * s);
            pPart.close();
            fillV(c, pPart, yTe, yFe, 0xFF34343C, 0xFF575761);
            rim(c, pPart);
        }
        // the front, its top edge rising over each fender
        pBody.reset();
        pBody.moveTo(L, yB - 5f * s);
        pBody.lineTo(L, yFe + 16f * s);
        pBody.quadTo(L, yFe, L + 16f * s, yFe);
        pBody.lineTo(L + bw - 28f * s, yFe);
        pBody.cubicTo(L + bw - 8f * s, yFe, L + bw + 2f * s, yFm, L + bw + 16f * s, yFm);
        pBody.lineTo(R - bw - 16f * s, yFm);
        pBody.cubicTo(R - bw - 2f * s, yFm, R - bw + 8f * s, yFe, R - bw + 28f * s, yFe);
        pBody.lineTo(R - 16f * s, yFe);
        pBody.quadTo(R, yFe, R, yFe + 16f * s);
        pBody.lineTo(R, yB - 5f * s);
        pBody.quadTo(R, yB, R - 5f * s, yB);
        pBody.lineTo(L + 5f * s, yB);
        pBody.quadTo(L, yB, L, yB - 5f * s);
        pBody.close();
        fillV(c, pBody, yFe, yB, 0xFF303037, 0xFF17171B);
        rim(c, pBody);
        c.save();
        c.clipPath(pBody);
        edgeGlow(c, yFm, 1.4f * s, 0x59FFFFFF);
        edgeGlow(c, yFe, 1.4f * s, 0x59FFFFFF);
        c.restore();
        grooves(c, L + 6f * s, L + bw - 30f * s, cy(62), 7f * s, 3);   // grooves across the fender fronts
        grooves(c, R - bw + 30f * s, R - 6f * s, cy(62), 7f * s, 3);
        drawLed(c, cxm(-60), cy(42), h, ledOn);
        for (int i = 0; i < 4; i++) port(c, PORT_N64, cxm((i - 1.5f) * 34f), cy(19), 0xFF0F0F12);
        // on top: the slot, the memory expansion cover in front of it, power and reset sliders either side
        cartSlot(c, mw, 0x40FFFFFF);
        float ty = cy(67);
        rect.set(cxm(-32), ty - 4f * s, cxm(32), ty + 4f * s);
        paint.setColor(0xFF1E1E23);
        c.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint);
        rect.set(cxm(-31), ty - 3.6f * s, cxm(31), ty + 3.2f * s);
        sh(new LinearGradient(0, rect.top, 0, rect.bottom, 0xFF3A3A42, 0xFF46464F, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
        paint.setShader(null);
        topSlider(c, cxm(-62), ty, 22, 9, 0xFF0B0B0E, 0xFF8A8A94, 0.2f);
        topSlider(c, cxm(62), ty, 22, 9, 0xFF0B0B0E, 0xFF8A8A94, 0.2f);
    }

    /** Glossy black with a big rounded front lip and a raised ring round the slot that runs off the back. */
    private void drawGenesis(Canvas c, int h, float mw, float ledOn) {
        float s = cs, L = cL, R = cR, Wp = cW, x = (L + R) / 2f, yB = cBot, yF = cy(64), yT = cy(133.6f);
        floorShadow(c, L, R, yB);
        bodyPath(pBody, L, R, yB, yF, yT, 0.035f * Wp, 2.5f * s, 24f * s, 5f * s);
        shadeBody(c, yB, yF, yT, 0xFF1B1B20, 0xFF2E2E35, 0xFF1F1F24, 0xFF0A0A0C);
        edgeGlow(c, yF - 4f * s, 8f * s, 0x4DFFFFFF);    // the lip catching the light
        rim(c, pBody);
        c.save();
        c.clipPath(pBody);
        paint.setColor(0xFF060607);                       // vent slots at the back left
        for (int i = 0; i < 7; i++) capsule(c, L + 0.07f * Wp + i * 4.6f * s, cy(124), 9f * s, 0.9f * s, 65f);
        c.restore();
        // the ring stands a little proud of the top; its back is cut off by the rear of the case
        float rx = 100f * s, ry = 100f * TILT * s, rc = cy(106), up = 5f * s, band = 8f * s, by = band * TILT;
        c.save();
        c.clipRect(L, yT - up, R, yB);
        ovalTmp.set(x - rx, rc - ry, x + rx, rc + ry);           // its outer wall
        paint.setColor(0xFF141418);
        c.drawOval(ovalTmp, paint);
        c.drawRect(x - rx, rc - up, x + rx, rc, paint);
        ovalTmp.set(x - rx, rc - up - ry, x + rx, rc - up + ry);  // its top
        sh(new LinearGradient(0, rc - up - ry, 0, rc - up + ry, 0xFF2E2E35, 0xFF4A4A53, Shader.TileMode.CLAMP));
        c.drawOval(ovalTmp, paint);
        paint.setShader(null);
        ovalTmp.set(x - rx + band, rc - up - ry + by, x + rx - band, rc - up + ry - by); // the inner wall, in shadow
        paint.setColor(0xFF0C0C0E);
        c.drawOval(ovalTmp, paint);
        ovalTmp.set(x - rx + band, rc - ry + by, x + rx - band, rc + ry - by);           // the floor inside it
        sh(new LinearGradient(0, rc - ry, 0, rc + ry, 0xFF1C1C21, 0xFF2A2A30, Shader.TileMode.CLAMP));
        c.save();
        c.clipRect(L, rc - up - ry + by + up * 0.6f, R, yB);
        c.drawOval(ovalTmp, paint);
        c.restore();
        paint.setShader(null);
        stroke.setColor(0x59FFFFFF);
        stroke.setStrokeWidth(Math.max(1f, 0.6f * s));
        ovalTmp.set(x - rx, rc - up - ry, x + rx, rc - up + ry);
        c.drawArc(ovalTmp, 20, 140, false, stroke);
        stroke.setColor(0x2EFFFFFF);
        c.drawLine(x - rx * 0.4f, yT - up + 0.5f * s, x + rx * 0.4f, yT - up + 0.5f * s, stroke); // where the rear cuts it
        c.restore();
        cartSlot(c, mw, 0x40FFFFFF);
        // power slides at the top left with its light beside it; reset at the top right
        topSlider(c, cxm(-108), cy(78), 24, 9, 0xFF040405, 0xFF4A4A52, 0.15f);
        drawLed(c, cxm(-88), cy(78), h, ledOn);
        topKey(c, cxm(108), cy(78), 16, 9, 0xFF4A4A52);
        // the face: a groove, then the headphone socket and volume slider at the left and the two ports at the right
        grooves(c, L + 3f * s, R - 3f * s, cy(47), 0, 1);
        float fy = cy(26);
        jack(c, cxm(-116), fy);
        frontSlider(c, cxm(-90), fy, 22, 0xFF3A3A42);
        port(c, PORT_DE9, cxm(64), fy, 0xFF060607);
        port(c, PORT_DE9, cxm(100), fy, 0xFF060607);
    }

    /** Black wedge: a short front, a big sloping face with red stripes, the slot in the flat top behind. */
    private void drawSms(Canvas c, float mw) {
        float s = cs, L = cL, R = cR, Wp = cW, x = (L + R) / 2f, yB = cBot, yV = cy(24), yS = cy(91), yT = cy(116.5f);
        float si = 0.05f * Wp;
        int red = 0xFFD0262C;
        floorShadow(c, L, R, yB);
        topPath(pBody, L + si, R - si, yS + 1f, yT, 0.012f * Wp, 3f * s);
        fillV(c, pBody, yT, yS, 0xFF1C1C21, 0xFF2A2A30);
        rim(c, pBody);
        c.save();
        c.clipPath(pBody);
        grooves(c, L, R, yT + 4f * s, 4f * s, 3);
        c.restore();
        cartSlot(c, mw, 0x40FFFFFF);
        // the sloping face, leaning back so its top edge is narrower
        pBody.reset();
        pBody.moveTo(L, yV + 1f);
        pBody.lineTo(L + si, yS);
        pBody.lineTo(R - si, yS);
        pBody.lineTo(R, yV + 1f);
        pBody.close();
        fillV(c, pBody, yS, yV, 0xFF3A3A41, 0xFF1F1F24);
        rim(c, pBody);
        for (int i = 0; i < 4; i++) { // thin red stripes across its left side
            float yy = lerp(yS, yV, 0.24f + i * 0.17f), k = (yV - yy) / (yV - yS);
            paint.setColor(red);
            c.drawRect(lerp(L, L + si, k) + 6f * s, yy, x + 0.12f * Wp, yy + Math.max(1f, 0.9f * s), paint);
        }
        // the two red buttons up near the top of the slope, at the right
        frontKey(c, R - 0.17f * Wp, yS + 10f * s, 16, 6, red);
        frontKey(c, R - 0.10f * Wp, yS + 10f * s, 16, 6, red);
        // the short front: power button at the left, the two ports, the card slot at the right
        rect.set(L, yV, R, yB);
        pBody.reset();
        pBody.addRoundRect(rect, new float[]{0, 0, 0, 0, 2f * s, 2f * s, 2f * s, 2f * s}, Path.Direction.CW);
        fillV(c, pBody, yV, yB, 0xFF18181C, 0xFF0A0A0C);
        paint.setColor(0x47FFFFFF);
        c.drawRect(L, yV, R, yV + Math.max(1f, 0.6f * s), paint);
        rim(c, pBody);
        float fy = cy(12);
        frontKey(c, cxm(-158), fy, 14, 9, red);
        port(c, PORT_DE9, cxm(-112), fy, 0xFF050506);
        port(c, PORT_DE9, cxm(-80), fy, 0xFF050506);
        hole(c, cxm(55), cy(14.5f), cxm(135), cy(9.5f), s, 0x33FFFFFF);
    }

    /** Black, the lowest and widest: a flat slab with a thin gold stripe, big ports and a memory card slot. */
    private void drawNeoGeo(Canvas c, float mw) {
        float s = cs, L = cL, R = cR, Wp = cW, x = (L + R) / 2f, yB = cBot, yF = cy(60), yT = cy(60 + 237 * TILT);
        floorShadow(c, L, R, yB);
        bodyPath(pBody, L, R, yB, yF, yT, 0.012f * Wp, 2f * s, 1.5f * s, 3f * s);
        shadeBody(c, yB, yF, yT, 0xFF141417, 0xFF28282D, 0xFF17171A, 0xFF08080A);
        edgeGlow(c, yF, 1.1f * s, 0x59FFFFFF);
        rim(c, pBody);
        c.save();
        c.clipPath(pBody);
        grooves(c, L, R, yT + 4f * s, 3.4f * s, 5);
        c.restore();
        // the slot sits in a long recess under its two flaps
        float sw = mw * 1.16f;
        rect.set(x - sw / 2f, cSlot - 9f * s, x + sw / 2f, cSlot + 4f * s);
        paint.setColor(0xFF0C0C0E);
        c.drawRoundRect(rect, 2f * s, 2f * s, paint);
        paint.setColor(0x2EFFFFFF);
        c.drawRect(rect.left + 2f * s, rect.bottom - Math.max(1f, 0.7f * s), rect.right - 2f * s, rect.bottom, paint);
        cartSlot(c, mw, 0x33FFFFFF);
        paint.setColor(0xFFC9A23C);                                    // the thin gold stripe
        c.drawRect(L + 5f * s, cy(50), R - 5f * s, cy(50) + Math.max(1f, 0.8f * s), paint);
        // power and reset at the left, headphones and volume, the two big ports, the memory card slot at the right
        float fy = cy(24);
        frontSlider(c, cxm(-138), fy, 20, 0xFF3A3A40);
        frontKey(c, cxm(-113), fy, 9, 6, 0xFF3A3A40);
        jack(c, cxm(-92), fy);
        frontSlider(c, cxm(-68), fy, 20, 0xFF3A3A40);
        port(c, PORT_DA15, cxm(-12), fy, 0xFF050506);
        port(c, PORT_DA15, cxm(36), fy, 0xFF050506);
        rect.set(cxm(76), fy - 6.5f * s, cxm(150), fy + 6.5f * s);
        paint.setColor(0xFF1F1F24);
        c.drawRoundRect(rect, 2f * s, 2f * s, paint);
        hole(c, cxm(80), fy - 2.4f * s, cxm(146), fy + 2.4f * s, s, 0x2EFFFFFF);
    }

    /** Fantasy console: a blocky toy in whole pixels, inked outline, thick bevels and the bold palette. */
    private void drawPico(Canvas c, float mw, float ledOn) {
        float p = pxu, L = cL, R = cR, yB = cBot, yF = yB - 18 * p, yT = yF - 10 * p, x = (L + R) / 2f;
        int ink = 0xFF000000, white = 0xFFFFF1E8, grey = 0xFFC2C3C7, lav = 0xFF83769C, dark = 0xFF5F574F;
        paint.setColor(0x66000000);                                     // a blocky shadow
        c.drawRect(L + p, yB + p, R + 2 * p, yB + 2 * p, paint);
        // the top's rows step in towards the back; everything is outlined in ink, a pixel out
        int[] inset = {3, 3, 2, 2, 2, 1, 1, 1, 1, 1};
        paint.setColor(ink);
        for (int i = 0; i < 10; i++) c.drawRect(L + (inset[i] - 1) * p, yT + (i - 1) * p, R - (inset[i] - 1) * p, yT + (i + 1) * p, paint);
        c.drawRect(L - p, yF, R + p, yB, paint);
        c.drawRect(L, yB, R, yB + p, paint);
        for (int i = 0; i < 10; i++) {
            paint.setColor(i < 2 ? grey : white);
            c.drawRect(L + inset[i] * p, yT + i * p, R - inset[i] * p, yT + (i + 1) * p, paint);
        }
        // the front: light grey with a white bevel along the top and left, lavender shade along the bottom and right
        paint.setColor(grey);
        c.drawRect(L, yF, R, yB, paint);
        paint.setColor(white);
        c.drawRect(L, yF, R, yF + p, paint);
        c.drawRect(L, yF, L + p, yB, paint);
        paint.setColor(lav);
        c.drawRect(L + p, yB - 2 * p, R, yB, paint);
        c.drawRect(R - 2 * p, yF + p, R, yB, paint);
        // a stripe of the palette across the front
        int[] stripe = {0xFFFF004D, 0xFFFFA300, 0xFFFFEC27, 0xFF00E436, 0xFF29ADFF, 0xFF83769C, 0xFFFF77A8};
        float sx = Math.round(x) - 10 * p - p / 2f;
        sx = L + Math.round((sx - L) / p) * p;
        paint.setColor(ink);
        c.drawRect(sx - p, yF + 3 * p, sx + 22 * p, yF + 7 * p, paint);
        for (int i = 0; i < 7; i++) {
            paint.setColor(stripe[i]);
            c.drawRect(sx + i * 3 * p, yF + 4 * p, sx + (i + 1) * 3 * p, yF + 6 * p, paint);
        }
        // two chunky controller ports and the power light
        for (int i = 0; i < 2; i++) {
            float px0 = L + (5 + i * 6) * p, py0 = yF + 10 * p;
            paint.setColor(ink);
            c.drawRect(px0, py0, px0 + 4 * p, py0 + 3 * p, paint);
            paint.setColor(dark);
            c.drawRect(px0 + p, py0 + p, px0 + 3 * p, py0 + 2 * p, paint);
        }
        float lx = R - 7 * p, ly = yF + 11 * p;
        if (ledOn > 0) {
            sh(new RadialGradient(lx + p, ly + p / 2f, 4 * p, Color.argb((int) (110 * ledOn), 0, 228, 54), 0x0000E436, Shader.TileMode.CLAMP));
            c.drawCircle(lx + p, ly + p / 2f, 4 * p, paint);
            paint.setShader(null);
        }
        paint.setColor(ink);
        c.drawRect(lx - p, ly - p, lx + 3 * p, ly + 2 * p, paint);
        paint.setColor(blend(0xFF008751, 0xFF00E436, ledOn));
        c.drawRect(lx, ly, lx + 2 * p, ly + p, paint);
        // the slot, and two chunky buttons on the top at the right
        float sw = Math.round(mw * 1.1f / p) * p, sl = L + Math.round(((R - L) - sw) / 2f / p) * p;
        paint.setColor(ink);
        c.drawRect(sl, cSlot - p, sl + sw, cSlot, paint);
        paint.setColor(grey);
        c.drawRect(sl, cSlot, sl + sw, cSlot + Math.max(1f, p / 3f), paint);
        int[] keys = {0xFFFF004D, 0xFF29ADFF};
        for (int i = 0; i < 2; i++) {
            float kx = R - (9 - i * 4) * p, ky = yT + 6 * p;
            paint.setColor(ink);
            c.drawRect(kx - p, ky - p, kx + 3 * p, ky + 3 * p, paint);
            paint.setColor(blend(keys[i], 0xFF000000, 0.45f));
            c.drawRect(kx, ky + p, kx + 2 * p, ky + 2 * p, paint);
            paint.setColor(keys[i]);
            c.drawRect(kx, ky, kx + 2 * p, ky + p, paint);
        }
    }

    /** Light grey, wide and low: a raised round lid, buttons on top, the ports set back under the top's overhang. */
    private void drawPsx(Canvas c, int h, float ledOn) {
        float s = cs, L = cL, R = cR, Wp = cW, yB = cBot, yO = cy(42), yF = cy(60), yT = cy(60 + 185 * TILT);
        floorShadow(c, L, R, yB);
        // the lower front, set back under the top shell, holds the ports and memory card slots
        rect.set(L + 5f * s, yO - 2f * s, R - 5f * s, yB);
        pPart.reset();
        pPart.addRoundRect(rect, new float[]{0, 0, 0, 0, 2f * s, 2f * s, 2f * s, 2f * s}, Path.Direction.CW);
        fillV(c, pPart, yO, yB, 0xFFA7A7AC, 0xFF8B8B90);
        sh(new LinearGradient(0, yO, 0, yO + 6f * s, 0x73000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(L + 5f * s, yO, R - 5f * s, yO + 6f * s, paint);
        paint.setShader(null);
        rim(c, pPart);
        bodyPath(pBody, L, R, yO, yF, yT, 0.03f * Wp, 1.5f * s, 2.5f * s, 4f * s);
        shadeBody(c, yO, yF, yT, 0xFFB5B5B9, 0xFFCFCFD2, 0xFFC4C4C8, 0xFFADADB2);
        edgeGlow(c, yF, 1.2f * s, 0x99FFFFFF);
        rim(c, pBody);
        c.save();
        c.clipPath(pBody);
        grooves(c, cxm(70), R - 0.05f * Wp, yT + 5f * s, 3f * s, 4);    // a vent at the back right of the top
        c.restore();
        // reset at the front left; power at the front right with its green light; the big open button beside the lid
        topButton(c, cxm(-102), cy(68), 6f, 0xFF9C9CA2);
        topButton(c, cxm(82), cy(68), 6.5f, 0xFF9C9CA2);
        drawLed(c, cxm(98), cy(68), h, ledOn);
        topButton(c, cxm(96), cy(93), 11f, 0xFF8E8E95);
        // two controller ports, each with its memory card slot above
        for (int sd = -1; sd <= 1; sd += 2) {
            float px = cxm(sd * 62);
            port(c, PORT_PSX, px, cy(14), 0xFF9C9CA1);
            rect.set(px - 20f * s, cy(30) - 4.5f * s, px + 20f * s, cy(30) + 4.5f * s);
            paint.setColor(0xFF9E9EA3);
            c.drawRoundRect(rect, 2f * s, 2f * s, paint);
            hole(c, px - 17f * s, cy(30) - 2f * s, px + 17f * s, cy(30) + 2f * s, 0.8f * s, 0x4DFFFFFF);
        }
    }

    /** White, narrower and taller, soft corners all round: four ports in a grey band, the light in a triangle. */
    private void drawDreamcast(Canvas c, int h, float ledOn) {
        float s = cs, L = cL, R = cR, Wp = cW, x = (L + R) / 2f, yB = cBot, yF = cy(78), yT = cy(78 + 196 * TILT);
        floorShadow(c, L, R, yB);
        bodyPath(pBody, L, R, yB, yF, yT, 0.05f * Wp, 11f * s, 9f * s, 20f * s);
        shadeBody(c, yB, yF, yT, 0xFFD6D8DD, 0xFFEFF0F3, 0xFFE2E3E7, 0xFFBDBFC6);
        edgeGlow(c, yF - 1.5f * s, 5f * s, 0x99FFFFFF);
        rim(c, pBody);
        grooves(c, L + 4f * s, R - 4f * s, cy(46), 0, 1);               // the seam between the shells
        // the grey band holding the four controller ports
        rect.set(cxm(-82), cy(36), cxm(82), cy(8));
        sh(new LinearGradient(0, rect.top, 0, rect.bottom, 0xFFA4A8B0, 0xFFB7BAC2, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, 6f * s, 6f * s, paint);
        paint.setShader(null);
        for (int i = 0; i < 4; i++) port(c, PORT_DC, cxm(-57 + 38 * i), cy(22), 0xFFB1B4BC);
        // the light behind a small triangle at the front centre
        float ty = cy(60), tw = 7f * s;
        pPart.reset();
        pPart.moveTo(x, ty - tw * 0.75f);
        pPart.lineTo(x + tw, ty + tw * 0.6f);
        pPart.lineTo(x - tw, ty + tw * 0.6f);
        pPart.close();
        paint.setColor(0xFFB9BCC3);
        c.drawPath(pPart, paint);
        drawLed(c, x, ty + tw * 0.15f, h, ledOn);
        topButton(c, cxm(-68), cy(84), 6.5f, 0xFFA2A6AE);   // power
        topButton(c, cxm(68), cy(84), 6.5f, 0xFFA2A6AE);    // open
    }

    /** Warm browns with darker streaks running across: the woodgrain panel of the earliest consoles. */
    private void woodgrain(Canvas c, float l, float t, float r, float b) {
        rect.set(l, t, r, b);
        sh(new LinearGradient(0, t, 0, b, 0xFF91602F, 0xFF53320F, Shader.TileMode.CLAMP));
        c.drawRect(rect, paint);
        paint.setShader(null);
        float hgt = Math.max(1f, b - t), span = (r - l) / 3f;
        for (int i = 0; i < 13; i++) {
            float y = t + hgt * (0.05f + 0.075f * i);
            boolean dark = i % 3 != 1;
            stroke.setColor(dark ? 0x40271403 : 0x26FFE2B0);
            stroke.setStrokeWidth(Math.max(1f, (0.7f + (i % 2) * 0.8f) * cs));
            pPart.reset();
            pPart.moveTo(l, y);
            pPart.quadTo(l + span, y - 1.5f * cs, l + 2f * span, y + 0.9f * cs);
            pPart.quadTo(l + 2.6f * span, y + 1.7f * cs, r, y - 0.5f * cs);
            c.drawPath(pPart, stroke);
        }
    }

    /** A small round multi-pin socket, as the 16-bit pale box used for its one controller. */
    private void dinPort(Canvas c, float x, float y, int surround) {
        float s = cs;
        rect.set(x - 9f * s, y - 9f * s, x + 9f * s, y + 9f * s);
        paint.setColor(surround);
        c.drawRoundRect(rect, 3f * s, 3f * s, paint);
        paint.setColor(0xFF08080A);
        c.drawCircle(x, y, 6.4f * s, paint);
        paint.setColor(0xFF3C3C44);
        c.drawCircle(x, y, 4.6f * s, paint);
        paint.setColor(0xFF08080A);
        c.drawCircle(x, y, 3.5f * s, paint);
        paint.setColor(0xFF8E8E95);
        for (int i = 0; i < 5; i++) {
            double a = Math.PI * (0.18 + i * 0.16);
            c.drawCircle(x + (float) Math.cos(a) * 2.1f * s, y + (float) Math.sin(a) * 2.1f * s, 0.55f * s, paint);
        }
    }

    /** Wide and low: a black top with silver switches, the woodgrain front, no light at all. */
    private void drawAtari2600(Canvas c, float mw) {
        float s = cs, L = cL, R = cR, Wp = cW, yB = cBot, yF = cy(58), yT = cy(58 + 240 * TILT), yBase = cy(11);
        floorShadow(c, L, R, yB);
        bodyPath(pBody, L, R, yB, yF, yT, 0.025f * Wp, 2.5f * s, 3f * s, 5f * s);
        shadeBody(c, yB, yF, yT, 0xFF1A1A1D, 0xFF2E2E33, 0xFF24242A, 0xFF101013);
        c.save();
        c.clipPath(pBody);
        woodgrain(c, L - 2, yF + 1.2f * s, R + 2, yBase);          // the panel across the whole front
        paint.setColor(0x59000000);                                 // its shadow under the top lip
        c.drawRect(L - 2, yF + 1.2f * s, R + 2, yF + 4f * s, paint);
        sh(new LinearGradient(0, yBase, 0, yB, 0xFF1C1C20, 0xFF0B0B0D, Shader.TileMode.CLAMP));
        c.drawRect(L - 2, yBase, R + 2, yB + 2, paint);             // the black base below it
        paint.setShader(null);
        c.restore();
        edgeGlow(c, yF, 1.1f * s, 0x4DFFFFFF);
        rim(c, pBody);
        cartSlot(c, mw, 0x33FFFFFF);
        // four silver switches along the front of the top: a pair either side of the slot
        float sy = cy(70);
        int silver = 0xFFB9BBC0;
        topSlider(c, cxm(-126), sy, 15, 7, 0xFF111114, silver, 0.72f);
        topSlider(c, cxm(-96), sy, 15, 7, 0xFF111114, silver, 0.28f);
        topSlider(c, cxm(96), sy, 15, 7, 0xFF111114, silver, 0.72f);
        topSlider(c, cxm(126), sy, 15, 7, 0xFF111114, silver, 0.28f);
        // the two difficulty switches down on the woodgrain
        frontSlider(c, cxm(-62), cy(34), 17, silver);
        frontSlider(c, cxm(62), cy(34), 17, silver);
    }

    /** Wider and flatter: a silver stripe across the front with the two joystick ports under it. */
    private void drawAtari7800(Canvas c, int h, float mw, float ledOn) {
        float s = cs, L = cL, R = cR, Wp = cW, yB = cBot, yF = cy(48), yT = cy(48 + 180 * TILT);
        floorShadow(c, L, R, yB);
        bodyPath(pBody, L, R, yB, yF, yT, 0.02f * Wp, 2.5f * s, 4f * s, 5f * s);
        shadeBody(c, yB, yF, yT, 0xFF202024, 0xFF34343A, 0xFF2A2A30, 0xFF121215);
        edgeGlow(c, yF, 1.3f * s, 0x66FFFFFF);
        rim(c, pBody);
        c.save();
        c.clipPath(pBody);
        grooves(c, cxm(-150), cxm(-60), yT + 4f * s, 3.2f * s, 4);  // a vent at the back left
        c.restore();
        cartSlot(c, mw, 0x40FFFFFF);
        // the wide silver stripe, inset a little from each end
        rect.set(L + 6f * s, cy(38), R - 6f * s, cy(27));
        sh(new LinearGradient(0, rect.top, 0, rect.bottom, 0xFFC6C8CD, 0xFF8E9096, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, 1.6f * s, 1.6f * s, paint);
        paint.setShader(null);
        paint.setColor(0x4DFFFFFF);
        c.drawRect(rect.left, rect.top, rect.right, rect.top + Math.max(1f, 0.6f * s), paint);
        drawLed(c, cxm(-148), cy(32.5f), h, ledOn);                  // the light sits in the stripe
        // the two joystick ports on the front, to the right, and the power switch at the left
        float fy = cy(14);
        frontSlider(c, cxm(-150), fy, 18, 0xFFB9BBC0);
        port(c, PORT_DE9, cxm(42), fy, 0xFF0A0A0C);
        port(c, PORT_DE9, cxm(86), fy, 0xFF0A0A0C);
    }

    /** The little pale box: a thin card slit in a dark recess on top, one round port, a red light. */
    private void drawTg16(Canvas c, int h, float mw, float ledOn) {
        float s = cs, L = cL, R = cR, Wp = cW, x = (L + R) / 2f, yB = cBot, yF = cy(38), yT = cy(38 + 140 * TILT);
        floorShadow(c, L, R, yB);
        bodyPath(pBody, L, R, yB, yF, yT, 0.04f * Wp, 3f * s, 3.5f * s, 5f * s);
        shadeBody(c, yB, yF, yT, 0xFFBEBFC2, 0xFFDEDFE1, 0xFFD2D3D5, 0xFFA8A9AC);
        edgeGlow(c, yF, 1.4f * s, 0xA6FFFFFF);
        rim(c, pBody);
        // the dark recessed panel the card drops into
        float pw = mw * 1.42f;
        rect.set(x - pw / 2f, cSlot - 13f * s, x + pw / 2f, cSlot + 7f * s);
        sh(new LinearGradient(0, rect.top, 0, rect.bottom, 0xFF26262A, 0xFF3A3A40, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, 2.5f * s, 2.5f * s, paint);
        paint.setShader(null);
        paint.setColor(0x33FFFFFF);
        c.drawRect(rect.left + 2f * s, rect.bottom - Math.max(1f, 0.7f * s), rect.right - 2f * s, rect.bottom, paint);
        cartSlot(c, mw, 0x40FFFFFF);
        // the single controller port, centred on the front, the light beside it
        dinPort(c, cxm(-8), cy(18), 0xFFBDBEC1);
        drawLedR(c, cxm(28), cy(18), 2.6f * cs, ledOn);
        frontSlider(c, cxm(-48), cy(18), 14, 0xFF8A8B8F);
    }

    /** A red visor up on a stand: two eyepieces facing you, the cart into the top of the visor. */
    private void drawVirtualBoy(Canvas c, int h, float mw, float ledOn) {
        float s = cs, x = (cL + cR) / 2f, yB = cBot, yStand = cy(55);
        float vL = cxm(-98), vR = cxm(98), yF = cy(140), yT = cy(140 + 110 * TILT);
        floorShadow(c, cxm(-120), cxm(120), yB);
        // the stand: two splayed legs and a column between them
        for (int sd = -1; sd <= 1; sd += 2) {
            pPart.reset();
            pPart.moveTo(x + sd * 22f * s, yStand);
            pPart.lineTo(x + sd * 96f * s, yB - 5f * s);
            pPart.quadTo(x + sd * 104f * s, yB, x + sd * 92f * s, yB);
            pPart.lineTo(x + sd * 58f * s, yB);
            pPart.quadTo(x + sd * 48f * s, yB, x + sd * 44f * s, yB - 6f * s);
            pPart.lineTo(x + sd * 6f * s, yStand);
            pPart.close();
            fillV(c, pPart, yStand, yB, 0xFF6E0A0E, 0xFF3A0407);
            rim(c, pPart);
        }
        rect.set(x - 24f * s, yF + 6f * s, x + 24f * s, yStand + 4f * s);
        sh(new LinearGradient(0, yF, 0, yStand, 0xFF8E1419, 0xFF4E070A, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, 4f * s, 4f * s, paint);
        paint.setShader(null);
        // the visor itself
        bodyPath(pBody, vL, vR, yF + 8f * s, yF, yT, 0.07f * (vR - vL), 10f * s, 14f * s, 16f * s);
        shadeBody(c, yF + 8f * s, yF, yT, 0xFF8E0F14, 0xFFC4161C, 0xFFB01218, 0xFF6A0A0E);
        edgeGlow(c, yF, 2.2f * s, 0x59FFFFFF);
        rim(c, pBody);
        // its front, hanging below the top: the dark face with the two eyepieces
        rect.set(vL + 4f * s, yF + 2f * s, vR - 4f * s, cy(78));
        pPart.reset();
        pPart.addRoundRect(rect, 12f * s, 12f * s, Path.Direction.CW);
        fillV(c, pPart, yF, cy(78), 0xFFA01117, 0xFF68090D);
        rim(c, pPart);
        rect.set(vL + 14f * s, yF + 10f * s, vR - 14f * s, cy(86));   // the recessed eyepiece panel
        paint.setColor(0xFF2A0608);
        c.drawRoundRect(rect, 9f * s, 9f * s, paint);
        for (int sd = -1; sd <= 1; sd += 2) {                          // the two lenses
            float ex = x + sd * 40f * s, ey = cy(112);
            ovalTmp.set(ex - 26f * s, ey - 17f * s, ex + 26f * s, ey + 17f * s);
            paint.setColor(0xFF0A0205);
            c.drawOval(ovalTmp, paint);
            ovalTmp.set(ex - 22f * s, ey - 13.5f * s, ex + 22f * s, ey + 13.5f * s);
            sh(new RadialGradient(ex - 7f * s, ey - 5f * s, 26f * s, 0xFF5A1018, 0xFF150306, Shader.TileMode.CLAMP));
            c.drawOval(ovalTmp, paint);
            paint.setShader(null);
            stroke.setColor(0x33FF8080);
            stroke.setStrokeWidth(Math.max(1f, 0.6f * s));
            c.drawOval(ovalTmp, stroke);
        }
        cartSlot(c, mw, 0x40FFFFFF);
        drawLed(c, cxm(-74), cy(92), h, ledOn);
    }

    /** The add-on mushroom: a narrow base flaring to a wide ribbed top with its own cart slot. */
    private void drawSega32x(Canvas c, float mw) {
        float s = cs, L = cL, R = cR, Wp = cW, x = (L + R) / 2f, yB = cBot, yF = cy(70), yT = cy(70 + 130 * TILT);
        float bw = 0.56f * Wp;                                        // the narrow foot that plugs in
        floorShadow(c, x - bw / 2f, x + bw / 2f, yB);
        topPath(pBody, L, R, yF + 1f, yT, 0.03f * Wp, 7f * s);
        fillV(c, pBody, yT, yF, 0xFF18181C, 0xFF2C2C32);
        rim(c, pBody);
        cartSlot(c, mw, 0x3DFFFFFF);
        // the flaring face: narrow at the floor, swelling out to the full width at the top
        pBody.reset();
        pBody.moveTo(x - bw / 2f, yB);
        pBody.lineTo(x + bw / 2f, yB);
        pBody.cubicTo(x + bw / 2f + 4f * s, cy(40), R - 2f * s, cy(52), R, yF + 1f);
        pBody.lineTo(L, yF + 1f);
        pBody.cubicTo(L + 2f * s, cy(52), x - bw / 2f - 4f * s, cy(40), x - bw / 2f, yB);
        pBody.close();
        fillV(c, pBody, yF, yB, 0xFF2A2A30, 0xFF0E0E10);
        edgeGlow(c, yF + 2f * s, 2f * s, 0x59FFFFFF);
        rim(c, pBody);
        c.save();
        c.clipPath(pBody);
        paint.setColor(0x4D000000);                                   // cooling fins down the shoulders
        for (int i = 0; i < 7; i++) {
            float fx = L + 7f * s + i * 5.5f * s;
            c.drawRect(fx, cy(62), fx + 2.2f * s, cy(40), paint);
            c.drawRect(R - 7f * s - i * 5.5f * s - 2.2f * s, cy(62), R - 7f * s - i * 5.5f * s, cy(40), paint);
        }
        paint.setColor(0x1AFFFFFF);
        c.drawRect(L, cy(66), R, cy(66) + Math.max(1f, 0.7f * s), paint);
        c.restore();
    }

    /** Wide, sleek and black: a brushed strip across the front, one controller port, a green light. */
    private void drawThreeDo(Canvas c, int h, float ledOn) {
        float s = cs, L = cL, R = cR, Wp = cW, yB = cBot, yF = cy(100), yT = cy(100 + 290 * TILT);
        floorShadow(c, L, R, yB);
        bodyPath(pBody, L, R, yB, yF, yT, 0.035f * Wp, 3f * s, 5f * s, 7f * s);
        shadeBody(c, yB, yF, yT, 0xFF17171A, 0xFF2A2A30, 0xFF242428, 0xFF0E0E11);
        edgeGlow(c, yF, 1.6f * s, 0x66FFFFFF);
        rim(c, pBody);
        c.save();
        c.clipPath(pBody);
        grooves(c, cxm(60), R - 0.04f * Wp, yT + 5f * s, 3.4f * s, 5);   // vents at the back right
        c.restore();
        // a brushed strip across the lower front
        rect.set(L + 8f * s, cy(46), R - 8f * s, cy(28));
        sh(new LinearGradient(0, rect.top, 0, rect.bottom, 0xFF55555C, 0xFF303036, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, 2f * s, 2f * s, paint);
        paint.setShader(null);
        paint.setColor(0x1FFFFFFF);
        for (int i = 0; i < 22; i++) {
            float gx = rect.left + 4f * s + i * (rect.width() - 8f * s) / 22f;
            c.drawRect(gx, rect.top + 2f * s, gx + 0.7f * s, rect.bottom - 2f * s, paint);
        }
        drawLed(c, cxm(-150), cy(37), h, ledOn);
        topButton(c, cxm(96), cy(112), 7f, 0xFF4A4A52);                  // power, on the top right
        topButton(c, cxm(128), cy(112), 7f, 0xFF4A4A52);                 // open
        port(c, PORT_PSX, cxm(130), cy(15), 0xFF1E1E22);                 // its single controller port
        hole(c, cxm(-170), cy(18), cxm(-96), cy(11), s, 0x26FFFFFF);     // the expansion bay
    }

    /** The low grey add-on: a raised shelf on the left for the console that sits on it, the lid on the right. */
    private void drawSegaCd(Canvas c, int h, float ledOn) {
        float s = cs, L = cL, R = cR, Wp = cW, yB = cBot, yF = cy(52), yT = cy(52 + 212 * TILT);
        floorShadow(c, L, R, yB);
        bodyPath(pBody, L, R, yB, yF, yT, 0.02f * Wp, 2.5f * s, 3f * s, 4f * s);
        shadeBody(c, yB, yF, yT, 0xFF4A4D54, 0xFF63666D, 0xFF585B62, 0xFF35373C);
        edgeGlow(c, yF, 1.2f * s, 0x73FFFFFF);
        rim(c, pBody);
        // the raised shelf across the left of the top, where the cartridge console would stand
        float shelfR = cxm(-28);
        rect.set(L + 5f * s, yT + 3f * s, shelfR, yF - 3f * s);
        sh(new LinearGradient(0, rect.top, 0, rect.bottom, 0xFF6B6E76, 0xFF4E5158, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, 3f * s, 3f * s, paint);
        paint.setShader(null);
        paint.setColor(0x38000000);
        c.drawRect(rect.left + 3f * s, rect.bottom - 2.5f * s, rect.right - 3f * s, rect.bottom, paint);
        c.save();
        c.clipPath(pBody);
        grooves(c, L + 10f * s, shelfR - 6f * s, yT + 8f * s, 4f * s, 4);
        c.restore();
        // the front: power and reset at the left, the light, an access door at the right
        float fy = cy(26);
        frontKey(c, cxm(-126), fy, 13, 8, 0xFF7E818A);
        frontKey(c, cxm(-104), fy, 9, 8, 0xFF7E818A);
        drawLed(c, cxm(-84), fy, h, ledOn);
        rect.set(cxm(-50), cy(38), cxm(140), cy(12));
        paint.setColor(0xFF4A4D53);
        c.drawRoundRect(rect, 2.5f * s, 2.5f * s, paint);
        hole(c, cxm(-44), cy(32), cxm(134), cy(18), s, 0x33FFFFFF);
    }

    /** Black and ribbed, standing taller than it is wide: two ports low on the front, a red light. */
    private void drawSaturn(Canvas c, int h, float ledOn) {
        float s = cs, L = cL, R = cR, Wp = cW, yB = cBot, yF = cy(83), yT = cy(83 + 230 * TILT);
        floorShadow(c, L, R, yB);
        bodyPath(pBody, L, R, yB, yF, yT, 0.03f * Wp, 3f * s, 4f * s, 6f * s);
        shadeBody(c, yB, yF, yT, 0xFF18181C, 0xFF2E2E34, 0xFF26262B, 0xFF0F0F12);
        edgeGlow(c, yF, 1.4f * s, 0x66FFFFFF);
        rim(c, pBody);
        // the ribs: tall thin flutes across the middle of the front
        c.save();
        c.clipPath(pBody);
        for (int i = 0; i < 26; i++) {
            float rx = L + 10f * s + i * (Wp - 20f * s) / 26f;
            paint.setColor(0x47000000);
            c.drawRect(rx, cy(70), rx + 2.4f * s, cy(40), paint);
            paint.setColor(0x14FFFFFF);
            c.drawRect(rx + 2.4f * s, cy(70), rx + 3.1f * s, cy(40), paint);
        }
        grooves(c, cxm(40), R - 0.05f * Wp, yT + 5f * s, 3.2f * s, 4);
        c.restore();
        // power and reset on the top front, the open button beside the lid
        topButton(c, cxm(-88), cy(95), 7f, 0xFF4E4E56);
        drawLed(c, cxm(-66), cy(95), h, ledOn);
        topButton(c, cxm(92), cy(95), 7.5f, 0xFF4E4E56);
        // the two controller ports, low and central
        port(c, PORT_PSX, cxm(-40), cy(18), 0xFF1C1C20);
        port(c, PORT_PSX, cxm(40), cy(18), 0xFF1C1C20);
    }

    /** An upright cabinet: lit marquee, screen, a sloped panel with a stick and buttons, and a coin door. */
    private void drawArcade(Canvas c, int h, float mw, float ledOn) {
        float s = cs, L = cL, R = cR, Wp = cW, x = (L + R) / 2f, yB = cBot;
        float yTop = cy(1320), yMqT = cy(1270), yMqB = cy(1150), yScT = cy(1130), yScB = cy(800),
                yCpT = cy(790), yCpB = cy(600), yBase = cy(80);
        floorShadow(c, L, R, yB);
        // the body
        rect.set(L, yTop, R, yB);
        pBody.reset();
        pBody.addRoundRect(rect, new float[]{12f * s, 12f * s, 12f * s, 12f * s, 3f * s, 3f * s, 3f * s, 3f * s}, Path.Direction.CW);
        fillV(c, pBody, yTop, yB, 0xFF343A5A, 0xFF14172A);
        rim(c, pBody);
        c.save();
        c.clipPath(pBody);
        paint.setColor(0x33000000);                                   // a darker field behind the glass
        c.drawRect(L, yScT, R, yCpT, paint);
        paint.setColor(0x4DE23C3C);                                   // side art down both edges
        c.drawRect(L + 6f * s, yMqB, L + 15f * s, yCpB, paint);
        c.drawRect(R - 15f * s, yMqB, R - 6f * s, yCpB, paint);
        paint.setColor(0x26FFFFFF);
        c.drawRect(L, yTop, L + 5f * s, yB, paint);                   // light down the left edge
        sh(new LinearGradient(R - 16f * s, 0, R, 0, 0x00000000, 0x4D000000, Shader.TileMode.CLAMP));
        c.drawRect(R - 16f * s, yTop, R, yB, paint);                  // the right edge turning away
        paint.setShader(null);
        c.restore();
        // the marquee: a lit panel behind glass
        rect.set(L + 8f * s, yMqT, R - 8f * s, yMqB);
        sh(new LinearGradient(0, yMqT, 0, yMqB, 0xFFFFEDCB, 0xFFE89A42, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, 3f * s, 3f * s, paint);
        paint.setShader(null);
        paint.setColor(0x8CD2322E);                                   // a bold band across it
        c.drawRect(rect.left + 8f * s, lerp(yMqT, yMqB, 0.36f), rect.right - 8f * s, lerp(yMqT, yMqB, 0.64f), paint);
        paint.setColor(0x66FFFFFF);
        c.drawRect(rect.left, yMqT, rect.right, yMqT + Math.max(1f, 1.4f * s), paint);
        sh(new LinearGradient(0, yMqB, 0, yMqB + 34f * s, 0x4DFFD79A, 0x00FFD79A, Shader.TileMode.CLAMP));
        c.drawRect(L + 8f * s, yMqB, R - 8f * s, yMqB + 34f * s, paint);   // its glow spilling down
        paint.setShader(null);
        // the screen in a black bezel
        rect.set(L + 13f * s, yScT, R - 13f * s, yScB);
        paint.setColor(0xFF0A0A10);
        c.drawRoundRect(rect, 6f * s, 6f * s, paint);
        float gl = L + 30f * s, gr = R - 30f * s, gt = yScT + 26f * s, gb = yScB - 30f * s;
        rect.set(gl, gt, gr, gb);
        sh(new LinearGradient(gl, gt, gr, gb, 0xFF1B3A5C, 0xFF060912, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, 3f * s, 3f * s, paint);
        paint.setShader(null);
        sh(new RadialGradient((gl + gr) / 2f, lerp(gt, gb, 0.42f), (gr - gl) * 0.66f, 0x4051C0FF, 0x0051C0FF, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, 3f * s, 3f * s, paint);
        paint.setShader(null);
        paint.setColor(0x1AFFFFFF);                                   // scanlines
        for (float sy2 = gt + 2f * s; sy2 < gb; sy2 += 4.2f * s) c.drawRect(gl, sy2, gr, sy2 + 1.4f * s, paint);
        // the sloped control panel, wider at its front edge
        pPart.reset();
        pPart.moveTo(L + 10f * s, yCpT);
        pPart.lineTo(R - 10f * s, yCpT);
        pPart.lineTo(R, yCpB);
        pPart.lineTo(L, yCpB);
        pPart.close();
        fillV(c, pPart, yCpT, yCpB, 0xFF505878, 0xFF262B42);
        rim(c, pPart);
        paint.setColor(0x59FFFFFF);
        c.drawRect(L + 10f * s, yCpT, R - 10f * s, yCpT + Math.max(1f, 1f * s), paint);
        // the stick and two buttons on it
        float py = lerp(yCpT, yCpB, 0.58f), jx = x - 86f * s;
        paint.setColor(0xFF0C0E16);
        ovalTmp.set(jx - 30f * s, py - 10f * s, jx + 30f * s, py + 14f * s);
        c.drawOval(ovalTmp, paint);
        sh(new LinearGradient(0, py - 30f * s, 0, py + 4f * s, 0xFF9AA0B0, 0xFF474C5E, Shader.TileMode.CLAMP));
        c.drawRect(jx - 5f * s, py - 30f * s, jx + 5f * s, py + 4f * s, paint);
        paint.setShader(null);
        paint.setColor(0x4D000000);
        c.drawCircle(jx + 2f * s, py - 36f * s, 23f * s, paint);
        sh(new RadialGradient(jx - 8f * s, py - 46f * s, 34f * s, 0xFFFF8A80, 0xFFA81818, Shader.TileMode.CLAMP));
        c.drawCircle(jx, py - 38f * s, 22f * s, paint);
        paint.setShader(null);
        roundKey(c, x + 10f * s, py + 2f * s, 17f * s, 0xFFE23C3C, 0xFF12141E);
        roundKey(c, x + 58f * s, py - 8f * s, 17f * s, 0xFFF0C33C, 0xFF12141E);
        roundKey(c, x + 104f * s, py + 2f * s, 17f * s, 0xFF4FB0E8, 0xFF12141E);
        // the coin door: a dark metal panel, the slot in it, a return cup below
        rect.set(x - 108f * s, cy(600), x + 108f * s, cy(330));
        sh(new LinearGradient(0, rect.top, 0, rect.bottom, 0xFF2C2F3D, 0xFF15171F, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, 4f * s, 4f * s, paint);
        paint.setShader(null);
        paint.setColor(0x40FFFFFF);
        c.drawRect(rect.left, rect.top, rect.right, rect.top + Math.max(1f, 1f * s), paint);
        paint.setColor(0xFF3E4253);                                    // the plate the slot sits in
        rect.set(x - 74f * s, cSlot - 26f * s, x + 74f * s, cSlot + 16f * s);
        c.drawRoundRect(rect, 3f * s, 3f * s, paint);
        paint.setColor(0x33000000);
        c.drawRect(rect.left + 6f * s, rect.bottom - 2f * s, rect.right - 6f * s, rect.bottom, paint);
        cartSlot(c, mw, 0x66FFFFFF);
        drawLedR(c, x + 96f * s, cSlot - 8f * s, 3.4f * s, ledOn);     // the slot's own little light
        hole(c, x - 56f * s, cy(420), x + 56f * s, cy(372), 3f * s, 0x2EFFFFFF);  // the coin return
        // the plinth
        rect.set(L + 5f * s, yBase, R - 5f * s, yB);
        pPart.reset();
        pPart.addRoundRect(rect, new float[]{0, 0, 0, 0, 3f * s, 3f * s, 3f * s, 3f * s}, Path.Direction.CW);
        fillV(c, pPart, yBase, yB, 0xFF1C1F30, 0xFF0B0C14);
        rim(c, pPart);
    }

    /** Any other system: a plain box with two ports and a light. */
    private void drawGenericConsole(Canvas c, int h, float mw, float ledOn) {
        float s = cs, L = cL, R = cR, Wp = cW, yB = cBot, yF = cy(70), yT = cy(70 + 200 * TILT);
        floorShadow(c, L, R, yB);
        bodyPath(pBody, L, R, yB, yF, yT, 0.03f * Wp, 3f * s, 3f * s, 4f * s);
        shadeBody(c, yB, yF, yT, blend(style.consoleTop, 0xFF000000, 0.12f), blend(style.consoleTop, 0xFFFFFFFF, 0.08f),
                style.consoleTop, style.consoleBottom);
        edgeGlow(c, yF, 1.2f * s, 0x73FFFFFF);
        rim(c, pBody);
        cartSlot(c, mw, 0x4DFFFFFF);
        drawLed(c, cxm(-100), cy(35), h, ledOn);
        port(c, PORT_DE9, cxm(40), cy(30), blend(style.consoleBottom, 0xFF000000, 0.4f));
        port(c, PORT_DE9, cxm(80), cy(30), blend(style.consoleBottom, 0xFF000000, 0.4f));
    }

    // ----------------------------------------------------------------- handheld

    /** Handheld bodies. The cart goes into the top (back) edge; the screen powers on with the clunk. */
    private void drawHandheld(Canvas c, int w, int h, float slotY, float mediaWidth, float power, float ledOn) {
        float cx = w / 2f;
        switch (style.model) {
            case ShimLogic.Style.GB:
            case ShimLogic.Style.GBC:
                drawGameBoy(c, h, power, ledOn);
                break;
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
                if (kind == GFRONT) {
                    drawGbaScreen(c, cx, slotY, u, power);
                    drawLedR(c, cx - GBA_BW * u / 2f + GBA_LED_X * u, slotY + GBA_LED_Y * u, 1.9f * u, ledOn);
                }
                break;
            }
            case ShimLogic.Style.GG:
                drawGameGear(c, h, power, ledOn);
                break;
            case ShimLogic.Style.NGPC:
                drawNgpc(c, h, power, ledOn);
                break;
            case ShimLogic.Style.LYNX:
                drawLynx(c, h, power, ledOn);
                break;
            case ShimLogic.Style.PSP:
                drawPsp(c, h, power, ledOn);
                break;
            default: // DS, shown open: the card goes in behind the hinge, out of sight
                drawDsOpen(c, h, power, ledOn);
                return;
        }
        if (style.model == ShimLogic.Style.GBA) return; // it has its own open bay
        // slot opening on the top edge
        float sw2 = mediaWidth * 1.10f, sh2 = 4.5f * hs;
        rect.set(cx - sw2 / 2f, slotY - sh2 * 0.15f, cx + sw2 / 2f, slotY + sh2 * 0.55f);
        paint.setColor(0xFF050507);
        c.drawRoundRect(rect, sh2 * 0.3f, sh2 * 0.3f, paint);
    }

    // ---- handhelds other than the GBA: the whole body shows, sized from the real unit (`hs` pixels per mm)

    private float hs, hL, hT, hW, hH;

    /** Places the handheld low on the screen; returns the cart's width in pixels. */
    private float handheldGeom(int w, int h) {
        float bw, bh, cart;
        switch (style.model) {
            case ShimLogic.Style.GB:  bw = 90;  bh = 148; cart = 57; hs = Math.min(0.60f * h / 148f, 0.80f * w / 90f); break;
            case ShimLogic.Style.GBC: bw = 75;  bh = 133; cart = 57; hs = Math.min(0.60f * h / 148f, 0.80f * w / 90f); break;
            case ShimLogic.Style.GG:  bw = 210; bh = 113; cart = 68; hs = Math.min(0.92f * w / 210f, 0.58f * h / 113f); break;
            case ShimLogic.Style.NGPC: bw = 132; bh = 74.5f; cart = 48; hs = Math.min(0.72f * w / 132f, 0.42f * h / 74.5f); break;
            case ShimLogic.Style.LYNX: bw = 260; bh = 108; cart = 60; hs = Math.min(0.94f * w / 260f, 0.50f * h / 108f); break;
            case ShimLogic.Style.PSP:  bw = 170; bh = 74; cart = 62; hs = Math.min(0.86f * w / 170f, 0.46f * h / 74f); break;
            default: // DS, open: the lid (seen at a slant), the hinge, the base
                bw = 148.7f; bh = 72 + 7 + 84.7f; cart = 30; hs = Math.min(0.80f * w / 148.7f, 0.66f * h / bh); break; // card: a fifth of the width
        }
        hW = bw * hs;
        hH = bh * hs;
        hL = w / 2f - hW / 2f;
        hT = 0.975f * h - hH;
        cs = hs; // so the shared helpers scale with it
        return cart * hs;
    }

    /** A soft shadow under a handheld body. */
    private void handShadow(Canvas c, Path body) {
        c.save();
        c.translate(0.8f * hs, 2.2f * hs);
        paint.setColor(0x59000000);
        c.drawPath(body, paint);
        c.restore();
    }

    /** Light from the top left over a handheld body, darker towards its lower right edges. */
    private void shadeHand(Canvas c, Path body, int top, int bottom) {
        float x0 = hL, y0 = hT, x1 = hL + hW, y1 = hT + hH;
        sh(new LinearGradient(x0, y0, x1, y1, new int[]{blend(top, 0xFFFFFFFF, 0.10f), top, bottom}, new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
        c.drawPath(body, paint);
        c.save();
        c.clipPath(body);
        float e = 5f * hs;
        sh(new LinearGradient(x1 - e, 0, x1, 0, 0x00000000, 0x38000000, Shader.TileMode.CLAMP));
        c.drawRect(x1 - e, y0, x1, y1, paint);
        sh(new LinearGradient(0, y1 - e, 0, y1, 0x00000000, 0x38000000, Shader.TileMode.CLAMP));
        c.drawRect(x0, y1 - e, x1, y1, paint);
        sh(new LinearGradient(0, y0, 0, y0 + e * 0.6f, 0x33FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(x0, y0, x1, y0 + e * 0.6f, paint);
        paint.setShader(null);
        c.restore();
        stroke.setColor(0x26FFFFFF);
        stroke.setStrokeWidth(Math.max(1f, 0.4f * hs));
        c.drawPath(body, stroke);
    }

    /** A dark round button with a soft highlight. */
    private void roundKey(Canvas c, float x, float y, float r, int col, int recess) {
        paint.setColor(recess);
        c.drawCircle(x, y, r * 1.18f, paint);
        sh(new RadialGradient(x - r * 0.35f, y - r * 0.4f, r * 1.15f, blend(col, 0xFFFFFFFF, 0.28f), col, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, paint);
        paint.setShader(null);
    }

    /** Game Boy (one big rounded corner at the bottom right) and Game Boy Color (narrower, evenly rounded bottom). */
    private void drawGameBoy(Canvas c, int h, float power, float ledOn) {
        boolean gb = style.model == ShimLogic.Style.GB;
        float s = hs, x0 = hL, y0 = hT, x1 = hL + hW, y1 = hT + hH, cx = (x0 + x1) / 2f;
        int dark = blend(style.consoleTop, 0xFF000000, 0.62f), recess = blend(style.consoleTop, 0xFF000000, 0.18f);
        float rt = (gb ? 4f : 5f) * s, rbl = (gb ? 4f : 16f) * s, rbr = (gb ? 26f : 16f) * s;
        rect.set(x0, y0, x1, y1);
        pBody.reset();
        pBody.addRoundRect(rect, new float[]{rt, rt, rt, rt, rbr, rbr, rbl, rbl}, Path.Direction.CW);
        handShadow(c, pBody);
        shadeHand(c, pBody, style.consoleTop, style.consoleBottom);
        // a line across the top below the edge; the original's power switch sits above it at the left
        grooves(c, x0 + 2f * s, x1 - 2f * s, y0 + 7f * s, 0, 1);
        if (gb) {
            rect.set(x0 + 8f * s, y0 + 2.4f * s, x0 + 24f * s, y0 + 4.8f * s);
            paint.setColor(recess);
            c.drawRoundRect(rect, s, s, paint);
            rect.set(x0 + 9f * s, y0 + 2.2f * s, x0 + 14f * s, y0 + 5f * s);
            paint.setColor(blend(style.consoleTop, 0xFF000000, 0.30f));
            c.drawRoundRect(rect, s, s, paint);
        }
        // the screen bezel; the original's has a big rounded lower-right corner (a quarter of its height)
        float bx0 = x0 + (gb ? 8f : 6f) * s, bx1 = x1 - (gb ? 8f : 6f) * s, by0 = y0 + (gb ? 12f : 10f) * s, by1 = y0 + (gb ? 72f : 62f) * s;
        float br = (gb ? 3f : 5f) * s, brr = gb ? (by1 - by0) * 0.25f : br;
        rect.set(bx0, by0, bx1, by1);
        pPart.reset();
        pPart.addRoundRect(rect, new float[]{br, br, br, br, brr, brr, br, br}, Path.Direction.CW);
        paint.setColor(style.bezel);
        c.drawPath(pPart, paint);
        sh(new LinearGradient(0, by0, 0, by1, 0x12FFFFFF, 0x1F000000, Shader.TileMode.CLAMP));
        c.drawPath(pPart, paint);
        paint.setShader(null);
        if (gb) { // two thin coloured lines across the top of the bezel
            paint.setColor(0xFF8A2C5A);
            c.drawRect(bx0 + 4f * s, by0 + 3.2f * s, bx1 - 4f * s, by0 + 3.8f * s, paint);
            paint.setColor(0xFF2C3C7A);
            c.drawRect(bx0 + 4f * s, by0 + 4.6f * s, bx1 - 4f * s, by0 + 5.2f * s, paint);
        }
        // the screen, with a band of bezel left below it
        if (gb) drawScreen(c, x0 + 23f * s, y0 + 20f * s, x0 + 67f * s, y0 + 60f * s, h, power, 0.8f * s, true);
        else drawScreen(c, x0 + 15.5f * s, y0 + 15f * s, x0 + 59.5f * s, y0 + 52f * s, h, power, 0.8f * s, true);
        drawLed(c, x0 + (gb ? 15.5f : 10.5f) * s, y0 + (gb ? 36f : 30f) * s, h, ledOn);
        // D-pad, then A and B on a slant
        drawDpad(c, x0 + (gb ? 22f : 18f) * s, y0 + (gb ? 98f : 84f) * s, (gb ? 24f : 21f) * s, dark, recess);
        float ax = x0 + (gb ? 75f : 63f) * s, ay = y0 + (gb ? 94f : 80f) * s, bx = x0 + (gb ? 59f : 50f) * s, by = y0 + (gb ? 101f : 86f) * s;
        float br2 = (gb ? 5f : 4.6f) * s;
        if (gb) {
            paint.setColor(recess);
            capsule(c, (ax + bx) / 2f, (ay + by) / 2f, (float) Math.hypot(ax - bx, ay - by) + br2 * 2.8f, br2 * 1.45f,
                    (float) Math.toDegrees(Math.atan2(ay - by, ax - bx)));
        }
        drawFaceButton(c, bx, by, br2, recess);
        drawFaceButton(c, ax, ay, br2, recess);
        // select and start
        float sy = y0 + (gb ? 122f : 106f) * s;
        for (int i = -1; i <= 1; i += 2) {
            paint.setColor(recess);
            capsule(c, cx + i * 7f * s, sy, 11f * s, 2.2f * s, -25f);
            paint.setColor(blend(style.consoleTop, 0xFF000000, 0.40f));
            capsule(c, cx + i * 7f * s, sy, 9f * s, 1.5f * s, -25f);
        }
        // the speaker: slanted slots in the original's big corner, round holes on the Color
        paint.setColor(0x52000000);
        if (gb) {
            for (int i = 0; i < 6; i++) capsule(c, x0 + (58f + i * 3.6f) * s, y0 + 129f * s, 15f * s, 1f * s, -60f);
        } else {
            float hx = x0 + 59f * s, hy = y0 + 113f * s, d = 3.4f * s;
            c.drawCircle(hx, hy, 1.2f * s, paint);
            for (int i = 0; i < 6; i++) {
                double a = Math.toRadians(30 + 60 * i);
                c.drawCircle(hx + d * (float) Math.cos(a), hy + d * (float) Math.sin(a), 1.2f * s, paint);
            }
        }
    }

    /** Game Gear: wide with broad rounded ends, a big round D-pad, dark 1 and 2, a small blue Start. */
    private void drawGameGear(Canvas c, int h, float power, float ledOn) {
        float s = hs, x0 = hL, y0 = hT, x1 = hL + hW, y1 = hT + hH;
        rect.set(x0, y0, x1, y1);
        pBody.reset();
        pBody.addRoundRect(rect, 42f * s, 50f * s, Path.Direction.CW);
        handShadow(c, pBody);
        shadeHand(c, pBody, style.consoleTop, style.consoleBottom);
        // the bezel across the middle and the screen, with a band below it
        rect.set(x0 + 50f * s, y0 + 8f * s, x1 - 50f * s, y0 + 80f * s);
        paint.setColor(style.bezel);
        c.drawRoundRect(rect, 7f * s, 7f * s, paint);
        drawScreen(c, x0 + 72f * s, y0 + 16f * s, x0 + 138f * s, y0 + 66f * s, h, power, 0.8f * s, true);
        // the D-pad: a large round rocker, the power light above it
        float dx = x0 + 28f * s, dy = y0 + 60f * s, dr = 15f * s;
        paint.setColor(0xFF0E0E11);
        c.drawCircle(dx, dy, dr * 1.14f, paint);
        sh(new RadialGradient(dx - dr * 0.3f, dy - dr * 0.35f, dr * 1.3f, 0xFF55555E, 0xFF2A2A30, Shader.TileMode.CLAMP));
        c.drawCircle(dx, dy, dr, paint);
        paint.setShader(null);
        paint.setColor(0x33000000);
        rect.set(dx - dr * 0.75f, dy - 1.6f * s, dx + dr * 0.75f, dy + 1.6f * s);
        c.drawRoundRect(rect, s, s, paint);
        rect.set(dx - 1.6f * s, dy - dr * 0.75f, dx + 1.6f * s, dy + dr * 0.75f);
        c.drawRoundRect(rect, s, s, paint);
        paint.setColor(0x1FFFFFFF);
        c.drawCircle(dx, dy, dr * 0.16f, paint);
        drawLed(c, dx, y0 + 30f * s, h, ledOn);
        // 1 and 2: big and dark; Start: small and blue, above them
        int rec = 0xFF141418;
        roundKey(c, x1 - 38f * s, y0 + 66f * s, 8f * s, 0xFF34343C, rec);
        roundKey(c, x1 - 18f * s, y0 + 57f * s, 8f * s, 0xFF34343C, rec);
        roundKey(c, x1 - 27f * s, y0 + 32f * s, 3.6f * s, style.consoleAccent, rec);
        // the speaker, at the lower right under the buttons
        paint.setColor(0x80000000);
        for (int i = 0; i < 4; i++) capsule(c, x1 - 30f * s, y0 + (84f + i * 4.2f) * s, 18f * s, 0.9f * s, 0f);
    }

    /** Pocket handheld: small and softly rounded, a clicky stick at the left and two round buttons. */
    private void drawNgpc(Canvas c, int h, float power, float ledOn) {
        float s = hs, x0 = hL, y0 = hT, x1 = hL + hW, y1 = hT + hH, x = (x0 + x1) / 2f;
        rect.set(x0, y0, x1, y1);
        pBody.reset();
        pBody.addRoundRect(rect, 26f * s, 26f * s, Path.Direction.CW);
        handShadow(c, pBody);
        shadeHand(c, pBody, style.consoleTop, style.consoleBottom);
        // the screen: small and nearly square, in a dark bezel up in the middle
        rect.set(x - 25f * s, y0 + 9f * s, x + 25f * s, y0 + 51f * s);
        paint.setColor(style.bezel);
        c.drawRoundRect(rect, 5f * s, 5f * s, paint);
        drawScreen(c, x - 20f * s, y0 + 14f * s, x + 20f * s, y0 + 46f * s, h, power, 1.2f * s, true);
        // the clicky stick: a round cap with a cross cut into it
        float jx = x0 + 24f * s, jy = y0 + 36f * s, jr = 11f * s;
        paint.setColor(0xFF12141C);
        c.drawCircle(jx, jy, jr * 1.26f, paint);
        sh(new RadialGradient(jx - jr * 0.3f, jy - jr * 0.35f, jr * 1.4f, 0xFF4A4F60, 0xFF232734, Shader.TileMode.CLAMP));
        c.drawCircle(jx, jy, jr, paint);
        paint.setShader(null);
        paint.setColor(0x47000000);
        rect.set(jx - jr * 0.62f, jy - 1.5f * s, jx + jr * 0.62f, jy + 1.5f * s);
        c.drawRoundRect(rect, s, s, paint);
        rect.set(jx - 1.5f * s, jy - jr * 0.62f, jx + 1.5f * s, jy + jr * 0.62f);
        c.drawRoundRect(rect, s, s, paint);
        // A and B, set at a slight slant, and the small option button above them
        int rec = 0xFF12141C;
        roundKey(c, x1 - 36f * s, y0 + 44f * s, 8.5f * s, style.consoleAccent, rec);
        roundKey(c, x1 - 17f * s, y0 + 36f * s, 8.5f * s, style.consoleAccent, rec);
        roundKey(c, x1 - 27f * s, y0 + 15f * s, 4f * s, 0xFF3C4046, rec);
        drawLedR(c, x0 + 14f * s, y0 + 13f * s, 2.4f * s, ledOn);
        paint.setColor(0x73000000);                       // speaker slots at the lower right
        for (int i = 0; i < 3; i++) capsule(c, x1 - 30f * s, y1 - (10f + i * 4.4f) * s, 16f * s, 1f * s, 0f);
    }

    /** The big landscape handheld: rounded ends, the screen across the middle, buttons on a slant. */
    private void drawLynx(Canvas c, int h, float power, float ledOn) {
        float s = hs, x0 = hL, y0 = hT, x1 = hL + hW, y1 = hT + hH, x = (x0 + x1) / 2f;
        rect.set(x0, y0, x1, y1);
        pBody.reset();
        pBody.addRoundRect(rect, 50f * s, 46f * s, Path.Direction.CW);
        handShadow(c, pBody);
        shadeHand(c, pBody, style.consoleTop, style.consoleBottom);
        // a lighter panel across the middle, holding the screen
        rect.set(x0 + 56f * s, y0 + 8f * s, x1 - 56f * s, y1 - 10f * s);
        paint.setColor(blend(style.consoleTop, 0xFF000000, 0.28f));
        c.drawRoundRect(rect, 10f * s, 10f * s, paint);
        rect.set(x - 46f * s, y0 + 18f * s, x + 46f * s, y0 + 78f * s);
        paint.setColor(style.bezel);
        c.drawRoundRect(rect, 5f * s, 5f * s, paint);
        drawScreen(c, x - 40f * s, y0 + 24f * s, x + 40f * s, y0 + 72f * s, h, power, 1.2f * s, true);
        // the d-pad at the left, with the two option keys above and below it
        drawDpad(c, x0 + 34f * s, y0 + 52f * s, 11f * s, 0xFF3A3F4A, 0xFF101218);
        int rec = 0xFF101218;
        roundKey(c, x0 + 34f * s, y0 + 20f * s, 4.4f * s, 0xFF43474F, rec);
        roundKey(c, x0 + 34f * s, y1 - 18f * s, 4.4f * s, 0xFF43474F, rec);
        // A and B on a slant at the right, pause and power small above them
        roundKey(c, x1 - 50f * s, y0 + 62f * s, 10f * s, 0xFF43474F, rec);
        roundKey(c, x1 - 26f * s, y0 + 50f * s, 10f * s, 0xFF43474F, rec);
        roundKey(c, x1 - 48f * s, y0 + 24f * s, 4.4f * s, 0xFF43474F, rec);
        roundKey(c, x1 - 28f * s, y0 + 18f * s, 4.4f * s, 0xFF43474F, rec);
        drawLedR(c, x0 + 20f * s, y0 + 16f * s, 2.6f * s, ledOn);
        paint.setColor(0x73000000);                       // the speaker, lower right
        for (int i = 0; i < 4; i++) capsule(c, x1 - 34f * s, y1 - (12f + i * 4.6f) * s, 20f * s, 1f * s, 0f);
    }

    /** Slim and glossy: a wide screen across the middle, a stick under the d-pad, four keys at the right. */
    private void drawPsp(Canvas c, int h, float power, float ledOn) {
        float s = hs, x0 = hL, y0 = hT, x1 = hL + hW, y1 = hT + hH, x = (x0 + x1) / 2f;
        rect.set(x0, y0, x1, y1);
        pBody.reset();
        pBody.addRoundRect(rect, 30f * s, 34f * s, Path.Direction.CW);
        handShadow(c, pBody);
        shadeHand(c, pBody, style.consoleTop, style.consoleBottom);
        c.save();                                          // a gloss sweep across the top
        c.clipPath(pBody);
        sh(new LinearGradient(x0, y0, x1, y0 + 26f * s, 0x2EFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(x0, y0, x1, y0 + 26f * s, paint);
        paint.setShader(null);
        paint.setColor(0xFF0E0E12);                        // the shoulder buttons along the top edge
        rect.set(x0 + 16f * s, y0 - 3f * s, x0 + 46f * s, y0 + 5f * s);
        c.drawRoundRect(rect, 2.5f * s, 2.5f * s, paint);
        rect.set(x1 - 46f * s, y0 - 3f * s, x1 - 16f * s, y0 + 5f * s);
        c.drawRoundRect(rect, 2.5f * s, 2.5f * s, paint);
        c.restore();
        // the wide screen in a broad black bezel
        rect.set(x - 52f * s, y0 + 10f * s, x + 52f * s, y1 - 20f * s);
        paint.setColor(style.bezel);
        c.drawRoundRect(rect, 4f * s, 4f * s, paint);
        drawScreen(c, x - 46f * s, y0 + 15f * s, x + 46f * s, y1 - 25f * s, h, power, 1f * s, true);
        // d-pad upper left, the slide pad below it
        drawDpad(c, x0 + 24f * s, y0 + 26f * s, 8.5f * s, 0xFF2E3138, 0xFF0C0C10);
        float nx = x0 + 26f * s, ny = y1 - 20f * s;
        paint.setColor(0xFF0C0C10);
        c.drawCircle(nx, ny, 7.4f * s, paint);
        sh(new RadialGradient(nx - 2f * s, ny - 2.4f * s, 9f * s, 0xFF4E525C, 0xFF24262C, Shader.TileMode.CLAMP));
        c.drawCircle(nx, ny, 6f * s, paint);
        paint.setShader(null);
        // the four face keys in a diamond at the right
        int rec = 0xFF0C0C10;
        float fx = x1 - 26f * s, fy = y0 + 28f * s, d = 11f * s;
        roundKey(c, fx, fy - d, 5.6f * s, 0xFF4A4E58, rec);
        roundKey(c, fx + d, fy, 5.6f * s, 0xFF4A4E58, rec);
        roundKey(c, fx, fy + d, 5.6f * s, 0xFF4A4E58, rec);
        roundKey(c, fx - d, fy, 5.6f * s, 0xFF4A4E58, rec);
        // start and select, small, at the lower right; the light at the lower left
        capsuleKey(c, x + 28f * s, y1 - 10f * s, 11f * s, 3.6f * s, 0xFF3C4048);
        capsuleKey(c, x + 46f * s, y1 - 10f * s, 11f * s, 3.6f * s, 0xFF3C4048);
        drawLedR(c, x - 44f * s, y1 - 9f * s, 2.4f * s, ledOn);
    }

    /** A small flat capsule key, as the slim handhelds use for start and select. */
    private void capsuleKey(Canvas c, float x, float y, float w, float h2, int col) {
        rect.set(x - w / 2f, y - h2 / 2f, x + w / 2f, y + h2 / 2f);
        paint.setColor(0xFF0C0C10);
        c.drawRoundRect(rect, h2, h2, paint);
        rect.set(x - w / 2f + 0.6f * hs, y - h2 / 2f + 0.5f * hs, x + w / 2f - 0.6f * hs, y + h2 / 2f - 0.3f * hs);
        paint.setColor(col);
        c.drawRoundRect(rect, h2, h2, paint);
    }

    /** DS, open: the top screen in the lid, the hinge with its lights, the touch screen and controls below. */
    private void drawDsOpen(Canvas c, int h, float power, float ledOn) {
        float s = hs, x0 = hL, x1 = hL + hW, x = (x0 + x1) / 2f, yT = hT;
        float yLb = yT + 72f * s, yHb = yLb + 7f * s, yE = hT + hH;
        int body = style.consoleTop, deep = style.consoleBottom, win = 0xFF1B1D22;
        int dark = 0xFF4A4D55, recess = blend(body, 0xFF000000, 0.20f);
        // the lid
        rect.set(x0 + 1f * s, yT, x1 - 1f * s, yLb + 2f * s);
        pBody.reset();
        pBody.addRoundRect(rect, new float[]{9f * s, 9f * s, 9f * s, 9f * s, 2f * s, 2f * s, 2f * s, 2f * s}, Path.Direction.CW);
        handShadow(c, pBody);
        fillV(c, pBody, yT, yLb, blend(body, 0xFFFFFFFF, 0.12f), deep);
        rim(c, pBody);
        rect.set(x - 31f * s, yT + 9f * s, x + 31f * s, yT + 60f * s);
        paint.setColor(win);
        c.drawRoundRect(rect, 2f * s, 2f * s, paint);
        drawScreen(c, x - 26f * s, yT + 14f * s, x + 26f * s, yT + 53f * s, h, power, 0.5f * s, true);  // the logo on the top screen
        paint.setColor(0x66000000);   // speakers either side of the top screen
        for (int sd = -1; sd <= 1; sd += 2)
            for (int i = -1; i <= 1; i++)
                for (int j = -1; j <= 1; j++) c.drawCircle(x + sd * 50f * s + i * 3f * s, yT + 33f * s + j * 3f * s, 0.9f * s, paint);
        // the base
        rect.set(x0, yHb - 2f * s, x1, yE);
        pBody.reset();
        pBody.addRoundRect(rect, new float[]{2f * s, 2f * s, 2f * s, 2f * s, 9f * s, 9f * s, 9f * s, 9f * s}, Path.Direction.CW);
        handShadow(c, pBody);
        shadeHand(c, pBody, body, deep);
        // the hinge, with the L and R shoulders at its ends and the lights on its right
        for (int sd = -1; sd <= 1; sd += 2) {
            float ex = sd < 0 ? x0 : x1 - 24f * s;
            rect.set(ex, yLb - 1f * s, ex + 24f * s, yHb + 3f * s);
            sh(new LinearGradient(0, yLb, 0, yHb + 3f * s, blend(dark, 0xFFFFFFFF, 0.25f), dark, Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, 3f * s, 3f * s, paint);
        }
        rect.set(x - 52f * s, yLb, x + 52f * s, yHb);
        sh(new LinearGradient(0, yLb, 0, yHb, new int[]{deep, blend(body, 0xFFFFFFFF, 0.35f), deep}, null, Shader.TileMode.CLAMP));
        c.drawRoundRect(rect, 3.5f * s, 3.5f * s, paint);
        paint.setShader(null);
        drawLed(c, x + 38f * s, (yLb + yHb) / 2f, h, ledOn);
        paint.setColor(0xFF6A3030);
        c.drawCircle(x + 45f * s, (yLb + yHb) / 2f, 0.9f * s, paint);
        // the touch screen
        rect.set(x - 31f * s, yHb + 8f * s, x + 31f * s, yHb + 57f * s);
        paint.setColor(win);
        c.drawRoundRect(rect, 2f * s, 2f * s, paint);
        drawScreen(c, x - 26f * s, yHb + 12.5f * s, x + 26f * s, yHb + 51.5f * s, h, power, 0.5f * s, false);
        // power button, D-pad; X A B Y; start and select; the microphone
        roundKey(c, x0 + 12f * s, yHb + 10f * s, 2.2f * s, 0xFF8E929A, recess);
        drawDpad(c, x0 + 23f * s, yHb + 33f * s, 19f * s, dark, recess);
        float bx = x1 - 23f * s, by = yHb + 31f * s, d = 6.6f * s;
        roundKey(c, bx, by - d, 3.3f * s, 0xFF9A9EA6, recess);
        roundKey(c, bx + d, by, 3.3f * s, 0xFF9A9EA6, recess);
        roundKey(c, bx, by + d, 3.3f * s, 0xFF9A9EA6, recess);
        roundKey(c, bx - d, by, 3.3f * s, 0xFF9A9EA6, recess);
        roundKey(c, bx - 5f * s, yHb + 54f * s, 2f * s, 0xFF8E929A, recess);
        roundKey(c, bx + 5f * s, yHb + 54f * s, 2f * s, 0xFF8E929A, recess);
        paint.setColor(0x66000000);
        c.drawCircle(x, yHb + 63f * s, 0.9f * s, paint);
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
    // the power light, on the shell by the screen panel's top-left corner, above the D-pad (front view units)
    private static final float GBA_LED_X = 46f, GBA_LED_Y = 24f;
    // generated by gba_geom.py (units, left half; mirrored for the right). GBA_SEAM is the cap's inner
    // edge (on the shell), GBA_OUTER its outer edge (a little past the outline).
    private static final float[] GBA_HALF = {
            125.00f, 0.00f, 121.85f, 0.00f, 118.70f, 0.00f, 115.55f, 0.00f, 112.40f, 0.00f, 109.25f, 0.00f, 106.10f, 0.00f, 102.95f, 0.00f,
            99.80f, 0.00f, 96.65f, 0.00f, 93.50f, 0.00f, 90.35f, 0.00f, 87.20f, 0.00f, 84.04f, 0.00f, 80.89f, 0.00f, 77.74f, 0.00f,
            74.59f, 0.00f, 71.44f, 0.00f, 68.29f, 0.00f, 67.33f, 0.01f, 66.37f, 0.04f, 65.41f, 0.09f, 64.46f, 0.17f, 63.50f, 0.26f,
            62.55f, 0.38f, 61.60f, 0.51f, 60.65f, 0.67f, 59.71f, 0.85f, 58.77f, 1.04f, 57.83f, 1.26f, 56.90f, 1.50f, 53.81f, 2.33f,
            50.72f, 3.16f, 47.63f, 3.98f, 44.54f, 4.81f, 41.45f, 5.64f, 38.36f, 6.47f, 35.26f, 7.30f, 32.17f, 8.13f, 29.08f, 8.95f,
            25.99f, 9.78f, 22.90f, 10.61f, 19.81f, 11.44f, 16.71f, 12.27f, 13.62f, 13.10f, 12.73f, 13.39f, 11.87f, 13.78f, 11.07f, 14.26f,
            10.31f, 14.83f, 9.63f, 15.47f, 9.02f, 16.19f, 8.50f, 16.97f, 8.06f, 17.80f, 7.71f, 18.67f, 7.47f, 19.58f, 7.32f, 20.51f,
            7.21f, 21.57f, 7.10f, 22.66f, 6.99f, 23.77f, 6.86f, 24.91f, 6.74f, 26.07f, 6.61f, 27.26f, 6.48f, 28.46f, 6.34f, 29.69f,
            6.20f, 30.94f, 6.05f, 32.21f, 5.91f, 33.50f, 5.76f, 34.80f, 5.61f, 36.12f, 5.45f, 37.46f, 5.30f, 38.81f, 5.14f, 40.17f,
            4.98f, 41.54f, 4.82f, 42.93f, 4.66f, 44.32f, 4.49f, 45.73f, 4.33f, 47.14f, 4.17f, 48.56f, 4.00f, 49.99f, 3.84f, 51.42f,
            3.68f, 52.86f, 3.52f, 54.30f, 3.35f, 55.74f, 3.19f, 57.18f, 3.03f, 58.62f, 2.88f, 60.06f, 2.72f, 61.50f, 2.57f, 62.94f,
            2.41f, 64.37f, 2.27f, 65.80f, 2.12f, 67.22f, 1.97f, 68.63f, 1.83f, 70.04f, 1.70f, 71.44f, 1.56f, 72.82f, 1.43f, 74.20f,
            1.31f, 75.56f, 1.19f, 76.92f, 1.07f, 78.25f, 0.96f, 79.57f, 0.85f, 80.88f, 0.75f, 82.17f, 0.65f, 83.44f, 0.56f, 84.69f,
            0.48f, 85.92f, 0.40f, 87.13f, 0.32f, 88.32f, 0.26f, 89.49f, 0.20f, 90.63f, 0.15f, 91.74f, 0.10f, 92.83f, 0.07f, 93.89f,
            0.04f, 94.93f, 0.02f, 95.93f, 0.00f, 96.91f, 0.00f, 97.85f, 0.02f, 98.50f, 0.06f, 99.14f, 0.14f, 99.76f, 0.25f, 100.38f,
            0.40f, 100.98f, 0.57f, 101.58f, 0.76f, 102.16f, 0.99f, 102.74f, 1.25f, 103.30f, 1.53f, 103.86f, 1.84f, 104.40f, 2.17f, 104.94f,
            2.53f, 105.47f, 2.91f, 105.99f, 3.32f, 106.51f, 3.75f, 107.01f, 4.21f, 107.51f, 4.68f, 108.00f, 5.18f, 108.49f, 5.70f, 108.96f,
            6.23f, 109.43f, 6.79f, 109.90f, 7.36f, 110.35f, 7.96f, 110.80f, 8.57f, 111.25f, 9.20f, 111.69f, 9.84f, 112.12f, 10.50f, 112.55f,
            11.18f, 112.98f, 11.87f, 113.40f, 12.57f, 113.81f, 13.28f, 114.23f, 14.01f, 114.63f, 14.75f, 115.04f, 15.51f, 115.44f, 16.27f, 115.84f,
            17.04f, 116.23f, 17.82f, 116.62f, 18.61f, 117.01f, 19.41f, 117.40f, 20.22f, 117.79f, 21.03f, 118.17f, 21.85f, 118.55f, 22.67f, 118.93f,
            23.50f, 119.31f, 24.33f, 119.69f, 25.17f, 120.07f, 26.01f, 120.44f, 26.85f, 120.82f, 27.69f, 121.20f, 28.54f, 121.58f, 29.38f, 121.95f,
            30.23f, 122.33f, 31.07f, 122.71f, 31.92f, 123.09f, 32.76f, 123.48f, 33.60f, 123.86f, 34.43f, 124.25f, 35.26f, 124.64f, 36.09f, 125.03f,
            36.88f, 125.39f, 37.68f, 125.75f, 38.48f, 126.10f, 39.29f, 126.46f, 40.10f, 126.80f, 40.91f, 127.14f, 41.73f, 127.48f, 42.55f, 127.82f,
            43.37f, 128.15f, 44.20f, 128.47f, 45.03f, 128.79f, 45.87f, 129.11f, 46.70f, 129.42f, 47.55f, 129.73f, 48.39f, 130.04f, 49.25f, 130.34f,
            50.10f, 130.63f, 50.96f, 130.92f, 51.82f, 131.21f, 52.69f, 131.50f, 53.56f, 131.78f, 54.43f, 132.05f, 55.31f, 132.32f, 56.19f, 132.59f,
            57.08f, 132.85f, 57.97f, 133.11f, 58.87f, 133.36f, 59.77f, 133.62f, 60.67f, 133.86f, 61.58f, 134.10f, 62.49f, 134.34f, 63.41f, 134.58f,
            64.33f, 134.80f, 65.26f, 135.03f, 66.19f, 135.25f, 67.12f, 135.47f, 68.06f, 135.68f, 69.00f, 135.89f, 69.95f, 136.10f, 70.91f, 136.30f,
            71.86f, 136.49f, 72.82f, 136.69f, 73.79f, 136.88f, 74.76f, 137.06f, 75.74f, 137.24f, 76.72f, 137.42f, 77.71f, 137.59f, 78.70f, 137.76f,
            79.69f, 137.92f, 80.69f, 138.08f, 81.70f, 138.24f, 82.71f, 138.39f, 83.72f, 138.54f, 84.74f, 138.68f, 85.77f, 138.82f, 86.80f, 138.96f,
            87.83f, 139.09f, 88.87f, 139.22f, 89.92f, 139.34f, 90.97f, 139.46f, 92.02f, 139.58f, 93.08f, 139.69f, 94.15f, 139.80f, 95.22f, 139.90f,
            96.29f, 140.01f, 97.38f, 140.10f, 98.46f, 140.19f, 99.56f, 140.28f, 100.65f, 140.37f, 101.76f, 140.45f, 102.87f, 140.52f, 103.98f, 140.59f,
            105.10f, 140.66f, 106.22f, 140.73f, 107.35f, 140.79f, 108.49f, 140.84f, 109.63f, 140.90f, 110.78f, 140.95f, 111.93f, 140.99f, 113.09f, 141.03f,
            114.26f, 141.07f, 115.43f, 141.10f, 116.60f, 141.13f, 117.78f, 141.16f, 118.97f, 141.18f, 120.17f, 141.19f, 121.37f, 141.21f, 122.57f, 141.22f,
            123.78f, 141.22f, 125.00f, 141.23f
    };

    private static final float[] GBA_SEAM = {
            54.22f, 3.85f, 51.31f, 5.34f, 48.39f, 6.83f, 45.44f, 8.19f, 42.35f, 9.02f, 39.26f, 9.85f, 36.17f, 10.68f, 33.08f, 11.51f,
            29.99f, 12.34f, 26.90f, 13.16f, 23.80f, 13.99f, 20.71f, 14.82f, 17.62f, 15.65f, 14.57f, 16.47f, 14.00f, 16.65f, 13.49f, 16.88f,
            13.02f, 17.16f, 12.57f, 17.50f, 12.17f, 17.88f, 11.81f, 18.30f, 11.50f, 18.76f, 11.24f, 19.26f, 11.04f, 19.77f, 10.89f, 20.31f,
            10.71f, 20.94f, 10.20f, 21.88f, 9.67f, 22.92f, 9.14f, 24.00f, 8.60f, 25.09f
    };

    private static final float[] GBA_OUTER = {
            53.46f, 1.02f, 50.22f, 1.28f, 46.98f, 1.54f, 43.76f, 1.91f, 40.67f, 2.74f, 37.58f, 3.57f, 34.49f, 4.40f, 31.40f, 5.23f,
            28.30f, 6.06f, 25.21f, 6.89f, 22.12f, 7.71f, 19.03f, 8.54f, 15.94f, 9.37f, 12.81f, 10.21f, 11.64f, 10.59f, 10.48f, 11.12f,
            9.39f, 11.77f, 8.38f, 12.53f, 7.45f, 13.41f, 6.63f, 14.37f, 5.92f, 15.43f, 5.33f, 16.55f, 4.86f, 17.73f, 4.53f, 18.96f,
            4.42f, 20.14f, 4.66f, 21.31f, 4.90f, 22.43f, 5.14f, 23.57f, 5.37f, 24.75f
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

        // screen panel: large, rounded and dark, about half the width, a little above centre. The screen sits near
        // its top; the blank strip under it (where the logo goes) is twice as deep as the sides
        float px0 = cx - 62.5f * u, px1 = cx + 62.5f * u, py0 = y0 + 15f * u, py1 = y0 + 112.7f * u, pr = 10f * u;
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
        rect.set(cx - 55.5f * u, y0 + 20.5f * u, cx + 55.5f * u, y0 + 96.2f * u); // thin printed frame round the screen
        stroke.setColor(0x1AFFFFFF);
        stroke.setStrokeWidth(0.5f * u);
        c.drawRoundRect(rect, 2f * u, 2f * u, stroke);

        // the power light's hole in the shell, up by the panel's top-left corner, above the D-pad
        float lx = x0 + GBA_LED_X * u, ly = y0 + GBA_LED_Y * u;
        paint.setColor(blend(ctop, 0xFF000000, 0.35f));
        c.drawCircle(lx, ly, 2.6f * u, paint);
        paint.setColor(0x33FFFFFF);
        c.drawCircle(lx, ly + 0.4f * u, 2.6f * u, paint);
        paint.setColor(blend(ctop, 0xFF000000, 0.35f));
        c.drawCircle(lx, ly, 2.4f * u, paint);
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
        float sx0 = cx - 53f * u, sx1 = cx + 53f * u, sy0 = y0 + 23f * u, sy1 = y0 + 93.7f * u; // the real 61.2 x 40.8 mm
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
            paint.setShader(null);
            drawScreenLogo(c, sx0, sy0, sx1, sy1, power);
            rect.set(sx0, sy0, sx1, sy1);
        }
        sh(new LinearGradient(0, sy0, 0, sy0 + 5f * u, 0x59000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(rect, paint);
        sh(new LinearGradient(sx0, sy0, sx0 + 60f * u, sy0 + 60f * u,
                new int[]{0x14FFFFFF, 0x14FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.5f, 0.52f}, Shader.TileMode.CLAMP));
        c.drawRect(rect, paint);
        paint.setShader(null);
    }

    /** The GBA cart's back (seen when it has flipped, front view): flat, with one screw at the bottom middle. */
    private void drawGbaCartBack(Canvas c, RectF r, float w, float h) {
        gbaScrew(c, r.centerX(), r.top + h * 0.80f, w * 0.014f);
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

    private void drawScreen(Canvas c, float x0, float y0, float x1, float y1, int h, float power, float r, boolean withLogo) {
        rect.set(x0, y0, x1, y1);
        paint.setColor(blend(style.screenOff, style.screenOn, power));
        c.drawRoundRect(rect, r, r, paint);
        if (withLogo) {
            drawScreenLogo(c, x0, y0, x1, y1, power);
            rect.set(x0, y0, x1, y1);
        }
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
        drawLedR(c, lx, ly, h * 0.012f, ledOn);
    }

    /** A power light of radius `lr`, glowing by `ledOn`. */
    private void drawLedR(Canvas c, float lx, float ly, float lr, float ledOn) {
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
        if (style.model == ShimLogic.Style.ARCADE) { drawCoin(c, r); return; }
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
        if (logoArt != null) {
            // the game's logo on a dark printed ground, fitted whole (logos are made to sit on dark)
            c.save();
            path.reset();
            path.addRoundRect(focus, new float[]{lr, lr, lr, lr, focusBottomR, focusBottomR, focusBottomR, focusBottomR}, Path.Direction.CW);
            c.clipPath(path);
            sh(new LinearGradient(0, focus.top, 0, focus.bottom, 0xFF262832, 0xFF111217, Shader.TileMode.CLAMP));
            c.drawRect(focus, paint);
            sh(new RadialGradient(focus.centerX(), focus.centerY(), Math.max(focus.width(), focus.height()) * 0.6f,
                    0x1FFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRect(focus, paint);
            paint.setShader(null);
            float scale = Math.min(focus.width() * 0.86f / logoArt.getWidth(), focus.height() * 0.74f / logoArt.getHeight());
            float lw = logoArt.getWidth() * scale, lh = logoArt.getHeight() * scale;
            logoDst.set(focus.centerX() - lw / 2f, focus.centerY() - lh / 2f, focus.centerX() + lw / 2f, focus.centerY() + lh / 2f);
            src.set(0, 0, logoArt.getWidth(), logoArt.getHeight());
            c.drawBitmap(logoArt, src, logoDst, bitmapPaint);
            c.restore();
        } else if (art != null) {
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

    /** The cabinet's media: a brass token with a milled edge and a star struck into it. */
    private void drawCoin(Canvas c, RectF r) {
        float x = r.centerX(), y = r.centerY(), rad = Math.min(r.width(), r.height()) / 2f;
        paint.setColor(0x59000000);
        c.drawCircle(x + rad * 0.07f, y + rad * 0.09f, rad, paint);
        paint.setColor(0xFF6E5512);
        c.drawCircle(x, y, rad, paint);
        sh(new RadialGradient(x - rad * 0.35f, y - rad * 0.4f, rad * 1.6f, 0xFFF6DC84, 0xFF9E7A26, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, rad * 0.92f, paint);
        paint.setShader(null);
        stroke.setColor(0x3D3A2A05);                      // the milled edge
        stroke.setStrokeWidth(Math.max(1f, rad * 0.07f));
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI / 12.0;
            float co = (float) Math.cos(a), si = (float) Math.sin(a);
            c.drawLine(x + co * rad * 0.93f, y + si * rad * 0.93f, x + co * rad * 0.78f, y + si * rad * 0.78f, stroke);
        }
        paint.setColor(0x2E3A2A05);
        c.drawCircle(x, y, rad * 0.62f, paint);
        pPart.reset();                                     // a five-pointed star in the middle
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5.0;
            float rr = rad * ((i % 2 == 0) ? 0.50f : 0.21f);
            float px = x + (float) Math.cos(a) * rr, py = y + (float) Math.sin(a) * rr;
            if (i == 0) pPart.moveTo(px, py); else pPart.lineTo(px, py);
        }
        pPart.close();
        paint.setColor(0x66FFF0BC);
        c.drawPath(pPart, paint);
        paint.setColor(0x33FFFFFF);                        // a glint across the top left
        c.drawCircle(x - rad * 0.34f, y - rad * 0.36f, rad * 0.20f, paint);
    }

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

    /**
     * The game's logo on a handheld's screen once it's on: fitted in the middle, fading in as the screen warms
     * up, over a faint dark backing so a light logo still reads on a lit screen.
     */
    private void drawScreenLogo(Canvas c, float x0, float y0, float x1, float y1, float power) {
        Bitmap b = logoArt;
        if (b == null || power <= 0.2f) return;
        if (style.model == ShimLogic.Style.GB) b = greenLogo(b);   // the original can only show four greens
        float a = clamp01((power - 0.2f) / 0.8f);
        float scale = Math.min((x1 - x0) * 0.80f / b.getWidth(), (y1 - y0) * 0.66f / b.getHeight());
        float lw = b.getWidth() * scale, lh = b.getHeight() * scale, cxl = (x0 + x1) / 2f, cyl = (y0 + y1) / 2f;
        c.save();
        c.clipRect(x0, y0, x1, y1);
        sh(new RadialGradient(cxl, cyl, Math.max(lw, lh) * 0.65f, Color.argb((int) (60 * a), 0, 0, 0), 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(x0, y0, x1, y1, paint);
        paint.setShader(null);
        logoDst.set(cxl - lw / 2f, cyl - lh / 2f, cxl + lw / 2f, cyl + lh / 2f);
        src.set(0, 0, b.getWidth(), b.getHeight());
        bitmapPaint.setAlpha((int) (255 * a));
        c.drawBitmap(b, src, logoDst, bitmapPaint);
        bitmapPaint.setAlpha(255);
        c.restore();
    }

    /**
     * The logo in the original Game Boy's four shades of green. Like its games, the bright parts of the logo
     * (usually the lettering) come out darkest on the light screen, and dark outlines turn into a light edge;
     * transparency is kept. Made once per logo.
     */
    private Bitmap greenLogo(Bitmap b) {
        if (greenFrom == b && greenLogo != null) return greenLogo;
        int w = b.getWidth(), h = b.getHeight();
        if (w <= 0 || h <= 0) return b;
        try {
            int[] px = new int[w * h];
            b.getPixels(px, 0, w, 0, 0, w, h);
            int[] shades = {0x1F2A12, 0x3E4A26, 0x66733C, 0xB4C07A};
            for (int i = 0; i < px.length; i++) {
                int p = px[i], a = p >>> 24;
                if (a == 0) continue;
                int lum = (((p >> 16) & 0xFF) * 299 + ((p >> 8) & 0xFF) * 587 + (p & 0xFF) * 114) / 1000;
                px[i] = (a << 24) | shades[Math.min(3, (255 - lum) / 64)];
            }
            greenLogo = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
        } catch (RuntimeException | OutOfMemoryError e) {
            greenLogo = b;
        }
        greenFrom = b;
        return greenLogo;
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
