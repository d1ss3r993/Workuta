package dev.workutadlc.render;

public final class ColorUtil {
    private ColorUtil() {
    }

    public static int argb(int a, int r, int g, int b) {
        return ((clamp255(a) & 0xFF) << 24)
                | ((clamp255(r) & 0xFF) << 16)
                | ((clamp255(g) & 0xFF) << 8)
                | (clamp255(b) & 0xFF);
    }

    public static int alpha(int argb) {
        return (argb >>> 24) & 0xFF;
    }

    public static int red(int argb) {
        return (argb >>> 16) & 0xFF;
    }

    public static int green(int argb) {
        return (argb >>> 8) & 0xFF;
    }

    public static int blue(int argb) {
        return argb & 0xFF;
    }

    public static int withAlpha(int argb, int alpha) {
        return (argb & 0x00FFFFFF) | ((clamp255(alpha) & 0xFF) << 24);
    }

    public static int scaleAlpha(int argb, float factor) {
        int a = Math.round(alpha(argb) * Math.max(0.0f, Math.min(1.0f, factor)));
        return withAlpha(argb, a);
    }

    public static int lerp(int a, int b, float t) {
        float clamped = Math.max(0.0f, Math.min(1.0f, t));
        int aa = alpha(a);
        int ar = red(a);
        int ag = green(a);
        int ab = blue(a);

        int ba = alpha(b);
        int br = red(b);
        int bg = green(b);
        int bb = blue(b);

        return argb(
                Math.round(aa + (ba - aa) * clamped),
                Math.round(ar + (br - ar) * clamped),
                Math.round(ag + (bg - ag) * clamped),
                Math.round(ab + (bb - ab) * clamped)
        );
    }

    /**
     * Composites a foreground ARGB overlay over a base ARGB color (exact straight-alpha Porter-Duff source-over).
     */
    public static int compositeOver(int base, int overlay) {
        float oa = alpha(overlay) / 255.0f;
        float ba = alpha(base) / 255.0f;
        float invOa = 1.0f - oa;
        float outA = oa + ba * invOa;
        if (outA <= 1e-4f) {
            return 0;
        }
        float baseWeight = (ba * invOa) / outA;
        float ovWeight = oa / outA;
        int r = Math.round(red(overlay) * ovWeight + red(base) * baseWeight);
        int g = Math.round(green(overlay) * ovWeight + green(base) * baseWeight);
        int b = Math.round(blue(overlay) * ovWeight + blue(base) * baseWeight);
        int a = Math.round(outA * 255.0f);
        return argb(a, r, g, b);
    }

    /**
     * Applies a Material 3 state layer (e.g., 0.08 hover, 0.12 press) of contentColor onto containerColor.
     */
    public static int stateLayer(int containerColor, int contentColor, float stateOpacity) {
        if (stateOpacity <= 0.001f) {
            return containerColor;
        }
        return compositeOver(containerColor, scaleAlpha(contentColor, stateOpacity));
    }

    private static int clamp255(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
