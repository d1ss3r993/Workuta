package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.NameTagsModule;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderer.class)
public final class EntityRendererMixin {
    @Inject(method = "shouldShowName", at = @At("HEAD"), cancellable = true)
    private void pulse$hideVanillaPlayerName(Entity entity, double squaredDistance, CallbackInfoReturnable<Boolean> cir) {
        NameTagsModule nameTags = ModuleManager.getInstance().getNameTags();
        if (NameTagsModule.shouldHideVanillaNameTag(
                nameTags != null && nameTags.isEnabled(),
                VisualStealth.isWorldVisualSuppressed(),
                entity instanceof Avatar
        )) {
            cir.setReturnValue(false);
        }
    }
}
