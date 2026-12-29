package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.util.ElytraArmorUtil;
import dev.workutadlc.util.SilentRotationManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Movement module: deploys Elytra automatically when falling, swaps chestplate back on landing,
 * and can optionally fire fireworks if glide speed drops below a threshold.
 */
public final class AutoElytraModule extends Module {
    private final BooleanSetting autoEquip = addSetting(new BooleanSetting(
            "Auto Equip", "Swap an Elytra into chest slot automatically before deploying", true
    ));
    private final BooleanSetting swapBack = addSetting(new BooleanSetting(
            "Swap Back Chestplate", "Re-equip your best chestplate upon touching the ground", true
    ));
    private final NumberSetting fallTrigger = addSetting(new NumberSetting(
            "Fall Trigger", "Minimum fall distance before auto-deploying Elytra", 2.5, 12.0, 0.5, 4.0, "m"
    ));
    private final BooleanSetting autoRocket = addSetting(new BooleanSetting(
            "Auto Rocket", "Use a firework rocket if horizontal glide speed drops too low", false
    ));
    private final NumberSetting minSpeed = addSetting(new NumberSetting(
            "Min Speed", "Horizontal speed threshold for auto-firework", 0.4, 1.4, 0.05, 0.75, ""
    ), autoRocket::get);

    private boolean equippedByModule;
    private int startGlideCooldownTicks;
    private int rocketCooldownTicks;

    public AutoElytraModule() {
        super("auto_elytra", "AutoElytra", "Auto-deploys Elytra on falls and swaps chestplate back on landing",
                Category.MOVEMENT, Bind.NONE, false);
    }

    public static boolean shouldDeployElytra(
            boolean onGround,
            boolean isFallFlying,
            boolean inWater,
            boolean creativeFlying,
            double fallDistance,
            double velY,
            double triggerDist
    ) {
        if (onGround || isFallFlying || inWater || creativeFlying) {
            return false;
        }
        return fallDistance >= triggerDist && velY < -0.15;
    }

    @Override
    protected void onDisable() {
        equippedByModule = false;
        startGlideCooldownTicks = 0;
        rocketCooldownTicks = 0;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (startGlideCooldownTicks > 0) {
            startGlideCooldownTicks--;
        }
        if (rocketCooldownTicks > 0) {
            rocketCooldownTicks--;
        }
        if (mc == null || mc.player == null || mc.level == null) {
            return;
        }
        LocalPlayer player = mc.player;
        ModuleManager mm = ModuleManager.getInstance();
        FreecamModule freecam = mm.getFreecam();
        if (!player.isAlive() || player.isSpectator() || player.isPassenger()
                || (freecam != null && freecam.isEnabled())
                || (mm.getElytraTarget() != null && mm.getElytraTarget().isActiveCombat())
                || (mm.getAutoMace() != null && mm.getAutoMace().isFlightActive())) {
            return;
        }

        if (player.onGround()) {
            if (equippedByModule && swapBack.get() && ElytraArmorUtil.isWearingElytra(player)) {
                if (ElytraArmorUtil.equipChestplate(mc, player) >= 0) {
                    equippedByModule = false;
                }
            } else if (!ElytraArmorUtil.isWearingElytra(player)) {
                equippedByModule = false;
            }
            return;
        }

        Vec3 vel = player.getDeltaMovement();
        if (shouldDeployElytra(player.onGround(), player.isFallFlying(), player.isInWater(),
                player.getAbilities().flying, player.fallDistance, vel.y, fallTrigger.get())) {
            boolean wearingElytra = ElytraArmorUtil.isWearingElytra(player);
            if (!wearingElytra && autoEquip.get()) {
                int slot = ElytraArmorUtil.findElytraSlot(player.getInventory());
                if (slot >= 0 && ElytraArmorUtil.equipElytra(mc, player, slot) >= 0) {
                    wearingElytra = true;
                    equippedByModule = true;
                }
            }
            if (wearingElytra && startGlideCooldownTicks == 0
                    && !player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                    && mc.getConnection() != null) {
                mc.getConnection().send(new ServerboundPlayerCommandPacket(
                        player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING
                ));
                player.startFallFlying();
                startGlideCooldownTicks = 6;
            }
        }

        if (player.isFallFlying() && autoRocket.get() && rocketCooldownTicks == 0
                && mc.gameMode != null && !player.isUsingItem()
                && !Module.isScreenBlocking(mc, false)) {
            double horizSpeed = Math.hypot(vel.x, vel.z);
            if (horizSpeed < minSpeed.get()) {
                Inventory inv = player.getInventory();
                int fireworkSlot = ElytraArmorUtil.findHotbarItem(inv, Items.FIREWORK_ROCKET);
                if (fireworkSlot >= 0) {
                    int prev = inv.getSelectedSlot();
                    inv.setSelectedSlot(fireworkSlot);
                    InteractionResult res = mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                    if (res.consumesAction()) {
                        SilentRotationManager.recordOwnFireworkBoost(player.getId(), player.tickCount);
                        rocketCooldownTicks = 18;
                    }
                    inv.setSelectedSlot(prev);
                }
            }
        }
    }
}
