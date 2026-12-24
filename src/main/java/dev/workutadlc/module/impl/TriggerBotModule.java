package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.util.ElytraArmorUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EndCrystalItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MinecartItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.WindChargeItem;
import dev.workutadlc.mixin.MinecraftAttackInvoker;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Combat module: automatically attacks aimed entities with Off/Normal/Smart crits and -5..+5 tick delay.
 */
public final class TriggerBotModule extends Module {
    public static final double MAX_REACH = 3.0;

    private final ModeSetting crits = addSetting(new ModeSetting(
            "Crits", "Off: immediate; Normal: always wait for fall crit; Smart: wait for crit only with Space/airborne",
            List.of("Off", "Normal", "Smart"), "Smart"
    ));
    private final NumberSetting delay = addSetting(new NumberSetting(
            "Delay", "Attack cooldown offset in ticks (-5 to +5)", -5.0, 5.0, 1.0, 0.0, "t"
    ));
    private final BooleanSetting fullCharge = addSetting(new BooleanSetting(
            "Full Charge on Servers", "Wait for full attack charge in multiplayer, including maces and negative delays", false
    ));
    private final BooleanSetting playersOnly = addSetting(new BooleanSetting(
            "Players Only", "Only attack other players", false
    ));
    private final BooleanSetting ignoreMaceCooldown = addSetting(new BooleanSetting(
            "Ignore Mace CD", "Ignore attack cooldown when holding a Mace", true
    ));
    private final BooleanSetting shieldBreak = addSetting(new BooleanSetting(
            "Shield Break", "Automatically swap to an Axe to break a blocking shield", true
    ));

    private int extraWaitTicks;
    private int useGraceTicks;

    public TriggerBotModule() {
        super("trigger_bot", "TriggerBot", "Auto attack on crosshair with Smart/Normal crits & tick delay",
                Category.COMBAT, Bind.NONE, false);
    }

    public static boolean shouldPauseForItemUse(
            boolean isUsingItem,
            boolean handsBusy,
            boolean useKeyDown,
            boolean holdingUsableItem
    ) {
        return isUsingItem || handsBusy || (useKeyDown && holdingUsableItem);
    }

    public static boolean isUsableOrConsumable(LocalPlayer player, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (player != null && stack.getUseDuration(player) > 0) {
            return true;
        }
        if (stack.getUseAnimation() != ItemUseAnimation.NONE) {
            return true;
        }
        if (stack.has(DataComponents.FOOD)
                || stack.has(DataComponents.CONSUMABLE)
                || stack.has(DataComponents.BLOCKS_ATTACKS)
                || stack.has(DataComponents.USE_EFFECTS)) {
            return true;
        }
        Item item = stack.getItem();
        return item instanceof BlockItem
                || item instanceof EnderpearlItem
                || item instanceof WindChargeItem
                || item instanceof ThrowablePotionItem
                || item instanceof ExperienceBottleItem
                || item instanceof SnowballItem
                || item instanceof EggItem
                || item instanceof FireworkRocketItem
                || item instanceof FishingRodItem
                || item instanceof BucketItem
                || item instanceof FlintAndSteelItem
                || item instanceof EndCrystalItem
                || item instanceof BoatItem
                || item instanceof MinecartItem
                || item instanceof ShearsItem
                || item instanceof BoneMealItem
                || item instanceof FireChargeItem;
    }

    public static boolean isPlayerUsingOrHoldingUse(Minecraft mc, LocalPlayer player) {
        if (player == null) {
            return false;
        }
        boolean useDown = mc != null && mc.options != null && mc.options.keyUse.isDown();
        boolean holdingUsable = useDown && (isUsableOrConsumable(player, player.getMainHandItem())
                || isUsableOrConsumable(player, player.getOffhandItem()));
        return shouldPauseForItemUse(player.isUsingItem(), player.isHandsBusy(), useDown, holdingUsable);
    }

