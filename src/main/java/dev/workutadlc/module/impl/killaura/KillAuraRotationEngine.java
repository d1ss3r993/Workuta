package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.Locale;

/**
 * Runs the Celestial AttackAura rotation strategies (FunTime, SpookyTime, Shard,
 * Matrix, Snap, SpaceTime) for WorkutaDLC's KillAura.
 */
public final class KillAuraRotationEngine {
    private final AimEnvironment env;
    private final DirectAim directAim;
    private final AdaptiveAim adaptiveAim;
    private final ShieldAwareAim shieldAwareAim;
    private final SmoothAim smoothAim;
    private final TrackingAim trackingAim;
    private final InterpolatedAim interpolatedAim;
    private final CustomAim customAim;
    private final NeuroAim neuroAim;
    private AuraAimStrategy active;
    private String lastMode = "";
    private LocalPlayer trackedPlayer;

    public KillAuraRotationEngine(AimEnvironment env) {
        this.env = env;
        this.directAim = new DirectAim(env);
        this.adaptiveAim = new AdaptiveAim(env);
        this.shieldAwareAim = new ShieldAwareAim(env);
        this.smoothAim = new SmoothAim(env);
        this.trackingAim = new TrackingAim(env);
        this.interpolatedAim = new InterpolatedAim(env);
        this.customAim = new CustomAim(env);
        this.neuroAim = new NeuroAim(env);
    }

    public static String resolveModeKey(String mode) {
        if (mode == null) {
            return "funtime";
        }
        String normalized = mode.strip().toLowerCase(Locale.ROOT);
        if (normalized.equals("нейро")) return "neuro";
        if (normalized.equals("плавная")) {
            return "matrix";
        }
        if (normalized.equals("funtime") || normalized.equals("fun_time")) {
            return "funtime";
        }
        if (normalized.equals("spookytime") || normalized.equals("spooky_time")) {
            return "spookytime";
        }
        if (normalized.equals("spacetime") || normalized.equals("space_time")) {
            return "spacetime";
        }
        return normalized;
    }

    private AuraAimStrategy select(String modeKey) {
        return switch (modeKey) {
            case "matrix" -> this.directAim;
            case "snap" -> this.adaptiveAim;
            case "shard" -> this.shieldAwareAim;
            case "spookytime" -> this.trackingAim;
            case "spacetime" -> this.interpolatedAim;
            case "custom" -> this.customAim;
            case "neuro" -> this.neuroAim;
            default -> this.smoothAim;
        };
    }

    public Rotation update(String mode, Minecraft client, LocalPlayer player, LivingEntity target) {
        if (player == null) {
            reset();
            return null;
        }
        AimRotation.sync(player);
        if (this.trackedPlayer != player) {
            reset();
            this.trackedPlayer = player;
            AimRotation.resetForPlayer(player);
        }

        String modeKey = resolveModeKey(mode);
        if (this.active == null || !modeKey.equals(this.lastMode)) {
            if (this.active != null) {
                this.active.tickAim(player);
                this.active.rotationController().clearRotation(player);
            }
            this.active = select(modeKey);
            this.lastMode = modeKey;
            this.active.startAiming();
            this.active.updateAim();
        }

        if (target == null) {
            this.active.tickAim(player);
            return null;
        }

        this.active.updateTarget(client, player, target);
        Rotation rotation = this.active.currentRotation(player);
        if (rotation == null) {
            rotation = this.active.rotationController().currentRotation();
        }
        if (rotation != null) {
            Rotation clamped = rotation.clamped();
            AimRotation.recordApplied(player, clamped.yaw(), clamped.pitch());
            return clamped;
        }
        return null;
    }

    public void clearTarget(LocalPlayer player) {
        if (this.active != null) {
            this.active.tickAim(player);
            this.active.rotationController().clearRotation(player);
            this.active = null;
        }
    }

    public void reset() {
        if (this.active != null) {
            this.active.tickAim(this.trackedPlayer);
            this.active.rotationController().clearRotation(this.trackedPlayer);
        }
        this.active = null;
        this.lastMode = "";
        this.trackedPlayer = null;
        AimRotation.clearState();
    }

    public AuraAimStrategy activeStrategy() {
        return this.active;
    }
}
