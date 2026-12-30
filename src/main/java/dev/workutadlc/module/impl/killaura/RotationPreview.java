package dev.workutadlc.module.impl.killaura;

import java.util.Random;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Isolated, repeatable 20 Hz simulation. Never reads the game world or writes to the active controller. */
public final class RotationPreview {
    public enum Scene { STRAFE, JUMP, RUSH, REVERSE, FREE }
    public static final Vec3 EYE = new Vec3(0,1.62,0);
    public static final AABB CUSTOM_BOX = new AABB(-.31,0,3,.31,1.8,3.62);
    private static final long SEED = 81294;
    public static final int HISTORY = 64;
    private static final Rotation START = new Rotation(18,8);
    private static final long TICK_NS = 50_000_000;
    private final Random rng = new Random(SEED);
    private final NeuroAim.Motion hand = new NeuroAim.Motion(rng);
    private RotationRandom direct = new RotationRandom(SEED);
    private final Rotation[] angles = new Rotation[HISTORY];
    private final Rotation[] targets = new Rotation[HISTORY];
    private int count, tick;
    private long lastFrame, nanos;
    private int pending;
    private boolean playing = true, slow;
    private Scene scene = Scene.STRAFE;
    private double draggedX, draggedY;
    private Rotation current = START;
    private Rotation desired = new Rotation(0,0);
    private AABB box = targetAt(0);
    private boolean contact;
    private int lastSwing = -20;
    private static final int SWING_INTERVAL = 12;
    private final byte[] events = new byte[HISTORY];
    private final byte[] contacts = new byte[HISTORY];
    private int inRange, onTarget;
    private record Reference(NeuroProfile profile, NeuroProfile.Focus focus, MatrixSettings matrix,
                             int delay, String name, RotationPreview trace) {}
    private Reference reference;
    private final DuelPilot pilot=new DuelPilot();
    private DuelModel personal;
    private boolean mace;
    public void previewMace(boolean heavy) {
        if (mace==heavy) return;
        mace=heavy;
        clearReference();
    }
    public void clearReference() {
        reference=null;
        restart();
    }

    private void useModel(DuelModel model) {
        if (personal==model) return;
        personal=model;
        pilot.reset();
        hand.reset();
    }

    /** A fixed reference never changes the active weapon model or live aura. */
    public void comparePersonal(DuelModel model,String name) {
        if (model==null) return;
        var trace=new RotationPreview();
        trace.personal=model;
        reference=new Reference(null,null,null,0,name,trace);
        restart();
    }

    public void forgetPersonal(DuelModel model) {
        if (model!=null && reference!=null && reference.trace.personal==model) reference=null;
    }
    private Comparison comparison;
    private Stats stats;
    public record Stats(float yawPerTick, float pitchPerTick, int hits, int misses) {}

    /** One clock and target for all three. Only the comparison page needs the two extra traces. */
    public final class Comparison {
        private final RotationPreview matrixRun = new RotationPreview();
        private final RotationPreview customRun = new RotationPreview();

        private Comparison() {}

        public RotationPreview trace(int index) {
            return switch (index) {
                case 0 -> RotationPreview.this;
                case 1 -> matrixRun;
                case 2 -> customRun;
                default -> throw new IllegalArgumentException("Unknown trace " + index);
            };
        }

        private void reset() {
            matrixRun.restart();
            customRun.restart();
            matrixRun.box = customRun.box = box;
            matrixRun.desired = customRun.desired = desired;
        }

        public void advance(NeuroSettings neuro, MatrixSettings matrix, CustomRotationProfile custom,
                            double sensitivity, double range) {
            AABB frame = targetAt(tick);
            float grid = RotationSmoother.sensitivityStep(sensitivity);
            useModel(neuro.training.active(mace));
            advanceBox(frame,neuro.profile(),neuro.region(),matrix,neuro.reactionTicks(),grid,range);
            matrixRun.advanceBox(frame,null,null,matrix,0,grid,range);
            customRun.advanceCustomBox(frame,custom,null,sensitivity,range);
        }
    }

    public Comparison comparison() {
        if (comparison == null) comparison = new Comparison();
        if (comparison.matrixRun.tick != tick || comparison.matrixRun.box != box) restart();
        return comparison;
    }

