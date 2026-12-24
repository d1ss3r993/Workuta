package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Misc module: delays outgoing KeepAlive/Pong responses to simulate higher latency.
 */
public final class PingSpoofModule extends Module {
    private final NumberSetting delay = addSetting(new NumberSetting(
            "Delay", "Base artificial latency added to responses", 50.0, 1000.0, 25.0, 200.0, "ms"
    ));
    private final NumberSetting jitter = addSetting(new NumberSetting(
            "Jitter", "Random latency jitter applied per packet", 0.0, 100.0, 10.0, 20.0, "ms"
    ));
    private final BooleanSetting delayPong = addSetting(new BooleanSetting(
            "Delay Pong", "Also delay common transaction Pong packets", false
    ));

    private record DelayedPacket(Packet<?> packet, long releaseAtMs) {
    }

    private final ConcurrentLinkedQueue<DelayedPacket> queue = new ConcurrentLinkedQueue<>();
    private volatile boolean flushing;

    public PingSpoofModule() {
        super("ping_spoof", "PingSpoof", "Delays outgoing KeepAlive and Pong packets to spoof latency",
                Category.MISC, Bind.NONE, false, ModuleTier.RAGE);
    }

    public static long computeReleaseAtMs(long nowMs, int delayMs, int jitterMs, double randSigned) {
        int base = Math.max(0, delayMs);
        int jit = Math.max(0, jitterMs);
        long delta = Math.round(Math.max(-1.0, Math.min(1.0, randSigned)) * jit);
        return nowMs + Math.max(0L, base + delta);
    }

    public boolean shouldDelayPacket(Packet<?> packet) {
        if (!isEnabled() || flushing || packet == null) {
            return false;
        }
        boolean match = packet instanceof ServerboundKeepAlivePacket
                || (delayPong.get() && packet instanceof ServerboundPongPacket);
        if (!match) {
            return false;
        }
        double signed = (ThreadLocalRandom.current().nextDouble() * 2.0) - 1.0;
        long releaseAt = computeReleaseAtMs(System.currentTimeMillis(), delay.getInt(), jitter.getInt(), signed);
        queue.add(new DelayedPacket(packet, releaseAt));
        return true;
    }

    private void flushAll(Minecraft mc) {
        if (queue.isEmpty()) {
            return;
        }
        if (mc == null || mc.getConnection() == null) {
            queue.clear();
            return;
        }
        flushing = true;
        try {
            DelayedPacket item;
            while ((item = queue.poll()) != null) {
                mc.getConnection().getConnection().send(item.packet());
            }
        } finally {
            flushing = false;
        }
    }

    @Override
    protected void onDisable() {
        flushAll(Minecraft.getInstance());
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.level == null || mc.getConnection() == null) {
            queue.clear();
            return;
        }
        if (queue.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        flushing = true;
        try {
            DelayedPacket head;
            while ((head = queue.peek()) != null && now >= head.releaseAtMs()) {
                queue.poll();
                mc.getConnection().getConnection().send(head.packet());
            }
        } finally {
            flushing = false;
        }
    }
}
