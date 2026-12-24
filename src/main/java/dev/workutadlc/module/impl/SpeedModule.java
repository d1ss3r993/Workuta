package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.event.MovementInput;
import dev.workutadlc.event.PlayerSync;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team.CollisionRule;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Port of Dimasik's Speed plus QuickClient Collision / Grim Flag collision profiles.
 * Modes: Grim 72, Collision, Grim Flag, MetaHvH, HVH, Vanilla, Grim73.
 */
public final class SpeedModule extends Module {
    private static final String MODE_GRIM72 = "Grim 72";
    private static final String MODE_COLLISION = "Collision";
    private static final String MODE_GRIM_FLAG = "Grim Flag";
    private static final String MODE_META_HVH = "MetaHvH";
    private static final String MODE_HVH = "HVH";
    private static final String MODE_VANILLA = "Vanilla";
    private static final String MODE_GRIM73 = "Grim73";

    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Horizontal speed profile",
            List.of(MODE_GRIM72, MODE_COLLISION, MODE_GRIM_FLAG, MODE_META_HVH, MODE_HVH, MODE_VANILLA, MODE_GRIM73), MODE_GRIM72
    ));
    private final NumberSetting speed = (NumberSetting) addSetting(new NumberSetting(
            "Speed", "Grim 72 horizontal speed", 0.0, 2.0, 0.1, 0.4, ""
    ), () -> mode.is(MODE_GRIM72));
    private final NumberSetting secondarySpeed = (NumberSetting) addSetting(new NumberSetting(
            "Speed 2", "Grim 72 acceleration multiplier", 1.0, 5.0, 0.1, 3.4, ""
    ), () -> mode.is(MODE_GRIM72));
    private final NumberSetting holyWorldSpeed = (NumberSetting) addSetting(new NumberSetting(
            "HolyWorld Speed", "Elytra glide speed", 0.8, 3.0, 0.05, 1.6, ""
    ), () -> mode.is(MODE_GRIM72));
    private final BooleanSetting autoJump = (BooleanSetting) addSetting(new BooleanSetting(
            "Auto Jump", "Automatically jump while on ground", true
    ), () -> mode.is(MODE_META_HVH) || mode.is(MODE_COLLISION));
    private final BooleanSetting collisionAdaptive = addSetting(new BooleanSetting(
            "Adaptive Speed", "Scale Collision push speed to the number of nearby entities", true
    ), () -> mode.is(MODE_COLLISION));
    private final NumberSetting collisionSpeed = addSetting(new NumberSetting(
            "Collision Speed", "Fixed Collision push speed when Adaptive Speed is off", 0.01, 0.15, 0.01, 0.05, ""
    ), () -> mode.is(MODE_COLLISION) && !collisionAdaptive.get());
    private final NumberSetting grimFlagTimer = addSetting(new NumberSetting(
            "Timer", "Grim Flag timer speed multiplier", 1.0, 3.5, 0.05, 1.7, "x"
    ), () -> mode.is(MODE_GRIM_FLAG));
    private final ModeSetting hvhMode = (ModeSetting) addSetting(new ModeSetting(
            "HVH Mode", "HVH speed calculation", List.of("Default", "Custom"), "Default"
    ), () -> mode.is(MODE_HVH));
    private final NumberSetting hvhSpeed = (NumberSetting) addSetting(new NumberSetting(
            "HVH Speed", "Custom HVH speed", 0.2, 1.05, 0.01, 0.2, ""
    ), () -> mode.is(MODE_HVH) && hvhMode.is("Custom"));
    private final BooleanSetting hvhDamageBoost = (BooleanSetting) addSetting(new BooleanSetting(
            "HVH Damage Boost", "Gain extra speed briefly after taking knockback", false
    ), () -> mode.is(MODE_HVH));
    private final NumberSetting hvhBoostAmount = (NumberSetting) addSetting(new NumberSetting(
            "HVH Boost Amount", "Damage boost amount", 0.1, 5.0, 0.1, 0.7, ""
    ), () -> mode.is(MODE_HVH) && hvhDamageBoost.get());
    private final NumberSetting hvhBoostDuration = (NumberSetting) addSetting(new NumberSetting(
            "HVH Boost Duration", "Damage boost duration", 100, 2000, 100, 700, "ms"
    ), () -> mode.is(MODE_HVH) && hvhDamageBoost.get());
    private final NumberSetting vanillaSpeed = (NumberSetting) addSetting(new NumberSetting(
            "Vanilla Speed", "Vanilla mode speed", 0.3, 2.0, 0.1, 0.5, ""
    ), () -> mode.is(MODE_VANILLA));

    private final NumberSetting dashSpeed = (NumberSetting) addSetting(new NumberSetting(
            "Grim73 Speed", "Grim73 speed (blocks/tick)", 0.1, 100.0, 0.1, 4.3, ""
    ), () -> mode.is(MODE_GRIM73));
    private final NumberSetting dashCount = (NumberSetting) addSetting(new NumberSetting(
            "Dash Count", "Dashes per burst", 1.0, 8.0, 1.0, 4.0, ""
    ), () -> mode.is(MODE_GRIM73));
    private final NumberSetting dashInterval = (NumberSetting) addSetting(new NumberSetting(
            "Dash Interval", "Delay between bursts in seconds", 0.6, 3.0, 0.1, 2.0, "s"
    ), () -> mode.is(MODE_GRIM73));
    private final BooleanSetting autoSwap = (BooleanSetting) addSetting(new BooleanSetting(
            "Auto Swap", "Automatically swap elytra when needed", false
    ), () -> mode.is(MODE_GRIM73));
    private final BooleanSetting disableAfterBoost = (BooleanSetting) addSetting(new BooleanSetting(
            "Disable After Boost", "Disable module after a Grim73 dash", false
    ), () -> mode.is(MODE_GRIM73));
    private final BooleanSetting infiniteBoost = (BooleanSetting) addSetting(new BooleanSetting(
            "Infinite Boost", "Ignore dash interval", false
    ), () -> mode.is(MODE_GRIM73));

    private final Map<Entity, Vec3> lastEntityPositions = new HashMap<>();
    private long lastDashNanos;
    private double smoothedSpeed = 0.4;
    private int dashCooldownTicks;
    private int dashRemaining;
    private double pendingDashSpeed;
    private int grim72Ticks;
    private int elytraCooldown;
    private int savedSlot = -1;
    private boolean dashActive;
    private long lastDamageAt;
    private int hardCollisionTick;
    private double lastSpeedX;
    private double lastSpeedZ;
    private boolean hasLastSpeed;
    private int collisionCount;
    private int prevCollisionCount;
    private int nextCollisionCount;
    private Entity collisionNearest;
    private int grimFlagTicks;
    private float grimFlagTimerMultiplier = 1.0f;

    public SpeedModule() {
        super("speed", "Speed", "Increases horizontal movement speed with Grim 72, Collision, Grim Flag, MetaHvH, HVH, Vanilla and Grim73 modes",
                Category.MOVEMENT, Bind.NONE, false, ModuleTier.RAGE);
    }

    /** Preserved legacy helper used by tests. */
    public static double computeTargetSpeed(String modeName, double speedSetting, boolean onGround, boolean sprinting) {
        double base = sprinting ? 0.2873 : 0.221;
        double mul = Mth.clamp(speedSetting, 1.0, 2.5);
        if ("Matrix".equals(modeName)) {
            mul = Math.min(mul, onGround ? 1.18 : 1.08);
        } else if ("OnGround".equals(modeName) && !onGround) {
            return base;
        }
        return base * mul;
    }

    @Override
    protected void onEnable() {
        resetState();
    }

    @Override
    protected void onDisable() {
        resetState();
    }

    private void resetState() {
        restoreSavedSlot();
        grim72Ticks = 0;
        elytraCooldown = 0;
        dashCooldownTicks = 0;
        dashRemaining = 0;
        dashActive = false;
        hasLastSpeed = false;
        dashRemaining = 0;
        lastEntityPositions.clear();
        collisionCount = 0;
        prevCollisionCount = 0;
        nextCollisionCount = 0;
        collisionNearest = null;
        grimFlagTicks = 0;
        grimFlagTimerMultiplier = 1.0f;
    }

    public boolean isGrimFlagTimerActive() {
        return isEnabled() && mode.is(MODE_GRIM_FLAG);
    }

    public float getGrimFlagTimerMultiplier() {
        return isGrimFlagTimerActive() ? grimFlagTimerMultiplier : 1.0f;
    }

    private boolean canMove(LocalPlayer player) {
        Minecraft mc = Minecraft.getInstance();
        return player != null && mc.level != null && player.connection != null && mc.gui.screen() == null
                && player.isAlive() && !player.isInWater() && !player.isInLava()
                && !player.isFallFlying() && !player.isPassenger() && !player.getAbilities().flying
                && !player.isUsingItem();
    }

    private boolean hasElytraAvailable(LocalPlayer player) {
        return player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA) || findHotbarElytra(player) != -1;
    }

    private int findHotbarElytra(LocalPlayer player) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(Items.ELYTRA)) {
                return i;
            }
        }
        return -1;
    }

    // ---- Input ----

    @Override
    public void onMovementInput(MovementInput input) {
        if (!mode.is(MODE_GRIM73)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (dashRemaining == 0 && canMove(player) && input.getForwardImpulse() > 0.0F && !input.isSneaking()) {
            input.setSprinting(true);
            if (autoJump.get()) {
                input.setJumping(true);
            }
        }
    }

    public boolean shouldPressJump(LocalPlayer player) {
        if (!isEnabled() || player == null) {
            return false;
        }
        if (mode.is(MODE_META_HVH) || mode.is(MODE_COLLISION)) {
            if (!autoJump.get() || !player.onGround() || player.isInWater() || player.isInLava()
                    || player.isFallFlying() || player.isPassenger() || player.getAbilities().flying
                    || player.input == null || player.input.getMoveVector().lengthSquared() <= 0.01f) {
                return false;
            }
            if (mode.is(MODE_COLLISION) && collisionNearest != null && collisionCount != 0) {
                return !(player.getY() + 1.25 - collisionNearest.getY() >= 2.0);
            }
            return true;
        }
        return false;
    }

    // ---- Packet hooks ----

    @Override
    public boolean onPacketReceive(Packet<?> packet) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (mode.is(MODE_GRIM73) && packet instanceof ClientboundPlayerPositionPacket) {
            dashCooldownTicks = 6;
        }
        if (mode.is(MODE_HVH) && hvhDamageBoost.get()
                && packet instanceof ClientboundSetEntityMotionPacket motion
                && player != null && motion.id() == player.getId()) {
            lastDamageAt = System.currentTimeMillis();
        }
        if (mode.is(MODE_GRIM72) && packet instanceof ClientboundPlayerPositionPacket) {
            if ((grim72Ticks & 1) == 1) {
                grim72Ticks++;
            }
        }
        if (mode.is(MODE_GRIM_FLAG) && packet instanceof ClientboundPlayerPositionPacket) {
            if ((grimFlagTicks & 1) == 1) {
                grimFlagTicks++;
            }
            grimFlagTimerMultiplier = 1.0f;
        }
        return false;
    }

    @Override
    public void onSyncPositionPost(LocalPlayer player, PlayerSync sync, boolean positionMatched) {
        if (mode.is(MODE_GRIM72) && !player.isFallFlying() && !player.onGround()
                && player.getDeltaMovement().y < 0.0 && elytraCooldown <= 0 && hasElytraAvailable(player)) {
            if (player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
                if (player.connection != null) {
                    player.connection.send(new ServerboundPlayerCommandPacket(
                            player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
                }
                elytraCooldown = 4;
            } else {
                int slot = findHotbarElytra(player);
                if (slot != -1) {
                    if (savedSlot == -1) {
                        savedSlot = player.getInventory().getSelectedSlot();
                    }
                    if (player.getInventory().getSelectedSlot() != slot) {
                        player.getInventory().setSelectedSlot(slot);
                    } else if (player.connection != null) {
                        player.connection.send(new ServerboundPlayerActionPacket(
                                ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
                        player.connection.send(new ServerboundPlayerCommandPacket(
                                player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
                        player.connection.send(new ServerboundPlayerActionPacket(
                                ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
                        restoreSavedSlot();
                        elytraCooldown = 4;
                    }
                }
            }
        }
    }

    private void restoreSavedSlot() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (savedSlot != -1 && player != null) {
            player.getInventory().setSelectedSlot(savedSlot);
        }
        savedSlot = -1;
    }

    // ---- Tick ----

    @Override
    public void onTick(Minecraft mc) {
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || mc.level == null) {
            return;
        }
        if (elytraCooldown > 0) {
            elytraCooldown--;
        }
        if (dashCooldownTicks > 0) {
            dashCooldownTicks--;
        }
        if (mode.is(MODE_META_HVH)) {
            tickMetaHvH(player);
        } else if (mode.is(MODE_HVH)) {
            tickHvH(player);
        } else if (mode.is(MODE_VANILLA)) {
            tickVanilla(player);
        } else if (mode.is(MODE_GRIM72)) {
            tickGrim72(player);
        } else if (mode.is(MODE_GRIM73)) {
            tickGrim73(mc, player);
        }
    }

    @Override
    public void onSyncPosition(LocalPlayer player, PlayerSync sync) {
        if (player == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mode.is(MODE_COLLISION)) {
            tickCollision(mc, player);
        } else if (mode.is(MODE_GRIM_FLAG)) {
            tickGrimFlag(player);
        }
    }

    private static double[] inputDir(LocalPlayer player, double speed) {
        if (player.input == null) {
            return null;
        }
        var mv = player.input.getMoveVector();
        double len = Math.hypot(mv.x, mv.y);
        if (len < 1.0E-4) {
            return null;
        }
        double forward = mv.y / len;
        double left = mv.x / len;
        double yaw = Math.toRadians(player.getYRot());
        double dx = (-Math.sin(yaw) * forward + Math.cos(yaw) * left) * speed;
        double dz = (Math.cos(yaw) * forward + Math.sin(yaw) * left) * speed;
        return new double[]{dx, dz};
    }

    private static void setHorizontal(LocalPlayer player, double dx, double dz) {
        Vec3 vel = player.getDeltaMovement();
        player.setDeltaMovement(dx, vel.y, dz);
    }

    private static double overlaySpeedFactor(LocalPlayer player, double baseDefault, boolean applyModifiers) {
        if (!applyModifiers) {
            return baseDefault;
        }
        MobEffectInstance speedEff = player.getEffect(MobEffects.SPEED);
        MobEffectInstance slowEff = player.getEffect(MobEffects.SLOWNESS);
        return 1.0;
    }

    private static boolean hasSpecialOffhandName(LocalPlayer player) {
        String name = player.getOffhandItem().getHoverName().getString();
        return name.contains("Шар Геракла 2") || name.contains("Шар CHAMPION") || name.contains("Шар GOD")
                || name.contains("Талисман Венома") || name.contains("КУБИК-РУБИК");
    }

    private static boolean hasSpeedArmorHead(LocalPlayer player) {
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (head.isEmpty() || !head.is(Items.PLAYER_HEAD)) {
            return false;
        }
        ItemAttributeModifiers modifiers = head.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (modifiers != null) {
            for (ItemAttributeModifiers.Entry entry : modifiers.modifiers()) {
                String attribute = entry.attribute().unwrapKey().map(k -> k.identifier().toString()).orElse("").toLowerCase(Locale.ROOT);
                double amount = entry.modifier().amount();
                if ((attribute.contains("armor")) && (amount == 3.0 || amount == 3.5)) {
                    return true;
                }
            }
        }
        CustomData custom = head.get(DataComponents.CUSTOM_DATA);
        if (custom != null) {
            var listOpt = custom.copyTag().getList("AttributeModifiers");
            if (listOpt.isPresent()) {
                for (var element : (net.minecraft.nbt.ListTag) listOpt.get()) {
                    if (element instanceof net.minecraft.nbt.CompoundTag tag) {
                        String attribute = tag.getString("AttributeName").orElse("").toLowerCase(Locale.ROOT);
                        double amount = tag.getDouble("Amount").orElse(0.0);
                        if (attribute.contains("armor") && (amount == 3.0 || amount == 3.5)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private void tickHvH(LocalPlayer player) {
        if (player.getAbilities().flying || player.isFallFlying()) {
            return;
        }
        MobEffectInstance speedEff = player.getEffect(MobEffects.SPEED);
        MobEffectInstance slowEff = player.getEffect(MobEffects.SLOWNESS);
        boolean special = hasSpecialOffhandName(player);
        float target;
        if (hvhMode.is("Custom")) {
            target = hvhSpeed.getFloat();
        } else if (speedEff != null && speedEff.getAmplifier() == 2) {
            target = special ? 0.49665F : 0.41598004F;
        } else if (speedEff != null && speedEff.getAmplifier() == 1) {
            target = special ? 0.43F : 0.36F;
        } else {
            target = special ? 0.2924F : 0.24480002F;
        }
        if (slowEff != null) {
            target *= 0.835F;
        }
        if (!player.onGround()) {
            target *= 1.435F;
        }
        if (hvhDamageBoost.get() && System.currentTimeMillis() - lastDamageAt <= (long) hvhBoostDuration.get()) {
            target += hvhBoostAmount.getFloat() / 10.0F;
        }
        if (hasSpeedArmorHead(player)) {
            target /= 1.3F;
        }
        double[] dir = inputDir(player, target);
        if (dir != null) {
            setHorizontal(player, dir[0], dir[1]);
        }
    }

    private void tickMetaHvH(LocalPlayer player) {
        if (player.getAbilities().flying) {
            return;
        }
        MobEffectInstance speedEff = player.getEffect(MobEffects.SPEED);
        float target;
        if (speedEff != null) {
            switch (speedEff.getAmplifier()) {
                case 0 -> target = 0.452154F;
                case 1 -> target = 0.520174F;
                default -> target = 0.591416F;
            }
        } else {
            target = 0.358F;
        }
        if (!player.isFallFlying() && !player.isInWater() && !player.isEyeInFluid(FluidTags.WATER) && !player.onGround()) {
            double[] dir = inputDir(player, target);
            if (dir != null) {
                setHorizontal(player, dir[0], dir[1]);
            }
        }
    }

    private void tickVanilla(LocalPlayer player) {
        if (player.getAbilities().flying || player.isFallFlying() || player.isPassenger()) {
            return;
        }
        if (player.onGround()) {
            Vec3 vel = player.getDeltaMovement();
            player.setDeltaMovement(0.0, vel.y, 0.0);
            hasLastSpeed = false;
            return;
        }
        double yawRad = Math.toRadians(player.getYRot());
        double dirX = -Math.sin(yawRad);
        double dirZ = Math.cos(yawRad);
        double speedValue = vanillaSpeed.get();
        double targetX = dirX * speedValue;
        double targetZ = dirZ * speedValue;
        boolean inLiquid = player.isInWater() || player.isInLava();
        if (!player.onGround() || inLiquid) {
            double currentX = hasLastSpeed ? lastSpeedX : player.getDeltaMovement().x;
            double currentZ = hasLastSpeed ? lastSpeedZ : player.getDeltaMovement().z;
            double horizontal = Math.hypot(currentX, currentZ);
            double alignment = horizontal < 1.0E-4 ? 1.0 : (currentX * dirX + currentZ * dirZ) / horizontal;
            double alignThreshold = inLiquid ? 0.97 : 0.7;
            double maxDelta = inLiquid ? 0.02 : 0.08;
            if (alignment < alignThreshold) {
                double diffX = targetX - currentX;
                double diffZ = targetZ - currentZ;
                double diffLen = Math.hypot(diffX, diffZ);
                if (diffLen > maxDelta) {
                    targetX = currentX + diffX / diffLen * maxDelta;
                    targetZ = currentZ + diffZ / diffLen * maxDelta;
                }
            }
        }
        hasLastSpeed = true;
        lastSpeedX = targetX;
        lastSpeedZ = targetZ;
        setHorizontal(player, targetX, targetZ);
    }

    private void tickGrim72(LocalPlayer player) {
        if (player.isFallFlying() || player.isPassenger() || player.getAbilities().flying) {
            return;
        }
        double target = speed.get();
        double[] dir = inputDir(player, target);
        if (dir != null) {
            setHorizontal(player, dir[0], dir[1]);
        }
        grim72Ticks++;
        if (grim72Ticks > 3) {
            double vertical = 0.03;
            if ((grim72Ticks & 1) == 0) {
                Vec3 vel = player.getDeltaMovement();
                player.setDeltaMovement(vel.x, vel.y + 0.03, vel.z);
                vertical = player.onGround() ? 0.085 : 0.03;
            }
            double yawRad = Math.toRadians(player.getYRot());
            double moveX = -Math.sin(yawRad + Math.PI / 2.0);
            double moveZ = Math.cos(yawRad + Math.PI / 2.0);
            Vec3 vel = player.getDeltaMovement();
            player.setDeltaMovement(vel.x + moveX * vertical, vel.y, vel.z + moveZ * vertical);
        }
    }

    private static final double COLLISION_BASE = 0.08;
    private static final double COLLISION_DRAG = 0.98;
    private static final double COLLISION_MIN_SPEED = 0.05;

    private void tickCollision(Minecraft mc, LocalPlayer player) {
        prevCollisionCount = collisionCount;
        collisionCount = 0;
        nextCollisionCount = 0;
        List<Entity> entities = nearbyPushableEntities(mc, player);
        if (entities.isEmpty()) {
            collisionNearest = null;
            return;
        }
        AABB swept = sweptBox(
                player.xo, player.yo, player.zo,
                player.getX(), player.getY(), player.getZ()
        );
        collisionCount = countIntersections(player, entities, swept);
        collisionNearest = pickNearestEntity(player, entities, swept);
        int count = Math.max(prevCollisionCount, collisionCount);
        Vec3 push = collisionVector(player, count);
        nextCollisionCount = countIntersections(player, entities, futureSweptBox(player, push));
        if (nextCollisionCount > count) {
            Vec3 alt = collisionVector(player, nextCollisionCount);
            if (countIntersections(player, entities, futureSweptBox(player, alt)) >= nextCollisionCount) {
                count = nextCollisionCount;
                push = alt;
            }
        }
        if (count != 0) {
            Vec3 vel = player.getDeltaMovement();
            player.setDeltaMovement(vel.x + push.x, vel.y, vel.z + push.z);
        }
    }

    private void tickGrimFlag(LocalPlayer player) {
        grimFlagTimerMultiplier = grimFlagTimer.getFloat();
        if (grimFlagTicks > 3) {
            if ((grimFlagTicks & 1) == 0) {
                Vec3 vel = player.getDeltaMovement();
                player.setDeltaMovement(vel.x, vel.y + 0.03, vel.z);
            }
            double[] dir = collisionInputDirection(player);
            if (dir[0] != 0.0 || dir[1] != 0.0) {
                double step = (grimFlagTicks & 1) == 0 && player.onGround() ? 0.065 : 0.029;
                Vec3 vel = player.getDeltaMovement();
                player.setDeltaMovement(vel.x + dir[0] * step, vel.y, vel.z + dir[1] * step);
            }
        }
        grimFlagTicks++;
        if ((grimFlagTicks & 1) == 0) {
            grimFlagTimerMultiplier = 0.2f;
            if (player.connection != null) {
                player.connection.send(new ServerboundPlayerCommandPacket(
                        player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING
                ));
            }
        }
    }

    private List<Entity> nearbyPushableEntities(Minecraft mc, LocalPlayer player) {
        if (mc.level == null || player.isPassenger() || player.isSpectator()) {
            return List.of();
        }
        Vec3 vel = player.getDeltaMovement();
        AABB area = sweptBox(
                player.xo, player.yo, player.zo,
                player.getX(), player.getY(), player.getZ()
        ).inflate(1.0 + Math.hypot(vel.x, vel.z));
        return mc.level.getEntities(player, area, entity -> isPushableCollisionEntity(player, entity));
    }

    private static boolean isPushableCollisionEntity(LocalPlayer player, Entity entity) {
        if (entity instanceof ArmorStand || entity instanceof Bat || entity instanceof Parrot) {
            return false;
        }
        if (!(entity instanceof LivingEntity) && !(entity instanceof AbstractBoat) && !(entity instanceof AbstractMinecart)) {
            return false;
        }
        PlayerTeam otherTeam = entity.getTeam();
        PlayerTeam ownTeam = player.getTeam();
        CollisionRule otherRule = otherTeam == null ? CollisionRule.ALWAYS : otherTeam.getCollisionRule();
        CollisionRule ownRule = ownTeam == null ? CollisionRule.ALWAYS : ownTeam.getCollisionRule();
        if (otherRule == CollisionRule.NEVER || ownRule == CollisionRule.NEVER) {
            return false;
        }
        if (otherTeam != null && otherTeam.equals(ownTeam)) {
            return otherRule != CollisionRule.PUSH_OWN_TEAM && ownRule != CollisionRule.PUSH_OWN_TEAM;
        }
        return otherRule != CollisionRule.PUSH_OTHER_TEAMS && ownRule != CollisionRule.PUSH_OTHER_TEAMS;
    }

    private static AABB collisionBoxAt(double x, double y, double z) {
        return new AABB(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3);
    }

    private static AABB sweptBox(double x0, double y0, double z0, double x1, double y1, double z1) {
        return collisionBoxAt(x0, y0, z0)
                .minmax(collisionBoxAt(x1, y1, z1).inflate(2.0E-4))
                .inflate(0.2);
    }

    private static AABB entitySweptBox(Entity entity) {
        AABB box = entity.getBoundingBox();
        return box.minmax(box.move(
                entity.xo - entity.getX(),
                entity.yo - entity.getY(),
                entity.zo - entity.getZ()
        ));
    }

    private static AABB futureSweptBox(LocalPlayer player, Vec3 push) {
        Vec3 velocity = player.getDeltaMovement().add(push);
        double x = player.getX();
        double y = player.getY();
        double z = player.getZ();
        return sweptBox(x, y, z, x + velocity.x, y + velocity.y, z + velocity.z);
    }

    private static int countIntersections(LocalPlayer player, List<Entity> entities, AABB box) {
        int count = 0;
        for (Entity entity : entities) {
            if (box.intersects(entitySweptBox(entity))) {
                count++;
            }
        }
        return count;
    }

    private static Entity pickNearestEntity(LocalPlayer player, List<Entity> entities, AABB box) {
        Entity intersecting = null;
        Entity nearest = null;
        double bestIntersectDist = Double.MAX_VALUE;
        double bestNearDist = Double.MAX_VALUE;
        for (Entity entity : entities) {
            double nearDist = entity.distanceToSqr(player.position());
            if (nearDist < bestNearDist) {
                bestNearDist = nearDist;
                nearest = entity;
            }
            if (box.intersects(entitySweptBox(entity))) {
                Vec3 delta = collisionDelta(player, entity);
                double dist = Math.hypot(delta.x, delta.z);
                if (dist < bestIntersectDist) {
                    bestIntersectDist = dist;
                    intersecting = entity;
                }
            }
        }
        return intersecting != null ? intersecting : nearest;
    }

    private static Vec3 collisionDelta(LocalPlayer player, Entity entity) {
        Vec3 pvel = player.getDeltaMovement();
        Vec3 evel = new Vec3(entity.getX() - entity.xo, entity.getY() - entity.yo, entity.getZ() - entity.zo);
        return new Vec3(
                entity.getX() - player.getX() + (evel.x - pvel.x) * 2.0,
                0.0,
                entity.getZ() - player.getZ() + (evel.z - pvel.z) * 2.0
        );
    }

    private static double[] collisionInputDirection(LocalPlayer player) {
        Vec3 vel = player.getDeltaMovement();
        double horiz = Math.hypot(vel.x, vel.z);
        boolean moving = horiz >= COLLISION_MIN_SPEED;
        Vec2 move = player.input != null ? player.input.getMoveVector() : Vec2.ZERO;
        if (move.x == 0.0f && move.y == 0.0f) {
            return moving ? new double[]{vel.x / horiz, vel.z / horiz} : new double[]{0.0, 0.0};
        }
        double yaw = movementInputYaw(player.getYRot(), move.y, move.x);
        double inputX = -Math.sin(yaw);
        double inputZ = Math.cos(yaw);
        if (!moving) {
            return new double[]{inputX, inputZ};
        }
        double bx = vel.x / horiz * 0.5 + inputX * 0.5;
        double bz = vel.z / horiz * 0.5 + inputZ * 0.5;
        double len = Math.hypot(bx, bz);
        return len < 1.0E-4 ? new double[]{inputX, inputZ} : new double[]{bx / len, bz / len};
    }

    private static double movementInputYaw(float yawDeg, float forward, float strafe) {
        float yaw = yawDeg;
        if (forward < 0.0f) {
            yaw += 180.0f;
        }
        float scale = 1.0f;
        if (forward < 0.0f) {
            scale = -0.5f;
        }
        if (forward > 0.0f) {
            scale = 0.5f;
        }
        if (strafe > 0.0f) {
            yaw -= 90.0f * scale;
        }
        if (strafe < 0.0f) {
            yaw += 90.0f * scale;
        }
        return Math.toRadians(yaw);
    }

    private Vec3 collisionVector(LocalPlayer player, int count) {
        if (count == 0) {
            return Vec3.ZERO;
        }
        double base = COLLISION_BASE * count * COLLISION_DRAG;
        double[] dir = collisionInputDirection(player);
        double desiredX = 0.0;
        double desiredZ = 0.0;
        if (dir[0] != 0.0 || dir[1] != 0.0) {
            double scale = collisionAdaptive.get()
                    ? base / Math.max(Math.abs(dir[0]), Math.abs(dir[1]))
                    : collisionSpeed.get();
            desiredX = dir[0] * scale;
            desiredZ = dir[1] * scale;
        }
        LivingEntity auraTarget = null;
        KillAuraModule killAura = ModuleManager.getInstance().getKillAura();
        if (killAura != null && killAura.isEnabled()) {
            LivingEntity candidate = killAura.getActiveTarget();
            if (candidate != null && candidate != player && candidate.isAlive()) {
                auraTarget = candidate;
            }
        }
        Entity focus = auraTarget != null ? auraTarget : collisionNearest;
        if (focus == null) {
            return new Vec3(Mth.clamp(desiredX, -base, base), 0.0, Mth.clamp(desiredZ, -base, base));
        }
        Vec3 delta = collisionDelta(player, focus);
        double threshold = ((0.6 + focus.getBbWidth()) * 0.5 + 0.2) * (auraTarget != null ? 0.9 : 1.1);
        return new Vec3(
                clampCollision(desiredX, delta.x, threshold, base),
                0.0,
                clampCollision(desiredZ, delta.z, threshold, base)
        );
    }

    private static double clampCollision(double desired, double delta, double threshold, double base) {
        double low = Mth.clamp((delta - threshold) / 2.0, -base, base);
        double high = Mth.clamp((delta + threshold) / 2.0, -base, base);
        return Mth.clamp(desired, low, high);
    }

    private void tickGrim73(Minecraft mc, LocalPlayer player) {
        if (player.isInWater() || player.isInLava() || player.isFallFlying() || player.isPassenger()
                || player.getAbilities().flying || mc.gui.screen() != null || !player.isAlive()) {
            return;
        }
        double horizontal = player.getDeltaMovement().horizontalDistance();
        double target = dashSpeed.get();
        if (dashCooldownTicks <= 0 && horizontal < target) {
            long now = System.nanoTime();
            long interval = (long) (dashInterval.get() * 1.0E9);
            if (infiniteBoost.get() || lastDashNanos == 0L || now - lastDashNanos >= interval) {
                double baseSpeed = Math.max(0.4, smoothedSpeed);
                double remaining = target - horizontal;
                if (remaining >= baseSpeed) {
                    int bursts = Math.min((int) dashCount.get(), Math.max(1, (int) Math.floor(remaining / Math.max(0.05, baseSpeed))));
                    double[] dir = inputDir(player, target);
                    if (dir != null) {
                        setHorizontal(player, dir[0], dir[1]);
                        lastDashNanos = now;
                        dashCooldownTicks = 4;
                        if (disableAfterBoost.get()) {
                            setEnabled(false);
                        }
                    }
                }
            }
        }
    }

    public ModeSetting getModeSetting() {
        return mode;
    }
}
