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
    private final DuelPilot pilot=new DuelPilot();
    private DuelModel learned;

    boolean readyForSwing() { return learned==null ? motion.readyForSwing() : pilot.ready(); }
    void onSwing() {
        if (learned==null) motion.onSwing();
        else pilot.swing();
    }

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
        learned=null;
        pilot.reset();
    }

    @Override protected void prepareAttack(Minecraft client, LocalPlayer player, LivingEntity target) {
        if (target == null || !env.canRun()) {
            tickAim(player);
            return;
        }
        DuelModel selected=env.neuroSettings().training.active(player.getMainHandItem().is(net.minecraft.world.item.Items.MACE));
        if (target != tracked || selected!=learned) {
            learned=selected;
            pilot.reset();
            motion.reset();
            tracked = target;
        }
        NeuroSettings settings = env.neuroSettings();
        motion.configure(settings.profile(), settings.region());
        var box = target.getBoundingBox();
        Rotation current = AimRotation.resolvedRotation(player);
        Vec3 eye = player.getEyePosition();
        if (box.contains(eye)) {
            // There is no meaningful bearing while the two models overlap.
            pilot.reset();
            motion.reset();
            controller.updateTarget(target, current, current, RotationPriority.DEFAULT);
            return;
        }
        if (learned!=null) {
            var now=DuelTraining.Observation.of(current,eye,box,player.getDeltaMovement().y,player.getAttackStrengthScale(.5f));
            var visible=env.visibleRotation(player,target,now.aim());
            if (visible==null) { tickAim(player); return; }
            now=new DuelTraining.Observation(current,visible,now.range(),now.vertical(),now.strength());
            Rotation next=pilot.step(learned,now,controller.smoother().sensitivityStep());
            controller.updateTarget(target,current,next,pilot.ready() ? RotationPriority.FORCE : RotationPriority.DEFAULT);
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
        private float shake, pitchBias, horizontalSpeed, verticalSpeed, previousTurn;
        private Rotation previousObservation;
        private boolean responding;
        private float overshoot, peakSpeed, correctionGain;
        private int settling;
        private boolean stopShort;
        private double lastY;
        private float verticalActivity;
        private final AdaptiveAngleFilter filter = new AdaptiveAngleFilter();
        private NeuroProfile profile = NeuroProfile.BALANCED;
        private NeuroProfile.Focus focus = NeuroProfile.Focus.TORSO;
        private float strokeDirection;

        void configure(NeuroProfile next, NeuroProfile.Focus nextFocus) {
            if (next.equals(profile) && focus == nextFocus) return;
            // Do not carry momentum or a stale point from a different tuning.
            profile = next;
            focus = nextFocus;
            reset();
        }

        private float turn(float dx, float baseline) {
            float distance = Math.abs(dx);
            if (distance >= 14 && (strokeDirection == 0 || strokeDirection * dx < 0)) {
                settling = 0;
                strokeDirection = Math.signum(dx);
                peakSpeed = rng.nextFloat(28,32) * profile.yaw() / 32f;
                correctionGain = rng.nextFloat(.29f,.42f) * profile.correction() * .01f;
                // Direction is independent of the landing error so zero overshoot works too.
                overshoot = Math.min(4.5f,distance*rng.nextFloat(.032f,.098f)) * profile.overshoot() * .01f;
                stopShort = rng.nextFloat() < .32f;
                return Math.copySign(Math.min(rng.nextFloat(20,25) * profile.yaw() / 32f,
                        distance*rng.nextFloat(.36f,.61f)), dx);
            }
            if (strokeDirection != 0) {
                if (dx*strokeDirection >= 0) {
                    float remaining = stopShort
                            ? dx - Math.copySign(Math.min(distance*.65f, overshoot), dx)
                            : dx + strokeDirection*overshoot;
                    if (Math.abs(remaining) > peakSpeed) return Math.copySign(peakSpeed,dx);
                    strokeDirection = 0;
                    settling = rng.nextInt(4,8);
                    return remaining;
                }
                strokeDirection = 0;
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
            float spread = profile.spread() * .01f;
            float influence = switch (focus) {
                case CENTER -> 0;
                case TORSO -> .07f;
                case CHEST -> .045f;
                case WHOLE -> .72f;
            };
            float ceiling = focus == NeuroProfile.Focus.WHOLE ? 24 : 1.25f;
            float offset = Mth.clamp((sampled.pitch()-torsoPitch) * Math.min(1, influence*spread),-ceiling,ceiling);
            return new Rotation(sampled.yaw(), torsoPitch + offset).clamped();
        }

        Rotation observe(Vec3 eye, AABB box) {
            Vec3 sample = samplePoint(box);
            Vec3 center = box.getCenter();
            Vec3 torso = new Vec3(center.x, box.minY + box.getYsize()*focus.height, center.z);
            Rotation body = Rotation.between(eye,torso);
            Rotation focus = trackHeight(box.minY,Rotation.between(eye,sample),body.pitch());
            // Let the aim rest on a part of the body instead of sweeping from edge to edge.
            float bias = Mth.wrapDegrees(focus.yaw()-body.yaw());
            float weight = switch (this.focus) {
                case CENTER -> 0;
                case WHOLE -> .92f;
                case CHEST, TORSO -> inCombo() ? .28f : .42f;
            };
            float limit = this.focus == NeuroProfile.Focus.WHOLE ? 15 : 4;
            float offset = bias * Math.min(1, weight * profile.spread() * .01f);
            return new Rotation(body.yaw()+Mth.clamp(offset,-limit,limit),focus.pitch());
        }

        boolean readyForSwing() {
            // Do not attack in the middle of a fast sweep across a hitbox.
            return responding && Math.abs(previousTurn) <= 12f;
        }

        private static float velocity(float last,float change) {
            if (Math.abs(change)>24 || change*last<0) return 0;
            return Mth.lerp(.65f,last,Mth.clamp(change,-10,10));
        }

        private static float lead(float speed,float latest) {
            if (speed*latest<=0) return 0;
            return Math.copySign(Math.min(Math.abs(speed)*1.4f,Math.abs(latest)*1.3f),speed);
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
            Rotation seen = filter.apply(observations.removeFirst(), profile.filter());
            // Changes in the opponent's trajectory reach the hand later than the eye.
            // Carry a fraction of the previous sweep instead of instantly reversing.
            if (previousObservation != null) {
                float movement = Mth.wrapDegrees(seen.yaw()-previousObservation.yaw());
                if (profile==NeuroProfile.AUTO) {
                    horizontalSpeed=velocity(horizontalSpeed,movement);
                    verticalSpeed=velocity(verticalSpeed,seen.pitch()-previousObservation.pitch());
                } else horizontalSpeed = .54f*horizontalSpeed + .46f*Mth.clamp(movement,-10f,10f);
            }
            previousObservation = seen;
            float drift = horizontalSpeed * (inCombo() ? .65f : .40f) * profile.lead() * .01f;
            // Compensate for observation delay only while the latest movement agrees.
            Rotation aim = profile==NeuroProfile.AUTO
                    ? new Rotation(seen.yaw()+lead(horizontalSpeed,Mth.wrapDegrees(observed.yaw()-seen.yaw())),
                            seen.pitch()+lead(verticalSpeed,observed.pitch()-seen.pitch())).clamped()
                    : tremor(seen.withYaw(seen.yaw()+drift));
            float error = Mth.wrapDegrees(aim.yaw()-from.yaw());
            if (settling == 0 && strokeDirection == 0 && flick == 0 && Math.abs(horizontalSpeed)<.48f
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
            float amount = profile.tremor() * .01f;
            return new Rotation(desired.yaw()+yaw*amount, desired.pitch()+pitchBias*amount).clamped();
        }

        boolean inCombo() { return combo > 0; }

        void onSwing() {
            if (inCombo()) combo--;
            else if (rng.nextFloat() < .24f) combo = rng.nextInt(1,3);
            comboTime = 24;
            if (rng.nextFloat() < .6f) {
                float impulse = rng.nextFloat(.65f,2.4f) * profile.impulse() * .01f;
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
                flick = Math.copySign(rng.nextFloat(.85f,2.3f),horizontalSpeed) * profile.impulse() * .01f;
                farDelay = rng.nextInt(9,21);
            }
        }

        // Sample in box-local coordinates so moving or crouching never leaves the point behind.
        Vec3 samplePoint(AABB box) {
            if (pointTick >= duration) {
                start = end;
                boolean torso = focus != NeuroProfile.Focus.WHOLE && (inCombo() || rng.nextFloat() < .58f);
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
            horizontalSpeed = verticalSpeed = previousTurn = 0;
            responding = false;
            farDelay = combo = comboTime = shakeTicks = restTicks = 0;
            settling = 0;
            overshoot = strokeDirection = 0;
            filter.reset();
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
                speed = (fast ? rng.nextFloat(27, 32) : rng.nextFloat(18, 26)) * profile.yaw() / 32f;
                gain = fast ? rng.nextFloat(.59f, .76f) : rng.nextFloat(.33f, .47f);
                carry = rng.nextFloat(.18f, .36f);
            }
            ticks--;
            float dx = Mth.wrapDegrees(to.yaw()-from.yaw());
            float dy = to.clamped().pitch()-from.pitch();
            float error = (float)Math.hypot(dx,dy);
            float unit = Float.isFinite(grid) && grid > 0 ? grid : .001f;
            if (strokeDirection == 0 && flick == 0 && error <= Math.max(.035f,unit*.72f) && Math.hypot(vx,vy)<.45) {
                settling = 0;
                vx = vy = nx = ny = 0;
                return from;
            }
            // Correlated, low-amplitude movement fades as the turn settles.
            float noise = profile.tremor() * .01f;
            nx = nx*.52f + rng.nextFloat(-.32f,.32f)*Math.min(1,Math.abs(dx)/9)*noise;
            ny = ny*.62f + rng.nextFloat(-.13f,.13f)*Math.min(1,Math.abs(dy)/8)*noise;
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
            float jump = verticalActivity * profile.jump() * .01f;
            float pitchLimit = profile.pitch() * (1 + jump);
            float pace = speed / profile.yaw();
            float gainY = (.085f + Math.min(gain,.55f)*.075f + .173f*jump) * profile.pitch()/7f;
            vy = Mth.clamp(vy*momentum + dy*Math.min(.58f,gainY) + ny*.35f, -pitchLimit*pace, pitchLimit*pace);
            float yaw = AngleStep.quantize(vx,dx,unit,profile.yaw());
            float pitch = AngleStep.quantize(vy,dy,unit,pitchLimit);
            return new Rotation(from.yaw()+yaw,from.pitch()+pitch).clamped();
        }

    }
}
