package dev.workutadlc.module.setting;

import java.util.Locale;

public final class NumberSetting extends Setting<Double> {
    private final double min;
    private final double max;
    private final double step;
    private final String suffix;

    public NumberSetting(String name, String description, double min, double max, double step, double defaultValue, String suffix) {
        super(name, description, snapValue(min, max, Math.max(0.0001, step), defaultValue, min));
        this.min = min;
        this.max = max;
        this.step = Math.max(0.0001, step);
        this.suffix = suffix == null ? "" : suffix;
    }

    private static double snapValue(double min, double max, double step, double raw, double fallback) {
        double v = Double.isFinite(raw) ? raw : (Double.isFinite(fallback) ? fallback : 0.0);
        v = Math.max(min, Math.min(max, v));
        double snapped = Math.round((v - min) / step) * step + min;
        snapped = Math.max(min, Math.min(max, snapped));
        return Math.round(snapped * 10000.0) / 10000.0;
    }

    public double getMin() {
        return min;
    }

    public double getMax() {
        return max;
    }

    public double getStep() {
        return step;
    }

    public String getSuffix() {
        return suffix;
    }

    public double get() {
        return getValue();
    }

    public float getFloat() {
        return getValue().floatValue();
    }

    public int getInt() {
        return (int) Math.round(getValue());
    }

    public float getNormalized() {
        if (max <= min) {
            return 0.0f;
        }
        return (float) ((getValue() - min) / (max - min));
    }

    public void setNormalized(float t) {
        float clamped = Math.max(0.0f, Math.min(1.0f, t));
        setValue(min + (max - min) * clamped);
    }

    @Override
    protected Double coerce(Double raw) {
        double v = (raw == null || !Double.isFinite(raw)) ? getDefaultValue() : raw;
        return snapValue(min, max, step, v, getDefaultValue());
    }

    public String formatValue() {
        double v = getValue();
        if (step >= 1.0 && Math.abs(v - Math.rint(v)) < 1e-6) {
            return String.format(Locale.ROOT, "%.0f%s", v, suffix);
        }
        if (step >= 0.1) {
            return String.format(Locale.ROOT, "%.1f%s", v, suffix);
        }
        return String.format(Locale.ROOT, "%.2f%s", v, suffix);
    }
}
