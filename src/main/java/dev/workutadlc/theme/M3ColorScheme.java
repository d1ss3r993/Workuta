package dev.workutadlc.theme;

import dev.workutadlc.render.ColorUtil;

/**
 * Full Material 3 Expressive color token set.
 */
public record M3ColorScheme(
        int primary,
        int onPrimary,
        int primaryContainer,
        int onPrimaryContainer,
        int secondary,
        int onSecondary,
        int secondaryContainer,
        int onSecondaryContainer,
        int tertiary,
        int onTertiary,
        int tertiaryContainer,
        int onTertiaryContainer,
        int surface,
        int surfaceDim,
        int surfaceBright,
        int surfaceContainerLowest,
        int surfaceContainerLow,
        int surfaceContainer,
        int surfaceContainerHigh,
        int surfaceContainerHighest,
        int onSurface,
        int onSurfaceVariant,
        int outline,
        int outlineVariant,
        int scrim,
        int shadow,
        int error,
        int onError,
        int errorContainer,
        int onErrorContainer
) {
    public static M3ColorScheme lerp(M3ColorScheme a, M3ColorScheme b, float t) {
        if (t <= 0.001f) {
            return a;
        }
        if (t >= 0.999f) {
            return b;
        }
        return new M3ColorScheme(
                ColorUtil.lerp(a.primary, b.primary, t),
                ColorUtil.lerp(a.onPrimary, b.onPrimary, t),
                ColorUtil.lerp(a.primaryContainer, b.primaryContainer, t),
                ColorUtil.lerp(a.onPrimaryContainer, b.onPrimaryContainer, t),
                ColorUtil.lerp(a.secondary, b.secondary, t),
                ColorUtil.lerp(a.onSecondary, b.onSecondary, t),
                ColorUtil.lerp(a.secondaryContainer, b.secondaryContainer, t),
                ColorUtil.lerp(a.onSecondaryContainer, b.onSecondaryContainer, t),
                ColorUtil.lerp(a.tertiary, b.tertiary, t),
                ColorUtil.lerp(a.onTertiary, b.onTertiary, t),
                ColorUtil.lerp(a.tertiaryContainer, b.tertiaryContainer, t),
                ColorUtil.lerp(a.onTertiaryContainer, b.onTertiaryContainer, t),
                ColorUtil.lerp(a.surface, b.surface, t),
                ColorUtil.lerp(a.surfaceDim, b.surfaceDim, t),
                ColorUtil.lerp(a.surfaceBright, b.surfaceBright, t),
                ColorUtil.lerp(a.surfaceContainerLowest, b.surfaceContainerLowest, t),
                ColorUtil.lerp(a.surfaceContainerLow, b.surfaceContainerLow, t),
                ColorUtil.lerp(a.surfaceContainer, b.surfaceContainer, t),
                ColorUtil.lerp(a.surfaceContainerHigh, b.surfaceContainerHigh, t),
                ColorUtil.lerp(a.surfaceContainerHighest, b.surfaceContainerHighest, t),
                ColorUtil.lerp(a.onSurface, b.onSurface, t),
                ColorUtil.lerp(a.onSurfaceVariant, b.onSurfaceVariant, t),
                ColorUtil.lerp(a.outline, b.outline, t),
                ColorUtil.lerp(a.outlineVariant, b.outlineVariant, t),
                ColorUtil.lerp(a.scrim, b.scrim, t),
                ColorUtil.lerp(a.shadow, b.shadow, t),
                ColorUtil.lerp(a.error, b.error, t),
                ColorUtil.lerp(a.onError, b.onError, t),
                ColorUtil.lerp(a.errorContainer, b.errorContainer, t),
                ColorUtil.lerp(a.onErrorContainer, b.onErrorContainer, t)
        );
    }
}
