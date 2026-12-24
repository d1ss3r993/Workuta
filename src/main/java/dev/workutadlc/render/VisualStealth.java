package dev.workutadlc.render;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.ScreenshotProtectorModule;

/**
 * Coordinates visibility suppression for Panic and ScreenshotProtector (clean F2 screenshots).
 */
public final class VisualStealth {
    private VisualStealth() {
    }

    public static boolean isScreenshotCleanFrameActive() {
        return ScreenshotProtectorModule.isCleanFrameActiveStatic();
    }

    /**
     * Returns true when WorkutaDLC's 2D HUD / projected visuals must NOT be drawn onto Minecraft's framebuffer.
     */
    public static boolean isHudSuppressed() {
        if (PanicManager.isPanicked()) {
            return true;
        }
        if (isScreenshotCleanFrameActive()) {
            ScreenshotProtectorModule sp = ModuleManager.getInstance().getScreenshotProtector();
            return sp == null || sp.hideHud();
        }
        return false;
    }

    /**
     * Returns true when ClickGUI must be completely hidden from screen and capture.
     */
    public static boolean isClickGuiSuppressed() {
        if (PanicManager.isPanicked()) {
            return true;
        }
        if (isScreenshotCleanFrameActive()) {
            ScreenshotProtectorModule sp = ModuleManager.getInstance().getScreenshotProtector();
            return sp == null || sp.hideClickGui();
        }
        return false;
    }

    /**
     * Returns true when world-space mixins (Fullbright, Entity Glow, Ambience, NameTags hide, ViewModel,
     * NoRender, auction slot highlights, AspectRatio) must step aside so world captures stay vanilla-clean.
     */
    public static boolean isWorldVisualSuppressed() {
        if (PanicManager.isPanicked()) {
            return true;
        }
        if (isScreenshotCleanFrameActive()) {
            ScreenshotProtectorModule sp = ModuleManager.getInstance().getScreenshotProtector();
            return sp == null || sp.hideWorldVisuals();
        }
        return false;
    }
}
