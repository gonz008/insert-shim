package android.graphics;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
/**
 * Desktop stand-in for android.graphics.Canvas on Java2D. Matches Android where it matters here:
 * anti-aliased shapes, the paint's alpha modulating its shader, and anti-aliased clipPath (done with a layer
 * that is masked when the save level ends).
 */
public class Canvas {
    private static final class State {
        AffineTransform xf; Shape clip; Graphics2D parent; BufferedImage layer; Shape mask;
    }
    private final BufferedImage target;
    private Graphics2D g;
    private final ArrayDeque<State> stack = new ArrayDeque<>();

    public Canvas(Bitmap b) { this(b.img); }
    public Canvas(BufferedImage img) { target = img; g = setup(img.createGraphics()); }

    private static Graphics2D setup(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        return g;
    }

    public int save() {
        State s = new State(); s.xf = g.getTransform(); s.clip = g.getClip(); stack.push(s); return stack.size();
    }
    public void restore() {
        State s = stack.pop();
        if (s.layer != null) {
            // mask the layer with the anti-aliased clip shape, then lay it on the parent
            BufferedImage m = new BufferedImage(s.layer.getWidth(), s.layer.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D mg = setup(m.createGraphics()); mg.setColor(java.awt.Color.WHITE); mg.fill(s.mask); mg.dispose();
            Graphics2D lg = s.layer.createGraphics(); lg.setComposite(AlphaComposite.DstIn); lg.drawImage(m, 0, 0, null); lg.dispose();
            g.dispose();
            g = s.parent;
            g.setTransform(new AffineTransform()); g.setClip(null);
            g.drawImage(s.layer, 0, 0, null);
        }
        g.setTransform(s.xf); g.setClip(s.clip);
    }
    public void translate(float dx, float dy) { g.translate(dx, dy); }
    public void scale(float sx, float sy) { g.scale(sx, sy); }
    public void rotate(float deg) { g.rotate(Math.toRadians(deg)); }
    public void rotate(float deg, float px, float py) { g.rotate(Math.toRadians(deg), px, py); }
    public boolean clipRect(float l, float t, float r, float b) { g.clip(new Rectangle2D.Float(l, t, r - l, b - t)); return true; }
    public boolean clipRect(RectF r) { return clipRect(r.left, r.top, r.right, r.bottom); }
    public boolean clipPath(Path path) {
        State s = stack.peek();
        Shape dev = g.getTransform().createTransformedShape(path.shape());
        if (s == null) { g.clip(path.shape()); return true; }
        if (s.layer != null) {                    // a second clip in the same save level: narrow the mask
            Area a = new Area(s.mask); a.intersect(new Area(dev)); s.mask = a; return true;
        }
        s.parent = g; s.mask = dev;
        s.layer = new BufferedImage(target.getWidth(), target.getHeight(), BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D lg = setup(s.layer.createGraphics());
        lg.setTransform(g.getTransform()); lg.setClip(g.getClip());
        g = lg;
        return true;
    }

    private void paint(Shape sh, Paint p, boolean stroke) {
        Composite old = g.getComposite();
        if (p.shader != null) {
            g.setPaint(p.shader.toAwt());
            int a = p.color >>> 24;                // Android: the paint's alpha modulates its shader
            if (a < 255) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a / 255f));
        } else {
            g.setColor(new java.awt.Color(p.color, true));
        }
        if (stroke) {
            g.setStroke(new BasicStroke(p.strokeWidth, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 4f));
            g.draw(sh);
        } else {
            g.fill(sh);
        }
        g.setComposite(old);
    }
    private void shape(Shape sh, Paint p) {
        if (p.style == Paint.Style.FILL || p.style == Paint.Style.FILL_AND_STROKE) paint(sh, p, false);
        if (p.style == Paint.Style.STROKE || p.style == Paint.Style.FILL_AND_STROKE) paint(sh, p, true);
    }
    public void drawRect(float l, float t, float r, float b, Paint p) { shape(new Rectangle2D.Float(l, t, r - l, b - t), p); }
    public void drawRect(RectF r, Paint p) { drawRect(r.left, r.top, r.right, r.bottom, p); }
    public void drawRoundRect(RectF r, float rx, float ry, Paint p) { shape(new RoundRectangle2D.Float(r.left, r.top, r.width(), r.height(), 2 * rx, 2 * ry), p); }
    public void drawCircle(float x, float y, float r, Paint p) { shape(new Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r), p); }
    public void drawOval(RectF r, Paint p) { shape(new Ellipse2D.Float(r.left, r.top, r.width(), r.height()), p); }
    public void drawPath(Path path, Paint p) { shape(path.shape(), p); }
    public void drawLine(float x0, float y0, float x1, float y1, Paint p) { paint(new Line2D.Float(x0, y0, x1, y1), p, true); }
    public void drawArc(RectF o, float start, float sweep, boolean useCenter, Paint p) {
        shape(new Arc2D.Float(o.left, o.top, o.width(), o.height(), -start, -sweep, useCenter ? Arc2D.PIE : Arc2D.OPEN), p);
    }
    public void drawBitmap(Bitmap b, float left, float top, Paint p) {
        g.drawImage(b.img, AffineTransform.getTranslateInstance(left, top), null);
    }
    public void drawBitmap(Bitmap b, Rect src, RectF dst, Paint p) {
        BufferedImage sub = b.img.getSubimage(Math.max(0, src.left), Math.max(0, src.top),
                Math.max(1, Math.min(b.getWidth(), src.right) - Math.max(0, src.left)), Math.max(1, Math.min(b.getHeight(), src.bottom) - Math.max(0, src.top)));
        AffineTransform t = AffineTransform.getTranslateInstance(dst.left, dst.top);
        t.scale(dst.width() / sub.getWidth(), dst.height() / sub.getHeight());
        g.drawImage(sub, t, null);
    }
    /** For StaticLayout: one line of text centred on x, baseline at y. */
    public void drawTextCentred(String s, float x, float baseline, android.text.TextPaint p) {
        Font f = p.awtFont(); g.setFont(f); g.setColor(new java.awt.Color(p.getColor(), true));
        float w = (float) f.getStringBounds(s, g.getFontRenderContext()).getWidth();
        g.drawString(s, x - w / 2f, baseline);
    }
    public static FontMetrics metrics(Font f) {
        Graphics2D sg = setup(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics());
        return sg.getFontMetrics(f);
    }
}
