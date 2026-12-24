package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * Port of QuickClient DragonFly: horizontal/vertical velocity overrides while flying in creative mode.
 */
public final class DragonFlyModule extends Module {
    private final NumberSetting speedXZ = addSetting(new NumberSetting(
            "Speed XZ", "Horizontal flying speed override", 0.5, 10.0, 0.1, 1.0, ""
    ));
    private final NumberSetting speedY = addSetting(new NumberSetting(
            "Speed Y", "Vertical flying speed override", 0.5, 10.0, 0.1, 1.0, ""
    ));

    public DragonFlyModule() {
        super("dragon_fly", "DragonFly", "Overrides creative flight horizontal and vertical speed",
                Category.MOVEMENT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public NumberSetting getSpeedXZSetting() {
        return speedXZ;
    }

    public NumberSetting getSpeedYSetting() {
        return speedY;
    }

    public static double flyingLimit(double flyingSpeed, boolean sprinting) {
        return (sprinting ? flyingSpeed * 2.0 : flyingSpeed) * 0.98 / 0.09;
    }

    private static Vec3 clampHorizontal(Vec3 velocity, double limit) {
        double horiz = velocity.horizontalDistance();
        if (horiz <= limit) {
            return velocity;
        }
        double scale = limit / horiz;
        return new Vec3(velocity.x * scale, velocity.y, velocity.z * scale);
    }

    private static double[] horizontalInputDirection(float yawDeg, Vec2 move) {
        if (move == null) {
            return new double[]{0.0, 0.0};
        }
        double len = Math.hypot(move.x, move.y);
        if (len < 1.0E-4) {
            return new double[]{0.0, 0.0};
        }
        double yaw = Math.toRadians(yawDeg);
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        double left = move.x / len;
        double forward = move.y / len;
        return new double[]{left * cos - forward * sin, forward * cos + left * sin};
    }

    /**
     * Applies the QuickClient DragonTravelEvent velocity logic.
     */
    public Vec3 modifyTravelVelocity(
            Vec3 currentVelocity, float yawDeg, Vec2 moveVector, Input input,
            float abilitiesFlyingSpeed, boolean sprinting, double xzSetting, double ySetting
    ) {
        if (currentVelocity == null || input == null) {
            return currentVelocity;
        }
        boolean move = input.forward() != input.backward() || input.left() != input.right();
        boolean vertical = input.jump() != input.shift();
        Vec3 velocity = currentVelocity;
        if (!move) {
            velocity = new Vec3(0.0, velocity.y, 0.0);
        } else if (!vertical) {
            double[] dir = horizontalInputDirection(yawDeg, moveVector);
            velocity = new Vec3(dir[0] * xzSetting, velocity.y, dir[1] * xzSetting);
        } else {
            velocity = clampHorizontal(velocity, flyingLimit(abilitiesFlyingSpeed, sprinting));
        }

        if (!vertical) {
            velocity = new Vec3(velocity.x, 0.0, velocity.z);
        } else if (!move) {
            double y = input.jump() ? ySetting : -ySetting;
            velocity = new Vec3(velocity.x, y, velocity.z);
        }
        return velocity;
    }
}
