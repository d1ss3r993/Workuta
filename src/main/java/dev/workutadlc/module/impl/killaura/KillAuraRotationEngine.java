package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.Locale;

public final class KillAuraRotationEngine {
    private final DirectAim directAim;
    private final CustomAim customAim;
    private final NeuroAim neuroAim;
    private AuraAimStrategy active;
    private String lastMode = "";
    private LocalPlayer trackedPlayer;

    public KillAuraRotationEngine(AimEnvironment env) {
        this.directAim = new DirectAim(env);
        this.customAim = new CustomAim(env);
        this.neuroAim = new NeuroAim(env);
    }

    /** Normalize saved names before ModeSetting validates its options. */
    public static String savedMode(String mode) {
        // Unrecognized names in early configs represented Neuro variants.
        String known = knownMode(mode);
        return known == null ? "Neuro" : known;
    }

    static String knownMode(String mode) {
        String key = mode == null ? "" : mode.strip().toLowerCase(Locale.ROOT);
        return switch (key) {
            case "grim", "shard", "spooky", "spookytime", "funtime", "smooth", "плавная", "плавный" -> "Grim";
            case "matrix", "snap" -> "Matrix";
            case "neuro", "нейро" -> "Neuro";
            case "custom", "кастомная" -> "Custom";
            default -> null;
        };
    }

    public static String resolveModeKey(String mode) {
        return savedMode(mode).toLowerCase(Locale.ROOT);
    }

    private AuraAimStrategy select(String modeKey) {
        return switch (modeKey) {
            case "matrix" -> directAim;
            case "custom" -> customAim;
            default -> neuroAim;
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

    public boolean neuroReadyForSwing() {
        return active == neuroAim && neuroAim.readyForSwing();
    }

    public boolean inCombo() {
        return active == neuroAim && neuroAim.motion.inCombo();
    }

    public void onSwing() {
        if (active == neuroAim) neuroAim.onSwing();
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
