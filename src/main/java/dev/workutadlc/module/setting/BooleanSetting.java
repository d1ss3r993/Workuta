package dev.workutadlc.module.setting;

public final class BooleanSetting extends Setting<Boolean> {
    public BooleanSetting(String name, String description, boolean defaultValue) {
        super(name, description, defaultValue);
    }

    public boolean get() {
        return Boolean.TRUE.equals(getValue());
    }

    public void toggle() {
        setValue(!get());
    }
}
