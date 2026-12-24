package dev.workutadlc.theme;

import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * Selectable ClickGUI mascots ("GUI-Chan") rendered cleanly with transparent backgrounds.
 */
public enum AnimeMascot {
    NONE("none", "Выкл", "Off", "", "", 0xFF64748B),
    MIKU("miku", "Мику", "Miku", "Hatsune Miku", "Vocaloid", 0xFF2DD4BF),
    CHOCOLA("chocola", "Чокола", "Chocola", "Nekopara", "Nekopara", 0xFFF472B6),
    VANILLA("vanilla", "Ванила", "Vanilla", "Nekopara", "Nekopara", 0xFF93C5FD),
    TETO("teto", "Тето", "Teto", "Kasane Teto", "UTAU / SynthV", 0xFFEF4444),
    REM("rem", "Рем", "Rem", "Re:Zero", "Re:Zero", 0xFF60A5FA);

    public enum MascotSide {
        RIGHT("Справа", "Right"),
        LEFT("Слева", "Left");

        private final String ruLabel;
        private final String enLabel;

        MascotSide(String ruLabel, String enLabel) {
            this.ruLabel = ruLabel;
            this.enLabel = enLabel;
        }

        public String getLabel(boolean english) {
            return english ? enLabel : ruLabel;
        }
    }

    private static final List<AnimeMascot> CHARACTERS = List.of(
            MIKU, CHOCOLA, VANILLA, TETO, REM
    );

    private final String id;
    private final String ruName;
    private final String enName;
    private final String ruSource;
    private final String enSource;
    private final int accentArgb;
    private final Identifier textureId;

    AnimeMascot(String id, String ruName, String enName, String ruSource, String enSource, int accentArgb) {
        this.id = id;
        this.ruName = ruName;
        this.enName = enName;
        this.ruSource = ruSource;
        this.enSource = enSource;
        this.accentArgb = accentArgb;
        this.textureId = "none".equals(id)
                ? null
                : Identifier.fromNamespaceAndPath("workutadlc", "textures/gui/mascots/" + id + ".png");
    }

    public static List<AnimeMascot> characters() {
        return CHARACTERS;
    }

    public static AnimeMascot byId(String id) {
        if (id == null || id.isBlank()) {
            return MIKU;
        }
        for (AnimeMascot m : values()) {
            if (m.id.equalsIgnoreCase(id) || m.name().equalsIgnoreCase(id)) {
                return m;
            }
        }
        return MIKU;
    }

    public String getId() {
        return id;
    }

    public String getName(boolean english) {
        return english ? enName : ruName;
    }

    public String getSource(boolean english) {
        return english ? enSource : ruSource;
    }

    public int getAccentArgb() {
        return accentArgb;
    }

    public Identifier getTextureId() {
        return textureId;
    }

    /**
     * Computes the 2:3 bottom-anchored overlay bounds inside logical screen space.
     *
     * @return float[4] {x, y, w, h}
     */
    public static float[] computeOverlayRect(
            float logicalW,
            float logicalH,
            MascotSide side,
            float scale,
            float openProgress
    ) {
        float clampedScale = Mth.clamp(scale, 0.5f, 1.6f);
        float baseH = Mth.clamp(logicalH * 0.56f * clampedScale, 110.0f, Math.max(120.0f, logicalH * 0.88f));
        float w = baseH * (2.0f / 3.0f);
        float maxW = logicalW * 0.34f;
        if (w > maxW && maxW > 60.0f) {
            w = maxW;
            baseH = w * 1.5f;
        }
        float slideOffset = (1.0f - Mth.clamp(openProgress, 0.0f, 1.0f)) * 36.0f;
        float marginX = 6.0f;
        float x = side == MascotSide.LEFT
                ? (marginX - slideOffset)
                : (logicalW - w - marginX + slideOffset);
        float y = logicalH - baseH + 4.0f;
        return new float[]{x, y, w, baseH};
    }
}
