package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The same bounded direct turn is used by the game and the isolated preview. */
public final class MatrixSettings {
    public final ModeSetting focus = new ModeSetting("Matrix focus", "Preferred point before testing line of sight",
            List.of("Nearest", "Torso", "Upper body", "Center"), "Nearest");
    public final NumberSetting yaw = new NumberSetting("Matrix yaw", "Horizontal limit per tick", 5, 120, 1, 52, "°");
    public final NumberSetting pitch = new NumberSetting("Matrix pitch", "Vertical limit per tick", 1, 45, 1, 5, "°");
    public final NumberSetting brake = new NumberSetting("Matrix braking", "Ease into the last part of a turn", 0, 100, 5, 0, "%");
    public final NumberSetting sway = new NumberSetting("Matrix sway", "Movement between swings", 0, 150, 5, 100, "%");
    public final List<NumberSetting> controls = List.of(yaw, pitch, brake, sway);

    /** An untouched Matrix profile uses the original full-lock rotation. */
    public boolean isTuned() {
        if (!focus.is(focus.getDefaultValue())) return true;
        for (var control : controls) if (!control.getDefaultValue().equals(control.get())) return true;
        return false;
    }

    public void reset() {
        focus.setValue(focus.getDefaultValue());
        for (var control : controls) control.setValue(control.getDefaultValue());
    }

    Rotation desired(Vec3 eye, AABB box, Rotation from) {
        if (box.contains(eye)) return from;
        Vec3 center = box.getCenter();
        if (!focus.is("Nearest")) {
            double height = NeuroProfile.Focus.from(focus.get()).height;
            return Rotation.between(eye, new Vec3(center.x, box.minY + box.getYsize()*height, center.z));
        }
        // Project onto the view ray, then inset the nearest point to avoid oscillating along an edge.
        Vec3 ray = from.directionVector();
        Vec3 near = eye.add(ray.scale(Math.max(0, center.subtract(eye).dot(ray))));
        double dx = box.getXsize()*.12, dy = box.getYsize()*.08, dz = box.getZsize()*.12;
        return Rotation.between(eye, new Vec3(
                Math.clamp(near.x, box.minX+dx, box.maxX-dx),
                Math.clamp(near.y, box.minY+dy, box.maxY-dy),
                Math.clamp(near.z, box.minZ+dz, box.maxZ-dz)));
    }

    Rotation step(Rotation from, Rotation target, boolean ready, int tick, RotationRandom random, float grid) {
        float dx = Mth.wrapDegrees(target.yaw() - from.yaw());
        float dy = target.pitch() - from.pitch();
        if (!ready && sway.get() > 0) {
            float amplitude = sway.getFloat()*.01f;
            dx += amplitude * ((float)Math.sin(tick)*3 + random.sampleFloat(-.5f,.5f));
            dy += amplitude * ((float)Math.cos(tick)*.5f + random.sampleFloat(-.5f,.5f));
        }
        return new Rotation(from.yaw()+axis(dx, yaw.getFloat(), grid),
                from.pitch()+axis(dy, pitch.getFloat(), grid)).clamped();
    }

    private float axis(float delta, float limit, float grid) {
        float gain = 1 - .78f*brake.getFloat()*.01f;
        float amount = Math.clamp(delta * gain,-limit,limit);
        return AngleStep.quantize(amount,delta,grid,limit);
    }
}
