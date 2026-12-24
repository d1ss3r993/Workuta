package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Player module (Rage): automatically throws missing Strength, Speed and Fire Resistance
 * splash potions beneath the player with silent GCD pitch-down and optional auto-disable.
 */
public final class AutoPotionModule extends Module {
    public enum BuffType {
        STRENGTH("Силка", () -> MobEffects.STRENGTH),
        SPEED("Скорка", () -> MobEffects.SPEED),
        FIRE_RESISTANCE("Огнестойка", () -> MobEffects.FIRE_RESISTANCE);

        private final String optionName;
        private final Supplier<Holder<MobEffect>> effectSupplier;

        BuffType(String optionName, Supplier<Holder<MobEffect>> effectSupplier) {
            this.optionName = optionName;
            this.effectSupplier = effectSupplier;
        }

        public String optionName() {
            return optionName;
        }

        public Holder<MobEffect> effect() {
            return effectSupplier.get();
        }
    }

    private enum State {
        IDLE,
        AIM_DOWN,
        WAIT_NEXT,
        RETURNING
    }

    private record PotionCandidate(int slot, int score, EnumSet<BuffType> matchedBuffs) {
    }

    public static final float DOWN_PITCH = 89.5f;
    public static final float MIN_THROW_DOWN_PITCH = 87.5f;
    private static final float MAX_PITCH_STEP = 60.0f;
    public static final int BUFF_RETHROW_COOLDOWN_TICKS = 25;
    private static final int MAX_ACTIVE_TICKS = 100;

    private final MultiSelectSetting potions = addSetting(new MultiSelectSetting(
            "Potions", "Select buff splash potions to throw automatically",
            List.of("Силка", "Скорка", "Огнестойка"),
            Set.of("Силка", "Скорка", "Огнестойка")
    ));
    private final BooleanSetting disableAfterUse = addSetting(new BooleanSetting(
            "Disable After Use", "Automatically disable AutoPotion after throwing selected potions", true
    ));
    private final NumberSetting delay = addSetting(new NumberSetting(
            "Delay", "Ticks between consecutive splash potion throws", 1.0, 10.0, 1.0, 2.0, "t"
    ));
    private final MultiSelectSetting options = addSetting(new MultiSelectSetting(
            "Options", "Configure AutoPotion throw and inventory behavior",
            List.of("Silent", "Use Inventory", "Return Slot", "Only On Ground"),
            Set.of("Silent", "Use Inventory", "Return Slot")
    ));
    private final BooleanSetting workInGui = addSetting(new BooleanSetting(
            "Work In GUI", "Allow AutoPotion while non-text GUI screens are open", false
    ));

    private State state = State.IDLE;
    private final EnumMap<BuffType, Integer> recentThrowTicks = new EnumMap<>(BuffType.class);
    private boolean threwAnyThisActivation;
    private int delayRemaining;
    private int activeTicks;
    private boolean aimSyncedOneTick;
    private int originalHotbarSlot = -1;
    private int swappedInvSlot = -1;
    private int swappedHotbarSlot = -1;
    private boolean pendingSwapInFlight;
    private final AtomicInteger actionEpoch = new AtomicInteger();

    private float silentYaw;
    private float silentPitch;
    private float savedCameraPitch;
    private boolean cameraPitchModified;

    private LocalPlayer lastPlayer;
    private ClientLevel lastLevel;

    public AutoPotionModule() {
        super(
                "auto_potion",
                "AutoPotion",
                "Automatically throws Strength, Speed & Fire Resistance splash potions under your feet",
                Category.PLAYER,
                Bind.NONE,
                false,
                ModuleTier.RAGE
        );
    }

    public MultiSelectSetting getPotionsSetting() {
        return potions;
    }

    public BooleanSetting getDisableAfterUseSetting() {
        return disableAfterUse;
    }

    public NumberSetting getDelaySetting() {
        return delay;
    }

    public MultiSelectSetting getOptionsSetting() {
        return options;
    }

    public boolean isSilentRotationActive() {
        return isEnabled() && options.isSelected("Silent") && (state != State.IDLE || pendingSwapInFlight);
    }

    public float getSilentYaw() {
        return silentYaw;
    }

    public float getSilentPitch() {
        return silentPitch;
    }

    // ---- Pure testable buff/scoring/state helpers ----

