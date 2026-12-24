package dev.workutadlc.theme;

import dev.workutadlc.render.PulseIcon;
import net.minecraft.resources.Identifier;

/** The three WorkutaDLC website scenes, bundled locally to keep the menu offline. */
public enum MenuBackdrop {
    AURORA("winter", "Сияние", "Aurora", 0xff81fbe7, PulseIcon.AURORA),
    SUNSET("sunset", "Закат", "Sunset", 0xffffbc83, PulseIcon.SUNSET),
    COSMOS("cosmos", "Космос", "Cosmos", 0xffd4acff, PulseIcon.COSMOS);

    public static final int WIDTH = 1893, HEIGHT = 831;
    public final Identifier texture;
    public final String ru, en;
    public final int accent;
    public final PulseIcon icon;

    MenuBackdrop(String file, String ru, String en, int accent, PulseIcon icon) {
        this.texture = Identifier.fromNamespaceAndPath("workutadlc","textures/gui/menu/" + file + ".png");
        this.ru = ru;
        this.en = en;
        this.accent = accent;
        this.icon = icon;
    }

    public static MenuBackdrop parse(String key) {
        for (MenuBackdrop scene : values()) if (scene.name().equals(key)) return scene;
        return AURORA;
    }

    /** Uniform cover scale plus a narrow overscan for pointer motion. */
    public static float coverScale(float width, float height) {
        return Math.max(width / WIDTH, height / HEIGHT) * 1.025f;
    }
}
