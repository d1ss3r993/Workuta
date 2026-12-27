package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.AirStuckModule;
import dev.workutadlc.module.impl.BlinkModule;
import dev.workutadlc.module.impl.GuiMoveModule;
import dev.workutadlc.module.impl.PingSpoofModule;
import dev.workutadlc.util.SilentPacketSender;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts outgoing packets at Connection#send and incoming packets at channelRead0
 * for module hooks (AirStuck movement freezing, NoSlow/NoFall/NoWeb/PulseEmu etc.).
 */
@Mixin(Connection.class)
public final class ConnectionMixin {
    @Inject(method = "configureSerialization", at = @At("RETURN"))
    private static void workuta$proxy(io.netty.channel.ChannelPipeline pipeline,
            net.minecraft.network.protocol.PacketFlow flow, boolean local,
            net.minecraft.network.BandwidthDebugMonitor monitor, CallbackInfo ci) {
        if (!local && flow == net.minecraft.network.protocol.PacketFlow.CLIENTBOUND
                && pipeline.channel() instanceof io.netty.channel.socket.SocketChannel)
            dev.workutadlc.gui.GameProxy.install(pipeline);
    }

    @Inject(
            method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void pulse$onSendPacket(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        if (SilentPacketSender.consumeSilent(packet)) {
            return;
        }
        ModuleManager mm = ModuleManager.getInstance();
        AirStuckModule airStuck = mm.getAirStuck();
        if (airStuck != null && airStuck.shouldCancelPacket(packet)) {
            ci.cancel();
            return;
        }
        GuiMoveModule guiMove = mm.getGuiMove();
        if (guiMove != null && guiMove.shouldCancelPacket(packet)) {
            ci.cancel();
            return;
        }
        BlinkModule blink = mm.getBlink();
        if (blink != null && blink.shouldDelayPacket(packet)) {
            ci.cancel();
            return;
        }
        PingSpoofModule pingSpoof = mm.getPingSpoof();
        if (pingSpoof != null && pingSpoof.shouldDelayPacket(packet)) {
            ci.cancel();
            return;
        }
        if (mm.dispatchPacketSend(packet)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/network/Connection;packetListener:Lnet/minecraft/network/PacketListener;",
                    opcode = 180
            ),
            cancellable = true
    )
    private void pulse$onReceivePacket(ChannelHandlerContext context, Packet<?> packet, CallbackInfo ci) {
        if (packet == null) {
            return;
        }
        if (ModuleManager.getInstance().dispatchPacketReceive(packet)) {
            ci.cancel();
        }
    }
}
