package dev.workutadlc.module.setting;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public abstract class Setting<T> {
    private final String name;
    private final String description;
    private T value;
    private final T defaultValue;
    private Consumer<T> onChanged;
    private BooleanSupplier visibility;

    protected Setting(String name, String description, T defaultValue) {
        this.name = name;
        this.description = description;
        this.value = defaultValue;
        this.defaultValue = defaultValue;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public T getValue() {
        return value;
    }

    public T getDefaultValue() {
        return defaultValue;
    }

    public void setValue(T value) {
        T coerced = coerce(value);
        if (!java.util.Objects.equals(this.value, coerced)) {
            this.value = coerced;
            if (onChanged != null) {
                onChanged.accept(coerced);
            }
        }
    }

    public void setValueQuiet(T value) {
        this.value = coerce(value);
    }

    public void resetQuiet() {
        this.value = defaultValue;
    }

    public void setOnChanged(Consumer<T> onChanged) {
        this.onChanged = onChanged;
    }

    public void setVisibility(BooleanSupplier visibility) {
        this.visibility = visibility;
    }

    public boolean isVisible() {
        return visibility == null || visibility.getAsBoolean();
    }

    protected T coerce(T raw) {
        return raw;
    }
}