    public static boolean isBuffEffectMissing(
            boolean hasEffect,
            int remainingDurationTicks,
            boolean infiniteDuration,
            int recentlyThrownTicks
    ) {
        return recentlyThrownTicks <= 0
                && (!hasEffect || (!infiniteDuration && remainingDurationTicks <= 20));
    }

    public static int scorePotionCandidate(
            int matchedNeededCount,
            int maxAmplifier,
            int maxDurationTicks,
            int harmfulCount,
            boolean inHotbar
    ) {
        if (matchedNeededCount <= 0) {
            return Integer.MIN_VALUE;
        }
        return matchedNeededCount * 10_000
                + maxAmplifier * 500
                + Math.min(400, Math.max(0, maxDurationTicks) / 40)
                + (inHotbar ? 200 : 0)
                - Math.max(0, harmfulCount) * 1_500;
    }

    public static boolean shouldAutoDisableAfterCycle(
            boolean disableAfterUse,
            boolean threwAny,
            boolean hasMorePendingPotions
    ) {
        return disableAfterUse && !hasMorePendingPotions;
    }

    public static boolean shouldPauseForPlayerState(
            boolean fallFlying,
            boolean inWater,
            boolean usingItem,
            boolean onlyOnGround,
            boolean onGround
    ) {
        return fallFlying || inWater || usingItem || (onlyOnGround && !onGround);
    }

    @Override
    protected void onEnable() {
        actionEpoch.incrementAndGet();
        state = State.IDLE;
        threwAnyThisActivation = false;
        delayRemaining = 0;
        activeTicks = 0;
        aimSyncedOneTick = false;
        originalHotbarSlot = -1;
        swappedInvSlot = -1;
        swappedHotbarSlot = -1;
        pendingSwapInFlight = false;
        cameraPitchModified = false;
        recentThrowTicks.clear();
    }

    @Override
    protected void onDisable() {
        actionEpoch.incrementAndGet();
        pendingSwapInFlight = false;
        Minecraft mc = Minecraft.getInstance();
        restoreStateAndSlot(mc);
        state = State.IDLE;
        threwAnyThisActivation = false;
        delayRemaining = 0;
        activeTicks = 0;
        aimSyncedOneTick = false;
        recentThrowTicks.clear();
        lastPlayer = null;
        lastLevel = null;
    }

    private void resetTransientState(Minecraft mc) {
        actionEpoch.incrementAndGet();
        pendingSwapInFlight = false;
        restoreStateAndSlot(mc);
        state = State.IDLE;
        threwAnyThisActivation = false;
        delayRemaining = 0;
        activeTicks = 0;
        aimSyncedOneTick = false;
        recentThrowTicks.clear();
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null || mc.gameMode == null || !mc.player.isAlive()) {
            resetTransientState(mc);
            lastPlayer = null;
            lastLevel = null;
            return;
        }
        LocalPlayer player = mc.player;
        if (player != lastPlayer || mc.level != lastLevel) {
            resetTransientState(mc);
            lastPlayer = player;
            lastLevel = mc.level;
        }

        decrementRecentThrowCooldowns();

        if (state != State.IDLE) {
            activeTicks++;
            if (activeTicks > MAX_ACTIVE_TICKS) {
                finishCycleAndMaybeDisable(mc, player);
                return;
            }
        }

        double sens = mc.options != null ? mc.options.sensitivity().get() : 0.5;
        boolean silent = options.isSelected("Silent");

