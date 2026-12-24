package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.AimBotModule;
import dev.workutadlc.module.impl.AirStuckModule;
import dev.workutadlc.module.impl.AutoMaceModule;
import dev.workutadlc.module.impl.AutoToolModule;
import dev.workutadlc.module.impl.CriticalsModule;
import dev.workutadlc.module.impl.CrosshairModule;
import dev.workutadlc.module.impl.ElytraTargetModule;
import dev.workutadlc.module.impl.FakePlayerModule;
import dev.workutadlc.module.impl.FastBreakModule;
import dev.workutadlc.module.impl.GuiMoveModule;
import dev.workutadlc.module.impl.HitBubblesModule;
import dev.workutadlc.module.impl.HitMarkerModule;
import dev.workutadlc.module.impl.KillEffectModule;
import dev.workutadlc.module.impl.MaceHelperModule;
import dev.workutadlc.module.impl.NoFriendDamageModule;
import dev.workutadlc.module.impl.ParticlesModule;
import dev.workutadlc.module.impl.SwingOrbitModule;
import dev.workutadlc.module.impl.TapModule;
import dev.workutadlc.module.impl.TargetEspModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.item.component.SwingAnimation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
public final class MultiPlayerGameModeMixin {
    @Shadow
    private float destroyProgress;
    @Shadow
    private int destroyDelay;
    @Unique
    private boolean pulse$wasWindCharge;

    @Inject(method = {"startDestroyBlock", "continueDestroyBlock"}, at = @At("HEAD"), cancellable = true)
    private void neuro$protect(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> ci) {
        if (dev.workutadlc.neuro.Neuro.obstacle(pos)) ci.setReturnValue(false);
    }

    @Inject(method = "startDestroyBlock", at = @At("HEAD"))
    private void pulse$autoToolStart(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        AutoToolModule autoTool = ModuleManager.getInstance().getAutoTool();
        if (autoTool != null && autoTool.isEnabled()) {
            autoTool.onBlockBreakStart(Minecraft.getInstance(), pos);
        }
    }

    @Inject(method = "continueDestroyBlock", at = @At("HEAD"))
    private void pulse$autoToolContinue(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        AutoToolModule autoTool = ModuleManager.getInstance().getAutoTool();
        if (autoTool != null && autoTool.isEnabled()) {
            autoTool.onBlockBreakStart(Minecraft.getInstance(), pos);
        }
    }

    @Inject(method = "continueDestroyBlock", at = @At("TAIL"))
    private void pulse$fastBreakContinue(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (PanicManager.isPanicked()) {
            return;
        }
        FastBreakModule fb = ModuleManager.getInstance().getFastBreak();
        if (fb != null && fb.isEnabled()) {
            this.destroyProgress = fb.modifyDestroyProgress(this.destroyProgress);
            this.destroyDelay = fb.modifyDestroyDelay(this.destroyDelay);
        }
    }

    @Inject(method = "useItem", at = @At("HEAD"), cancellable = true)
    private void pulse$onUseItemHead(Player player, InteractionHand hand, CallbackInfoReturnable<net.minecraft.world.InteractionResult> cir) {
        Minecraft mc = Minecraft.getInstance();
        AimBotModule aimBot = ModuleManager.getInstance().getAimBot();
        if (aimBot != null && aimBot.isEnabled() && player == mc.player
                && aimBot.onUseItem(mc.player, hand)) {
            cir.setReturnValue(net.minecraft.world.InteractionResult.CONSUME);
            cir.cancel();
            return;
        }
        pulse$wasWindCharge = player != null && player.getItemInHand(hand).is(Items.WIND_CHARGE);
    }

    @Inject(method = "releaseUsingItem", at = @At("HEAD"), cancellable = true)
    private void pulse$onReleaseUsingItemHead(Player player, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        AimBotModule aimBot = ModuleManager.getInstance().getAimBot();
        if (aimBot != null && aimBot.isEnabled() && player == mc.player
                && aimBot.onStopUsingItem(mc.player)) {
            ci.cancel();
        }
    }

    @Inject(method = "useItem", at = @At("TAIL"))
    private void pulse$onUseItemTail(Player player, InteractionHand hand, CallbackInfoReturnable<net.minecraft.world.InteractionResult> cir) {
        boolean wasWind = pulse$wasWindCharge;
        pulse$wasWindCharge = false;
        net.minecraft.world.InteractionResult result = cir.getReturnValue();
        if (wasWind && player != null && result != null && result.consumesAction()) {
            AutoMaceModule autoMace = ModuleManager.getInstance().getAutoMace();
            if (autoMace != null) {
                autoMace.onWindChargeUsed(player);
            }
        }
    }

