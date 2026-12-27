package dev.workutadlc.mixin;

import dev.workutadlc.module.impl.FakePlayerModule;
import dev.workutadlc.module.impl.PrisonRealmKillEffect;
import dev.workutadlc.module.impl.TccBusKillEffect;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps entities captured by the "TCC Bus" kill effect hidden from vanilla death rendering
 * while TccBusKillEffect renders them upright and being loaded into the van.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(
            method = "shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDDF)Z",
            at = @At("RETURN"),
            cancellable = true
    )
    private void pulse$hideTccBusTarget(
            Entity entity, Frustum frustum, double camX, double camY, double camZ, float tickDelta,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            if (cir.getReturnValueZ() && FakePlayerModule.isVisualFakePlayer(entity)) {
                cir.setReturnValue(false);
            }
            return;
        }
        if (cir.getReturnValueZ()
                && (TccBusKillEffect.shouldHideEntity(entity) || PrisonRealmKillEffect.shouldHideEntity(entity)
                || dev.workutadlc.module.impl.KillEffectModule.showingFigure(entity))) {
            cir.setReturnValue(false);
        }
    }
}
