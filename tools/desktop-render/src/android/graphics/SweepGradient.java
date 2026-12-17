package android.graphics;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
/** A conic gradient (Java2D has none): colours swept clockwise from 3 o'clock round (cx, cy). */
public class SweepGradient extends Shader {
    final float cx, cy; final int[] colors; final float[] pos;
    public SweepGradient(float cx, float cy, int[] colors, float[] pos) { this.cx = cx; this.cy = cy; this.colors = colors; this.pos = pos; }
    public java.awt.Paint toAwt() {
        final float[] f = stops(colors.length, pos);
        return new java.awt.Paint() {
            public int getTransparency() { return TRANSLUCENT; }
            public PaintContext createContext(ColorModel cm, Rectangle db, Rectangle2D ub, AffineTransform xf, RenderingHints h) {
                final AffineTransform inv; try { inv = xf.createInverse(); } catch (Exception e) { throw new RuntimeException(e); }
                return new PaintContext() {
                    public void dispose() {}
                    public ColorModel getColorModel() { return ColorModel.getRGBdefault(); }
                    public Raster getRaster(int x, int y, int w, int hh) {
                        WritableRaster r = getColorModel().createCompatibleWritableRaster(w, hh);
                        int[] px = new int[w * hh]; Point2D.Float p = new Point2D.Float();
                        for (int j = 0; j < hh; j++) for (int i = 0; i < w; i++) {
                            p.setLocation(x + i + .5f, y + j + .5f); inv.transform(p, p);
                            double a = Math.atan2(p.y - cy, p.x - cx); if (a < 0) a += 2 * Math.PI;
                            float t = (float) (a / (2 * Math.PI));
                            int k = 0; while (k < f.length - 2 && t > f[k + 1]) k++;
                            float u = Math.max(0, Math.min(1, (t - f[k]) / Math.max(1e-6f, f[k + 1] - f[k])));
                            int c0 = colors[k], c1 = colors[k + 1], o = 0;
                            for (int s = 0; s < 32; s += 8) o |= ((int) (((c0 >>> s) & 255) * (1 - u) + ((c1 >>> s) & 255) * u) & 255) << s;
                            px[j * w + i] = o;
                        }
                        r.setDataElements(0, 0, w, hh, px); return r;
                    }
                };
            }
        };
    }
}
