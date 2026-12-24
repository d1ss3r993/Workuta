package dev.workutadlc.module.setting;

public final class ColorSetting extends Setting<Integer> {
    public ColorSetting(String name, String description, int defaultArgb) {
        super(name, description, defaultArgb);
    }

    public int get() {
        return getValue();
    }

    public float getHueNormalized() {
        int argb = getValue();
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        float[] hsb = java.awt.Color.RGBtoHSB(r, g, b, null);
        return hsb[0];
    }

    public void setHueNormalized(float normalizedHue) {
        float h = Math.max(0.0f, Math.min(1.0f, normalizedHue));
        int alpha = getValue() & 0xFF000000;
        if (alpha == 0) {
            alpha = 0xFF000000;
        }
        int rgb = java.awt.Color.HSBtoRGB(h, 0.85f, 0.98f);
        setValue(alpha | (rgb & 0x00FFFFFF));
    }

    @Override
    protected Integer coerce(Integer raw) {
        return raw == null ? getDefaultValue() : raw;
    }

    public String formatHex() {
        return String.format("#%06X", getValue() & 0x00FFFFFF);
    }
}
