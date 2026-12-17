package android.graphics;
public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1, FILTER_BITMAP_FLAG = 2, DITHER_FLAG = 4;
    public enum Style { FILL, STROKE, FILL_AND_STROKE }
    int color = 0xFF000000; Shader shader; float strokeWidth = 0; Style style = Style.FILL;
    MaskFilter mask; float textSize = 12; boolean fakeBold;
    public Paint() {}
    public Paint(int flags) {}
    public void setColor(int c) { color = c; }
    public int getColor() { return color; }
    public void setAlpha(int a) { color = (color & 0x00FFFFFF) | ((a & 255) << 24); }
    public int getAlpha() { return color >>> 24; }
    public Shader setShader(Shader s) { shader = s; return s; }
    public void setStrokeWidth(float w) { strokeWidth = w; }
    public float getStrokeWidth() { return strokeWidth; }
    public void setStyle(Style s) { style = s; }
    public void setDither(boolean d) {}
    public void setAntiAlias(boolean a) {}
    public void setFilterBitmap(boolean f) {}
    public MaskFilter setMaskFilter(MaskFilter m) { mask = m; return m; }
    public void setTextSize(float s) { textSize = s; }
    public float getTextSize() { return textSize; }
    public void setFakeBoldText(boolean b) { fakeBold = b; }
}
