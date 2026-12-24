package dev.workutadlc.render;

/** Atlas entries generated from tools/icons/mapping.txt. */
public enum PulseIcon {
    COMBAT(99),
    MOVEMENT(100),
    RENDER(101),
    PLAYER(102),
    MISC(103),
    FRIENDS(104),
    CONFIGS(105),
    APPEARANCE(106),
    KEYBINDS(107),
    SEARCH(108),
    SUN(109),
    MOON(110),
    CHECK(111),
    CLOSE(112),
    CHEVRON_DOWN(113),
    CHEVRON_UP(114),
    WORLD(115),
    ONLINE(116),
    LANGUAGE(117),
    ACCESSIBILITY(118),
    EXIT(119),
    MUSIC(120),
    AURORA(121),
    SUNSET(122),
    COSMOS(123),
    WARDROBE(124),
    PALETTE(125),
    SAVE(126),
    HUD(127);

    final int cell;

    PulseIcon(int cell) {
        this.cell = cell;
    }
}
