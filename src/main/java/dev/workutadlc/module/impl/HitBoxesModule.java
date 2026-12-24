package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Combat module: expands entity target pick-radius hitboxes for easier melee hits.
 */
public final class HitBoxesModule extends Module {
    private final NumberSetting expand = addSetting(new NumberSetting(
            "Expand", "Extra hitbox pick radius expansion", 0.0, 1.0, 0.05, 0.25, "m"
    ));
    private final BooleanSetting players = addSetting(new BooleanSetting(
            "Players", "Expand hitboxes of other players", true
    ));
    private final BooleanSetting mobs = addSetting(new BooleanSetting(
            "Mobs", "Expand hitboxes of hostile and passive mobs", false
    ));
    private final BooleanSetting ignoreFriends = addSetting(new BooleanSetting(
            "Ignore Friends", "Keep friends at vanilla hitbox size", true
    ));
    private final BooleanSetting onlyWithWeapon = addSetting(new BooleanSetting(
            "Only With Weapon", "Only expand hitboxes while holding a melee weapon", false
    ));

    public HitBoxesModule() {
        super("hit_boxes", "HitBoxes", "Expands entity target hitboxes within a configurable margin",
                Category.COMBAT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public static float computeExpandedMargin(
            boolean enabled,
            boolean matchesTarget,
            boolean isFriend,
            boolean ignoreFriends,
            boolean hasWeapon,
            boolean requireWeapon,
            float expand
    ) {
        if (!enabled || !matchesTarget || (ignoreFriends && isFriend) || (requireWeapon && !hasWeapon)) {
            return 0.0f;
        }
        return Mth.clamp(expand, 0.0f, 1.0f);
    }

    public float getExtraPickRadius(Entity entity) {
        if (!isEnabled() || entity == null) {
            return 0.0f;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || entity == mc.player) {
            return 0.0f;
        }
        boolean matches = (players.get() && entity instanceof Player)
                || (mobs.get() && entity instanceof Mob);
        if (!matches) {
            return 0.0f;
        }
        boolean friend = entity instanceof Player && FriendManager.getInstance().isFriend(entity);
        boolean weapon = true;
        if (onlyWithWeapon.get()) {
            ItemStack held = mc.player.getMainHandItem();
            if (held.isEmpty()) {
                weapon = false;
            } else if (held.get(DataComponents.WEAPON) == null) {
                String p = BuiltInRegistries.ITEM.getKey(held.getItem()).getPath();
                weapon = p.endsWith("_sword") || p.endsWith("_axe") || p.contains("mace") || p.contains("trident");
            }
        }
        return computeExpandedMargin(
                true,
                true,
                friend,
                ignoreFriends.get(),
                weapon,
                onlyWithWeapon.get(),
                expand.getFloat()
        );
    }
}
