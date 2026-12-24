package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.component.DataComponents;

/**
 * Combat module: prevents accidental attacks and melee damage against added friends.
 */
public final class NoFriendDamageModule extends Module {
    private final BooleanSetting cancelAttacks = addSetting(new BooleanSetting(
            "Cancel Attacks", "Block all melee attacks & packets against friends", true
    ));
    private final BooleanSetting cancelSwing = addSetting(new BooleanSetting(
            "Cancel Swing", "Also suppress arm swing when clicking a friend", true
    ));
    private final BooleanSetting alert = addSetting(new BooleanSetting(
            "Alert", "Show compact notice when an attack on a friend is blocked", false
    ));

    private long lastAlertMs;

    public NoFriendDamageModule() {
        super("no_friend_damage", "NoFriendDamage", "Cancels melee attacks and damage against friends",
                Category.COMBAT, Bind.NONE, false);
    }

    public boolean shouldBlockAttack(Entity target) {
        return isEnabled() && cancelAttacks.get() && FriendManager.getInstance().isFriend(target);
    }

    public boolean shouldBlockSwing(Entity target) {
        return isEnabled() && cancelAttacks.get() && cancelSwing.get() && FriendManager.getInstance().isFriend(target);
    }

    public boolean shouldBlockPiercingAttack(Minecraft mc) {
        if (!isEnabled() || !cancelAttacks.get() || mc == null || mc.player == null || mc.level == null) {
            return false;
        }
        if (FriendManager.getInstance().isFriend(mc.crosshairPickEntity)) {
            onAttackBlocked(mc.crosshairPickEntity);
            return true;
        }
        ItemStack held = mc.player.getMainHandItem();
        PiercingWeapon pw = held.get(DataComponents.PIERCING_WEAPON);
        double range = Math.max(3.0, mc.player.entityInteractionRange());
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(range));
        AABB box = mc.player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        EntityHitResult ehr = ProjectileUtil.getEntityHitResult(
                mc.player, eye, end, box,
                e -> !e.isSpectator() && e.isPickable() && FriendManager.getInstance().isFriend(e),
                range * range
        );
        if (ehr != null) {
            onAttackBlocked(ehr.getEntity());
            return true;
        }
        return false;
    }

    @Override
    protected void onDisable() {
        lastAlertMs = 0L;
    }

    public void onAttackBlocked(Entity target) {
        if (!alert.get() || target == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastAlertMs < 1200L) {
            return;
        }
        lastAlertMs = now;
        InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
        if (ui != null) {
            ui.pushInfoNotice(target.getName().getString(), "FRIEND", true);
        }
    }
}
