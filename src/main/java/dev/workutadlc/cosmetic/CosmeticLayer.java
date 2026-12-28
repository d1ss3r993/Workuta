package dev.workutadlc.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.workutadlc.cosmetic.CosmeticCatalog.Audience;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import java.util.*;

public final class CosmeticLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    // GUI entities are submitted later than extraction. Associate the outfit with
    // this specific preview, never with the real player's world render state.
    private static final Map<AvatarRenderState, List<Integer>> previews =
            Collections.synchronizedMap(new WeakHashMap<>());

    public CosmeticLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    public static void preview(AvatarRenderState state, List<Integer> selection) {
        previews.put(state, selection);
    }

    @Override public void submit(PoseStack stack, SubmitNodeCollector collector, int light,
                                 AvatarRenderState state, float yaw, float pitch) {
        var selection = previews.get(state);
        if (selection == null) {
            var mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null || state.isInvisible || state.isSpectator
                    || VisualStealth.isWorldVisualSuppressed()) return;
            if (dev.workutadlc.module.impl.OptimizationModule.skip(state,
                    dev.workutadlc.module.impl.OptimizationModule.Layer.COSMETIC)) return;
            var player = mc.level.getEntity(state.id);
            if (player == null) return;
            Audience who = state.id == mc.player.getId() ? Audience.SELF
                    : FriendManager.getInstance().isFriend(player) ? Audience.FRIENDS : Audience.OTHERS;
            selection = CosmeticCatalog.selection(who, null);
        }
        var motion = state.isFallFlying ? CosmeticAnimations.Motion.FLY
                : state.isVisuallySwimming ? CosmeticAnimations.Motion.SWIM
                : state.isCrouching ? CosmeticAnimations.Motion.SNEAK
                : Math.abs(state.walkAnimationSpeed) > .08f ? CosmeticAnimations.Motion.WALK
                : CosmeticAnimations.Motion.IDLE;
        CosmeticRenderer.submitSelection(stack, collector, light, OverlayTexture.NO_OVERLAY, getParentModel(), selection,
                !state.headEquipment.isEmpty(), !state.chestEquipment.isEmpty(), motion);
    }
}
