package android.graphics;
import java.awt.geom.Point2D;
public class RadialGradient extends Shader {
    final float cx, cy, r; final int[] colors; final float[] pos; final TileMode mode;
    public RadialGradient(float cx, float cy, float r, int c0, int c1, TileMode m) { this(cx, cy, r, new int[]{c0, c1}, null, m); }
    public RadialGradient(float cx, float cy, float r, int[] colors, float[] pos, TileMode m) {
        this.cx = cx; this.cy = cy; this.r = r; this.colors = colors; this.pos = pos; this.mode = m;
    }
    public java.awt.Paint toAwt() {
        java.awt.Color[] cs = new java.awt.Color[colors.length];
        for (int i = 0; i < cs.length; i++) cs[i] = c(colors[i]);
        return new java.awt.RadialGradientPaint(new Point2D.Float(cx, cy), Math.max(1e-3f, r), stops(cs.length, pos), cs, cycle(mode));
    }
}
