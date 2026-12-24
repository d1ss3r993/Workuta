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
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.util.SilentPacketSender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockChangedAckPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Port of Dimasik's Jesus: walk on water.
 * Modes: MetaHvH (boots + jump-key water walking with auto boost) and ReallyWorld (lily pad prediction).
 */
public final class JesusModule extends Module {
    private static final String MODE_META_HVH = "MetaHvH";
    private static final String MODE_REALLY_WORLD = "ReallyWorld";

    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Water walking mode", List.of(MODE_META_HVH, MODE_REALLY_WORLD), MODE_META_HVH
    ));
    private final MultiSelectSetting extras = (MultiSelectSetting) addSetting(new MultiSelectSetting(
            "Extras", "Additional MetaHvH features", List.of("Auto Boost"), Set.of("Auto Boost")
    ), () -> mode.is(MODE_META_HVH));
    private final NumberSetting autobsStrength = (NumberSetting) addSetting(new NumberSetting(
            "Auto Boost Strength", "Auto boost speed bonus", 0.05, 1.5, 0.01, 0.1, ""
    ), () -> mode.is(MODE_META_HVH) && extras.isSelected("Auto Boost"));
    private final NumberSetting boostDuration = (NumberSetting) addSetting(new NumberSetting(
            "Boost Duration", "Auto boost duration in ms", 200, 1000, 50, 300, "ms"
    ), () -> mode.is(MODE_META_HVH) && extras.isSelected("Auto Boost"));
    private final NumberSetting boostInterval = (NumberSetting) addSetting(new NumberSetting(
            "Boost Interval", "Delay between auto boosts in ms", 800, 2000, 50, 1200, "ms"
    ), () -> mode.is(MODE_META_HVH) && extras.isSelected("Auto Boost"));
    private final NumberSetting antiFlag = (NumberSetting) addSetting(new NumberSetting(
            "Anti-Flag", "No-boost window after setback in ms", 2000, 15000, 500, 4000, "ms"
    ), () -> mode.is(MODE_META_HVH) && extras.isSelected("Auto Boost"));

    private long boostIntervalAt;
    private long boostUntil;
    private float boostAmount;
    private long lastModifierCacheAt;
    private boolean pendingPostSetback;
    private float cachedOffhandSpeed;
    private float cachedHelmetSlow;
    private long setbackAt;
    private float lastOffhandSpeed;
    private float lastHelmetSlow;
    private int restoreJumpTicks = 5;
    private boolean jumpKeyOverridden;
    private Boolean savedJumpDown;

    // ReallyWorld lily pad prediction state
    private final Map<BlockPos, BlockState> clientLilyPads = new ConcurrentHashMap<>();
    private final Map<BlockPos, Integer> lilyPadTicks = new ConcurrentHashMap<>();
    private ClientLevel lilyLevel;
    private float lilyYaw;
    private float lilyPitch;
    private int lilyPlacedTick = -1;
    private int lilyLastPacketTick = -1;
    private int lilyPredictionSequence = -1;
    private boolean lilyAckSeen;
    private boolean lilyActiveFlag;
    private boolean lilyPlacedBadge;
    private int lilyTickCountdown;

    public JesusModule() {
        super("jesus", "Jesus", "Walks, skims or bounces across water and lava surfaces",
                Category.MOVEMENT, Bind.NONE, false, ModuleTier.RAGE);
    }

    /** Preserved legacy helper used by tests. */
    public static double computeSurfaceVy(
            String modeName,
            boolean inLiquid,
            boolean sneaking,
            boolean pauseSneak,
            double curVy
    ) {
        if (!inLiquid || (pauseSneak && sneaking)) {
            return curVy;
        }
        return switch (modeName) {
            case "Dolphin" -> Math.max(curVy, 0.34);
            case "Matrix" -> 0.11;
            default -> 0.18;
        };
    }

    @Override
    protected void onEnable() {
        resetState();
    }

    @Override
    protected void onDisable() {
        resetState();
        super.onDisable();
    }

    private void resetState() {
        restoreJumpKey();
        revertAllLilyPads();
        clientLilyPads.clear();
        lilyPadTicks.clear();
        lilyLevel = null;
        lilyPlacedTick = -1;
        lilyLastPacketTick = -1;
        lilyPredictionSequence = -1;
        lilyAckSeen = false;
        lilyActiveFlag = false;
        boostAmount = 0.0F;
        boostUntil = 0L;
        lastModifierCacheAt = 0L;
        lastOffhandSpeed = 0.0F;
        lastHelmetSlow = 0.0F;
        pendingPostSetback = false;
        setbackAt = 0L;
        restoreJumpTicks = 5;
    }

    // ---- Packet hooks ----

    @Override
    public boolean onPacketReceive(Packet<?> packet) {
        Minecraft mc = Minecraft.getInstance();
        if (packet instanceof ClientboundPlayerPositionPacket) {
            setbackAt = System.currentTimeMillis();
            boostAmount = 0.0F;
            restoreJumpTicks = 5;
            pendingPostSetback = true;
        }
        if (mode.is(MODE_REALLY_WORLD) && lilyActiveFlag) {
            if (packet instanceof ClientboundBlockChangedAckPacket ack && ack.sequence() >= lilyPredictionSequence) {
                lilyAckSeen = true;
            }
            if (packet instanceof ClientboundBlockUpdatePacket update) {
                BlockPos pos = update.getPos();
                if (clientLilyPads.containsKey(pos)) {
                    clientLilyPads.put(pos, update.getBlockState());
                }
            }
        }
        return false;
    }

    @Override
    public boolean onPacketSend(Packet<?> packet) {
        return false;
    }

    @Override
    public void onMovementInput(MovementInput input) {
        if (mode.is(MODE_REALLY_WORLD) && Minecraft.getInstance().player != null
                && Minecraft.getInstance().gui.screen() == null
                && input.getForwardImpulse() > 0.0F && !input.isSneaking()) {
            input.setSprinting(true);
        }
    }

    @Override
    public void onSyncPosition(LocalPlayer player, PlayerSync sync) {
        if (mode.is(MODE_META_HVH)) {
            if (pendingPostSetback) {
                pendingPostSetback = false;
            }
            applyWaterJumpKey(player);
        } else if (mode.is(MODE_REALLY_WORLD) && lilyPlacedTick == player.tickCount) {
            sync.setYaw(lilyYaw);
            sync.setPitch(lilyPitch);
        }
    }

    // ---- Tick ----

    @Override
    public void onTick(Minecraft mc) {
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || mc.level == null) {
            return;
        }
        if (mode.is(MODE_META_HVH)) {
            tickMetaHvH(mc, player, mc.level);
        } else if (mode.is(MODE_REALLY_WORLD)) {
            tickReallyWorld(mc, player, mc.level);
        }
    }

    private boolean inWaterBlock(LocalPlayer player, ClientLevel level) {
        return level.getBlockState(player.blockPosition()).is(Blocks.WATER);
    }

    private boolean hasBoots(LocalPlayer player) {
        ItemStack boots = player.getItemBySlot(EquipmentSlot.FEET);
        return boots != null && !boots.isEmpty();
    }

    private boolean slowResistanceOk(LocalPlayer player) {
        MobEffectInstance slow = player.getEffect(MobEffects.SLOWNESS);
        int amp = slow != null ? slow.getAmplifier() + 1 : 0;
        return amp < 4;
    }

    private boolean hasDolphinsGrace(LocalPlayer player) {
        return player.hasEffect(MobEffects.DOLPHINS_GRACE);
    }

    private boolean inWaterSurfaceWithBoots(LocalPlayer player, ClientLevel level) {
        return inWaterBlock(player, level) && hasBoots(player) && slowResistanceOk(player) && !player.isSwimming();
    }

    private void tickMetaHvH(Minecraft mc, LocalPlayer player, ClientLevel level) {
        boolean active = inWaterSurfaceWithBoots(player, level);
        if (active) {
            float intervals = antiFlag.getFloat();
            boolean inAntiFlag = intervals > 0.0F && System.currentTimeMillis() - setbackAt < intervals;
            if (!inAntiFlag) {
                runAutoBoost(player);
            } else {
                boostAmount = 0.0F;
            }
            float speed = computeMoveSpeed(player);
            if (active) {
                Vec3 vel = player.getDeltaMovement();
                double[] dir = inputDirection(player, speed);
                if (player.input != null) {
                    Vec2Like mv = inputVector(player);
                    if (mv.len < 1.0E-4) {
                        player.setDeltaMovement(0.0, vel.y, 0.0);
                    } else {
                        player.setDeltaMovement(dir[0], vel.y, dir[1]);
                    }
                }
                player.setDeltaMovement(player.getDeltaMovement().x, -0.01, player.getDeltaMovement().z);
            }
            setWaterJumpKey(true);
        } else {
            restoreJumpKeyIfNeeded(mc);
        }
    }

    private static final class Vec2Like {
        float x;
        float y;
        float len;
    }

    private static Vec2Like inputVector(LocalPlayer player) {
        Vec2Like out = new Vec2Like();
        if (player.input == null) {
            return out;
        }
        var mv = player.input.getMoveVector();
        out.x = mv.x;
        out.y = mv.y;
        out.len = (float) Math.hypot(mv.x, mv.y);
        return out;
    }

    private static double[] inputDirection(LocalPlayer player, double speed) {
        Vec2Like mv = inputVector(player);
        if (mv.len < 1.0E-4) {
            return new double[]{0.0, 0.0};
        }
        double forward = mv.y / mv.len;
        double left = mv.x / mv.len;
        double yaw = Math.toRadians(player.getYRot());
        double dx = (-Math.sin(yaw) * forward + Math.cos(yaw) * left) * speed;
        double dz = (Math.cos(yaw) * forward + Math.sin(yaw) * left) * speed;
        return new double[]{dx, dz};
    }

    private void applyWaterJumpKey(LocalPlayer player) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        boolean active = inWaterSurfaceWithBoots(player, mc.level);
        if (active) {
            setWaterJumpKey(true);
        }
    }

    private void setWaterJumpKey(boolean down) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options == null || mc.options.keyJump == null) {
            return;
        }
        if (down) {
            if (savedJumpDown == null) {
                savedJumpDown = mc.options.keyJump.isDown();
            }
            mc.options.keyJump.setDown(true);
            jumpKeyOverridden = true;
        }
    }

    private void restoreJumpKeyIfNeeded(Minecraft mc) {
        if (!jumpKeyOverridden) {
            return;
        }
        restoreJumpTicks--;
        if (restoreJumpTicks <= 0) {
            restoreJumpKey();
            restoreJumpTicks = 5;
        }
    }

    private void restoreJumpKey() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options != null && mc.options.keyJump != null && savedJumpDown != null) {
            mc.options.keyJump.setDown(savedJumpDown);
        }
        savedJumpDown = null;
        jumpKeyOverridden = false;
    }

    private void runAutoBoost(LocalPlayer player) {
        if (!extras.isSelected("Auto Boost") || hasDolphinsGrace(player)) {
            boostAmount = 0.0F;
            return;
        }
        long now = System.currentTimeMillis();
        long interval = pendingPostSetback ? 1500L : (long) boostInterval.get();
        if (now - boostIntervalAt >= interval) {
            boostIntervalAt = now;
            boostUntil = now + (long) boostDuration.get();
            boostAmount = autobsStrength.getFloat();
            pendingPostSetback = false;
        }
        if (boostUntil > 0L && now >= boostUntil) {
            boostAmount = 0.0F;
        }
    }

    private float effectBonus(LocalPlayer player, Holder<MobEffect> effect, float perLevel) {
        MobEffectInstance instance = player.getEffect(effect);
        return instance != null ? perLevel * (float) (instance.getAmplifier() + 1) : 0.0F;
    }

    private float computeMoveSpeed(LocalPlayer player) {
        if (hasDolphinsGrace(player)) {
            return 2.1F;
        }
        long now = System.currentTimeMillis();
        if (now - lastModifierCacheAt >= 30L) {
            lastOffhandSpeed = offhandSpeedBonus(player);
            lastHelmetSlow = helmetSlowness(player);
            lastModifierCacheAt = now;
        }
        float speed = 0.36F;
        speed *= 1.0F + lastOffhandSpeed;
        speed -= speed * effectBonus(player, MobEffects.SPEED, 0.2F);
        speed -= speed * effectBonus(player, MobEffects.SLOWNESS, 0.15F);
        speed -= speed * lastHelmetSlow * 1.25F;
        if (boostAmount == 0.0F && isSpecialPlayerHead(player.getItemBySlot(EquipmentSlot.HEAD))) {
            speed *= 0.8F;
        }
        if (boostUntil > 0L && now < boostUntil) {
            float bonus = boostAmount;
            MobEffectInstance speedEffect = player.getEffect(MobEffects.SPEED);
            if (speedEffect != null && speedEffect.getAmplifier() >= 2) {
                bonus *= 0.9445F;
            }
            bonus *= 1.012F + lastOffhandSpeed * 0.595F;
            bonus += bonus * effectBonus(player, MobEffects.SPEED, 0.2F);
            bonus -= bonus * effectBonus(player, MobEffects.SLOWNESS, 0.15F);
            bonus -= bonus * lastHelmetSlow * 1.25F;
            speed += bonus;
        }
        return speed;
    }

    private static float readMovementSpeedModifier(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0.0F;
        }
        float result = 0.0F;
        ItemAttributeModifiers modifiers = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (modifiers != null) {
            for (ItemAttributeModifiers.Entry entry : modifiers.modifiers()) {
                String attribute = entry.attribute().unwrapKey().map(k -> k.identifier().toString()).orElse("");
                if (isMovementSpeedAttribute(attribute)) {
                    double amount = entry.modifier().amount();
                    int op = switch (entry.modifier().operation()) {
                        case ADD_VALUE -> 0;
                        case ADD_MULTIPLIED_BASE -> 1;
                        case ADD_MULTIPLIED_TOTAL -> 2;
                    };
                    if (op == 0) {
                        result += (float) (amount / 0.1);
                    } else {
                        result += (float) amount;
                    }
                }
            }
        }
        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData != null) {
            var tag = customData.copyTag();
            var listOpt = tag.getList("AttributeModifiers");
            if (listOpt.isPresent()) {
                for (var element : (net.minecraft.nbt.ListTag) listOpt.get()) {
                    if (element instanceof net.minecraft.nbt.CompoundTag entry) {
                        String attribute = entry.getString("AttributeName").orElse("");
                        if (isMovementSpeedAttribute(attribute)) {
                            double amount = entry.getDouble("Amount").orElse(0.0);
                            int op = entry.getInt("Operation").orElse(0);
                            result += op == 0 ? (float) (amount / 0.1) : (float) amount;
                        }
                    }
                }
            }
        }
        return result;
    }

    private static boolean isMovementSpeedAttribute(String attribute) {
        String a = attribute.toLowerCase(Locale.ROOT);
        return a.equals("minecraft:generic.movement_speed") || a.equals("minecraft:movement_speed")
                || a.equals("generic.movement_speed") || a.endsWith(":movement_speed");
    }

    private static float offhandSpeedBonus(LocalPlayer player) {
        ItemStack offhand = player.getOffhandItem();
        return offhand.isEmpty() ? 0.0F : readMovementSpeedModifier(offhand);
    }

    private static float helmetSlowness(LocalPlayer player) {
        ItemStack helmet = player.getItemBySlot(EquipmentSlot.HEAD);
        if (helmet == null || helmet.isEmpty()) {
            return 0.0F;
        }
        ItemAttributeModifiers modifiers = helmet.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (modifiers != null) {
            for (ItemAttributeModifiers.Entry entry : modifiers.modifiers()) {
                String attribute = entry.attribute().unwrapKey().map(k -> k.identifier().toString()).orElse("").toLowerCase(Locale.ROOT);
                if (isMovementSpeedAttribute(attribute) && entry.modifier().amount() < 0.0) {
                    return (float) Math.abs(entry.modifier().amount());
                }
            }
        }
        return 0.0F;
    }

    private static boolean isSpecialPlayerHead(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.is(Items.PLAYER_HEAD)) {
            return false;
        }
        boolean armor = false;
        boolean toughness = false;
        boolean damage = false;
        ItemAttributeModifiers modifiers = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (modifiers != null) {
            for (ItemAttributeModifiers.Entry entry : modifiers.modifiers()) {
                String attribute = entry.attribute().unwrapKey().map(k -> k.identifier().toString()).orElse("").toLowerCase(Locale.ROOT);
                double amount = entry.modifier().amount();
                if (attribute.contains("armor_toughness") && amount == 3.0) {
                    toughness = true;
                } else if (attribute.contains("attack_damage") && amount == 3.0) {
                    damage = true;
                } else if (attribute.contains("armor") && amount == 3.5) {
                    armor = true;
                }
            }
        }
        return armor && toughness && damage;
    }

    // ---- ReallyWorld lily pad prediction ----

    private boolean canUseLilyPads(LocalPlayer player) {
        Minecraft mc = Minecraft.getInstance();
        return player != null && lilyLevel == mc.level && mc.gameMode != null && player.connection != null
                && !player.isPassenger() && !player.isFallFlying() && !player.getAbilities().flying
                && !player.isShiftKeyDown() && !player.isUnderWater();
    }

    private void tickReallyWorld(Minecraft mc, LocalPlayer player, ClientLevel level) {
        if (lilyLevel != level) {
            clientLilyPads.clear();
            lilyPadTicks.clear();
            lilyLevel = level;
        }
        if (!canUseLilyPads(player)) {
            revertAllLilyPads();
            return;
        }
        // Restore lily pads that are no longer needed.
        for (BlockPos pos : new ArrayList<>(clientLilyPads.keySet())) {
            AABB padBox = lilyBox(pos);
            boolean near = padBox.intersects(player.getBoundingBox().inflate(0.0, 0.02, 0.0));
            boolean recentlyPlaced = lilyPlacedTick == player.tickCount;
            if (!near && !recentlyPlaced) {
                BlockState original = clientLilyPads.remove(pos);
                lilyPadTicks.remove(pos);
                if (original != null && level.hasChunkAt(pos) && level.getBlockState(pos).is(Blocks.LILY_PAD)) {
                    level.setBlock(pos, original, 2);
                }
            }
        }
        if (lilyPadTicks.values().stream().anyMatch(t -> t == player.tickCount)) {
            // just placed
        }
        int lilyCount = 0;
        int hotbarSlot = -1;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Items.LILY_PAD)) {
                lilyCount += stack.getCount();
                if (i < 9 && hotbarSlot < 0) {
                    hotbarSlot = i;
                }
            }
        }
        if (lilyCount < 2) {
            revertAllLilyPads();
            return;
        }
        InteractionHand hand = player.getOffhandItem().is(Items.LILY_PAD) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        if (!player.getItemInHand(other).isEmpty() && !player.getItemInHand(other).is(Items.TOTEM_OF_UNDYING)) {
            revertAllLilyPads();
            return;
        }
        if (hand == InteractionHand.MAIN_HAND && hotbarSlot < 0) {
            return;
        }
        double yawRad = Math.toRadians(player.getYRot());
        Vec3 moveDir = player.input != null && player.input.getMoveVector().lengthSquared() > 1.0E-4
                ? new Vec3(-Math.sin(yawRad) * player.input.getMoveVector().y + Math.cos(yawRad) * player.input.getMoveVector().x, 0.0,
                Math.cos(yawRad) * player.input.getMoveVector().y + Math.sin(yawRad) * player.input.getMoveVector().x)
                : new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
        if (moveDir.horizontalDistanceSqr() > 1.0E-4) {
            moveDir = new Vec3(moveDir.x, 0.0, moveDir.z).normalize();
        }
        AABB box = player.getBoundingBox();
        LinkedHashSet<BlockPos> targets = new LinkedHashSet<>();
        clientLilyPads.keySet().stream()
                .filter(p -> lilyBox(p).intersects(box.inflate(0.0, 0.02, 0.0)))
                .sorted(Comparator.comparingDouble(p -> p.distToCenterSqr(player.position())))
                .limit(2L)
                .forEach(targets::add);
        for (double distance : new double[]{0.65, 1.65}) {
            if (targets.size() == 2) {
                break;
            }
            BlockPos target = findWaterSurface(level, Mth.floor(player.getX() + moveDir.x * distance),
                    Mth.floor(player.getZ() + moveDir.z * distance), player);
            if (target != null && (!lilyBox(target).intersects(box)
                    || player.getY() >= (double) target.getY() + 0.09375 - 1.0E-5)) {
                targets.add(target);
            }
            if (targets.size() == 2) {
                break;
            }
        }
        for (BlockPos pos : targets) {
            if (lilyPlacedTick == player.tickCount) {
                break;
            }
            if (!clientLilyPads.containsKey(pos) && level.getBlockState(pos).isAir()) {
                Vec3 delta = new Vec3(pos.getX() + 0.5, pos.getY() - 0.001, pos.getZ() + 0.5).subtract(player.getEyePosition());
                if (delta.lengthSqr() <= player.blockInteractionRange() * player.blockInteractionRange()) {
                    Vec3 reach = player.getEyePosition().add(delta.normalize().scale(player.blockInteractionRange()));
                    BlockHitResult hit = level.clip(new net.minecraft.world.level.ClipContext(
                            player.getEyePosition(), reach, net.minecraft.world.level.ClipContext.Block.OUTLINE,
                            net.minecraft.world.level.ClipContext.Fluid.SOURCE_ONLY, player));
                    if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos.below())) {
                        lilyYaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
                        lilyPitch = (float) (-Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
                        int previousSlot = player.getInventory().getSelectedSlot();
                        try {
                            if (hand == InteractionHand.MAIN_HAND && hotbarSlot >= 0) {
                                player.getInventory().setSelectedSlot(hotbarSlot);
                                if (player.connection != null) {
                                    SilentPacketSender.sendSilently(new ServerboundSetCarriedItemPacket(hotbarSlot));
                                }
                            }
                            lilyActiveFlag = true;
                            BlockStatePredictionHandler predictor = ((dev.workutadlc.mixin.ClientLevelAccessor) level).pulse$predictionHandler().startPredicting();
                            try {
                                lilyPredictionSequence = predictor.currentSequence();
                                if (player.connection != null) {
                                    player.connection.send(new ServerboundUseItemPacket(hand, lilyPredictionSequence, lilyYaw, lilyPitch));
                                }
                            } finally {
                                predictor.close();
                            }
                            lilyPlacedTick = player.tickCount;
                            lilyLastPacketTick = lilyPlacedTick;
                            lilyPadTicks.put(pos, lilyPlacedTick);
                            clientLilyPads.put(pos, level.getBlockState(pos));
                            break;
                        } finally {
                            lilyActiveFlag = false;
                            if (hand == InteractionHand.MAIN_HAND && hotbarSlot >= 0) {
                                player.getInventory().setSelectedSlot(previousSlot);
                                if (player.connection != null) {
                                    SilentPacketSender.sendSilently(new ServerboundSetCarriedItemPacket(previousSlot));
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!clientLilyPads.isEmpty()) {
            boolean standingOnPad = clientLilyPads.keySet().stream()
                    .anyMatch(p -> lilyBox(p).intersects(player.getBoundingBox().inflate(0.0, 0.02, 0.0)));
            if (standingOnPad) {
                player.setOnGround(false);
            }
        }
    }

    private BlockPos findWaterSurface(ClientLevel level, int x, int z, LocalPlayer player) {
        int baseY = Mth.floor(player.getY());
        for (int dy = 0; dy >= -2; dy--) {
            BlockPos waterPos = new BlockPos(x, baseY + dy, z);
            BlockPos above = waterPos.above();
            if (level.getFluidState(waterPos).is(FluidTags.WATER)
                    && level.getFluidState(waterPos).isSource()
                    && (level.getBlockState(above).isAir() || clientLilyPads.containsKey(above))) {
                return above;
            }
        }
        return null;
    }

    private static AABB lilyBox(BlockPos pos) {
        return new AABB(
                pos.getX() + 0.0625, pos.getY(), pos.getZ() + 0.0625,
                pos.getX() + 0.9375, pos.getY() + 0.09375, pos.getZ() + 0.9375
        );
    }

    private void revertAllLilyPads() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != null && lilyLevel == level) {
            for (Map.Entry<BlockPos, BlockState> entry : new ArrayList<>(clientLilyPads.entrySet())) {
                BlockPos pos = entry.getKey();
                if (level.hasChunkAt(pos) && level.getBlockState(pos).is(Blocks.LILY_PAD)) {
                    level.setBlock(pos, entry.getValue(), 2);
                }
            }
        }
        clientLilyPads.clear();
        lilyPadTicks.clear();
        lilyPlacedTick = -1;
        lilyActiveFlag = false;
    }

    public int getActiveLilyPadCount() {
        return clientLilyPads.size();
    }

    public boolean isSilentRotationActive() {
        if (!isEnabled() || !mode.is(MODE_REALLY_WORLD)) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && lilyPlacedTick == mc.player.tickCount;
    }

    public float getSilentYaw() {
        return lilyYaw;
    }

    public float getSilentPitch() {
        return lilyPitch;
    }

    public ModeSetting getModeSetting() {
        return mode;
    }
}
