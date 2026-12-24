package dev.workutadlc.mixin;

import dev.workutadlc.gui.WorkutaDLCMainMenuScreen;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Replaces vanilla TitleScreen (and null-screen title fallback) with WorkutaDLC's custom Material You main menu.
 */
@Mixin(Gui.class)
public final class GuiMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen pulse$replaceTitleScreen(Screen screen) {
        boolean isTitle = (screen instanceof TitleScreen)
                || (screen == null && this.minecraft != null && this.minecraft.level == null);
        if (!isTitle) {
            return screen;
        }
        boolean panicked = PanicManager.isPanicked();
        boolean customEnabled = M3ThemeManager.getInstance().isCustomMainMenuEnabled();
        if (WorkutaDLCMainMenuScreen.shouldInterceptTitleScreen(true, panicked, customEnabled)) {
            return new WorkutaDLCMainMenuScreen();
        }
        return screen;
    }
}
