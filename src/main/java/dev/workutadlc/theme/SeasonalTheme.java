package dev.workutadlc.theme;

import java.time.LocalDate;
import java.time.Month;

/**
 * Dynamic calendar-aware & manually selectable seasonal Material You Expressive themes
 * (Winter, Spring, Summer, Autumn) with gentle live hue breathing.
 */
public final class SeasonalTheme {
    public enum Season {
        WINTER("Зима", "Winter", 204.0f, 0.78f, 38.0f, 0.45f, M3ThemePreset.Emblem.SNOWFLAKE, 0xFF7DD3FC, 0xFFC4B5FD),
        SPRING("Весна", "Spring", 332.0f, 0.80f, -170.0f, 0.40f, M3ThemePreset.Emblem.SAKURA, 0xFFF472B6, 0xFF6EE7B7),
        SUMMER("Лето", "Summer", 174.0f, 0.86f, -132.0f, 0.38f, M3ThemePreset.Emblem.SUNSET, 0xFF2DD4BF, 0xFFFBBF24),
        AUTUMN("Осень", "Autumn", 24.0f, 0.85f, 30.0f, 0.43f, M3ThemePreset.Emblem.LEAF, 0xFFFB923C, 0xFFFACC15);

        private final String ruName;
        private final String enName;
        private final float baseHueDeg;
        private final float chroma;
        private final float tertiaryShiftDeg;
        private final float surfaceTint;
        private final M3ThemePreset.Emblem emblem;
        private final int particlePrimaryArgb;
        private final int particleSecondaryArgb;

        Season(
                String ruName,
                String enName,
                float baseHueDeg,
                float chroma,
                float tertiaryShiftDeg,
                float surfaceTint,
                M3ThemePreset.Emblem emblem,
                int particlePrimaryArgb,
                int particleSecondaryArgb
        ) {
            this.ruName = ruName;
            this.enName = enName;
            this.baseHueDeg = baseHueDeg;
            this.chroma = chroma;
            this.tertiaryShiftDeg = tertiaryShiftDeg;
            this.surfaceTint = surfaceTint;
            this.emblem = emblem;
            this.particlePrimaryArgb = particlePrimaryArgb;
            this.particleSecondaryArgb = particleSecondaryArgb;
        }

        public String getLabel(boolean english) {
            return english ? enName : ruName;
        }

        public float getBaseHueDeg() {
            return baseHueDeg;
        }

        public float getChroma() {
            return chroma;
        }

        public float getTertiaryShiftDeg() {
            return tertiaryShiftDeg;
        }

        public float getSurfaceTint() {
            return surfaceTint;
        }

        public M3ThemePreset.Emblem getEmblem() {
            return emblem;
        }

        public int getParticlePrimaryArgb() {
            return particlePrimaryArgb;
        }

        public int getParticleSecondaryArgb() {
            return particleSecondaryArgb;
        }
    }

    public enum SeasonalMode {
        AUTO("Авто", "Auto"),
        WINTER("Зима", "Winter"),
        SPRING("Весна", "Spring"),
        SUMMER("Лето", "Summer"),
        AUTUMN("Осень", "Autumn"),
        OFF("Выкл", "Off");

        private final String ruLabel;
        private final String enLabel;

        SeasonalMode(String ruLabel, String enLabel) {
            this.ruLabel = ruLabel;
            this.enLabel = enLabel;
        }

        public String getLabel(boolean english) {
            return english ? enLabel : ruLabel;
        }
    }

    private SeasonalTheme() {
    }

    public static Season fromMonth(Month month) {
        if (month == null) {
            return Season.WINTER;
        }
        return switch (month) {
            case DECEMBER, JANUARY, FEBRUARY -> Season.WINTER;
            case MARCH, APRIL, MAY -> Season.SPRING;
            case JUNE, JULY, AUGUST -> Season.SUMMER;
            case SEPTEMBER, OCTOBER, NOVEMBER -> Season.AUTUMN;
        };
    }

    public static Season currentCalendarSeason() {
        return fromMonth(LocalDate.now().getMonth());
    }

    public static Season resolveActiveSeason(SeasonalMode mode, Month currentMonth) {
        if (mode == null || mode == SeasonalMode.OFF) {
            return null;
        }
        return switch (mode) {
            case AUTO -> fromMonth(currentMonth);
            case WINTER -> Season.WINTER;
            case SPRING -> Season.SPRING;
            case SUMMER -> Season.SUMMER;
            case AUTUMN -> Season.AUTUMN;
            case OFF -> null;
        };
    }

    public static float computeDynamicHue(Season season, int dayOfYear, double breathPhaseRad) {
        float base = season != null ? season.getBaseHueDeg() : 278.0f;
        float annualDrift = (float) (Math.sin((dayOfYear / 365.0) * Math.PI * 2.0) * 5.0);
        float liveBreath = (float) (Math.sin(breathPhaseRad) * 3.5);
        float h = (base + annualDrift + liveBreath) % 360.0f;
        return h < 0.0f ? h + 360.0f : h;
    }

    public static M3ColorScheme buildSeasonalScheme(
            Season season,
            TonalPalette.SchemeVariant variant,
            boolean dark,
            int dayOfYear,
            double breathPhaseRad
    ) {
        Season s = season != null ? season : Season.WINTER;
        TonalPalette.SchemeVariant v = variant != null ? variant : TonalPalette.SchemeVariant.EXPRESSIVE;
        float dynHue = computeDynamicHue(s, dayOfYear, breathPhaseRad);
        return TonalPalette.buildScheme(
                dynHue,
                s.getChroma(),
                s.getTertiaryShiftDeg(),
                s.getSurfaceTint(),
                v,
                dark,
                false
        );
    }
}
