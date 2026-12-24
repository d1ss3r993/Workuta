package dev.workutadlc.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.workutadlc.module.impl.ScreenshotProtectorModule;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.File;
import java.util.function.Consumer;

/**
 * Intercepts Minecraft's built-in screenshot capture so ScreenshotProtector can capture one clean frame.
 */
@Mixin(Screenshot.class)
public final class ScreenshotMixin {
    @Inject(
            method = "grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void pulse$interceptGrab(
            File gameDirectory,
            String screenshotName,
            RenderTarget buffer,
            int downscaleFactor,
            Consumer<Component> messageConsumer,
            CallbackInfo ci
    ) {
        if (ScreenshotProtectorModule.interceptGrab(gameDirectory, screenshotName, buffer, downscaleFactor, messageConsumer)) {
            ci.cancel();
        }
    }
}