    /** Sample states are -1 out of range, 0 off target and 1 on target. */
    public int contactAt(int ago) { return contacts[Math.floorMod(tick-1-ago,HISTORY)]-1; }

    public Stats stats() {
        if (stats != null) return stats;
        int hits=0, misses=0;
        double yaw=0, pitch=0;
        for (int i=0; i<count; i++) {
            int event=swing(i);
            if (event>0) hits++;
            if (event<0) misses++;
            if (i+1<count) {
                yaw+=Math.abs(Mth.wrapDegrees(angle(i).yaw()-angle(i+1).yaw()));
                pitch+=Math.abs(angle(i).pitch()-angle(i+1).pitch());
            }
        }
        int divisor=Math.max(1,count-1);
        return stats=new Stats((float)(yaw/divisor),(float)(pitch/divisor),hits,misses);
    }

    public void toggleReference(NeuroSettings neuro, MatrixSettings matrix, boolean adaptive) {
        if (reference != null) {
            reference = null;
            return;
        }
        MatrixSettings snapshot = new MatrixSettings();
        snapshot.focus.setValueQuiet(matrix.focus.get());
        for (int i=0;i<matrix.controls.size();i++) {
            snapshot.controls.get(i).setValueQuiet(matrix.controls.get(i).get());
        }
        reference = new Reference(adaptive ? neuro.profile() : null, neuro.region(), snapshot,
                neuro.reactionTicks(), adaptive ? "Auto" : "Matrix", new RotationPreview());
        restart();
    }

    public RotationPreview baseline() { return reference == null ? null : reference.trace; }
    public String baselineName() { return reference == null ? "" : reference.name; }

    /** Fraction of reachable ticks when the simulated ray intersects the target. No hit estimation. */
    public int coverage() { return inRange == 0 ? -1 : Math.round(100f*onTarget/inRange); }

    private void recordContact(boolean reachable) {
        int index = tick % HISTORY;
        if (count == HISTORY) {
            if (contacts[index] != 0) inRange--;
            if (contacts[index] == 2) onTarget--;
        }
        contacts[index] = (byte)(!reachable ? 0 : contact ? 2 : 1);
        if (reachable) inRange++;
        if (reachable && contact) onTarget++;
    }

    public void restart() {
        rng.setSeed(SEED);
        hand.reset();
        pilot.reset();
        direct = new RotationRandom(SEED);
        current = START;
        count = tick = pending = 0;
        inRange = onTarget = 0;
        if (reference != null) reference.trace.restart();
        lastFrame = nanos = 0;
        lastSwing = -20;
        contact = false;
        box = targetAt(0);
        desired = Rotation.between(EYE,box.getCenter());
        stats = null;
        if (comparison != null) comparison.reset();
    }

    public void scene(Scene next) {
        if (scene == next) return;
        scene = next;
        restart();
    }

    public void drag(double x, double y) {
        draggedX = Math.clamp(x,-3.4,3.4);
        draggedY = Math.clamp(y,-1.2,1.7);
        if (scene != Scene.FREE) scene(Scene.FREE);
        if (!playing) singleStep();
    }

    public Scene scene() { return scene; }
    public boolean playing() { return playing; }
    public void play(boolean value) {
        if (playing != value) {
            playing = value;
            pending = 0;
            lastFrame = 0;
        }
    }
    public void singleStep() { play(false); pending = Math.min(5,pending+1); }
    public boolean slow() { return slow; }
    public void toggleSlow() { slow = !slow; }
    public int tick() { return tick; }
    public int count() { return count; }
    public Rotation angle(int ago) { return angles[Math.floorMod(tick-1-ago,HISTORY)]; }
    public Rotation target(int ago) { return targets[Math.floorMod(tick-1-ago,HISTORY)]; }
    public Rotation current() { return current; }
    public Rotation desired() { return desired; }
    public AABB box() { return box; }
    public boolean contact() { return contact; }
    public boolean pulse() { return tick-lastSwing <= 3; }
    /** -1 is an intentional miss, +1 a simulated hit, 0 no swing. */
    public int swing(int ago) { return events[Math.floorMod(tick-1-ago,HISTORY)]; }
    public boolean lastMiss() { return count>0 && swing(0)<0; }

