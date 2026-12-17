package android.text;
public class TextPaint extends android.graphics.Paint {
    public TextPaint() {}
    public TextPaint(int flags) { super(flags); }
    public java.awt.Font awtFont() { return new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 1).deriveFont(getTextSize()); }
}
