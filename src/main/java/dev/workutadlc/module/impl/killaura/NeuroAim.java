package dev.workutadlc.module.impl.killaura;

import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.LivingEntity;

/** Procedural, tick-based motion. A fresh speed profile is sampled for each turn. */
final class NeuroAim extends AuraAimStrategy {
    private final Motion motion = new Motion(new Random());
    private LivingEntity tracked;

    NeuroAim(AimEnvironment env) {
        super(env);
        hasTarget = true;
    }

    @Override boolean shouldTrack() { return false; }
    @Override public float yawSpeed() { return -1; }
    @Override public float pitchSpeed() { return -1; }

    @Override public void tickAim(LocalPlayer player) {
        super.tickAim(player);
        tracked = null;
    }

    @Override protected void prepareAttack(Minecraft client, LocalPlayer player, LivingEntity target) {
        if (target == null || !env.canRun()) {
            tickAim(player);
            return;
        }
        if (target != tracked) {
            motion.reset();
            tracked = target;
        }
        var box = target.getBoundingBox();
        var center = motion.samplePoint(box);
        Rotation current = AimRotation.resolvedRotation(player);
        Rotation desired = Rotation.between(player.getEyePosition(), center);
        Rotation next = motion.step(current, desired, controller.smoother().sensitivityStep());
        boolean ready = env.canStartAttack(client, player, target);
        controller.updateTarget(target, current, next, ready ? RotationPriority.FORCE : RotationPriority.DEFAULT);
        if (ready) canPerformAttack(client,player,target);
    }

    static final class Motion {
        private final Random rng;
        private float vx, vy, speed, gain, nx, ny;
        private int ticks, pointTick, duration;
        private Vec3 start, end;

        // Sample in box-local coordinates so moving or crouching never leaves the point behind.
        Vec3 samplePoint(AABB box) {
            if (pointTick >= duration) {
                start = end;
                end = new Vec3(rng.nextDouble(.02,.98), rng.nextDouble(.02,.98), rng.nextDouble(.02,.98));
                pointTick = 0;
                duration = rng.nextInt(5,11);
            }
            double t = ++pointTick / (double)duration;
            Vec3 point = start.lerp(end,t*t*(3-2*t));
            return new Vec3(box.minX + point.x*box.getXsize(),
                    box.minY + point.y*box.getYsize(),box.minZ + point.z*box.getZsize());
        }

        Motion(Random rng) { this.rng = rng; reset(); }

        void reset() {
            vx = vy = nx = ny = 0;
            ticks = pointTick = duration = 0;
            end = new Vec3(.5,.64,.5);
        }

        Rotation step(Rotation from, Rotation to, float grid) {
            if (ticks <= 0) {
                ticks = rng.nextInt(5, 12);
                speed = rng.nextFloat(18, 32);
                gain = rng.nextFloat(.23f, .34f);
            }
            ticks--;
            float dx = Mth.wrapDegrees(to.yaw()-from.yaw());
            float dy = to.clamped().pitch()-from.pitch();
            float error = (float)Math.hypot(dx,dy);
            float unit = Float.isFinite(grid) && grid > 0 ? grid : .001f;
            if (error <= Math.max(.035f,unit*.72f) && Math.hypot(vx,vy)<.45) {
                vx = vy = nx = ny = 0;
                return from;
            }
            // Correlated, low-amplitude movement fades as the turn settles.
            float noise = Math.min(1,error/8);
            nx = nx*.62f + rng.nextFloat(-.18f,.18f)*noise;
            ny = ny*.62f + rng.nextFloat(-.11f,.11f)*noise;
            float momentum = error < 1 ? .28f : .45f;
            // Scale the turn limit by remaining yaw, retaining room for a small correction.
            float limit = Math.min(speed, 1.6f + Math.abs(dx) * speed / 82f);
            vx = Mth.clamp(vx*momentum + dx*gain + nx,-limit,limit);
            float pitchLimit = speed*.36f;
            vy = Mth.clamp(vy*momentum + dy*gain*.48f + ny*.65f,-pitchLimit,pitchLimit);
            float yaw = quantize(vx,dx,unit);
            float pitch = quantize(vy,dy,unit);
            return new Rotation(from.yaw()+yaw,from.pitch()+pitch).clamped();
        }

        private static float quantize(float velocity, float error, float step) {
            float delta = Math.round(velocity/step)*step;
            if (delta == 0 && Math.abs(error) > step*.5f) return Math.copySign(step,error);
            return delta;
        }
    }
}
