package android.graphics;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Desktop stand-in: decodes PNG/JPEG with ImageIO, honouring bounds-only and sample size like Android. */
public class BitmapFactory {
    public static class Options {
        public boolean inJustDecodeBounds;
        public int inSampleSize = 1;
        public int outWidth = -1, outHeight = -1;
    }

    public static Bitmap decodeFile(String path) { return decodeFile(path, null); }

    public static Bitmap decodeFile(String path, Options o) {
        try {
            BufferedImage img = ImageIO.read(new File(path));
            if (img == null) return null;
            if (o != null) { o.outWidth = img.getWidth(); o.outHeight = img.getHeight(); }
            if (o != null && o.inJustDecodeBounds) return null;
            int s = o == null ? 1 : Math.max(1, o.inSampleSize);
            int w = Math.max(1, img.getWidth() / s), h = Math.max(1, img.getHeight() / s);
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = out.createGraphics();
            g.drawImage(img, 0, 0, w, h, null);
            g.dispose();
            return new Bitmap(out);
        } catch (Exception e) {
            return null;
        }
    }
}