    @Override
    protected void onDisable() {
        extraWaitTicks = 0;
        useGraceTicks = 0;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (dev.workutadlc.neuro.Neuro.recording() || mc == null || mc.player == null || mc.level == null || mc.gameMode == null
                || mc.gui == null || mc.options == null || mc.gui.screen() != null) {
            extraWaitTicks = 0;
            useGraceTicks = 0;
            return;
        }
        if (AutoSwapModule.isWheelActive() || EmotesModule.isWheelActive()) {
            return;
        }
        FreecamModule freecam = ModuleManager.getInstance().getFreecam();
        if (freecam != null && freecam.isEnabled()) {
            extraWaitTicks = 0;
            useGraceTicks = 0;
            return;
        }

        LocalPlayer player = mc.player;
        if (!player.isAlive() || player.isSpectator()) {
            extraWaitTicks = 0;
            useGraceTicks = 0;
            return;
        }
        if (isPlayerUsingOrHoldingUse(mc, player)) {
            useGraceTicks = 2;
            extraWaitTicks = 0;
            return;
        }
        if (useGraceTicks > 0) {
            useGraceTicks--;
            extraWaitTicks = 0;
            return;
        }

        if (!(mc.hitResult instanceof EntityHitResult entityHit)
                || !(entityHit.getEntity() instanceof LivingEntity target)
                || target instanceof ArmorStand
                || !target.isAlive()
                || target.isSpectator()
                || !target.isAttackable()
                || target == player) {
            extraWaitTicks = 0;
            return;
        }
        Vec3 eye = player.getEyePosition();
        double hitDist = entityHit.getLocation().distanceTo(eye);
        double boxDist = distanceToBox(eye, target.getBoundingBox());
        double reach = player.entityInteractionRange();
        if (!isWithinReach(hitDist, boxDist, reach)) {
            extraWaitTicks = 0;
            return;
        }
        if (playersOnly.get() && !(target instanceof Avatar)) {
            extraWaitTicks = 0;
            return;
        }
        if (FriendManager.getInstance().isFriend(target)) {
            extraWaitTicks = 0;
            return;
        }

        ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        boolean holdingMace = held.is(Items.MACE);
        boolean waitForCharge = fullCharge.get() && !mc.hasSingleplayerServer();
        boolean bypassCooldown = !waitForCharge && holdingMace && ignoreMaceCooldown.get();
        int delayTicks = delay.getInt();
        // The module runs before the player tick. Do not count a partial tick as elapsed charge.
        float strength = player.getAttackStrengthScale(waitForCharge ? 0f : .5f);
        if (!readyForSwing(waitForCharge, holdingMace, ignoreMaceCooldown.get(), strength,
                delayTicks, player.getCurrentItemAttackStrengthDelay()) || !canUseWeapon(mc, player, held, entityHit)) {
            extraWaitTicks = 0;
            return;
        }

        if (!bypassCooldown && delayTicks > 0 && extraWaitTicks < delayTicks) {
            extraWaitTicks++;
            return;
        }

        boolean inWaterOrClimbable = player.isInWater() || player.isInLava() || player.onClimbable()
                || player.isPassenger() || player.getAbilities().flying || player.isFallFlying()
                || player.hasEffect(MobEffects.BLINDNESS) || player.hasEffect(MobEffects.SLOW_FALLING);
        boolean jumpHeld = mc.options.keyJump.isDown();
        if (!shouldAttackForCrits(crits.get(), player.onGround(), (float) player.fallDistance, jumpHeld, inWaterOrClimbable)) {
            return;
        }

        ElytraArmorUtil.AxeSwapState axeSwap = null;
        if (shieldBreak.get() && ElytraArmorUtil.isBlockingWithShield(target)) {
            axeSwap = ElytraArmorUtil.swapToAxe(mc, player);
            if (axeSwap != null) {
                held = player.getInventory().getSelectedItem();
            }
        }
        try {
            if (axeSwap != null && !canUseWeapon(mc, player, held, entityHit)) {
                extraWaitTicks = 0;
                return;
            }
            // Use the same input path as a manual click. Minecraft owns the swing,
            // piercing dispatch and attack completion. Its return value is not a hit receipt.
            if (mc.hitResult == entityHit) {
                ((MinecraftAttackInvoker) (Object) mc).workutadlc$invokeStartAttack();
            }
        } finally {
            ElytraArmorUtil.restoreAfterAxeSwap(mc, player, axeSwap);
        }
        extraWaitTicks = 0;
    }

    private static boolean canUseWeapon(Minecraft mc, LocalPlayer player, ItemStack stack, EntityHitResult hit) {
        if (!stack.isItemEnabled(mc.level.enabledFeatures()) || player.cannotAttackWithItem(stack, 0)
                || player.getCooldowns().isOnCooldown(stack)) return false;
        var range = stack.get(DataComponents.ATTACK_RANGE);
        return range == null || range.isInRange(player, hit.getLocation());
    }

    static boolean readyForSwing(boolean waitForCharge, boolean mace, boolean ignoreMace,
                                 float strength, int delayTicks, float period) {
        if (waitForCharge) return strength >= 1f;
        float required = delayTicks < 0 ? Math.max(.55f, 1f + delayTicks / Math.max(1f, period)) : .96f;
        return isAttackCooldownReady(mace, ignoreMace, strength, required);
    }

    public static double distanceToBox(Vec3 eye, AABB box) {
        double cx = Mth.clamp(eye.x, box.minX, box.maxX);
        double cy = Mth.clamp(eye.y, box.minY, box.maxY);
        double cz = Mth.clamp(eye.z, box.minZ, box.maxZ);
        double dx = eye.x - cx;
        double dy = eye.y - cy;
        double dz = eye.z - cz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static boolean isWithinReach(double hitDistance, double boxDistance) {
        return isWithinReach(hitDistance, boxDistance, MAX_REACH);
    }

    public static boolean isWithinReach(double hitDistance, double boxDistance, double reach) {
        return hitDistance <= reach + 1e-4 && boxDistance <= reach + 1e-4;
    }

    public static boolean isAttackCooldownReady(
            boolean holdingMace,
            boolean ignoreMaceCd,
            float attackStrength,
            float requiredStrength
    ) {
        return (holdingMace && ignoreMaceCd) || attackStrength >= requiredStrength;
    }

    /**
     * Pure crit readiness check:
     * - Off: always ready
     * - Normal: requires fall crit state unless player cannot crit (water/climbable/passenger/blindness)
     * - Smart: only requires fall crit when jumping (Space held) or currently airborne; grounded without Space swings immediately
     */
    public static boolean shouldAttackForCrits(
            String mode,
            boolean onGround,
            float fallDistance,
            boolean jumpHeld,
            boolean cannotCritEnvironment
    ) {
        if ("Off".equalsIgnoreCase(mode) || cannotCritEnvironment) {
            return true;
        }
        boolean isCritReady = !onGround && fallDistance > 0.05f;
        if ("Normal".equalsIgnoreCase(mode)) {
            return isCritReady;
        }
        // Smart mode: wait for fall crit only if Space is held or already mid-jump
        if (jumpHeld || !onGround) {
            return isCritReady;
        }
        return true;
    }
}
