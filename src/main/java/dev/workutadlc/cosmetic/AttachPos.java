// Adapted from the supplied Warecode 26.3 Cosmetics component.
package dev.workutadlc.cosmetic;

public enum AttachPos {
    FREE(-1),
    BODY(1),
    HEAD(3),
    ABOVE_HEAD(-1),
    RIGHT_ARM(-1),
    LEFT_ARM(-1),
    RIGHT_LEG(2),
    LEFT_LEG(0);

    private final int armorSlot;

    private AttachPos(int armorSlot) {
        this.armorSlot = armorSlot;
    }

    public int getId() {
        return this.ordinal();
    }

    public int getArmorSlot() {
        return this.armorSlot;
    }

    public static AttachPos getById(int id) {
        AttachPos[] vals = AttachPos.values();
        return id >= 0 && id < vals.length ? vals[id] : BODY;
    }
}

