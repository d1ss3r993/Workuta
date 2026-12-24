package dev.workutadlc.theme;

import dev.workutadlc.render.ColorUtil;

/**
 * Perceptual Oklab-based Material 3 tonal palette generator.
 * Supports 5 expressive variants and continuous Hue/Chroma/Harmony customization.
 */
public final class TonalPalette {
    public enum SchemeVariant {
        EXPRESSIVE("Expressive"),
        VIBRANT("Vibrant"),
        TONAL_SPOT("Tonal Spot"),
        AMOLED("AMOLED"),
        PASTEL("Pastel"),
        BLUR("Blur");

        private final String label;

        SchemeVariant(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private final float hueRad;
    private final float chroma;

    private TonalPalette(float hueRad, float chroma) {
        this.hueRad = hueRad;
        this.chroma = Math.max(0.0f, chroma);
    }

    public static TonalPalette fromSeed(int argb, float chromaScale, float maxChroma) {
        double[] lch = argbToOklch(argb);
        float c = (float) Math.min(maxChroma, lch[1] * chromaScale);
        return new TonalPalette((float) lch[2], c);
    }

    public static TonalPalette fromHueAndChroma(float hueDegrees, float chroma) {
        return new TonalPalette((float) Math.toRadians(hueDegrees), chroma);
    }

    public TonalPalette shifted(float hueDeltaDegrees, float newChroma) {
        float deg = (float) Math.toDegrees(hueRad) + hueDeltaDegrees;
        return new TonalPalette((float) Math.toRadians(deg), newChroma);
    }

    public static int hueToPreviewArgb(float hueDeg, float chroma01) {
        double clampedC = Math.max(0.0, Math.min(1.0, chroma01));
        return oklchToArgb(0.68, 0.02 + clampedC * 0.21, Math.toRadians(hueDeg));
    }

    public static float extractHueDegrees(int argb) {
        double deg = Math.toDegrees(argbToOklch(argb)[2]);
        return (float) ((deg % 360.0 + 360.0) % 360.0);
    }

    /**
     * Generates an opaque ARGB color for Material tone in [0, 100].
     */
    public int tone(int tone) {
        double t = Math.max(0.0, Math.min(100.0, tone)) / 100.0;
        double l = Math.pow(t, 0.88);
        double gamutEnvelope = Math.sin(Math.PI * Math.pow(t, 0.72));
        double effectiveC = chroma * Math.max(0.06, gamutEnvelope);
        return oklchToArgb(l, effectiveC, hueRad);
    }

    public static M3ColorScheme buildExpressiveScheme(int seedArgb, boolean dark, boolean monochrome) {
        double[] seedLch = argbToOklch(seedArgb);
        float seedHueDeg = (float) ((Math.toDegrees(seedLch[2]) % 360.0 + 360.0) % 360.0);
        float chroma01 = (float) Math.max(0.35, Math.min(1.0, seedLch[1] / 0.19));
        return buildScheme(seedHueDeg, chroma01, 60.0f, 0.38f, SchemeVariant.EXPRESSIVE, dark, monochrome);
    }

    public static M3ColorScheme buildScheme(
            float hueDeg,
            float chroma01,
            float tertiaryShiftDeg,
            float surfaceTint01,
            SchemeVariant variant,
            boolean dark,
            boolean monochrome
    ) {
        SchemeVariant v = variant != null ? variant : SchemeVariant.EXPRESSIVE;
        float cNorm = Math.max(0.05f, Math.min(1.0f, chroma01));
        float tintNorm = Math.max(0.0f, Math.min(1.0f, surfaceTint01));

        float pChroma;
        float sChroma;
        float tChroma;
        float secShift;
        float terShift = tertiaryShiftDeg;
        float neutralChroma;
        float nvChroma;

        if (monochrome) {
            pChroma = 0.015f;
            sChroma = 0.012f;
            tChroma = 0.032f;
            secShift = 15.0f;
            neutralChroma = 0.006f;
            nvChroma = 0.012f;
        } else {
            switch (v) {
                case VIBRANT -> {
                    pChroma = 0.11f + cNorm * 0.13f;
                    sChroma = 0.06f + cNorm * 0.07f;
                    tChroma = 0.11f + cNorm * 0.12f;
                    secShift = 18.0f;
                    neutralChroma = 0.006f + tintNorm * 0.028f;
                    nvChroma = 0.016f + tintNorm * 0.044f;
                }
                case TONAL_SPOT -> {
                    pChroma = 0.07f + cNorm * 0.09f;
                    sChroma = 0.04f + cNorm * 0.04f;
                    tChroma = 0.06f + cNorm * 0.07f;
                    secShift = 6.0f;
                    terShift = tertiaryShiftDeg * 0.5f;
                    neutralChroma = 0.005f + tintNorm * 0.020f;
                    nvChroma = 0.012f + tintNorm * 0.032f;
                }
                case PASTEL -> {
                    pChroma = 0.055f + cNorm * 0.065f;
                    sChroma = 0.040f + cNorm * 0.040f;
                    tChroma = 0.060f + cNorm * 0.060f;
                    secShift = 24.0f;
                    neutralChroma = 0.006f + tintNorm * 0.024f;
                    nvChroma = 0.014f + tintNorm * 0.034f;
                }
                case BLUR -> {
                    pChroma = 0.085f + cNorm * 0.10f;
                    sChroma = 0.042f + cNorm * 0.045f;
                    tChroma = 0.080f + cNorm * 0.090f;
                    secShift = 14.0f;
                    neutralChroma = 0.004f + tintNorm * 0.016f;
                    nvChroma = 0.012f + tintNorm * 0.030f;
                }
                default -> { // EXPRESSIVE & AMOLED
                    pChroma = 0.09f + cNorm * 0.11f;
                    sChroma = 0.045f + cNorm * 0.05f;
                    tChroma = 0.085f + cNorm * 0.095f;
                    secShift = 15.0f;
                    neutralChroma = (v == SchemeVariant.AMOLED ? 0.003f : 0.005f) + tintNorm * 0.024f;
                    nvChroma = 0.014f + tintNorm * 0.040f;
                }
            }
        }

        TonalPalette primary = TonalPalette.fromHueAndChroma(hueDeg, pChroma);
        TonalPalette secondary = TonalPalette.fromHueAndChroma(hueDeg + secShift, sChroma);
        TonalPalette tertiary = TonalPalette.fromHueAndChroma(hueDeg + terShift, tChroma);
        TonalPalette neutral = TonalPalette.fromHueAndChroma(hueDeg, neutralChroma);
        TonalPalette neutralVariant = TonalPalette.fromHueAndChroma(hueDeg, nvChroma);
        TonalPalette error = TonalPalette.fromHueAndChroma(25.0f, 0.165f);

        if (dark) {
            boolean amoled = (v == SchemeVariant.AMOLED);
            boolean blur = (v == SchemeVariant.BLUR);
            int pTone = (v == SchemeVariant.PASTEL) ? 84 : 80;
            return new M3ColorScheme(
                    primary.tone(pTone),
                    primary.tone(20),
                    primary.tone(30),
                    primary.tone(92),
                    secondary.tone(80),
                    secondary.tone(20),
                    secondary.tone(30),
                    secondary.tone(90),
                    tertiary.tone(80),
                    tertiary.tone(20),
                    tertiary.tone(30),
                    tertiary.tone(90),
                    neutral.tone(amoled ? 2 : (blur ? 10 : 8)),
                    neutral.tone(amoled ? 0 : (blur ? 8 : 6)),
                    neutral.tone(amoled ? 18 : 24),
                    neutral.tone(amoled ? 0 : (blur ? 6 : 4)),
                    neutral.tone(amoled ? 5 : (blur ? 13 : 11)),
                    neutral.tone(amoled ? 8 : (blur ? 15 : 13)),
                    neutral.tone(amoled ? 12 : (blur ? 19 : 17)),
                    neutral.tone(amoled ? 16 : (blur ? 24 : 22)),
                    neutral.tone((amoled || blur) ? 95 : 92),
                    neutralVariant.tone(78),
                    neutralVariant.tone(60),
                    neutralVariant.tone(amoled ? 26 : (blur ? 36 : 30)),
                    amoled ? 0xC0000000 : (blur ? 0x78000000 : 0xAA000000),
                    0xFF000000,
                    error.tone(80),
                    error.tone(20),
                    error.tone(30),
                    error.tone(90)
            );
        } else {
            boolean amoled = (v == SchemeVariant.AMOLED);
            boolean blur = (v == SchemeVariant.BLUR);
            return new M3ColorScheme(
                    primary.tone(38),
                    primary.tone(100),
                    primary.tone(90),
                    primary.tone(10),
                    secondary.tone(38),
                    secondary.tone(100),
                    secondary.tone(90),
                    secondary.tone(10),
                    tertiary.tone(38),
                    tertiary.tone(100),
                    tertiary.tone(90),
                    tertiary.tone(10),
                    neutral.tone(amoled ? 99 : (blur ? 95 : 98)),
                    neutral.tone(amoled ? 89 : (blur ? 85 : 87)),
                    neutral.tone(amoled ? 100 : (blur ? 97 : 99)),
                    neutral.tone(amoled ? 100 : (blur ? 98 : 100)),
                    neutral.tone(amoled ? 98 : (blur ? 94 : 96)),
                    neutral.tone(amoled ? 96 : (blur ? 92 : 94)),
                    neutral.tone(amoled ? 93 : (blur ? 89 : 91)),
                    neutral.tone(amoled ? 90 : (blur ? 86 : 88)),
                    neutral.tone(10),
                    neutralVariant.tone(32),
                    neutralVariant.tone(50),
                    neutralVariant.tone(80),
                    blur ? 0x68000000 : 0x80000000,
                    0xFF000000,
                    error.tone(38),
                    error.tone(100),
                    error.tone(90),
                    error.tone(10)
            );
        }
    }

    private static double[] argbToOklch(int argb) {
        double r = srgbToLinear(ColorUtil.red(argb) / 255.0);
        double g = srgbToLinear(ColorUtil.green(argb) / 255.0);
        double b = srgbToLinear(ColorUtil.blue(argb) / 255.0);

        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);

        double L = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s;
        double a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s;
        double okb = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s;

        double C = Math.hypot(a, okb);
        double H = Math.atan2(okb, a);
        return new double[]{L, C, H};
    }

