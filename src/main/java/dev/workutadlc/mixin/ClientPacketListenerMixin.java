package dev.workutadlc.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.workutadlc.config.ConfigManager;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.AirStuckModule;
import dev.workutadlc.module.impl.AutoAuthModule;
import dev.workutadlc.module.impl.AutoGGModule;
import dev.workutadlc.module.impl.ChatHelperModule;
import dev.workutadlc.module.impl.DiscordRpcModule;
import dev.workutadlc.module.impl.HitMarkerModule;
import dev.workutadlc.module.impl.KillEffectModule;
import dev.workutadlc.module.impl.NotifierModule;
import dev.workutadlc.module.impl.VelocityModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import java.util.Optional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Handles AirStuck velocity/setback packets, .friend/.gps chat commands, and ChatHelper command rewriting.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Unique
    private boolean pulse$rewritingCommand;

    @Shadow
    public abstract void sendCommand(String command);

    @Shadow
    public abstract ClientLevel getLevel();

    @Inject(
            method = "handleSetEntityMotion",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
                    shift = At.Shift.AFTER
            ),
            cancellable = true
    )
    private void pulse$cancelAirStuckVelocity(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
        AirStuckModule airStuck = ModuleManager.getInstance().getAirStuck();
        if (airStuck != null && airStuck.shouldCancelVelocity(packet.id())) {
            ci.cancel();
            return;
        }
        if (!PanicManager.isPanicked()) {
            VelocityModule velocity = ModuleManager.getInstance().getVelocity();
            if (velocity != null && velocity.handleEntityMotion(Minecraft.getInstance(), packet)) {
                ci.cancel();
            }
        }
    }

    @ModifyExpressionValue(
            method = "handleExplosion",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;playerKnockback()Ljava/util/Optional;"
            )
    )
    private Optional<Vec3> pulse$velocityExplosionKnockback(Optional<Vec3> knockback) {
        if (PanicManager.isPanicked()) {
            return knockback;
        }
        VelocityModule velocity = ModuleManager.getInstance().getVelocity();
        if (velocity != null && velocity.shouldCancelCrystalKnockback()) {
            return Optional.empty();
        }
        return knockback;
    }

    @Inject(method = "handleMovePlayer", at = @At("HEAD"))
    private void pulse$beginAirStuckTeleport(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        AirStuckModule airStuck = ModuleManager.getInstance().getAirStuck();
        if (airStuck != null && airStuck.isEnabled()) {
            airStuck.setHandlingServerTeleport(true);
        }
    }

    @Inject(method = "handleMovePlayer", at = @At("TAIL"))
    private void pulse$onAirStuckTeleport(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        AirStuckModule airStuck = ModuleManager.getInstance().getAirStuck();
        Minecraft mc = Minecraft.getInstance();
        if (airStuck != null) {
            airStuck.setHandlingServerTeleport(false);
            if (airStuck.isEnabled() && mc != null && mc.player != null) {
                airStuck.onServerTeleport(mc.player.position());
            }
        }
        if (mc != null && mc.player != null && !PanicManager.isPanicked()) {
            KillEffectModule killEffect = ModuleManager.getInstance().getKillEffect();
            if (killEffect != null && killEffect.isEnabled()) {
                killEffect.onLocalPlayerTeleport(mc.player.position());
            }
        }
    }

    @Inject(
            method = "handleRemoveEntities",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void pulse$onRemoveEntities(ClientboundRemoveEntitiesPacket packet, CallbackInfo ci) {
        if (PanicManager.isPanicked()) {
            return;
        }
        ClientLevel level = getLevel();
        if (level == null || packet == null) {
            return;
        }
        ModuleManager mm = ModuleManager.getInstance();
        KillEffectModule killEffect = mm.getKillEffect();
        if (killEffect != null && killEffect.isEnabled()) {
            killEffect.onEntitiesRemoving(level, packet.entityIds());
        }
        HitMarkerModule hitMarker = mm.getHitMarker();
        if (hitMarker != null && hitMarker.isEnabled()) {
            hitMarker.onEntitiesRemoving(level, packet.entityIds());
        }
    }

    @Inject(
            method = "handleDamageEvent",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void pulse$onDamageEvent(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        if (PanicManager.isPanicked()) {
            return;
        }
        ClientLevel level = getLevel();
        if (level == null || packet == null) {
            return;
        }
        KillEffectModule killEffect = ModuleManager.getInstance().getKillEffect();
        if (killEffect != null && killEffect.isEnabled()) {
            Entity target = level.getEntity(packet.entityId());
            if (target instanceof LivingEntity living) {
                Entity attacker = packet.getSource(level).getEntity();
                killEffect.onDamageEvent(level, living, attacker);
            }
        }
    }

    @Inject(
            method = "handleSystemChat",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void pulse$onSystemChatKillFeed(ClientboundSystemChatPacket packet, CallbackInfo ci) {
        if (PanicManager.isPanicked() || packet == null) {
            return;
        }
        KillEffectModule killEffect = ModuleManager.getInstance().getKillEffect();
        if (killEffect != null && killEffect.isEnabled()) {
            killEffect.onServerMessage(packet.content(), false);
        }
        AutoGGModule autoGg = ModuleManager.getInstance().getAutoGg();
        if (autoGg != null && autoGg.isEnabled()) {
            autoGg.onServerMessage(packet.content(), false);
        }
        AutoAuthModule autoAuth = ModuleManager.getInstance().getAutoAuth();
        if (autoAuth != null && autoAuth.isEnabled()) {
            autoAuth.onServerMessage(packet.content(), false);
        }
    }

    @Inject(
            method = "setActionBarText",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void pulse$onActionBarKillFeed(ClientboundSetActionBarTextPacket packet, CallbackInfo ci) {
        if (PanicManager.isPanicked() || packet == null) {
            return;
        }
        KillEffectModule killEffect = ModuleManager.getInstance().getKillEffect();
        if (killEffect != null && killEffect.isEnabled()) {
            killEffect.onServerMessage(packet.text(), false);
        }
        AutoGGModule autoGg = ModuleManager.getInstance().getAutoGg();
        if (autoGg != null && autoGg.isEnabled()) {
            autoGg.onServerMessage(packet.text(), false);
        }
        AutoAuthModule autoAuth = ModuleManager.getInstance().getAutoAuth();
        if (autoAuth != null && autoAuth.isEnabled()) {
            autoAuth.onServerMessage(packet.text(), false);
        }
    }

    @Inject(
            method = "setTitleText",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void pulse$onTitleKillFeed(ClientboundSetTitleTextPacket packet, CallbackInfo ci) {
        if (PanicManager.isPanicked() || packet == null) {
            return;
        }
        KillEffectModule killEffect = ModuleManager.getInstance().getKillEffect();
        if (killEffect != null && killEffect.isEnabled()) {
            killEffect.onServerMessage(packet.text(), false);
        }
        AutoGGModule autoGg = ModuleManager.getInstance().getAutoGg();
        if (autoGg != null && autoGg.isEnabled()) {
            autoGg.onServerMessage(packet.text(), false);
        }
        AutoAuthModule autoAuth = ModuleManager.getInstance().getAutoAuth();
        if (autoAuth != null && autoAuth.isEnabled()) {
            autoAuth.onServerMessage(packet.text(), false);
        }
    }

    @Inject(
            method = "setSubtitleText",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void pulse$onSubtitleKillFeed(ClientboundSetSubtitleTextPacket packet, CallbackInfo ci) {
        if (PanicManager.isPanicked() || packet == null) {
            return;
        }
        KillEffectModule killEffect = ModuleManager.getInstance().getKillEffect();
        if (killEffect != null && killEffect.isEnabled()) {
            killEffect.onServerMessage(packet.text(), false);
        }
        AutoGGModule autoGg = ModuleManager.getInstance().getAutoGg();
        if (autoGg != null && autoGg.isEnabled()) {
            autoGg.onServerMessage(packet.text(), false);
        }
        AutoAuthModule autoAuth = ModuleManager.getInstance().getAutoAuth();
        if (autoAuth != null && autoAuth.isEnabled()) {
            autoAuth.onServerMessage(packet.text(), false);
        }
    }

    @Inject(method = "sendChat", at = @At("HEAD"), cancellable = true)
    private void pulse$handleClientCommands(String content, CallbackInfo ci) {
        if (PanicManager.getInstance().handleChatCommand(content)) {
            ci.cancel();
            return;
        }
        if (PanicManager.isPanicked()) {
            return;
        }
        if (FriendManager.getInstance().handleChatCommand(content)) {
            ci.cancel();
            return;
        }
        if (ConfigManager.getInstance().handleChatCommand(content)) {
            ci.cancel();
            return;
        }
        DiscordRpcModule rpc = ModuleManager.getInstance().getDiscordRpc();
        if (rpc != null && rpc.handleChatCommand(content)) {
            ci.cancel();
            return;
        }
        ChatHelperModule chatHelper = ModuleManager.getInstance().getChatHelper();
        if (chatHelper != null && chatHelper.handleClientChatCommand(content)) {
            ci.cancel();
            return;
        }
        AutoAuthModule autoAuth = ModuleManager.getInstance().getAutoAuth();
        if (autoAuth != null && autoAuth.handleChatCommand(content)) {
            ci.cancel();
        }
    }

    @Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true)
    private void pulse$rewriteOutgoingCommand(String command, CallbackInfo ci) {
        if (pulse$rewritingCommand || PanicManager.isPanicked()) {
            return;
        }
        ChatHelperModule chatHelper = ModuleManager.getInstance().getChatHelper();
        if (chatHelper == null || !chatHelper.isEnabled()) {
            return;
        }
        String rewritten = chatHelper.rewriteOutgoingCommand(command);
        if (rewritten == null) {
            return;
        }
        ci.cancel();
        if (!rewritten.isEmpty()) {
            pulse$rewritingCommand = true;
            try {
                sendCommand(rewritten);
            } finally {
                pulse$rewritingCommand = false;
            }
        }
    }

    @Inject(
            method = "handleEntityEvent",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void pulse$onEntityEvent(ClientboundEntityEventPacket packet, CallbackInfo ci) {
        if (PanicManager.isPanicked() || packet == null) {
            return;
        }
        ClientLevel level = getLevel();
        if (level == null) {
            return;
        }
        NotifierModule notifier = ModuleManager.getInstance().getNotifier();
        if (notifier != null && notifier.isEnabled()) {
            notifier.onEntityEvent(level, packet.getEntity(level), packet.getEventId());
        }
    }
}