    /** Keep sub-tick time across frames. Limit catch-up after a long pause or a window resize. */
    public int steps(long now) {
        long elapsed = lastFrame == 0 ? 0 : Math.clamp(now-lastFrame,0L,TICK_NS*5);
        lastFrame = now;
        if (!playing) {
            int result = pending;
            pending = 0;
            return result;
        }
        nanos += slow ? elapsed/2 : elapsed;
        int steps = (int)(nanos/TICK_NS);
        nanos %= TICK_NS;
        return steps;
    }

    public void advance(NeuroSettings neuro, MatrixSettings matrix, boolean useNeuro, float grid, double range) {
        useModel(useNeuro && (reference==null || reference.trace.personal==null) ? neuro.training.active(mace) : null);
        AABB frame = targetAt(tick);
        if (reference != null) {
            reference.trace.advanceBox(frame,reference.profile,reference.focus,reference.matrix,reference.delay,grid,range);
        }
        advanceBox(frame,useNeuro ? neuro.profile() : null,neuro.region(),matrix,neuro.reactionTicks(),grid,range);
    }

    private void advanceBox(AABB frame, NeuroProfile profile, NeuroProfile.Focus focus, MatrixSettings matrix,
                            int reaction, float grid, double range) {
        box = frame;
        boolean reachable = box.distanceToSqr(EYE) <= range*range;
        boolean ready = tick - lastSwing >= SWING_INTERVAL && reachable;
        if (personal!=null) {
            float recovery=Math.min(1,(tick-lastSwing)/(float)SWING_INTERVAL);
            var now=DuelTraining.Observation.of(current,EYE,box,0,recovery);
            desired=now.aim();
            current=pilot.step(personal,now,grid);
            ready &= pilot.ready();
        } else if (profile != null) {
            hand.configure(profile,focus);
            desired = hand.observe(EYE,box);
            hand.trackDistance(!reachable);
            current = hand.follow(current,desired,grid,reaction);
            ready &= hand.readyForSwing();
        } else {
            desired = matrix.desired(EYE,box,current);
            current = matrix.step(current,desired,ready,tick,direct,grid);
        }
        finishStep(reachable,ready,profile!=null,range);
    }

    private void finishStep(boolean reachable, boolean ready, boolean adaptive, double range) {
        contact = box.clip(EYE,EYE.add(current.directionVector().scale(range))).isPresent();
        recordContact(reachable);
        events[tick % HISTORY] = 0;
        if (contact && ready) {
            events[tick % HISTORY] = 1;
            if (adaptive && personal==null) hand.onSwing();
            if (personal!=null) pilot.swing();
            lastSwing = tick;
        }
        save();
    }

    public void advanceCustom(CustomRotationProfile profile, Vec3 point, double sensitivity, double range) {
        advanceCustomBox(CUSTOM_BOX,profile,point,sensitivity,range);
    }

    private void advanceCustomBox(AABB frame, CustomRotationProfile profile, Vec3 point, double sensitivity, double range) {
        box = frame;
        Vec3 aim = point == null ? profile.aimPoint(box,tick) : point;
        desired = Rotation.between(EYE,aim);
        float distance = (float)Math.min(1,EYE.distanceTo(aim)/Math.max(.5,range));
        current = profile.step(current.yaw(),current.pitch(),desired.yaw(),desired.pitch(),distance,sensitivity,tick).rotation();
        boolean reachable = box.distanceToSqr(EYE) <= range*range;
        finishStep(reachable,reachable && tick-lastSwing>=SWING_INTERVAL,false,range);
    }

    private void save() {
        stats = null;
        int i = tick % HISTORY;
        angles[i] = current;
        targets[i] = desired;
        count = Math.min(count+1,HISTORY);
        tick++;
    }

    private AABB targetAt(int t) {
        double x = 0, y = 0, z = 2.85;
        switch (scene) {
            case STRAFE -> x = Math.sin(t*.12)*1.35;
            case JUMP -> {
                x = Math.sin(t*.10)*.9;
                double phase = t%20 / 12.0;
                y = Math.max(0,4.8*phase*(1-phase));
            }
            case RUSH -> {
                z = 2.85 + Math.cos(t*.1)*1.35;
                x = Math.sin(t*.11)*.8;
            }
            case REVERSE -> x = Math.clamp(Math.sin(t*.14)*4,-1.55,1.55);
            case FREE -> { x = draggedX; y = draggedY; }
        }
        return new AABB(x-.3,y,z-.3,x+.3,y+1.8,z+.3);
    }
}
