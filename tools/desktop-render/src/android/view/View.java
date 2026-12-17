package android.view;
import android.content.Context;
import android.graphics.Canvas;
/** Desktop stand-in: just a size and an onDraw. */
public class View {
    private int w, h;
    public View(Context c) {}
    public void layoutForDesktop(int w, int h) { this.w = w; this.h = h; }
    public final int getWidth() { return w; }
    public final int getHeight() { return h; }
    public void setKeepScreenOn(boolean b) {}
    public void postInvalidateOnAnimation() {}
    public void invalidate() {}
    public boolean post(Runnable r) { return true; }
    protected void onDraw(Canvas c) {}
    public void drawForDesktop(Canvas c) { onDraw(c); }
}
