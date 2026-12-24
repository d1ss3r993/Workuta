package dev.workutadlc.bind;

public enum BindMode {
    TOGGLE("Toggle"),
    HOLD("Hold");

    private final String label;

    BindMode(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public BindMode toggled() {
        return this == TOGGLE ? HOLD : TOGGLE;
    }
}
