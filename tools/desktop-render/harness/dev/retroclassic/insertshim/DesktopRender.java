package dev.retroclassic.insertshim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Runs the app's real InsertView on the desktop (Java2D stand-ins for android.graphics).
 *   single <platform> <w> <h> <outPrefix> <t1,t2,...>   one view, frames at the given times (ms)
 *   grid <outDir> <cellW> <cellH> <cols> <rows> <fps> <ms>   every system at once, one PNG per frame
 */
public final class DesktopRender {
    static final String[] SYSTEMS = {"nes", "snes", "n64", "genesis", "sms", "neogeo", "pico8",
            "gb", "gbc", "gba", "gg", "nds", "psx", "dreamcast"};
    static final String[] NAMES = {"NES", "SNES", "N64", "Genesis", "Master System", "Neo Geo", "PICO-8",
            "Game Boy", "Game Boy Color", "Game Boy Advance", "Game Gear", "DS", "PlayStation", "Dreamcast"};

    static Bitmap art() {
        BufferedImage a = new BufferedImage(900, 300, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = a.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(38, 64, 153), 0, 300, new Color(230, 128, 77)));
        g.fillRect(0, 0, 900, 300);
        g.setColor(new Color(255, 242, 204, 230)); g.fill(new Ellipse2D.Float(655, 45, 90, 90));
        g.setColor(new Color(40, 30, 60)); g.fill(new Polygon(new int[]{0, 180, 330, 470, 640, 900, 900, 0}, new int[]{260, 170, 230, 150, 240, 190, 300, 300}, 8));
        g.dispose();
        return new Bitmap(a);
    }
    static Bitmap logo() {
        BufferedImage a = new BufferedImage(600, 180, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = a.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        Font f = new Font(Font.SANS_SERIF, Font.BOLD | Font.ITALIC, 140);
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics();
        int x = (600 - fm.stringWidth("QUEST")) / 2, y = 90 + fm.getAscent() / 2 - 12;
        g.setColor(new Color(60, 30, 10)); g.drawString("QUEST", x + 6, y + 6);
        g.setColor(new Color(255, 217, 64)); g.drawString("QUEST", x, y);
        g.dispose();
        return new Bitmap(a);
    }

    static InsertView view(String platform, int w, int h) {
        InsertView v = new InsertView(new android.content.Context(), ShimLogic.styleFor(platform), "Quest", art(), logo(),
                new InsertView.Listener() {
                    public void onLand() {}
                    public void onInsert() {}
                    public void onFinished() {}
                });
        v.setScreenLogo(logo());        // a handheld's screen shows the logo once the cart is in
        v.setHoldAfterInsert(true);     // as the watcher's overlay uses it
        v.layoutForDesktop(w, h);
        SystemClock.now = 0;
        v.begin();
        return v;
    }

    static BufferedImage frame(InsertView v, int w, int h, long t) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        SystemClock.now = t;
        v.drawForDesktop(new Canvas(img));
        return img;
    }

    public static void main(String[] a) throws Exception {
        if (a[0].equals("single")) {
            String p = a[1]; int w = Integer.parseInt(a[2]), h = Integer.parseInt(a[3]);
            InsertView v = view(p, w, h);
            for (String s : a[5].split(",")) {
                long t = Long.parseLong(s);
                ImageIO.write(frame(v, w, h, t), "png", new File(a[4] + "_" + t + ".png"));
            }
            return;
        }
        if (a[0].equals("grid")) {
            File dir = new File(a[1]); dir.mkdirs();
            int cw = Integer.parseInt(a[2]), ch = Integer.parseInt(a[3]), cols = Integer.parseInt(a[4]), rows = Integer.parseInt(a[5]);
            int fps = Integer.parseInt(a[6]); long ms = Long.parseLong(a[7]);
            int gap = 4, W = cols * cw + (cols + 1) * gap, H = rows * ch + (rows + 1) * gap;
            InsertView[] vs = new InsertView[SYSTEMS.length];
            for (int i = 0; i < vs.length; i++) vs[i] = view(SYSTEMS[i], cw, ch);
            int n = (int) (ms * fps / 1000);
            for (int f = 0; f <= n; f++) {
                long t = f * 1000L / fps;
                BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = out.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(8, 8, 11)); g.fillRect(0, 0, W, H);
                for (int i = 0; i < cols * rows; i++) {
                    int x = gap + (i % cols) * (cw + gap), y = gap + (i / cols) * (ch + gap);
                    if (i >= vs.length) {               // the spare cell: a caption
                        g.setColor(new Color(22, 22, 30)); g.fillRect(x, y, cw, ch);
                        g.setColor(new Color(220, 220, 235));
                        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, ch / 9));
                        FontMetrics fm = g.getFontMetrics();
                        String[] lines = {"Insert Shim", "every system", "drawn by the app's code"};
                        for (int k = 0; k < lines.length; k++) {
                            if (k == 1) { g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, ch / 14)); fm = g.getFontMetrics(); g.setColor(new Color(160, 160, 180)); }
                            g.drawString(lines[k], x + (cw - fm.stringWidth(lines[k])) / 2, y + ch / 2 - ch / 10 + k * (ch / 7));
                        }
                        continue;
                    }
                    g.drawImage(frame(vs[i], cw, ch, t), x, y, null);
                    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(12, ch / 16)));
                    FontMetrics fm = g.getFontMetrics();
                    int tw = fm.stringWidth(NAMES[i]);
                    g.setColor(new Color(0, 0, 0, 150)); g.fillRoundRect(x + 8, y + 8, tw + 16, fm.getHeight() + 6, 10, 10);
                    g.setColor(new Color(235, 235, 245)); g.drawString(NAMES[i], x + 16, y + 11 + fm.getAscent());
                }
                g.dispose();
                ImageIO.write(out, "png", new File(dir, String.format("f%04d.png", f)));
            }
        }
    }
}
