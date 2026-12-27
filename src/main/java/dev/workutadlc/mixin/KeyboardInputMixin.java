package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.AntiAfkModule;
import dev.workutadlc.module.impl.AutoJumpModule;
import dev.workutadlc.module.impl.AutoMaceModule;
import dev.workutadlc.module.impl.CrystalAuraModule;
import dev.workutadlc.module.impl.ElytraTargetModule;
import dev.workutadlc.module.impl.FreecamModule;
import dev.workutadlc.module.impl.FuntimeHelperModule;
import dev.workutadlc.module.impl.GuiMoveModule;
import dev.workutadlc.module.impl.KillAuraModule;
import dev.workutadlc.module.impl.ParkourModule;
import dev.workutadlc.module.impl.SafeWalkModule;
import dev.workutadlc.module.impl.ScaffoldModule;
import dev.workutadlc.module.impl.SpeedModule;
import dev.workutadlc.module.impl.StrafeModule;
import dev.workutadlc.module.impl.TapModule;
import dev.workutadlc.module.impl.VelocityModule;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses physical player movement keys in Freecam and cleanly overrides movement for S-Tap / Shift-Tap.
 */
@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {
    @Inject(method = "tick", at = @At("TAIL"))
    private void pulse$modifyMovementInput(CallbackInfo ci) {
        ModuleManager mm = ModuleManager.getInstance();
        FreecamModule freecam = mm.getFreecam();
        if (freecam != null && freecam.isEnabled()) {
            this.keyPresses = Input.EMPTY;
            this.moveVector = Vec2.ZERO;
            return;
        }
        GuiMoveModule guiMove = mm.getGuiMove();
        if (guiMove != null && guiMove.isMovementPaused()) {
            this.keyPresses = Input.EMPTY;
            this.moveVector = Vec2.ZERO;
            return;
        }

        TapModule tap = mm.getTap();
        if (tap != null && (tap.isSTapActive() || tap.isShiftTapActive())) {
            boolean sTapActive = tap.isSTapActive();
            boolean shiftTapActive = tap.isShiftTapActive();
            this.keyPresses = TapModule.applyTapInput(this.keyPresses, sTapActive, shiftTapActive);
            if (sTapActive) {
                float sx = this.moveVector.x;
                float sy = -1.0f;
                Minecraft mc = Minecraft.getInstance();
                LocalPlayer lp = mc != null ? mc.player : null;
                if (lp != null) {
                    if (lp.isShiftKeyDown() || shiftTapActive) {
                        sy *= 0.3f;
                    }
                    if (lp.isUsingItem() && !lp.isPassenger()) {
                        sy *= 0.2f;
                    }
                }
                float len = (float) Math.hypot(sx, sy);
                this.moveVector = len > 1.0f ? new Vec2(sx / len, sy / len) : new Vec2(sx, sy);
            }
            tap.consumeTick();
        }

        FuntimeHelperModule funtime = mm.getFuntimeHelper();
        if (funtime != null && funtime.consumeWindJumpInput()) {
            Input in = this.keyPresses;
            this.keyPresses = new Input(
                    in.forward(), in.backward(), in.left(), in.right(),
                    true, in.shift(), in.sprint()
            );
        }

        CrystalAuraModule crystalAura = mm.getCrystalAura();
        if (crystalAura != null && crystalAura.hasLowGroundStep() && this.moveVector.lengthSquared() < 0.01f) {
            float sx = crystalAura.getLowGroundMoveX();
            float sz = crystalAura.getLowGroundMoveZ();
            float len = (float) Math.hypot(sx, sz);
            this.moveVector = len > 1e-4f ? new Vec2(sx, sz).normalized() : Vec2.ZERO;
            Input in = this.keyPresses;
            this.keyPresses = new Input(
                    sz > 0.25f || in.forward(),
                    sz < -0.25f || in.backward(),
                    sx > 0.25f || in.left(),
                    sx < -0.25f || in.right(),
                    in.jump(), in.shift(), in.sprint()
            );
        }

        ElytraTargetModule et = mm.getElytraTarget();
        if (et != null && et.hasDropSteerInput()) {
            float sx = et.getDropMoveX();
            float sz = et.getDropMoveZ();
            float len = (float) Math.hypot(sx, sz);
            this.moveVector = len > 1e-4f ? new Vec2(sx, sz).normalized() : Vec2.ZERO;
            Input in = this.keyPresses;
            this.keyPresses = new Input(
                    sz > 0.25f,
                    sz < -0.25f,
                    sx > 0.25f,
                    sx < -0.25f,
                    in.jump(), in.shift(), in.sprint()
            );
        }
        if (et != null && et.isEnabled()) {
            int jumpOverride = et.consumeAutoJumpOverride();
            if (jumpOverride != 0) {
                Input in = this.keyPresses;
                this.keyPresses = new Input(
                        in.forward(), in.backward(), in.left(), in.right(),
                        jumpOverride > 0, in.shift(), in.sprint()
                );
            }
        }

        AutoMaceModule autoMace = mm.getAutoMace();
        if (autoMace != null && autoMace.hasDropSteerInput()) {
            float sx = autoMace.getDropMoveX();
            float sz = autoMace.getDropMoveZ();
            this.moveVector = new Vec2(sx, sz).normalized();
            Input in = this.keyPresses;
            this.keyPresses = new Input(
                    sz > 0.25f,
                    sz < -0.25f,
                    sx > 0.25f,
                    sx < -0.25f,
                    in.jump(), in.shift(), in.sprint()
            );
        }

        KillAuraModule killAura = mm.getKillAura();
        String mfMode = killAura != null && killAura.isMoveFixActive()
                ? killAura.getEffectiveMoveFixMode()
                : "Off";
        ScaffoldModule scaffold = mm.getScaffold();
        if (scaffold != null && scaffold.isEnabled()) {
            if (scaffold.shouldHoldSneak()) {
                boolean wasShift = this.keyPresses.shift();
                Input in = this.keyPresses;
                this.keyPresses = new Input(
                        in.forward(), in.backward(), in.left(), in.right(),
                        in.jump(), true, in.sprint()
                );
                if (!wasShift) {
                    this.moveVector = new Vec2(this.moveVector.x * 0.3f, this.moveVector.y * 0.3f);
                }
            }
            if (scaffold.shouldSuppressSprint() && this.keyPresses.sprint()) {
                Input in = this.keyPresses;
                this.keyPresses = new Input(
                        in.forward(), in.backward(), in.left(), in.right(),
                        in.jump(), in.shift(), false
                );
            }
            if ("Off".equals(mfMode) && scaffold.isMoveFixActive()) {
                Minecraft mc = Minecraft.getInstance();
                LocalPlayer lp = mc != null ? mc.player : null;
                if (lp != null && !lp.isFallFlying() && this.moveVector.lengthSquared() > 1e-4f) {
                    float[] fixed = KillAuraModule.computeFreeMoveFix(
                            this.moveVector.x, this.moveVector.y, lp.getYRot(), scaffold.getSilentYaw()
                    );
                    this.moveVector = new Vec2(fixed[0], fixed[1]).normalized();
                    if (scaffold.shouldHoldSneak() || this.keyPresses.shift()) {
                        this.moveVector = new Vec2(this.moveVector.x * 0.3f, this.moveVector.y * 0.3f);
                    }
                    boolean fwd = fixed[1] > 0.25f;
                    Input in = this.keyPresses;
                    boolean allowSprint = in.sprint() && fwd && !scaffold.shouldSuppressSprint();
                    this.keyPresses = new Input(
                            fwd,
                            fixed[1] < -0.25f,
                            fixed[0] > 0.25f,
                            fixed[0] < -0.25f,
                            in.jump(), in.shift(), allowSprint
                    );
                    if ((!fwd || scaffold.shouldSuppressSprint()) && lp.isSprinting()) {
                        lp.setSprinting(false);
                    }
                }
            }
        }
        boolean targetRelative = "Target".equals(mfMode);
        if ("Free".equals(mfMode) || targetRelative) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer lp = mc != null ? mc.player : null;
            if (lp != null && !lp.isFallFlying() && this.moveVector.lengthSquared() > 1e-4f) {
                float refYaw = targetRelative ? killAura.getTargetYaw(lp) : lp.getYRot();
                float[] fixed = KillAuraModule.computeFreeMoveFix(
                        this.moveVector.x, this.moveVector.y, refYaw, killAura.getSilentYaw()
                );
                this.moveVector = new Vec2(fixed[0], fixed[1]).normalized();
                boolean fwd = fixed[1] > 0.25f;
                Input in = this.keyPresses;
                this.keyPresses = new Input(
                        fwd,
                        fixed[1] < -0.25f,
                        fixed[0] > 0.25f,
                        fixed[0] < -0.25f,
                        in.jump(), in.shift(), in.sprint() && fwd
                );
                if (!fwd && lp.isSprinting()) {
                    lp.setSprinting(false);
                }
            }
        }

        SafeWalkModule safeWalk = mm.getSafeWalk();
        AntiAfkModule antiAfk = mm.getAntiAfk();
        boolean forceSneak = (safeWalk != null && safeWalk.shouldHoldSneak())
                || (antiAfk != null && antiAfk.shouldHoldSneak());
        if (forceSneak) {
            boolean wasShift = this.keyPresses.shift();
            Input in = this.keyPresses;
            this.keyPresses = new Input(
                    in.forward(), in.backward(), in.left(), in.right(),
                    in.jump(), true, in.sprint()
            );
            if (!wasShift) {
                this.moveVector = new Vec2(this.moveVector.x * 0.3f, this.moveVector.y * 0.3f);
            }
        }

        float afkStrafe = antiAfk != null ? antiAfk.getStrafeImpulse() : 0.0f;
        if (afkStrafe != 0.0f && this.moveVector.lengthSquared() < 0.01f) {
            float sx = forceSneak ? afkStrafe * 0.3f : afkStrafe;
            this.moveVector = new Vec2(sx, 0.0f);
            Input in = this.keyPresses;
            this.keyPresses = new Input(
                    in.forward(), in.backward(),
                    afkStrafe > 0.0f, afkStrafe < 0.0f,
                    in.jump(), in.shift(), in.sprint()
            );
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer lp = mc != null ? mc.player : null;
        ParkourModule parkour = mm.getParkour();
        AutoJumpModule autoJump = mm.getAutoJump();
        StrafeModule strafe = mm.getStrafe();
        SpeedModule speed = mm.getSpeed();
        VelocityModule velocity = mm.getVelocity();
        boolean forceJump = (parkour != null && parkour.consumeJumpPulse())
                || (autoJump != null && autoJump.shouldPressJump(lp))
                || (strafe != null && strafe.shouldAutoJump())
                || (speed != null && speed.shouldPressJump(lp))
                || (velocity != null && velocity.consumeJumpPulse())
                || (antiAfk != null && antiAfk.consumeJumpPulse());
        if (forceJump && !this.keyPresses.jump()) {
            Input in = this.keyPresses;
            this.keyPresses = new Input(
                    in.forward(), in.backward(), in.left(), in.right(),
                    true, in.shift(), in.sprint()
            );
        }

        dev.workutadlc.event.MovementInput mi = new dev.workutadlc.event.MovementInput(
                this.moveVector.y,
                this.moveVector.x,
                this.keyPresses.forward(),
                this.keyPresses.backward(),
                this.keyPresses.left(),
                this.keyPresses.right(),
                this.keyPresses.jump(),
                this.keyPresses.shift(),
                this.keyPresses.sprint()
        );
        mm.dispatchMovementInput(mi);
        if (mi.isCancelled()) {
            this.keyPresses = Input.EMPTY;
            this.moveVector = Vec2.ZERO;
        } else {
            this.keyPresses = new Input(
                    mi.isForwardPressed(),
                    mi.isBackwardPressed(),
                    mi.isLeftPressed(),
                    mi.isRightPressed(),
                    mi.isJumping(),
                    mi.isSneaking(),
                    mi.isSprinting()
            );
            this.moveVector = new Vec2(mi.getLeftImpulse(), mi.getForwardImpulse()).normalized();
            // Keep the reduced magnitude after the final input normalization.
            if ("Smart".equals(mfMode) && lp != null) {
                var motion = killAura.brakeSmartApproach(lp, this.moveVector);
                Vec2 limited = motion.vector();
                if (motion.stopped()) {
                    boolean shift = InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
                            || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
                    this.moveVector = Vec2.ZERO;
                    this.keyPresses = new Input(false, false, false, false,
                            shift || this.keyPresses.jump(), this.keyPresses.shift(), false);
                    if (lp.isSprinting()) lp.setSprinting(false);
                } else if (limited != this.moveVector) {
                    this.moveVector = limited;
                    Input keys = this.keyPresses;
                    this.keyPresses = new Input(limited.y > .01f, limited.y < -.01f,
                            limited.x > .01f, limited.x < -.01f, keys.jump(), keys.shift(), false);
                    if (lp.isSprinting()) lp.setSprinting(false);
                }
            }
        }
    }
}
