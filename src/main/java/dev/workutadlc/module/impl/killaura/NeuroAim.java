package dev.workutadlc.module.impl.killaura;

import java.util.ArrayDeque;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.LivingEntity;

/** Procedural, tick-based motion. A fresh speed profile is sampled for each turn. */
final class NeuroAim extends AuraAimStrategy {
    final Motion motion = new Motion(new Random());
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
        Rotation current = AimRotation.resolvedRotation(player);
        Vec3 eye = player.getEyePosition();
        if (box.contains(eye)) {
            // There is no meaningful bearing while the two models overlap.
            motion.reset();
            controller.updateTarget(target, current, current, RotationPriority.DEFAULT);
            return;
        }
        Rotation desired = motion.observe(eye, box);
        Rotation visible = env.visibleRotation(player, target, desired);
        if (visible == null) {
            tickAim(player);
            return;
        }
        motion.trackDistance(box.distanceToSqr(eye) > env.attackRange()*env.attackRange());
        Rotation next = motion.follow(current, visible, controller.smoother().sensitivityStep(), env.reactionTicks());
        boolean ready = motion.readyForSwing() && env.canStartAttack(client, player, target);
        controller.updateTarget(target, current, next, ready ? RotationPriority.FORCE : RotationPriority.DEFAULT);
    }

    static final class Motion {
        private final Random rng;
        private float vx, vy, speed, gain, carry, nx, ny;
        private int ticks, pointTick, duration;
        private Vec3 start, end;
        private int farDelay, combo, comboTime;
        private float flick;
        private final ArrayDeque<Rotation> observations = new ArrayDeque<>(6);
        private int age, restTicks, shakeTicks;
        private float shake, pitchBias, horizontalSpeed, previousTurn;
        private Rotation previousObservation;
        private boolean responding;
        private float overshoot, peakSpeed, correctionGain;
        private int settling;
        private boolean stopShort;
        private double lastY;
        private float verticalActivity;

        private float turn(float dx, float baseline) {
            float distance = Math.abs(dx);
            if (distance >= 14 && (overshoot == 0 || overshoot*dx < 0)) {
                settling = 0;
                peakSpeed = rng.nextFloat(28,32);
                correctionGain = rng.nextFloat(.29f,.42f);
                // Some strokes stop short. Direction is stored separately from the landing error.
                float landing = Math.min(4.5f,distance*rng.nextFloat(.032f,.098f));
                overshoot = Math.copySign(landing, dx);
                stopShort = rng.nextFloat() < .32f;
                return Math.copySign(Math.min(rng.nextFloat(20,25),distance*rng.nextFloat(.36f,.61f)),dx);
            }
            if (overshoot != 0) {
                // Commit only while the target remains ahead of this stroke.
                if (dx*overshoot >= 0) {
                    float remaining = stopShort
                            ? dx - Math.copySign(Math.min(distance*.65f, Math.abs(overshoot)), dx)
                            : dx + overshoot;
                    if (Math.abs(remaining) > peakSpeed) return Math.copySign(peakSpeed,dx);
                    overshoot = 0;
                    settling = rng.nextInt(4,8);
                    return remaining;
                }
                overshoot = 0;
                settling = 6;
            }
            if (settling > 0) {
                settling--;
                return dx*correctionGain;
            }
            return baseline;
        }

        Rotation trackHeight(double y, Rotation sampled, float torsoPitch) {
            double change = Double.isNaN(lastY) ? 0 : Math.abs(y-lastY);
            lastY = y;
            // Respond immediately to jumps, then coast through the apex and settle on landing.
            float activity = (float)Math.clamp((change-.008)/.14, 0, 1);
            verticalActivity = Math.max(activity, verticalActivity*.76f);
            float offset = Mth.clamp((sampled.pitch()-torsoPitch)*.07f,-1.25f,1.25f);
            return new Rotation(sampled.yaw(), torsoPitch + offset).clamped();
        }

        Rotation observe(Vec3 eye, AABB box) {
            Vec3 sample = samplePoint(box);
            Vec3 torso = new Vec3(box.getCenter().x, box.minY + box.getYsize()*.63, box.getCenter().z);
            Rotation body = Rotation.between(eye,torso);
            Rotation focus = trackHeight(box.minY,Rotation.between(eye,sample),body.pitch());
            // Let the aim rest on a part of the body instead of sweeping from edge to edge.
            float bias = Mth.wrapDegrees(focus.yaw()-body.yaw());
            float weight = inCombo() ? .28f : .42f;
            return new Rotation(body.yaw()+Mth.clamp(bias*weight,-4f,4f),focus.pitch());
        }

        boolean readyForSwing() {
            // Do not attack in the middle of a fast sweep across a hitbox.
            return responding && Math.abs(previousTurn) <= 12f;
        }

        Rotation follow(Rotation from, Rotation observed, float grid, int reactionTicks) {
            int acquisition = Math.clamp(reactionTicks,1,5);
            int lag = Math.max(1, acquisition/2);
            observations.addLast(observed);
            while (observations.size() > lag+1) observations.removeFirst();
            if (age < acquisition || observations.size() <= lag) {
                age++;
                responding = false;
                return from;
            }
            responding = true;
            Rotation seen = observations.removeFirst();
            // Changes in the opponent's trajectory reach the hand later than the eye.
            // Carry a fraction of the previous sweep instead of instantly reversing.
            if (previousObservation != null) {
                float movement = Mth.wrapDegrees(seen.yaw()-previousObservation.yaw());
                horizontalSpeed = .54f*horizontalSpeed + .46f*Mth.clamp(movement,-10f,10f);
            }
            previousObservation = seen;
            float drift = horizontalSpeed * (inCombo() ? .65f : .40f);
            Rotation aim = tremor(seen.withYaw(seen.yaw()+drift));
            float error = Mth.wrapDegrees(aim.yaw()-from.yaw());
            if (settling == 0 && overshoot == 0 && flick == 0 && Math.abs(horizontalSpeed)<.48f
                    && Math.abs(error)<.67f && Math.abs(vx)<.5f) {
                aim = aim.withYaw(from.yaw());
                vx = nx = 0;
            }
            Rotation result = step(from,aim,grid);
            previousTurn = Mth.wrapDegrees(result.yaw()-from.yaw());
            return result;
        }

        // Small, correlated corrections with quiet intervals. No forced left/right cadence.
        Rotation tremor(Rotation desired) {
            if (restTicks > 0) {
                restTicks--;
                return desired;
            }
            if (shakeTicks == 0) {
                shakeTicks = rng.nextInt(2,5);
                shake = rng.nextFloat(-1f,1f);
                pitchBias = rng.nextFloat(-.14f,.14f);
            }
            float scale = settling > 0 ? .15f : Math.min(1.25f,.45f+Math.abs(horizontalSpeed)*.15f);
            float yaw = shake*scale;
            shake *= rng.nextFloat(.48f,.82f);
            if (--shakeTicks == 0) restTicks = rng.nextInt(4,14);
            return new Rotation(desired.yaw()+yaw, desired.pitch()+pitchBias).clamped();
        }

        boolean inCombo() { return combo > 0; }

        void onSwing() {
            if (inCombo()) combo--;
            else if (rng.nextFloat() < .24f) combo = rng.nextInt(1,3);
            comboTime = 24;
            if (rng.nextFloat() < .6f) {
                float impulse = rng.nextFloat(.65f,2.4f);
                flick = Math.abs(previousTurn) > .35f ? Math.copySign(impulse, previousTurn)
                        : (rng.nextBoolean() ? impulse : -impulse);
            }
            if (inCombo()) {
                flick *= .55f;
                pointTick = duration;
            }
        }

        void trackDistance(boolean far) {
            if (comboTime > 0 && --comboTime == 0) combo = 0;
            if (farDelay > 0) farDelay--;
            if (far && farDelay == 0 && responding && Math.abs(horizontalSpeed) > .85f) {
                flick = Math.copySign(rng.nextFloat(.85f,2.3f),horizontalSpeed);
                farDelay = rng.nextInt(9,21);
            }
        }

        // Sample in box-local coordinates so moving or crouching never leaves the point behind.
        Vec3 samplePoint(AABB box) {
            if (pointTick >= duration) {
                start = end;
                boolean torso = inCombo() || rng.nextFloat() < .58f;
                end = new Vec3(rng.nextDouble(.02,.98),
                        torso ? rng.nextDouble(.42,.78) : rng.nextDouble(.02,.98),
                        rng.nextDouble(.02,.98));
                pointTick = 0;
                duration = rng.nextBoolean() ? rng.nextInt(6,10) : rng.nextInt(10,18);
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
            age = 0;
            observations.clear();
            previousObservation = null;
            horizontalSpeed = previousTurn = 0;
            responding = false;
            farDelay = combo = comboTime = shakeTicks = restTicks = 0;
            settling = 0;
            overshoot = 0;
            lastY = Double.NaN;
            verticalActivity = 0;
            flick = 0;
            end = new Vec3(.5,.64,.5);
        }

        Rotation step(Rotation from, Rotation to, float grid) {
            if (ticks <= 0) {
                // Keep one rhythm for a short stroke instead of rolling a new speed every frame.
                boolean fast = rng.nextFloat() < .68f;
                ticks = fast ? rng.nextInt(1, 4) : rng.nextInt(2, 5);
                speed = fast ? rng.nextFloat(27, 32) : rng.nextFloat(18, 26);
                gain = fast ? rng.nextFloat(.59f, .76f) : rng.nextFloat(.33f, .47f);
                carry = rng.nextFloat(.18f, .36f);
            }
            ticks--;
            float dx = Mth.wrapDegrees(to.yaw()-from.yaw());
            float dy = to.clamped().pitch()-from.pitch();
            float error = (float)Math.hypot(dx,dy);
            float unit = Float.isFinite(grid) && grid > 0 ? grid : .001f;
            if (overshoot == 0 && flick == 0 && error <= Math.max(.035f,unit*.72f) && Math.hypot(vx,vy)<.45) {
                settling = 0;
                vx = vy = nx = ny = 0;
                return from;
            }
            // Correlated, low-amplitude movement fades as the turn settles.
            nx = nx*.52f + rng.nextFloat(-.32f,.32f)*Math.min(1,Math.abs(dx)/9);
            ny = ny*.62f + rng.nextFloat(-.13f,.13f)*Math.min(1,Math.abs(dy)/8);
            // Brake on reversals and ease into the final correction independently of pitch.
            float stroke = Math.clamp((Math.abs(dx)-1f)/12f,0f,1f);
            float inertia = vx*dx < 0 ? .12f : .24f + (carry-.24f)*stroke;
            float limit = Math.min(speed, 1.8f + Math.abs(dx) * speed / 43f);
            vx = turn(dx, Mth.clamp(vx*inertia + dx*(.49f+(gain-.49f)*stroke) + nx,-limit,limit));
            float momentum = Math.abs(dy) < 1 ? .28f : .45f;
            if (flick != 0) {
                vx = Mth.clamp(vx + flick,-speed,speed);
                flick = 0;
            }
            float pitchLimit = speed*(.21f + .23f*verticalActivity);
            vy = Mth.clamp(vy*momentum + dy*(.085f+Math.min(gain,.55f)*.075f+.19f*verticalActivity) + ny*.35f,-pitchLimit,pitchLimit);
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
