package dev.workutadlc.util;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Sends outgoing packets that bypass module send hooks and cancellation.
 */
public final class SilentPacketSender {
    private static final java.util.Set<Packet<?>> PENDING_SILENT =
            java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());

    private SilentPacketSender() {
    }

    public static void sendSilently(Packet<?> packet) {
        if (packet == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getConnection() == null) {
            return;
        }
        PENDING_SILENT.add(packet);
        try {
            mc.getConnection().send(packet);
        } finally {
            // Connection#send may run synchronously; keep the marker briefly in case it is queued.
            PENDING_SILENT.remove(packet);
        }
    }

    public static void send(Packet<?> packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getConnection() != null && packet != null) {
            mc.getConnection().send(packet);
        }
    }

    public static boolean consumeSilent(Packet<?> packet) {
        return packet != null && PENDING_SILENT.remove(packet);
    }

    public static boolean isPendingSilent(Packet<?> packet) {
        return packet != null && PENDING_SILENT.contains(packet);
    }
}