    private static int oklchToArgb(double L, double C, double H) {
        double cosH = Math.cos(H);
        double sinH = Math.sin(H);
        double lo = 0.0;
        double hi = C;
        double testC = C;
        double r = 0.0, g = 0.0, b = 0.0;
        for (int iter = 0; iter < 9; iter++) {
            double a = testC * cosH;
            double okb = testC * sinH;
            double l_ = L + 0.3963377774 * a + 0.2158037573 * okb;
            double m_ = L - 0.1055613458 * a - 0.0638541728 * okb;
            double s_ = L - 0.0894841775 * a - 1.2914855480 * okb;
            double l = l_ * l_ * l_;
            double m = m_ * m_ * m_;
            double s = s_ * s_ * s_;
            r = +4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s;
            g = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s;
            b = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s;
            boolean inGamut = r >= 0.0 && r <= 1.0 && g >= 0.0 && g <= 1.0 && b >= 0.0 && b <= 1.0;
            if (iter == 0 && inGamut) {
                break;
            }
            if (inGamut) {
                lo = testC;
            } else {
                hi = testC;
            }
            testC = (lo + hi) * 0.5;
        }
        // Final evaluation at converged in-gamut chroma when needed
        if (r < 0.0 || r > 1.0 || g < 0.0 || g > 1.0 || b < 0.0 || b > 1.0) {
            double a = lo * cosH;
            double okb = lo * sinH;
            double l_ = L + 0.3963377774 * a + 0.2158037573 * okb;
            double m_ = L - 0.1055613458 * a - 0.0638541728 * okb;
            double s_ = L - 0.0894841775 * a - 1.2914855480 * okb;
            double l = l_ * l_ * l_;
            double m = m_ * m_ * m_;
            double s = s_ * s_ * s_;
            r = +4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s;
            g = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s;
            b = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s;
        }

        int ri = (int) Math.round(linearToSrgb(r) * 255.0);
        int gi = (int) Math.round(linearToSrgb(g) * 255.0);
        int bi = (int) Math.round(linearToSrgb(b) * 255.0);
        return ColorUtil.argb(255, ri, gi, bi);
    }

    private static double srgbToLinear(double c) {
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double linearToSrgb(double c) {
        double clamped = Math.max(0.0, Math.min(1.0, c));
        return clamped <= 0.0031308 ? 12.92 * clamped : 1.055 * Math.pow(clamped, 1.0 / 2.4) - 0.055;
    }
}
