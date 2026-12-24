package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Player module: suspends outgoing movement packets and flushes them in a burst or on toggle-off.
 */
public final class BlinkModule extends Module {
    private final BooleanSetting pulse = addSetting(new BooleanSetting(
            "Pulse", "Periodically release queued packets while keeping Blink active", false
    ));
    private final NumberSetting pulseDelay = addSetting(new NumberSetting(
            "Pulse Delay", "Interval between automatic packet flushes", 0.2, 3.0, 0.1, 0.8, "s"
    ));
    private final NumberSetting maxPackets = addSetting(new NumberSetting(
            "Max Packets", "Maximum queued movement packets before auto-flush", 10.0, 200.0, 10.0, 60.0, ""
    ));
    private final BooleanSetting cancelOnDamage = addSetting(new BooleanSetting(
            "Cancel On Damage", "Flush queued packets immediately when taking damage", true
    ));

    private final ConcurrentLinkedDeque<Packet<?>> packetQueue = new ConcurrentLinkedDeque<>();
    private volatile boolean flushing;
    private long lastFlushMs;

    public BlinkModule() {
        super("blink", "Blink", "Queues outgoing movement packets and releases them together",
                Category.PLAYER, Bind.NONE, false, ModuleTier.RAGE);
    }

    public static boolean shouldFlushQueue(
            int queuedCount,
            int maxPackets,
            boolean pulseMode,
            long elapsedMs,
            long pulseDelayMs
    ) {
        if (queuedCount <= 0) {
            return false;
        }
        if (maxPackets > 0 && queuedCount >= maxPackets) {
            return true;
        }
        return pulseMode && elapsedMs >= Math.max(100L, pulseDelayMs);
    }

    public int getQueuedCount() {
        return packetQueue.size();
    }

    public boolean shouldDelayPacket(Packet<?> packet) {
        if (!isEnabled() || flushing || packet == null) {
            return false;
        }
        if (packet instanceof ServerboundMovePlayerPacket) {
            packetQueue.addLast(packet);
            return true;
        }
        return false;
    }

    private void flushQueue(Minecraft mc) {
        if (packetQueue.isEmpty()) {
            lastFlushMs = System.currentTimeMillis();
            return;
        }
        if (mc == null || mc.getConnection() == null) {
            packetQueue.clear();
            return;
        }
        flushing = true;
        try {
            Packet<?> pkt;
            while ((pkt = packetQueue.pollFirst()) != null) {
                mc.getConnection().getConnection().send(pkt);
            }
        } finally {
            flushing = false;
            lastFlushMs = System.currentTimeMillis();
        }
    }

    @Override
    protected void onEnable() {
        lastFlushMs = System.currentTimeMillis();
    }

    @Override
    protected void onDisable() {
        flushQueue(Minecraft.getInstance());
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            packetQueue.clear();
            return;
        }
        if (cancelOnDamage.get() && mc.player.hurtTime > 0 && !packetQueue.isEmpty()) {
            flushQueue(mc);
            return;
        }
        long now = System.currentTimeMillis();
        if (shouldFlushQueue(
                packetQueue.size(),
                maxPackets.getInt(),
                pulse.get(),
                now - lastFlushMs,
                Math.round(pulseDelay.get() * 1000.0)
        )) {
            flushQueue(mc);
        }
    }
}
