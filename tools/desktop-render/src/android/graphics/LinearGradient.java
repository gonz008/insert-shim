package android.graphics;
import java.awt.geom.Point2D;
public class LinearGradient extends Shader {
    final float x0, y0, x1, y1; final int[] colors; final float[] pos; final TileMode mode;
    public LinearGradient(float x0, float y0, float x1, float y1, int c0, int c1, TileMode m) { this(x0, y0, x1, y1, new int[]{c0, c1}, null, m); }
    public LinearGradient(float x0, float y0, float x1, float y1, int[] colors, float[] pos, TileMode m) {
        this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1; this.colors = colors; this.pos = pos; this.mode = m;
    }
    public java.awt.Paint toAwt() {
        float ex = x1, ey = y1;
        if (Math.abs(ex - x0) < 1e-4 && Math.abs(ey - y0) < 1e-4) ey += 1e-3f;
        java.awt.Color[] cs = new java.awt.Color[colors.length];
        for (int i = 0; i < cs.length; i++) cs[i] = c(colors[i]);
        return new java.awt.LinearGradientPaint(new Point2D.Float(x0, y0), new Point2D.Float(ex, ey), stops(cs.length, pos), cs, cycle(mode));
    }
}
