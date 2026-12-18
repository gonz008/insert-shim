package android.graphics;
import java.awt.image.BufferedImage;
public class Bitmap {
    public enum Config { ARGB_8888 }
    public final BufferedImage img;
    public Bitmap(BufferedImage img) { this.img = img; }
    public static Bitmap createBitmap(int w, int h, Config c) { return new Bitmap(new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)); }
    public static Bitmap createBitmap(int[] px, int w, int h, Config c) {
        BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB); i.setRGB(0, 0, w, h, px, 0, w);
        return new Bitmap(i);
    }
    public void getPixels(int[] px, int off, int stride, int x, int y, int w, int h) { img.getRGB(x, y, w, h, px, off, stride); }
    public final int getWidth() { return img.getWidth(); }
    public final int getHeight() { return img.getHeight(); }
    public void recycle() {}
    public boolean isRecycled() { return false; }
}
