package dev.workutadlc.module.setting;

import java.util.List;

public final class ModeSetting extends Setting<String> {
    private final List<String> modes;

    public ModeSetting(String name, String description, List<String> modes, String defaultMode) {
        super(name, description, validateMode(modes, defaultMode));
        this.modes = modes == null ? List.of() : List.copyOf(modes);
    }

    private static String validateMode(List<String> modes, String raw) {
        if (modes == null || modes.isEmpty()) {
            return "";
        }
        if (raw != null) {
            for (String mode : modes) {
                if (mode.equalsIgnoreCase(raw)) {
                    return mode;
                }
            }
        }
        return modes.getFirst();
    }

    public List<String> getModes() {
        return modes;
    }

    public String get() {
        return getValue();
    }

    public boolean is(String mode) {
        return mode != null && getValue().equalsIgnoreCase(mode);
    }

    public void cycle() {
        if (modes.isEmpty()) {
            return;
        }
        int idx = modes.indexOf(getValue());
        setValue(modes.get((idx + 1) % modes.size()));
    }

    @Override
    protected String coerce(String raw) {
        if (raw != null) {
            for (String mode : modes) {
                if (mode.equalsIgnoreCase(raw)) {
                    return mode;
                }
            }
        }
        return modes.isEmpty() ? "" : modes.getFirst();
    }
}
