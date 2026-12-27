package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.util.ElytraArmorUtil;
import dev.workutadlc.util.SilentRotationManager;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Set;

/**
 * Standalone Rage Combat module: after Wind Charge launch, equips Elytra, glides cleanly
 * toward the target, swaps to Chestplate + Mace at ~2.75m to smash (with optional Shield Break
 * & Sprint Reset), and re-equips Elytra at Wind Burst bounce apex.
 */
public final class AutoMaceModule extends Module {
    public enum Phase {
        IDLE,
        LAUNCH_WAIT,
        GLIDE_APPROACH,
        DROP_SMASH,
        BOUNCE_ASCEND
    }

    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode",
            "Auto: SpearMace when carrying Spear + Mace else Elytra; SpearMace: full-auto Lunge dash + Mace smash; Elytra: Wind Charge + Elytra glide smash",
            List.of("Auto", "SpearMace", "Elytra", "Mace Spam"),
            "Auto"
    ));
    private final NumberSetting rocketReserve = addSetting(new NumberSetting(
            "Rocket Reserve", "Keep this many rockets unused", 0, 64, 1, 2, ""
    ), () -> mode.is("Mace Spam"));
    private final NumberSetting smashBonus = addSetting(new NumberSetting(
            "Smash Bonus", "Required fall bonus before armor and enchantments", 6, 28, 1, 10, " HP"
    ), () -> mode.is("Mace Spam"));
    private final NumberSetting boostSpeed = addSetting(new NumberSetting(
            "Boost Speed", "Skip a boost above this flight speed", 6, 40, 1, 22, " m/s"
    ), () -> mode.is("Mace Spam"));
    private final BooleanSetting autoWind = addSetting(new BooleanSetting(
            "Auto Wind", "Automatically jump and throw a Wind Charge beneath you to start SpearMace aerial combos", true
    ), () -> !mode.is("Elytra") && !mode.is("Mace Spam"));
    private final BooleanSetting spearDash = addSetting(new BooleanSetting(
            "Spear Dash", "Automatically charge Spear and fire Lunge dash toward the target before Mace smash", true
    ), () -> !mode.is("Elytra") && !mode.is("Mace Spam"));
    private final BooleanSetting autoEat = addSetting(new BooleanSetting(
            "Auto Eat", "Automatically eat food when hunger drops low (keeps Spear Lunge dash active)", true
    ));
    private final NumberSetting eatHunger = addSetting(new NumberSetting(
            "Eat Hunger", "Start eating when hunger drops to or below this level", 6.0, 18.0, 1.0, 10.0, ""
    ), autoEat::get);
    private final NumberSetting targetRange = addSetting(new NumberSetting(
            "Target Range", "Maximum aerial target search range", 12.0, 48.0, 2.0, 32.0, "m"
    ));
    private final MultiSelectSetting targets = addSetting(new MultiSelectSetting(
            "Targets", "Select which entity groups AutoMace targets",
            List.of("Players", "Mobs", "Animals", "Invisibles", "Ignore Friends"),
            Set.of("Players", "Invisibles", "Ignore Friends")
    ));
    private final MultiSelectSetting options = addSetting(new MultiSelectSetting(
            "Options", "Configure combat & attack options",
            List.of("Shield Break", "Sprint Reset", "Through Walls"),
            Set.of("Shield Break", "Sprint Reset")
    ));
    private final BooleanSetting workInGui = addSetting(new BooleanSetting(
            "Work In GUI", "Keep AutoMace active while non-text GUI/inventory screens are open", true
    ));

    private Phase phase = Phase.IDLE;
    private int boostDelay;
    private boolean climbing;
    private boolean repeatMode;

    static boolean readyToDrop(double altitude, double horizontalMiss, double bonus) {
        return horizontalMiss <= 2.2 && fallBonus(altitude-2.0) >= bonus;
    }

    static double fallBonus(double blocks) {
        if (!(blocks>1.5)) return 0;
        return 4*Math.min(blocks,3)+2*Math.clamp(blocks-3,0,5)+Math.max(0,blocks-8);
    }

    static boolean canBoost(int rockets, int reserve, double speed, double limit, int delay) {
        return rockets>reserve && speed<limit && delay<=0;
    }

    private int countRockets(LocalPlayer player) {
        int count=player.getOffhandItem().is(Items.FIREWORK_ROCKET)?player.getOffhandItem().getCount():0;
        Inventory inv=player.getInventory();
        for(int i=0;i<36;i++) {
            ItemStack stack=inv.getItem(i);
            if(stack.is(Items.FIREWORK_ROCKET)) count+=stack.getCount();
        }
        return count;
    }

    private void boost(Minecraft mc, LocalPlayer player) {
        if (!player.isFallFlying() || player.isUsingItem() || !canBoost(countRockets(player),
                Math.round(rocketReserve.getFloat()),player.getDeltaMovement().length()*20,boostSpeed.get(),boostDelay)) return;
        Inventory inv=player.getInventory();
        int slot=inv.getSelectedSlot();
        boolean offhand=player.getOffhandItem().is(Items.FIREWORK_ROCKET);
        int rocket=offhand ? slot : ElytraArmorUtil.ensureHotbarItem(mc,player,Items.FIREWORK_ROCKET,slot);
        if(rocket<0) return;
        try {
            inv.setSelectedSlot(rocket);
            if(mc.gameMode.useItem(player,offhand?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND).consumesAction())
                boostDelay=30;
            else boostDelay=5;
        } finally {
            inv.setSelectedSlot(slot);
        }
    }

    private long armedUntilMs;
    private int savedElytraSlot = -1;
    private long bounceTick;
    private boolean bouncePeakSeen;
    private int elytraPacketCd;
    private boolean flightActive;

    private boolean spearMaceActive;
    private int spearDashCdTicks;
    private int windLaunchCdTicks;
    private int pendingWindThrowTicks;
    private int windSlotRestoreSlot = -1;
    private int windSlotRestoreDelayTicks;
    private int spearJumpCdTicks;
    private int spearSavedWeaponSlot = -1;
    private boolean dropSteerActive;
    private float dropMoveX;
    private float dropMoveZ;

    private boolean autoEating;
    private int eatSavedHotbarSlot = -1;
    private InteractionHand eatHand = InteractionHand.MAIN_HAND;

    private boolean silentActive;
    private float silentYaw;
    private float silentPitch;
    private LivingEntity activeTarget;
    private long tickCounter;

    private LocalPlayer lastPlayer;
    private ClientLevel lastLevel;

    public AutoMaceModule() {
        super(
                "auto_mace",
                "AutoMace",
                "Full-auto SpearMace (Wind Charge + Lunge dash + Mace smash) and Elytra Wind Charge Mace chains",
                Category.COMBAT,
                Bind.NONE,
                false,
                ModuleTier.RAGE
        );
    }

    public ModeSetting getModeSetting() {
        return mode;
    }

    public BooleanSetting getAutoEatSetting() {
        return autoEat;
    }

    public NumberSetting getEatHungerSetting() {
        return eatHunger;
    }

    public void onWindChargeUsed(Player player) {
        if (!isEnabled()) {
            return;
        }
        armedUntilMs = System.currentTimeMillis() + 2500L;
        if (phase == Phase.IDLE) {
            phase = Phase.LAUNCH_WAIT;
        }
    }

    public boolean isActive() {
        return isEnabled() && (phase != Phase.IDLE || spearMaceActive || autoEating);
    }

    public boolean isSpearMaceActive() {
        return isEnabled() && spearMaceActive;
    }

    public boolean hasDropSteerInput() {
        return isEnabled() && dropSteerActive;
    }

    public float getDropMoveX() {
        return dropMoveX;
    }

    public float getDropMoveZ() {
        return dropMoveZ;
    }

    public boolean isFlightActive() {
        return isEnabled() && flightActive && silentActive;
    }

    public boolean isSilentRotationActive() {
        return isEnabled() && silentActive;
    }

    public float getSilentYaw() {
        return silentYaw;
    }

    public float getSilentPitch() {
        return silentPitch;
    }

    public LivingEntity getActiveTarget() {
        return isEnabled() ? activeTarget : null;
    }

    @Override
    protected void onDisable() {
        restoreWindChargeSlot(lastPlayer);
        stopAutoEat(Minecraft.getInstance(), lastPlayer);
        resetState();
        lastPlayer = null;
        lastLevel = null;
    }

    private void restoreWindChargeSlot(LocalPlayer player) {
        if (player != null && windSlotRestoreSlot >= 0 && windSlotRestoreSlot < 9) {
            Inventory inv = player.getInventory();
            if (inv.getSelectedSlot() != windSlotRestoreSlot && inv.getSelectedItem().is(Items.WIND_CHARGE)) {
                inv.setSelectedSlot(windSlotRestoreSlot);
            }
        }
        windSlotRestoreSlot = -1;
        windSlotRestoreDelayTicks = 0;
    }

    private void resetState() {
        phase = Phase.IDLE;
        armedUntilMs = 0L;
        climbing=false;
        savedElytraSlot = -1;
        bounceTick = 0L;
        bouncePeakSeen = false;
        elytraPacketCd = 0;
        flightActive = false;
        silentActive = false;
        activeTarget = null;
        tickCounter = 0L;
        spearMaceActive = false;
        spearDashCdTicks = 0;
        windLaunchCdTicks = 0;
        pendingWindThrowTicks = 0;
        windSlotRestoreSlot = -1;
        windSlotRestoreDelayTicks = 0;
        spearJumpCdTicks = 0;
        spearSavedWeaponSlot = -1;
        autoEating = false;
        eatSavedHotbarSlot = -1;
        eatHand = InteractionHand.MAIN_HAND;
        clearDropSteer();
    }

    private void clearDropSteer() {
        dropSteerActive = false;
        dropMoveX = 0.0f;
        dropMoveZ = 0.0f;
    }

    // ---- Pure testable AutoMace & SpearMace flight/dash/smash math ----

    public static boolean shouldUseSpearMaceMode(String modeName, boolean hasSpear, boolean hasMace) {
        return hasSpear && hasMace
                && ("SpearMace".equalsIgnoreCase(modeName) || "Auto".equalsIgnoreCase(modeName));
    }

    public static boolean shouldStartAutoEat(
            boolean autoEatEnabled,
            boolean creative,
            int foodLevel,
            int eatThreshold,
            boolean fallFlying,
            boolean hasFood
    ) {
        return autoEatEnabled && !creative && !fallFlying && hasFood && foodLevel <= eatThreshold;
    }

    public static boolean shouldStopAutoEat(
            boolean creative,
            int foodLevel,
            int eatThreshold,
            boolean hasFood
    ) {
        return creative || !hasFood || foodLevel >= Math.min(20, Math.max(eatThreshold + 4, 16));
    }

    public static int scoreFoodItem(
            int nutrition,
            float saturation,
            boolean isGoldenApple,
            boolean isUnsafeFood,
            boolean inOffhandOrHotbar
    ) {
        if (isUnsafeFood || nutrition <= 0) {
            return Integer.MIN_VALUE;
        }
        return (int) (nutrition * 20 + saturation * 15)
                + (isGoldenApple ? 30 : 0)
                + (inOffhandOrHotbar ? 50 : 0);
    }

    public static boolean shouldTriggerSpearDash(
            boolean spearCharged,
            boolean isFallFlying,
            boolean inWater,
            boolean passenger,
            int dashCdTicks,
            int foodLevel,
            boolean creative,
            boolean hasLunge,
            double horizDist,
            double boxDist,
            double fallDistance,
            double aimErrorDeg
    ) {
        if (!spearCharged || isFallFlying || inWater || passenger || dashCdTicks > 0 || aimErrorDeg > 18.0) {
            return false;
        }
        if (hasLunge && (creative || foodLevel > 6)) {
            return horizDist >= 2.2 && horizDist <= 18.0 && boxDist > 2.6;
        }
        return boxDist <= 4.3 && fallDistance <= 1.5;
    }

    public static float[] computeSpearDashAngles(
            Vec3 eyePos,
            Vec3 playerVel,
            Vec3 targetPos,
            Vec3 targetVel,
            double targetHeight,
            boolean onGround
    ) {
        if (eyePos == null || targetPos == null) {
            return new float[]{0.0f, 0.0f};
        }
        Vec3 pv = playerVel != null ? playerVel : Vec3.ZERO;
        Vec3 tv = targetVel != null ? targetVel : Vec3.ZERO;
        double dist = eyePos.distanceTo(targetPos);
        double lead = Mth.clamp(dist / Math.max(1.2, pv.length() + 0.45), 0.5, 3.5);
        Vec3 pred = targetPos.add(tv.scale(lead * 0.65));
        double aimY = pred.y + targetHeight * 0.75 + (onGround ? 1.1 : 0.4);
        float[] raw = CrystalAuraModule.computeLookAngles(eyePos, new Vec3(pred.x, aimY, pred.z));
        return new float[]{raw[0], Mth.clamp(raw[1], -32.0f, 35.0f)};
    }

    public static boolean shouldAutoWindLaunch(
            boolean autoWindEnabled,
            boolean onGround,
            boolean inWater,
            boolean hasWindCharge,
            int windCdTicks,
            double horizDist,
            double maxRange
    ) {
        return autoWindEnabled
                && onGround
                && !inWater
                && hasWindCharge
                && windCdTicks == 0
                && horizDist >= 1.5
                && horizDist <= Math.min(24.0, maxRange);
    }

    public static boolean shouldTriggerAutoMaceSmash(
            double boxDist,
            double horizDist,
            double heightAboveTarget,
            double vy
    ) {
        return heightAboveTarget >= 0.8
                && (boxDist <= 2.85 || (horizDist <= 2.4 && heightAboveTarget >= 1.2 && heightAboveTarget <= 3.0));
    }

    public static boolean shouldReEquipElytraAtApex(
            boolean onGround,
            double vy,
            double groundClearance,
            long ticksSinceSmash,
            boolean bouncePeakSeen
    ) {
        return !onGround
                && ticksSinceSmash >= 3
                && vy <= 0.20
                && groundClearance >= 2.0
                && (bouncePeakSeen || ticksSinceSmash >= 6);
    }

    public static float[] computeAutoMaceGlideAngles(
            Vec3 eyePos,
            Vec3 playerVel,
            Vec3 targetPos,
            Vec3 targetVel,
            double targetHeight
    ) {
        if (eyePos == null || targetPos == null) {
            return new float[]{0.0f, 0.0f};
        }
        Vec3 pv = playerVel != null ? playerVel : Vec3.ZERO;
        Vec3 tv = targetVel != null ? targetVel : Vec3.ZERO;
        double dist = eyePos.distanceTo(targetPos);
        double lead = Mth.clamp(dist / Math.max(1.2, pv.length() + 0.35), 0.5, 4.0);
        Vec3 pred = targetPos.add(tv.scale(lead * 0.7));
        double dx = pred.x - eyePos.x;
        double dz = pred.z - eyePos.z;
        double hLen = Math.hypot(dx, dz);
        double aimX = pred.x;
        double aimZ = pred.z;
        if (hLen > 2.5) {
            double ux = dx / hLen;
            double uz = dz / hLen;
            double rx = -uz;
            double rz = ux;
            double lat = pv.x * rx + pv.z * rz;
            double taper = Mth.clamp((hLen - 2.5) / 4.0, 0.0, 1.0);
            double cancel = Mth.clamp((float) (0.35 * lat * taper), -1.0f, 1.0f);
            aimX -= rx * cancel;
            aimZ -= rz * cancel;
        }
        return CrystalAuraModule.computeLookAngles(eyePos, new Vec3(aimX, pred.y + targetHeight * 0.68, aimZ));
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null || mc.gameMode == null || mc.options == null) {
            stopAutoEat(mc, lastPlayer);
            resetState();
            lastPlayer = null;
            lastLevel = null;
            return;
        }
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player != lastPlayer || level != lastLevel) {
            stopAutoEat(mc, lastPlayer);
            resetState();
            boostDelay=0;
            lastPlayer = player;
            lastLevel = level;
        }
        if (repeatMode!=mode.is("Mace Spam")) {
            stopAutoEat(mc,player);
            resetState();
            repeatMode=mode.is("Mace Spam");
        }
        tickCounter++;
        if(boostDelay>0) boostDelay--;
        if (elytraPacketCd > 0) {
            elytraPacketCd--;
        }
        if (spearDashCdTicks > 0) {
            spearDashCdTicks--;
        }
        if (windLaunchCdTicks > 0) {
            windLaunchCdTicks--;
        }
        if (windSlotRestoreDelayTicks > 0) {
            windSlotRestoreDelayTicks--;
            if (windSlotRestoreDelayTicks == 0 && windSlotRestoreSlot >= 0) {
                Inventory inv = player.getInventory();
                if (inv.getSelectedSlot() != windSlotRestoreSlot && inv.getSelectedItem().is(Items.WIND_CHARGE)) {
                    inv.setSelectedSlot(windSlotRestoreSlot);
                }
                windSlotRestoreSlot = -1;
            }
        }
        if (spearJumpCdTicks > 0) {
            spearJumpCdTicks--;
        }

        if (!player.isAlive() || player.isSpectator()
                || Module.isScreenBlocking(mc, workInGui.get())
                || AutoSwapModule.isWheelActive()
                || EmotesModule.isWheelActive()) {
            stopAutoEat(mc, player);
            activeTarget = null;
            flightActive = false;
            spearMaceActive = false;
            clearDropSteer();
            relaxSilentRotation(player, mc);
            return;
        }
        FreecamModule freecam = ModuleManager.getInstance().getFreecam();
        if (freecam != null && freecam.isEnabled()) {
            stopAutoEat(mc, player);
            activeTarget = null;
            flightActive = false;
            spearMaceActive = false;
            clearDropSteer();
            relaxSilentRotation(player, mc);
            return;
        }

        if (tickAutoEat(mc, player, player.getInventory())) {
            return;
        }

        if (tickSpearMace(mc, player, level)) {
            return;
        }
        spearMaceActive = false;
        clearDropSteer();

        switch (phase) {
            case IDLE -> {
                if(repeatMode && !player.isInWater() && ElytraArmorUtil.hasUsableElytra(player.getInventory(),player)
                        && ElytraArmorUtil.findAnyItem(player.getInventory(), Items.MACE)>=0) {
                    LivingEntity candidate=findBestTarget(player,level,targetRange.get());
                    if(candidate!=null && (player.isFallFlying() || (boostDelay==0 && countRockets(player)>rocketReserve.get()))) {
                        activeTarget=candidate;
                        climbing=fallBonus(player.getY()-candidate.getY()-2.5)<smashBonus.get();
                        if(player.onGround()) {
                            ElytraArmorUtil.equipElytra(mc,player,savedElytraSlot);
                            player.jumpFromGround();
                        }
                        phase=Phase.LAUNCH_WAIT;
                        armedUntilMs=System.currentTimeMillis()+1500;
                        return;
                    }
                }
                flightActive = false;
                activeTarget = null;
                relaxSilentRotation(player, mc);
            }
            case LAUNCH_WAIT -> {
                flightActive = false;
                if (System.currentTimeMillis() > armedUntilMs && player.onGround()) {
                    resetState();
                    return;
                }
                Vec3 vel = player.getDeltaMovement();
                double gc = measureGroundClearance(level, player.getX(), player.getY(), player.getZ());
                if (!player.onGround() && vel.y <= 0.22 && (gc >= 1.5 || repeatMode && vel.y<=0)
                        && ElytraArmorUtil.hasUsableElytra(player.getInventory(), player)) {
                    if (!ElytraArmorUtil.isWearingElytra(player)) {
                        ElytraArmorUtil.equipElytra(mc, player, savedElytraSlot);
                    }
                    if (!player.isInWater() && ElytraArmorUtil.isWearingElytra(player) && elytraPacketCd == 0) {
                        if (player.connection != null) {
                            player.connection.send(new ServerboundPlayerCommandPacket(
                                    player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING
                            ));
                            elytraPacketCd = 4;
                        }
                        player.tryToStartFallFlying();
                    }
                    phase = Phase.GLIDE_APPROACH;
                }
            }
            case GLIDE_APPROACH -> {
                if (player.onGround()) {
                    resetState();
                    return;
                }
                LivingEntity target = findBestTarget(player, level, targetRange.get());
                activeTarget = target;
                if (!ElytraArmorUtil.isWearingElytra(player)) {
                    ElytraArmorUtil.equipElytra(mc, player, savedElytraSlot);
                }
                if (!player.isFallFlying() && !player.isInWater()
                        && ElytraArmorUtil.isWearingElytra(player) && elytraPacketCd == 0) {
                    if (player.connection != null) {
                        player.connection.send(new ServerboundPlayerCommandPacket(
                                player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING
                        ));
                        elytraPacketCd = 4;
                    }
                    player.tryToStartFallFlying();
                }
                if (target == null) {
                    flightActive = false;
                    relaxSilentRotation(player, mc);
                    return;
                }
                Vec3 eye = player.getEyePosition();
                Vec3 vel = player.getDeltaMovement();
                Vec3 tVel = new Vec3(target.getX() - target.xo, target.getY() - target.yo, target.getZ() - target.zo);
                if (tVel.lengthSqr() < 1e-6) {
                    tVel = target.getDeltaMovement();
                }
                float[] glideAngles = computeAutoMaceGlideAngles(eye, vel, target.position(), tVel, target.getBbHeight());
                if (repeatMode) {
                    // Rockets use the player's actual look vector throughout their burn.
                    // Estimate lateral drift over the next few ticks before folding the wings.
                    Vec3 delta=target.position().subtract(player.position());
                    double miss=Math.hypot(delta.x-vel.x*5,delta.z-vel.z*5);
                    double rise=-delta.y;
                    if (readyToDrop(rise,miss,smashBonus.get())) {
                        phase=Phase.DROP_SMASH;
                        runDropSmash(mc,player,level);
                        return;
                    }
                    double horizontal=Math.hypot(delta.x,delta.z);
                    if (climbing && fallBonus(rise-3)>=smashBonus.get()) climbing=false;
                    if (!climbing && vel.y<0 && fallBonus(rise-1)<smashBonus.get()
                            && boostDelay==0 && countRockets(player)>rocketReserve.get()) climbing=true;
                    if (climbing && countRockets(player)<=rocketReserve.get() && vel.y<=0 && boostDelay==0)
                        climbing=false;
                    if (climbing) glideAngles[1]=(float)(-90+Math.min(52,horizontal*2.6));
                    else if (horizontal>3 && rise>4) glideAngles[1]=Math.min(25,glideAngles[1]);
                    silentYaw=glideAngles[0];
                    silentPitch=glideAngles[1];
                    player.setYRot(silentYaw);
                    player.setXRot(silentPitch);
                    flightActive=true;
                    silentActive=false;
                    if(climbing) boost(mc,player);
                    return;
                }
                double sens = mc.options != null ? mc.options.sensitivity().get() : 0.5;
                float curY = silentActive ? silentYaw : player.getYRot();
                float curP = silentActive ? silentPitch : player.getXRot();
                float[] next = CrystalAuraModule.stepSmoothRotation(curY, curP, glideAngles[0], glideAngles[1], 135.0f, 0.14f, sens);
                silentActive = true;
                silentYaw = next[0];
                silentPitch = next[1];
                flightActive = true;

                double boxDist = TriggerBotModule.distanceToBox(eye, target.getBoundingBox());
                double horizDist = Math.hypot(target.getX() - player.getX(), target.getZ() - player.getZ());
                double heightAbove = player.getY() - target.getY();
                if (!shouldTriggerAutoMaceSmash(boxDist, horizDist, heightAbove, vel.y)) {
                    return;
                }
                phase = Phase.DROP_SMASH;
                flightActive = false;
                runDropSmash(mc, player, level);
            }
            case DROP_SMASH -> runDropSmash(mc, player, level);
            case BOUNCE_ASCEND -> {
                flightActive = false;
                long since = tickCounter - bounceTick;
                if (player.onGround() && since >= 4) {
                    resetState();
                    return;
                }
                Vec3 vel = player.getDeltaMovement();
                if (vel.y > 0.30) {
                    bouncePeakSeen = true;
                }
                double gc = measureGroundClearance(level, player.getX(), player.getY(), player.getZ());
                if (repeatMode && !player.onGround() && vel.y<=0 && activeTarget!=null
                        && fallBonus(player.getY()-activeTarget.getY()-1)>=smashBonus.get()) {
                    phase=Phase.DROP_SMASH;
                    return;
                }
                if (shouldReEquipElytraAtApex(player.onGround(), vel.y, gc, since, bouncePeakSeen)) {
                    ElytraArmorUtil.equipElytra(mc, player, savedElytraSlot);
                    if (!player.isInWater() && ElytraArmorUtil.isWearingElytra(player) && elytraPacketCd == 0) {
                        if (player.connection != null) {
                            player.connection.send(new ServerboundPlayerCommandPacket(
                                    player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING
                            ));
                            elytraPacketCd = 4;
                        }
                        player.tryToStartFallFlying();
                    }
                    climbing=repeatMode;
                    phase = Phase.GLIDE_APPROACH;
                    return;
                }
                relaxSilentRotation(player, mc);
            }
        }
    }

    private void runDropSmash(Minecraft mc, LocalPlayer player, ClientLevel level) {
        flightActive = false;
        if (player.onGround()) {
            resetState();
            return;
        }
        LivingEntity target = (activeTarget != null && isEntityEligible(player, activeTarget))
                ? activeTarget
                : findBestTarget(player, level, 8.0);
        activeTarget = target;

        if (ElytraArmorUtil.isWearingElytra(player)) {
            int slot = ElytraArmorUtil.equipChestplate(mc, player);
            if (repeatMode && slot<0) slot=ElytraArmorUtil.unequipElytra(mc,player);
            if (slot >= 0) {
                savedElytraSlot = slot;
            }
        }
        if (player.isFallFlying()) {
            player.stopFallFlying();
        }
        if (target == null) {
            return;
        }

        Vec3 eye = player.getEyePosition();
        Vec3 aimPt = SilentRotationManager.closestPointOnBox(eye, target.getBoundingBox().deflate(0.04));
        float[] look = CrystalAuraModule.computeLookAngles(eye, aimPt);
        double sens = mc.options != null ? mc.options.sensitivity().get() : 0.5;
        float[] next = CrystalAuraModule.stepSmoothRotation(
                silentActive ? silentYaw : player.getYRot(),
                silentActive ? silentPitch : player.getXRot(),
                look[0], look[1], 170.0f, 0.08f, sens
        );
        silentActive = true;
        silentYaw = next[0];
        silentPitch = next[1];

        double boxDist = TriggerBotModule.distanceToBox(eye, target.getBoundingBox());
        double reach = repeatMode ? player.entityInteractionRange() : Math.max(3.05, player.entityInteractionRange());
        if (repeatMode) {
            silentActive=false;
            player.setYRot(next[0]);
            player.setXRot(next[1]);
            Vec3 delta=target.position().subtract(player.position()).subtract(player.getDeltaMovement().scale(6));
            if(delta.horizontalDistance()>.3) {
                float[] steer=ElytraTargetModule.computeDropSteerVector(delta.x,delta.z,player.getYRot());
                dropMoveX=steer[0]; dropMoveZ=steer[1]; dropSteerActive=true;
            }
        }
        if (boxDist <= reach) {
            if(repeatMode && (player.getDeltaMovement().y>=0 || fallBonus(player.fallDistance)<smashBonus.get()
                    || player.getAttackStrengthScale(.5f)<.9f || !player.hasLineOfSight(target))) return;
            Inventory inv = player.getInventory();
            int prevSlot = inv.getSelectedSlot();
            int maceSlot = ElytraArmorUtil.ensureHotbarItem(mc, player, Items.MACE, prevSlot);
            if (maceSlot >= 0) {
                if (maceSlot != prevSlot) {
                    inv.setSelectedSlot(maceSlot);
                }
                try {
                    if (repeatMode) {
                        mc.gameMode.attack(player,target);
                        player.swing(InteractionHand.MAIN_HAND,inv.getSelectedItem().getAttackAnimation(),false);
                    } else executeSmashAttack(mc, player, target, inv.getSelectedItem());
                } finally {
                    if (inv.getSelectedSlot() != prevSlot) {
                        inv.setSelectedSlot(prevSlot);
                    }
                }
                phase = Phase.BOUNCE_ASCEND;
                bounceTick = tickCounter;
                bouncePeakSeen = false;
                return;
            }
        }

        double gc = measureGroundClearance(level, player.getX(), player.getY(), player.getZ());
        double horizDist = Math.hypot(target.getX() - player.getX(), target.getZ() - player.getZ());
        if (gc >= 3.5 && horizDist > 4.2) {
            ElytraArmorUtil.equipElytra(mc, player, savedElytraSlot);
            phase = Phase.GLIDE_APPROACH;
        }
    }

    private void executeSmashAttack(Minecraft mc, LocalPlayer player, LivingEntity target, ItemStack held) {
        ElytraArmorUtil.AxeSwapState axeSwap = null;
        if (options.isSelected("Shield Break") && ElytraArmorUtil.isBlockingWithShield(target)) {
            axeSwap = ElytraArmorUtil.swapToAxe(mc, player);
            if (axeSwap != null) {
                held = player.getInventory().getSelectedItem();
            }
        }

        if (options.isSelected("Sprint Reset") && player.isSprinting()) {
            if (player.connection != null) {
                player.connection.send(new ServerboundPlayerCommandPacket(
                        player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING
                ));
            }
            player.setSprinting(false);
        }

        try {
            final ItemStack weapon = held;
            withSilentPacketRotation(player, () -> {
                PiercingWeapon pw = weapon.get(DataComponents.PIERCING_WEAPON);
                if (pw != null && !player.getCooldowns().isOnCooldown(weapon)) {
                    mc.gameMode.piercingAttack(weapon.getAttackAnimation(), pw);
                } else {
                    mc.gameMode.attack(player, target);
                    ItemStack curWeapon = player.getInventory().getSelectedItem();
                    player.swing(InteractionHand.MAIN_HAND, curWeapon.getAttackAnimation(), false);
                }
            });
        } finally {
            ElytraArmorUtil.restoreAfterAxeSwap(mc, player, axeSwap);
        }
    }

    private LivingEntity findBestTarget(LocalPlayer self, ClientLevel level, double maxRange) {
        Vec3 eye = self.getEyePosition();
        TargetEspModule targetEsp = ModuleManager.getInstance().getTargetEsp();
        if (targetEsp != null) {
            LivingEntity active = targetEsp.getActiveTarget();
            if (isEntityEligible(self, active) && TriggerBotModule.distanceToBox(eye, active.getBoundingBox()) <= maxRange) {
                return active;
            }
        }
        LivingEntity best = null;
        double bestDist = Double.POSITIVE_INFINITY;
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> entities = cache.isValidFor(level)
                ? cache.getLiving()
                : level.entitiesForRendering();
        for (Entity e : entities) {
            if (!(e instanceof LivingEntity living) || !isEntityEligible(self, living)) {
                continue;
            }
            double dist = TriggerBotModule.distanceToBox(eye, living.getBoundingBox());
            if (dist <= maxRange && dist < bestDist) {
                bestDist = dist;
                best = living;
            }
        }
        return best;
    }

    private boolean isEntityEligible(LocalPlayer self, LivingEntity living) {
        if (living == null || living == self || living instanceof ArmorStand
                || !living.isAlive() || living.isRemoved() || living.isSpectator() || !living.isAttackable()) {
            return false;
        }
        if (!targets.isSelected("Invisibles") && living.isInvisible()) {
            return false;
        }
        if (targets.isSelected("Ignore Friends") && FriendManager.getInstance().isFriend(living)) {
            return false;
        }
        if (!options.isSelected("Through Walls") && !self.hasLineOfSight(living)) {
            return false;
        }
        if (living instanceof Avatar) {
            return targets.isSelected("Players");
        }
        if (living instanceof Enemy) {
            return targets.isSelected("Mobs");
        }
        if (living instanceof Animal) {
            return targets.isSelected("Animals");
        }
        return targets.isSelected("Mobs");
    }

    private static double measureGroundClearance(ClientLevel level, double x, double y, double z) {
        if (level == null) {
            return 10.0;
        }
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int startY = Mth.floor(y);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy <= 10; dy++) {
            pos.set(bx, startY - dy, bz);
            var shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (!shape.isEmpty()) {
                double topY = (startY - dy) + shape.max(net.minecraft.core.Direction.Axis.Y);
                return Math.max(0.0, y - topY);
            }
        }
        return 10.0;
    }

    private void relaxSilentRotation(LocalPlayer player, Minecraft mc) {
        if (!silentActive || player == null || mc == null) {
            silentActive = false;
            return;
        }
        double sens = mc.options != null ? mc.options.sensitivity().get() : 0.5;
        float[] next = CrystalAuraModule.stepSmoothRotation(
                silentYaw, silentPitch, player.getYRot(), player.getXRot(),
                100.0f, 0.24f, sens
        );
        silentYaw = next[0];
        silentPitch = next[1];
        if (Math.abs(Mth.wrapDegrees(player.getYRot() - silentYaw)) < 1.5f
                && Math.abs(player.getXRot() - silentPitch) < 1.5f) {
            silentActive = false;
        }
    }

    private boolean tickSpearMace(Minecraft mc, LocalPlayer player, ClientLevel level) {
        Inventory inv = player.getInventory();
        int spearSlot = findBestSpearSlot(inv);
        int maceSlot = ElytraArmorUtil.findAnyItem(inv, Items.MACE);
        if (!shouldUseSpearMaceMode(mode.get(), spearSlot >= 0, maceSlot >= 0)) {
            return false;
        }

        LivingEntity target = findBestTarget(player, level, targetRange.get());
        activeTarget = target;
        if (target == null) {
            spearMaceActive = false;
            flightActive = false;
            pendingWindThrowTicks = 0;
            clearDropSteer();
            relaxSilentRotation(player, mc);
            return true;
        }

        spearMaceActive = true;
        flightActive = false;
        phase = Phase.IDLE;

        // Keep the wind charge selected briefly after throwing before swapping back to a weapon.
        if (windSlotRestoreDelayTicks > 0) {
            return true;
        }

        double horizDist = Math.hypot(target.getX() - player.getX(), target.getZ() - player.getZ());
        if (ElytraArmorUtil.isWearingElytra(player)
                && (horizDist <= 12.0 || !ElytraArmorUtil.hasUsableElytra(inv, player) || mode.is("SpearMace"))) {
            int slot = ElytraArmorUtil.equipChestplate(mc, player);
            if (slot >= 0) {
                savedElytraSlot = slot;
            }
            if (player.isFallFlying()) {
                player.stopFallFlying();
            }
        } else if (player.isFallFlying()) {
            player.stopFallFlying();
        }

        // B. Full-auto Wind Charge launch beneath player when grounded.
        // Rotate silently one tick before throwing so the server sees the same look
        // rotation in the preceding movement packet as in the UseItem packet.
        if (pendingWindThrowTicks > 0) {
            silentActive = true;
            silentPitch = 88.5f;
            pendingWindThrowTicks--;
            if (pendingWindThrowTicks == 0 && fireWindChargeAtFeet(mc, player, inv)) {
                windLaunchCdTicks = 22;
            }
            return true;
        }
        boolean hasWind = player.getOffhandItem().is(Items.WIND_CHARGE)
                || ElytraArmorUtil.findAnyItem(inv, Items.WIND_CHARGE) >= 0;
        if (shouldAutoWindLaunch(autoWind.get(), player.onGround(), player.isInWater(),
                hasWind, windLaunchCdTicks, horizDist, targetRange.get())) {
            clearDropSteer();
            player.jumpFromGround();
            silentActive = true;
            silentYaw = player.getYRot();
            silentPitch = 88.5f;
            pendingWindThrowTicks = 1;
            return true;
        }

        // C. Priority Mace Smash whenever airborne & falling into attack reach
        Vec3 eye = player.getEyePosition();
        double boxDist = TriggerBotModule.distanceToBox(eye, target.getBoundingBox());
        double reach = Math.max(3.05, player.entityInteractionRange());
        if (!player.onGround() && !player.isFallFlying() && player.fallDistance > 1.5 && boxDist <= reach) {
            clearDropSteer();
            Vec3 aimPt = SilentRotationManager.closestPointOnBox(eye, target.getBoundingBox().deflate(0.04));
            float[] look = CrystalAuraModule.computeLookAngles(eye, aimPt);
            double sens = mc.options != null ? mc.options.sensitivity().get() : 0.5;
            float[] next = CrystalAuraModule.stepSmoothRotation(
                    silentActive ? silentYaw : player.getYRot(),
                    silentActive ? silentPitch : player.getXRot(),
                    look[0], look[1], 175.0f, 0.06f, sens
            );
            silentActive = true;
            silentYaw = next[0];
            silentPitch = next[1];

            int prevSlot = inv.getSelectedSlot();
            int hotbarMace = ElytraArmorUtil.ensureHotbarItem(mc, player, Items.MACE, prevSlot);
            if (hotbarMace >= 0) {
                if (hotbarMace != prevSlot) {
                    inv.setSelectedSlot(hotbarMace);
                }
                executeSmashAttack(mc, player, target, inv.getSelectedItem());
                equipBestSpear(mc, player, inv);
                spearDashCdTicks = Math.max(spearDashCdTicks, 5);
                return true;
            }
        }

        // D. Hold & charge Spear, silent Lunge dash aim, mid-air steering & auto dash
        equipBestSpear(mc, player, inv);

        Vec3 vel = player.getDeltaMovement();
        Vec3 tVel = new Vec3(target.getX() - target.xo, target.getY() - target.yo, target.getZ() - target.zo);
        if (tVel.lengthSqr() < 1e-6) {
            tVel = target.getDeltaMovement();
        }
        float[] dashAngles = computeSpearDashAngles(eye, vel, target.position(), tVel, target.getBbHeight(), player.onGround());
        double sens = mc.options != null ? mc.options.sensitivity().get() : 0.5;
        float curY = silentActive ? silentYaw : player.getYRot();
        float curP = silentActive ? silentPitch : player.getXRot();
        float[] next = CrystalAuraModule.stepSmoothRotation(curY, curP, dashAngles[0], dashAngles[1], 155.0f, 0.10f, sens);
        silentActive = true;
        silentYaw = next[0];
        silentPitch = next[1];

        if (!player.onGround() && !player.isFallFlying()) {
            float[] steer = ElytraTargetModule.computeDropSteerVector(
                    target.getX() - player.getX(), target.getZ() - player.getZ(), player.getYRot()
            );
            dropMoveX = steer[0];
            dropMoveZ = steer[1];
            dropSteerActive = Math.abs(dropMoveX) > 0.01f || Math.abs(dropMoveZ) > 0.01f;
        } else {
            clearDropSteer();
        }

        ItemStack heldSpear = inv.getSelectedItem();
        PiercingWeapon pw = heldSpear.get(DataComponents.PIERCING_WEAPON);
        boolean spearCharged = pw != null
                && !player.cannotAttackWithItem(heldSpear, 0)
                && !player.getCooldowns().isOnCooldown(heldSpear);
        boolean hasLunge = getEnchantLevel(heldSpear, Enchantments.LUNGE) > 0;
        double aimErr = SilentRotationManager.computeAngle3D(silentYaw, silentPitch, dashAngles[0], dashAngles[1]);

        if (spearDash.get() && shouldTriggerSpearDash(
                spearCharged, player.isFallFlying(), player.isInWater(), player.isPassenger(),
                spearDashCdTicks, player.getFoodData().getFoodLevel(), player.getAbilities().instabuild,
                hasLunge, horizDist, boxDist, player.fallDistance, aimErr
        )) {
            if (player.onGround() && hasLunge && spearJumpCdTicks == 0) {
                player.jumpFromGround();
                spearJumpCdTicks = 8;
            }
            withSilentPacketRotation(player, () -> mc.gameMode.piercingAttack(heldSpear.getAttackAnimation(), pw));
            spearDashCdTicks = 10;
        }
        return true;
    }

    private boolean fireWindChargeAtFeet(Minecraft mc, LocalPlayer player, Inventory inv) {
        if (player.getOffhandItem().is(Items.WIND_CHARGE)) {
            boolean[] used = {false};
            withSilentPacketRotation(player, () -> {
                var res = mc.gameMode.useItem(player, InteractionHand.OFF_HAND);
                if (res.consumesAction()) {
                    used[0] = true;
                }
            });
            return used[0];
        }
        int prevSlot = inv.getSelectedSlot();
        int windSlot = ElytraArmorUtil.ensureHotbarItem(mc, player, Items.WIND_CHARGE, prevSlot);
        if (windSlot < 0) {
            return false;
        }
        boolean swapped = windSlot != prevSlot;
        if (swapped) {
            inv.setSelectedSlot(windSlot);
        }
        boolean[] used = {false};
        withSilentPacketRotation(player, () -> {
            var res = mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
            if (res.consumesAction()) {
                used[0] = true;
            }
        });
        if (swapped) {
            windSlotRestoreSlot = prevSlot;
        }
        windSlotRestoreDelayTicks = 2;
        return used[0];
    }

    private void equipBestSpear(Minecraft mc, LocalPlayer player, Inventory inv) {
        int slot = findBestSpearSlot(inv);
        if (slot < 0) {
            return;
        }
        if (inv.getSelectedSlot() == slot) {
            return;
        }
        if (spearSavedWeaponSlot < 0) {
            spearSavedWeaponSlot = inv.getSelectedSlot();
        }
        if (slot < 9) {
            inv.setSelectedSlot(slot);
        } else {
            ItemStack st = inv.getItem(slot);
            int hotbar = ElytraArmorUtil.ensureHotbarItem(mc, player, st.getItem(), inv.getSelectedSlot());
            if (hotbar >= 0) {
                inv.setSelectedSlot(hotbar);
            }
        }
    }

    private static int findBestSpearSlot(Inventory inv) {
        if (inv == null) {
            return -1;
        }
        int bestSlot = -1;
        int bestScore = -1;
        for (int s = 0; s < 36; s++) {
            ItemStack st = inv.getItem(s);
            if (!st.is(ItemTags.SPEARS) && !st.has(DataComponents.PIERCING_WEAPON)) {
                continue;
            }
            int lunge = getEnchantLevel(st, Enchantments.LUNGE);
            int score = lunge * 100 + spearMaterialScore(st) + (s < 9 ? 5 : 0);
            if (score > bestScore) {
                bestScore = score;
                bestSlot = s;
            }
        }
        return bestSlot;
    }

    private static int spearMaterialScore(ItemStack st) {
        if (st.is(Items.NETHERITE_SPEAR)) {
            return 70;
        }
        if (st.is(Items.DIAMOND_SPEAR)) {
            return 60;
        }
        if (st.is(Items.IRON_SPEAR)) {
            return 50;
        }
        if (st.is(Items.COPPER_SPEAR)) {
            return 40;
        }
        if (st.is(Items.STONE_SPEAR)) {
            return 30;
        }
        if (st.is(Items.GOLDEN_SPEAR)) {
            return 20;
        }
        if (st.is(Items.WOODEN_SPEAR)) {
            return 10;
        }
        return 15;
    }

    private static int getEnchantLevel(ItemStack stack, net.minecraft.resources.ResourceKey<Enchantment> key) {
        if (stack == null || stack.isEmpty() || key == null) {
            return 0;
        }
        ItemEnchantments ench = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (Object2IntMap.Entry<Holder<Enchantment>> entry : ench.entrySet()) {
            if (entry.getKey().is(key)) {
                return entry.getIntValue();
            }
        }
        return 0;
    }

    private boolean tickAutoEat(Minecraft mc, LocalPlayer player, Inventory inv) {
        if (!autoEat.get() || player.isFallFlying() || (!player.onGround() && player.fallDistance > 3.0)) {
            if (autoEating) {
                stopAutoEat(mc, player);
            }
            return false;
        }
        int foodLevel = player.getFoodData().getFoodLevel();
        boolean creative = player.getAbilities().instabuild;
        int bestFood = findBestFoodSlot(player, inv);

        if (autoEating) {
            if (shouldStopAutoEat(creative, foodLevel, eatHunger.getInt(), bestFood != -1)) {
                stopAutoEat(mc, player);
                return false;
            }
            if (eatHand == InteractionHand.OFF_HAND) {
                if (!isUsableFood(player.getOffhandItem())) {
                    stopAutoEat(mc, player);
                    return false;
                }
            } else if (!isUsableFood(inv.getSelectedItem())) {
                if (bestFood >= 0 && bestFood < 9) {
                    inv.setSelectedSlot(bestFood);
                } else {
                    stopAutoEat(mc, player);
                    return false;
                }
            }
            clearDropSteer();
            flightActive = false;
            spearMaceActive = false;
            relaxSilentRotation(player, mc);
            if (mc.options != null) {
                mc.options.keyUse.setDown(true);
            }
            if (!player.isUsingItem() && mc.gameMode != null) {
                withSilentPacketRotation(player, () -> mc.gameMode.useItem(player, eatHand));
            }
            return true;
        }

        if (!shouldStartAutoEat(true, creative, foodLevel, eatHunger.getInt(), false, bestFood != -1)) {
            return false;
        }
        if (bestFood == -2) {
            eatHand = InteractionHand.OFF_HAND;
        } else {
            eatHand = InteractionHand.MAIN_HAND;
            if (eatSavedHotbarSlot < 0) {
                eatSavedHotbarSlot = inv.getSelectedSlot();
            }
            if (bestFood < 9) {
                inv.setSelectedSlot(bestFood);
            } else {
                int hotbar = ElytraArmorUtil.ensureHotbarItem(mc, player, inv.getItem(bestFood).getItem(), eatSavedHotbarSlot);
                if (hotbar < 0) {
                    eatSavedHotbarSlot = -1;
                    return false;
                }
                inv.setSelectedSlot(hotbar);
            }
        }
        autoEating = true;
        clearDropSteer();
        flightActive = false;
        spearMaceActive = false;
        relaxSilentRotation(player, mc);
        if (mc.options != null) {
            mc.options.keyUse.setDown(true);
        }
        if (!player.isUsingItem() && mc.gameMode != null) {
            withSilentPacketRotation(player, () -> mc.gameMode.useItem(player, eatHand));
        }
        return true;
    }

    private void stopAutoEat(Minecraft mc, LocalPlayer player) {
        if (autoEating && mc != null && mc.options != null) {
            mc.options.keyUse.setDown(false);
        }
        if (autoEating && player != null && player.isUsingItem() && isUsableFood(player.getUseItem())
                && mc != null && mc.gameMode != null) {
            mc.gameMode.releaseUsingItem(player);
        }
        if (player != null && eatSavedHotbarSlot >= 0 && eatSavedHotbarSlot < 9
                && player.getInventory().getSelectedSlot() != eatSavedHotbarSlot) {
            player.getInventory().setSelectedSlot(eatSavedHotbarSlot);
        }
        autoEating = false;
        eatSavedHotbarSlot = -1;
        eatHand = InteractionHand.MAIN_HAND;
    }

    private static boolean isUsableFood(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        FoodProperties food = stack.get(DataComponents.FOOD);
        return food != null && food.nutrition() > 0 && !isUnsafeFood(stack);
    }

    private static boolean isUnsafeFood(ItemStack stack) {
        return stack.is(Items.ROTTEN_FLESH)
                || stack.is(Items.SPIDER_EYE)
                || stack.is(Items.POISONOUS_POTATO)
                || stack.is(Items.PUFFERFISH)
                || stack.is(Items.CHORUS_FRUIT)
                || stack.is(Items.SUSPICIOUS_STEW);
    }

    private static int findBestFoodSlot(LocalPlayer player, Inventory inv) {
        if (player == null || inv == null) {
            return -1;
        }
        int bestSlot = -1;
        int bestScore = Integer.MIN_VALUE;

        ItemStack offhand = player.getOffhandItem();
        if (offhand != null && !offhand.isEmpty()) {
            FoodProperties fp = offhand.get(DataComponents.FOOD);
            if (fp != null) {
                int s = scoreFoodItem(fp.nutrition(), fp.saturation(),
                        offhand.is(Items.GOLDEN_APPLE) || offhand.is(Items.ENCHANTED_GOLDEN_APPLE),
                        isUnsafeFood(offhand), true);
                if (s > bestScore) {
                    bestScore = s;
                    bestSlot = -2;
                }
            }
        }
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getItem(i);
            if (st.isEmpty()) {
                continue;
            }
            FoodProperties fp = st.get(DataComponents.FOOD);
            if (fp == null) {
                continue;
            }
            int s = scoreFoodItem(fp.nutrition(), fp.saturation(),
                    st.is(Items.GOLDEN_APPLE) || st.is(Items.ENCHANTED_GOLDEN_APPLE),
                    isUnsafeFood(st), i < 9);
            if (s > bestScore) {
                bestScore = s;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    private void withSilentPacketRotation(LocalPlayer player, Runnable action) {
        float savedYaw = player.getYRot();
        float savedYawO = player.yRotO;
        float savedPitch = player.getXRot();
        float savedPitchO = player.xRotO;
        try {
            player.setYRot(silentYaw);
            player.yRotO = silentYaw;
            player.setXRot(silentPitch);
            player.xRotO = silentPitch;
            action.run();
        } finally {
            player.setYRot(savedYaw);
            player.yRotO = savedYawO;
            player.setXRot(savedPitch);
            player.xRotO = savedPitchO;
        }
    }
}
