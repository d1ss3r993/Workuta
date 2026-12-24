package dev.workutadlc.module.setting;

import dev.workutadlc.bind.Bind;

public final class KeybindSetting extends Setting<Bind> {
    public KeybindSetting(String name, String description, Bind defaultValue) {
        super(name, description, defaultValue == null ? Bind.NONE : defaultValue);
    }

    public Bind get() {
        Bind value = getValue();
        return value == null ? Bind.NONE : value;
    }

    @Override
    protected Bind coerce(Bind raw) {
        return raw == null ? Bind.NONE : raw;
    }
}
