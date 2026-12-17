package android.graphics;
import java.awt.geom.*;
public class Path {
    public enum Direction { CW, CCW }
    public enum Op { DIFFERENCE, INTERSECT, UNION, XOR, REVERSE_DIFFERENCE }
    Path2D.Float p = new Path2D.Float(Path2D.WIND_NON_ZERO);
    public java.awt.Shape shape() { return p; }
    public void reset() { p = new Path2D.Float(Path2D.WIND_NON_ZERO); }
    private void start() { if (p.getCurrentPoint() == null) p.moveTo(0, 0); }
    public void moveTo(float x, float y) { p.moveTo(x, y); }
    public void lineTo(float x, float y) { start(); p.lineTo(x, y); }
    public void quadTo(float a, float b, float c, float d) { start(); p.quadTo(a, b, c, d); }
    public void cubicTo(float a, float b, float c, float d, float e, float f) { start(); p.curveTo(a, b, c, d, e, f); }
    public void close() { if (p.getCurrentPoint() != null) p.closePath(); }
    public void arcTo(RectF o, float start, float sweep, boolean forceMoveTo) {
        Arc2D a = new Arc2D.Float(o.left, o.top, o.width(), o.height(), -start, -sweep, Arc2D.OPEN);
        p.append(a, !forceMoveTo && p.getCurrentPoint() != null);
    }
    public void addRect(float l, float t, float r, float b, Direction d) { p.append(new Rectangle2D.Float(l, t, r - l, b - t), false); }
    public void addCircle(float x, float y, float r, Direction d) { p.append(new Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r), false); }
    public void addOval(RectF o, Direction d) { p.append(new Ellipse2D.Float(o.left, o.top, o.width(), o.height()), false); }
    public void addRoundRect(RectF r, float rx, float ry, Direction d) {
        p.append(new RoundRectangle2D.Float(r.left, r.top, r.width(), r.height(), 2 * rx, 2 * ry), false);
    }
    /** radii: top-left x,y, top-right x,y, bottom-right x,y, bottom-left x,y. */
    public void addRoundRect(RectF r, float[] k, Direction d) {
        float K = 0.5523f;
        Path2D.Float q = new Path2D.Float();
        q.moveTo(r.left + k[0], r.top);
        q.lineTo(r.right - k[2], r.top);
        q.curveTo(r.right - k[2] + k[2] * K, r.top, r.right, r.top + k[3] - k[3] * K, r.right, r.top + k[3]);
        q.lineTo(r.right, r.bottom - k[5]);
        q.curveTo(r.right, r.bottom - k[5] + k[5] * K, r.right - k[4] + k[4] * K, r.bottom, r.right - k[4], r.bottom);
        q.lineTo(r.left + k[6], r.bottom);
        q.curveTo(r.left + k[6] - k[6] * K, r.bottom, r.left, r.bottom - k[7] + k[7] * K, r.left, r.bottom - k[7]);
        q.lineTo(r.left, r.top + k[1]);
        q.curveTo(r.left, r.top + k[1] - k[1] * K, r.left + k[0] - k[0] * K, r.top, r.left + k[0], r.top);
        q.closePath();
        p.append(q, false);
    }
    public boolean op(Path other, Op op) {
        Area a = new Area(p), b = new Area(other.p);
        switch (op) {
            case INTERSECT: a.intersect(b); break;
            case UNION: a.add(b); break;
            case DIFFERENCE: a.subtract(b); break;
            case XOR: a.exclusiveOr(b); break;
            case REVERSE_DIFFERENCE: b.subtract(a); a = b; break;
        }
        p = new Path2D.Float(a);
        return true;
    }
}
