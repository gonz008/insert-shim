package android.text;
import android.graphics.Canvas;
import java.awt.*;
import java.util.*;
/** Desktop stand-in: centred word wrap with a line limit and an ellipsis. */
public class StaticLayout extends Layout {
    final java.util.List<String> lines = new ArrayList<>(); final TextPaint p; final int width; final float lineH, ascent;
    StaticLayout(CharSequence text, TextPaint p, int width, int maxLines) {
        this.p = p; this.width = width;
        FontMetrics fm = Canvas.metrics(p.awtFont());
        lineH = fm.getHeight(); ascent = fm.getAscent();
        String line = "";
        for (String w : text.toString().split("\\s+")) {
            String t = line.isEmpty() ? w : line + " " + w;
            if (fm.stringWidth(t) <= width || line.isEmpty()) line = t; else { lines.add(line); line = w; }
        }
        if (!line.isEmpty()) lines.add(line);
        if (lines.size() > maxLines) {
            while (lines.size() > maxLines) lines.remove(lines.size() - 1);
            String last = lines.get(maxLines - 1);
            while (!last.isEmpty() && fm.stringWidth(last + "…") > width) last = last.substring(0, last.length() - 1);
            lines.set(maxLines - 1, last + "…");
        }
    }
    public int getHeight() { return (int) (lineH * lines.size()); }
    public void draw(Canvas c) {
        for (int i = 0; i < lines.size(); i++) c.drawTextCentred(lines.get(i), width / 2f, ascent + i * lineH, p);
    }
    public static final class Builder {
        final CharSequence t; final TextPaint p; final int w; int max = Integer.MAX_VALUE;
        Builder(CharSequence t, TextPaint p, int w) { this.t = t; this.p = p; this.w = w; }
        public static Builder obtain(CharSequence t, int s, int e, TextPaint p, int w) { return new Builder(t.subSequence(s, e), p, w); }
        public Builder setAlignment(Alignment a) { return this; }
        public Builder setMaxLines(int m) { max = m; return this; }
        public Builder setEllipsize(TextUtils.TruncateAt e) { return this; }
        public StaticLayout build() { return new StaticLayout(t, p, w, max); }
    }
}
