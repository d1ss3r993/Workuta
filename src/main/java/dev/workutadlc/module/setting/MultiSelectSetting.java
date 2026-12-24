package dev.workutadlc.module.setting;

import dev.workutadlc.config.PulseConfig;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Multi-choice dropdown setting ("Список-выборка") supporting ordered options and persistent toggle state.
 */
public final class MultiSelectSetting extends Setting<Set<String>> {
    private final List<String> options;
    private final Set<String> selected;

    public MultiSelectSetting(String name, String description, List<String> options, Set<String> defaults) {
        super(name, description, normalizeDefaults(options, defaults));
        this.options = options == null ? List.of() : List.copyOf(options);
        this.selected = new LinkedHashSet<>(getDefaultValue());
    }

    private static Set<String> normalizeDefaults(List<String> options, Set<String> defaults) {
        if (options == null || options.isEmpty() || defaults == null || defaults.isEmpty()) {
            return Set.of();
        }
        LinkedHashSet<String> valid = new LinkedHashSet<>();
        for (String opt : options) {
            if (defaults.contains(opt)) {
                valid.add(opt);
            }
        }
        return Collections.unmodifiableSet(valid);
    }

    public List<String> getOptions() {
        return options;
    }

    public boolean isSelected(String option) {
        return option != null && selected.contains(option);
    }

    public int getSelectedCount() {
        return selected.size();
    }

    public void toggle(String option) {
        if (option == null || !options.contains(option)) {
            return;
        }
        setSelected(option, !selected.contains(option));
    }

    public void setSelected(String option, boolean enabled) {
        if (option == null || !options.contains(option)) {
            return;
        }
        boolean changed = enabled ? selected.add(option) : selected.remove(option);
        if (changed) {
            super.setValue(Collections.unmodifiableSet(new LinkedHashSet<>(selected)));
        }
    }

    public void setSelectedValues(Collection<String> values) {
        setSelectedValues(values, true);
    }

    public void setSelectedValuesQuiet(Collection<String> values) {
        setSelectedValues(values, false);
    }

    private void setSelectedValues(Collection<String> values, boolean markDirty) {
        LinkedHashSet<String> next = new LinkedHashSet<>();
        if (values != null) {
            for (String opt : options) {
                if (values.contains(opt)) {
                    next.add(opt);
                }
            }
        }
        if (!next.equals(selected)) {
            selected.clear();
            selected.addAll(next);
            Set<String> snapshot = Collections.unmodifiableSet(new LinkedHashSet<>(selected));
            if (markDirty) {
                super.setValue(snapshot);
            } else {
                super.setValueQuiet(snapshot);
            }
        }
    }

    @Override
    public Set<String> getValue() {
        return Collections.unmodifiableSet(selected);
    }

    public Set<String> get() {
        return getValue();
    }

    public void reset() {
        setSelectedValues(getDefaultValue(), true);
    }

    @Override
    public void resetQuiet() {
        selected.clear();
        selected.addAll(getDefaultValue());
        super.resetQuiet();
    }

    @Override
    public void setValue(Set<String> value) {
        setSelectedValues(value, true);
    }

    @Override
    protected Set<String> coerce(Set<String> raw) {
        if (raw == null) {
            return Set.of();
        }
        LinkedHashSet<String> valid = new LinkedHashSet<>();
        for (String opt : options) {
            if (raw.contains(opt)) {
                valid.add(opt);
            }
        }
        return Collections.unmodifiableSet(valid);
    }
}
