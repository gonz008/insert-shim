package android.os;
/** Desktop stand-in: the renderer sets the clock for each frame. */
public final class SystemClock {
    public static long now = 0;
    public static long uptimeMillis() { return now; }
}