        switch (state) {
            case IDLE -> tickIdle(mc, player);
            case AIM_DOWN -> tickAimDown(mc, player, sens, silent);
            case WAIT_NEXT -> tickWaitNext(mc, player);
            case RETURNING -> tickReturning(mc, player, sens, silent);
        }
    }

    private void tickIdle(Minecraft mc, LocalPlayer player) {
        if (Module.isScreenBlocking(mc, workInGui.get())) {
            return;
        }
        if (shouldPauseForPlayerState(
                player.isFallFlying(),
                player.isInWater(),
                player.isUsingItem(),
                options.isSelected("Only On Ground"),
                player.onGround()
        )) {
            return;
        }

        Inventory inv = player.getInventory();
        EnumSet<BuffType> needed = computeNeededBuffs(player);
        PotionCandidate candidate = findBestPotionCandidate(inv, needed, options.isSelected("Use Inventory"));
        if (candidate == null) {
            if (shouldAutoDisableAfterCycle(disableAfterUse.get(), threwAnyThisActivation, false)) {
                setEnabled(false);
            }
            return;
        }

        originalHotbarSlot = inv.getSelectedSlot();
        swappedInvSlot = -1;
        swappedHotbarSlot = -1;
        silentYaw = player.getYRot();
        silentPitch = player.getXRot();
        aimSyncedOneTick = false;
        activeTicks = 0;
        if (!options.isSelected("Silent")) {
            savedCameraPitch = player.getXRot();
            cameraPitchModified = true;
        }
        state = State.AIM_DOWN;
    }

    private void tickAimDown(Minecraft mc, LocalPlayer player, double sens, boolean silent) {
        if (pendingSwapInFlight) {
            return;
        }
        if (Module.isScreenBlocking(mc, workInGui.get())
                || shouldPauseForPlayerState(
                player.isFallFlying(), player.isInWater(), player.isUsingItem(),
                options.isSelected("Only On Ground"), player.onGround())) {
            state = State.RETURNING;
            return;
        }

        silentYaw = player.getYRot();
        silentPitch = FuntimeHelperModule.stepSilentPitch(silentPitch, DOWN_PITCH, MAX_PITCH_STEP, sens);
        if (!silent) {
            player.setXRot(silentPitch);
        }

        if (silentPitch < MIN_THROW_DOWN_PITCH) {
            return;
        }
        if (!aimSyncedOneTick) {
            aimSyncedOneTick = true;
            return;
        }

        Inventory inv = player.getInventory();
        EnumSet<BuffType> needed = computeNeededBuffs(player);
        PotionCandidate candidate = findBestPotionCandidate(inv, needed, options.isSelected("Use Inventory"));
        if (candidate == null) {
            state = State.RETURNING;
            return;
        }

        if (candidate.slot() < 9) {
            inv.setSelectedSlot(candidate.slot());
            throwHeldSplashPotion(mc, player, candidate.matchedBuffs());
            delayRemaining = Math.max(1, delay.getInt());
            state = State.WAIT_NEXT;
            return;
        }

        if (player.containerMenu != player.inventoryMenu) {
            state = State.RETURNING;
            return;
        }
        int targetHotbar = (originalHotbarSlot >= 0 && originalHotbarSlot < 9)
                ? originalHotbarSlot
                : inv.getSelectedSlot();
        final int epoch = actionEpoch.get();
        final int invSlot = candidate.slot();
        final EnumSet<BuffType> matched = candidate.matchedBuffs();
        pendingSwapInFlight = true;
        Runnable postAction = () -> {
            pendingSwapInFlight = false;
            if (!isEnabled() || actionEpoch.get() != epoch || mc.player == null || mc.gameMode == null) {
                return;
            }
            Inventory curInv = mc.player.getInventory();
            if (!curInv.getItem(targetHotbar).is(Items.SPLASH_POTION)) {
                state = State.RETURNING;
                return;
            }
            swappedInvSlot = invSlot;
            swappedHotbarSlot = targetHotbar;
            curInv.setSelectedSlot(targetHotbar);
            throwHeldSplashPotion(mc, mc.player, matched);
            delayRemaining = Math.max(1, delay.getInt());
            state = State.WAIT_NEXT;
        };
        Runnable onCancel = () -> {
            pendingSwapInFlight = false;
            if (actionEpoch.get() == epoch) {
                state = State.RETURNING;
            }
        };

        GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
        if (guiMove != null) {
            guiMove.runOrEnqueueWithPostAction(
                    mc, player.inventoryMenu.containerId, invSlot, targetHotbar,
                    ContainerInput.SWAP, postAction, onCancel
            );
        } else {
            mc.gameMode.handleContainerInput(
                    player.inventoryMenu.containerId, invSlot, targetHotbar, ContainerInput.SWAP, player
            );
            postAction.run();
        }
    }

    private void tickWaitNext(Minecraft mc, LocalPlayer player) {
        silentYaw = player.getYRot();
        silentPitch = DOWN_PITCH;
        if (cameraPitchModified) {
            player.setXRot(DOWN_PITCH);
        }
        if (pendingSwapInFlight) {
            return;
        }
        if (delayRemaining > 0) {
            delayRemaining--;
            return;
        }

        if (swappedInvSlot >= 0 && swappedHotbarSlot >= 0) {
            restoreSwappedInventorySlot(mc, player, () -> {
                EnumSet<BuffType> needed = computeNeededBuffs(player);
                PotionCandidate next = findBestPotionCandidate(
                        player.getInventory(), needed, options.isSelected("Use Inventory")
                );
                state = next != null ? State.AIM_DOWN : State.RETURNING;
            });
            return;
        }

        EnumSet<BuffType> needed = computeNeededBuffs(player);
        PotionCandidate next = findBestPotionCandidate(
                player.getInventory(), needed, options.isSelected("Use Inventory")
        );
        state = next != null ? State.AIM_DOWN : State.RETURNING;
    }

    private void tickReturning(Minecraft mc, LocalPlayer player, double sens, boolean silent) {
        if (pendingSwapInFlight) {
            return;
        }
        if (swappedInvSlot >= 0 && swappedHotbarSlot >= 0 && options.isSelected("Return Slot")) {
            restoreSwappedInventorySlot(mc, player, null);
            return;
        }
        if (options.isSelected("Return Slot") && originalHotbarSlot >= 0 && originalHotbarSlot < 9) {
            Inventory inv = player.getInventory();
            if (inv.getSelectedSlot() != originalHotbarSlot) {
                inv.setSelectedSlot(originalHotbarSlot);
            }
        }

        float targetPitch = cameraPitchModified ? savedCameraPitch : player.getXRot();
        silentYaw = player.getYRot();
        silentPitch = FuntimeHelperModule.stepSilentPitch(silentPitch, targetPitch, MAX_PITCH_STEP, sens);
        if (!silent) {
            player.setXRot(silentPitch);
        }

        if (Math.abs(silentPitch - targetPitch) <= 2.0f) {
            finishCycleAndMaybeDisable(mc, player);
        }
    }

    private void finishCycleAndMaybeDisable(Minecraft mc, LocalPlayer player) {
        if (cameraPitchModified && player != null) {
            player.setXRot(savedCameraPitch);
            cameraPitchModified = false;
        }
        if (options.isSelected("Return Slot") && player != null) {
            if (originalHotbarSlot >= 0 && originalHotbarSlot < 9) {
                player.getInventory().setSelectedSlot(originalHotbarSlot);
            }
        }
        originalHotbarSlot = -1;
        swappedInvSlot = -1;
        swappedHotbarSlot = -1;
        activeTicks = 0;
        aimSyncedOneTick = false;
        state = State.IDLE;

        boolean hasMore = player != null && findBestPotionCandidate(
                player.getInventory(), computeNeededBuffs(player), options.isSelected("Use Inventory")
        ) != null;
        if (shouldAutoDisableAfterCycle(disableAfterUse.get(), threwAnyThisActivation, hasMore)) {
            setEnabled(false);
        }
    }

    private void restoreStateAndSlot(Minecraft mc) {
        LocalPlayer player = mc != null ? mc.player : null;
        if (cameraPitchModified && player != null) {
            player.setXRot(savedCameraPitch);
        }
        cameraPitchModified = false;
        if (player != null && options.isSelected("Return Slot")) {
            if (swappedInvSlot >= 0 && swappedHotbarSlot >= 0 && mc.gameMode != null
                    && player.containerMenu == player.inventoryMenu) {
                GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
                if (guiMove != null) {
                    guiMove.executeImmediateClick(
                            mc, player.inventoryMenu.containerId, swappedInvSlot, swappedHotbarSlot, ContainerInput.SWAP
                    );
                } else {
                    mc.gameMode.handleContainerInput(
                            player.inventoryMenu.containerId, swappedInvSlot, swappedHotbarSlot, ContainerInput.SWAP, player
                    );
                }
            }
            if (originalHotbarSlot >= 0 && originalHotbarSlot < 9) {
                player.getInventory().setSelectedSlot(originalHotbarSlot);
            }
        }
        originalHotbarSlot = -1;
        swappedInvSlot = -1;
        swappedHotbarSlot = -1;
    }

    private void restoreSwappedInventorySlot(Minecraft mc, LocalPlayer player, Runnable afterRestore) {
        if (mc == null || mc.gameMode == null || player == null || player.containerMenu != player.inventoryMenu) {
            swappedInvSlot = -1;
            swappedHotbarSlot = -1;
            if (afterRestore != null) {
                afterRestore.run();
            }
            return;
        }
        final int epoch = actionEpoch.get();
        final int invSlot = swappedInvSlot;
        final int hotbarSlot = swappedHotbarSlot;
        pendingSwapInFlight = true;
        Runnable done = () -> {
            pendingSwapInFlight = false;
            swappedInvSlot = -1;
            swappedHotbarSlot = -1;
            if (afterRestore != null && actionEpoch.get() == epoch && isEnabled()) {
                afterRestore.run();
            }
        };
        GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
        if (guiMove != null) {
            guiMove.runOrEnqueueWithPostAction(
                    mc, player.inventoryMenu.containerId, invSlot, hotbarSlot,
                    ContainerInput.SWAP, done, done
            );
        } else {
            mc.gameMode.handleContainerInput(
                    player.inventoryMenu.containerId, invSlot, hotbarSlot, ContainerInput.SWAP, player
            );
            done.run();
        }
    }

    private void throwHeldSplashPotion(Minecraft mc, LocalPlayer player, EnumSet<BuffType> matchedBuffs) {
        if (mc == null || mc.gameMode == null || player == null) {
            return;
        }
        boolean[] threw = {false};
        withSilentPacketRotation(player, () -> {
            InteractionResult res = mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
            if (res.consumesAction()) {
                ItemStack held = player.getMainHandItem();
                player.swing(InteractionHand.MAIN_HAND, held.getAttackAnimation(), false);
                threw[0] = true;
            }
        });
        if (threw[0]) {
            threwAnyThisActivation = true;
            for (BuffType b : matchedBuffs) {
                recentThrowTicks.put(b, BUFF_RETHROW_COOLDOWN_TICKS);
            }
        }
    }

    private EnumSet<BuffType> computeNeededBuffs(LocalPlayer player) {
        EnumSet<BuffType> needed = EnumSet.noneOf(BuffType.class);
        if (player == null) {
            return needed;
        }
        for (BuffType buff : BuffType.values()) {
            if (!potions.isSelected(buff.optionName())) {
                continue;
            }
            MobEffectInstance inst = player.getEffect(buff.effect());
            boolean has = inst != null;
            int rem = inst != null ? inst.getDuration() : 0;
            boolean inf = inst != null && inst.isInfiniteDuration();
            int recent = recentThrowTicks.getOrDefault(buff, 0);
            if (isBuffEffectMissing(has, rem, inf, recent)) {
                needed.add(buff);
            }
        }
        return needed;
    }

    private PotionCandidate findBestPotionCandidate(Inventory inv, Set<BuffType> needed, boolean allowInventory) {
        if (inv == null || needed == null || needed.isEmpty()) {
            return null;
        }
        int limit = allowInventory ? 36 : 9;
        PotionCandidate best = null;
        for (int s = 0; s < limit; s++) {
            ItemStack stack = inv.getItem(s);
            if (!stack.is(Items.SPLASH_POTION)) {
                continue;
            }
            PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
            if (contents == null) {
                continue;
            }
            EnumSet<BuffType> matched = EnumSet.noneOf(BuffType.class);
            int maxAmp = 0;
            int maxDur = 0;
            int harmfulCount = 0;
            for (MobEffectInstance eff : contents.getAllEffects()) {
                if (eff == null) {
                    continue;
                }
                if (eff.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
                    harmfulCount++;
                }
                for (BuffType b : needed) {
                    if (eff.getEffect().equals(b.effect())) {
                        matched.add(b);
                        maxAmp = Math.max(maxAmp, eff.getAmplifier());
                        maxDur = Math.max(maxDur, eff.getDuration());
                    }
                }
            }
            int score = scorePotionCandidate(matched.size(), maxAmp, maxDur, harmfulCount, s < 9);
            if (score == Integer.MIN_VALUE) {
                continue;
            }
            if (best == null || score > best.score()) {
                best = new PotionCandidate(s, score, matched);
            }
        }
        return best;
    }

    private void decrementRecentThrowCooldowns() {
        for (BuffType b : BuffType.values()) {
            int v = recentThrowTicks.getOrDefault(b, 0);
            if (v > 1) {
                recentThrowTicks.put(b, v - 1);
            } else {
                recentThrowTicks.remove(b);
            }
        }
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
