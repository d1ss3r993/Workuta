package dev.workutadlc.module;

import dev.workutadlc.render.PulseIcon;

public enum Category {
    COMBAT("Combat", "Targeting & combat HUD", PulseIcon.COMBAT),
    MOVEMENT("Movement", "Sprint & movement assists", PulseIcon.MOVEMENT),
    RENDER("Render", "Visuals & lighting", PulseIcon.RENDER),
    PLAYER("Player", "Camera & client utilities", PulseIcon.PLAYER),
    MISC("Misc", "HUD & interface tools", PulseIcon.MISC);

    private final String displayName;
    private final String description;
    private final PulseIcon icon;

    Category(String displayName, String description, PulseIcon icon) {
        this.displayName = displayName;
        this.description = description;
        this.icon = icon;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }

    public PulseIcon getIcon() {
        return icon;
    }
}
