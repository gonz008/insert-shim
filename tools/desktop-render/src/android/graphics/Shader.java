package android.graphics;
public abstract class Shader {
    public enum TileMode { CLAMP, REPEAT, MIRROR }
    /** The Java2D paint for this shader. */
    public abstract java.awt.Paint toAwt();
    static java.awt.Color c(int argb) { return new java.awt.Color(argb, true); }
    static float[] stops(int n, float[] pos) {
        float[] f = new float[n];
        for (int i = 0; i < n; i++) f[i] = pos != null ? pos[i] : (n == 1 ? 0 : i / (float) (n - 1));
        // Java2D needs strictly increasing fractions
        for (int i = 1; i < n; i++) if (f[i] <= f[i - 1]) f[i] = Math.min(1f, f[i - 1] + 1e-5f);
        for (int i = n - 2; i >= 0; i--) if (f[i] >= f[i + 1]) f[i] = f[i + 1] - 1e-5f;
        return f;
    }
    static java.awt.MultipleGradientPaint.CycleMethod cycle(TileMode m) {
        return m == TileMode.REPEAT ? java.awt.MultipleGradientPaint.CycleMethod.REPEAT
                : m == TileMode.MIRROR ? java.awt.MultipleGradientPaint.CycleMethod.REFLECT
                : java.awt.MultipleGradientPaint.CycleMethod.NO_CYCLE;
    }
}
