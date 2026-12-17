package android.graphics;
public class BitmapShader extends Shader {
    final Bitmap b;
    public BitmapShader(Bitmap b, TileMode x, TileMode y) { this.b = b; }
    public java.awt.Paint toAwt() { return new java.awt.TexturePaint(b.img, new java.awt.geom.Rectangle2D.Float(0, 0, b.getWidth(), b.getHeight())); }
}