    @Inject(method = "stopDestroyBlock", at = @At("HEAD"))
    private void pulse$autoToolStop(CallbackInfo ci) {
        AutoToolModule autoTool = ModuleManager.getInstance().getAutoTool();
        if (autoTool != null) {
            autoTool.onBlockBreakStop(Minecraft.getInstance());
        }
    }
    @Inject(method = "handleContainerInput", at = @At("HEAD"), cancellable = true)
    private void pulse$guiMoveStopBeforeClick(
            int containerId, int slotNum, int buttonNum, ContainerInput containerInput, Player player, CallbackInfo ci
    ) {
        GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
        if (guiMove != null && guiMove.interceptContainerInput(
                Minecraft.getInstance(), containerId, slotNum, buttonNum, containerInput
        )) {
            ci.cancel();
        }
    }

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void pulse$onPreAttack(Player player, Entity target, CallbackInfo ci) {
        if (dev.workutadlc.neuro.Neuro.hit(target)) {
            ci.cancel();
            return;
        }
        NoFriendDamageModule nfd = ModuleManager.getInstance().getNoFriendDamage();
        if (nfd != null && nfd.shouldBlockAttack(target)) {
            nfd.onAttackBlocked(target);
            ci.cancel();
            return;
        }
        MaceHelperModule mace = ModuleManager.getInstance().getMaceHelper();
        if (mace != null && !PanicManager.isPanicked() && mace.isEnabled()) {
            mace.recordAttackTarget(player, target);
            mace.onPreAttack(player, target);
        }
        AirStuckModule airStuck = ModuleManager.getInstance().getAirStuck();
        if (airStuck != null && airStuck.isEnabled()) {
            airStuck.onPreAttack(player, target);
        }
        if (!PanicManager.isPanicked()) {
            CriticalsModule crits = ModuleManager.getInstance().getCriticals();
            if (crits != null && crits.isEnabled()) {
                crits.onPreAttack(player, target);
            }
        }
        if (FakePlayerModule.isVisualFakePlayer(target)) {
            FakePlayerModule fake = ModuleManager.getInstance().getFakePlayer();
            if (fake != null && fake.isEnabled()) {
                fake.onClientHit(player, target);
            }
            if (player != null) {
                ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
                player.swing(InteractionHand.MAIN_HAND, held.getAttackAnimation(), false);
                player.resetAttackStrengthTicker();
            }
            pulse$notifyAttackListeners(player, target);
            ci.cancel();
        }
    }

    @Inject(method = "piercingAttack", at = @At("HEAD"), cancellable = true)
    private void pulse$onPiercingAttack(SwingAnimation animation, PiercingWeapon weapon, CallbackInfo ci) {
        NoFriendDamageModule nfd = ModuleManager.getInstance().getNoFriendDamage();
        if (nfd != null && nfd.shouldBlockPiercingAttack(Minecraft.getInstance())) {
            ci.cancel();
        }
    }

    @Inject(method = "attack", at = @At("TAIL"))
    private void pulse$onPostAttack(Player player, Entity target, CallbackInfo ci) {
        pulse$notifyAttackListeners(player, target);
    }

    @Unique
    private static void pulse$notifyAttackListeners(Player player, Entity target) {
        ModuleManager mm = ModuleManager.getInstance();
        MaceHelperModule mace = mm.getMaceHelper();
        if (mace != null && mace.isEnabled()) {
            mace.onPostAttack(player, target);
        }
        TapModule tap = mm.getTap();
        if (tap != null && tap.isEnabled()) {
            tap.onPostAttack(player, target);
        }
        TargetEspModule targetEsp = mm.getTargetEsp();
        if (targetEsp != null && targetEsp.isEnabled()) {
            targetEsp.onAttack(player, target);
        }
        ParticlesModule particles = mm.getParticles();
        if (particles != null && particles.isEnabled()) {
            particles.onAttack(player, target);
        }
        CrosshairModule crosshair = mm.getCrosshair();
        if (crosshair != null && crosshair.isEnabled()) {
            crosshair.onAttack(player, target);
        }
        HitBubblesModule hitBubbles = mm.getHitBubbles();
        if (hitBubbles != null && hitBubbles.isEnabled()) {
            hitBubbles.onAttack(player, target);
        }
        HitMarkerModule hitMarker = mm.getHitMarker();
        if (hitMarker != null && hitMarker.isEnabled()) {
            hitMarker.onAttack(player, target);
        }
        SwingOrbitModule swingOrbit = mm.getSwingOrbit();
        if (swingOrbit != null && swingOrbit.isEnabled()) {
            swingOrbit.onAttack(player, target);
        }
        KillEffectModule killEffect = mm.getKillEffect();
        if (killEffect != null && killEffect.isEnabled()) {
            killEffect.onAttack(player, target);
        }
        ElytraTargetModule elytraTarget = mm.getElytraTarget();
        if (elytraTarget != null && elytraTarget.isEnabled()) {
            elytraTarget.onAttack(player, target);
        }
    }
}
