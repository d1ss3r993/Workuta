package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Combat module: forces critical hits on ground attacks using spoofed Y offsets or mini hops.
 */
public final class CriticalsModule extends Module {
    private static final double[] PACKET_OFFSETS = {0.0625, 0.0};
    private static final double[] STRICT_OFFSETS = {0.0625, 0.0001, 0.0};
    private static final double[] EMPTY_OFFSETS = {};

    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Critical trigger method", List.of("Packet", "MiniJump", "Strict"), "Packet"
    ));
    private final BooleanSetting onlyWithSword = addSetting(new BooleanSetting(
            "Only With Sword", "Only trigger criticals while holding a sword", false
    ));
    private final BooleanSetting pauseInLiquid = addSetting(new BooleanSetting(
            "Pause In Liquid", "Skip criticals when swimming or in lava", true
    ));
    private final NumberSetting cooldown = addSetting(new NumberSetting(
            "Cooldown", "Minimum delay between forced criticals", 100.0, 1000.0, 50.0, 250.0, "ms"
    ));

    private long lastCritAtMs;

    public CriticalsModule() {
        super("criticals", "Criticals", "Forces critical hits on attacks via packet offsets or mini-jumps",
                Category.COMBAT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public static double[] computePacketOffsets(String mode) {
        if ("Packet".equals(mode)) {
            return PACKET_OFFSETS.clone();
        }
        if ("Strict".equals(mode)) {
            return STRICT_OFFSETS.clone();
        }
        return EMPTY_OFFSETS;
    }

    public static boolean canTriggerCritical(
            boolean onGround,
            boolean inLiquid,
            boolean pauseLiquid,
            boolean climbing,
            boolean riding,
            boolean fallingAlready,
            long elapsedMs,
            long cooldownMs
    ) {
        if (!onGround || climbing || riding || fallingAlready) {
            return false;
        }
        if (pauseLiquid && inLiquid) {
            return false;
        }
        return elapsedMs >= Math.max(0L, cooldownMs);
    }

    public void onPreAttack(Player player, Entity target) {
        if (!isEnabled() || !(player instanceof LocalPlayer lp) || !(target instanceof LivingEntity)
                || FakePlayerModule.isVisualFakePlayer(target)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getConnection() == null) {
            return;
        }
        if (onlyWithSword.get()) {
            ItemStack held = lp.getMainHandItem();
            String path = held.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(held.getItem()).getPath();
            if (!path.endsWith("_sword")) {
                return;
            }
        }
        long now = System.currentTimeMillis();
        boolean alreadyFalling = lp.fallDistance > 0.0f && !lp.onGround();
        if (!canTriggerCritical(
                lp.onGround(),
                lp.isInWater() || lp.isInLava(),
                pauseInLiquid.get(),
                lp.onClimbable(),
                lp.isPassenger(),
                alreadyFalling,
                now - lastCritAtMs,
                Math.round(cooldown.get())
        )) {
            return;
        }

        lastCritAtMs = now;
        if ("MiniJump".equals(mode.get())) {
            Vec3 v = lp.getDeltaMovement();
            lp.setDeltaMovement(v.x, Math.max(v.y, 0.12), v.z);
            return;
        }

        double x = lp.getX();
        double y = lp.getY();
        double z = lp.getZ();
        boolean hCol = lp.horizontalCollision;
        for (double off : computePacketOffsets(mode.get())) {
            mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(x, y + off, z, false, hCol));
        }
    }
}
