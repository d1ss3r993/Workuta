package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.EntityCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Combat module: automatically raises a held shield against incoming melee swings or arrows.
 */
public final class AutoShieldModule extends Module {
    private final NumberSetting range = addSetting(new NumberSetting(
            "Range", "Threat detection radius for attackers", 2.5, 8.0, 0.25, 4.5, "m"
    ));
    private final BooleanSetting blockProjectiles = addSetting(new BooleanSetting(
            "Block Projectiles", "Raise shield when arrows or tridents fly toward you", true
    ));
    private final BooleanSetting dropOnAxe = addSetting(new BooleanSetting(
            "Drop On Axe", "Do not block attackers holding an axe to prevent shield stun", true
    ));
    private final NumberSetting holdTime = addSetting(new NumberSetting(
            "Hold Time", "Duration to hold shield up after detecting a threat", 0.15, 1.5, 0.05, 0.45, "s"
    ));
    private final BooleanSetting ignoreFriends = addSetting(new BooleanSetting(
            "Ignore Friends", "Do not trigger shield against friends", true
    ));

    private long releaseAtMs;
    private boolean holdingUse;

    public AutoShieldModule() {
        super("auto_shield", "AutoShield", "Automatically raises your shield on incoming attacks and projectiles",
                Category.COMBAT, Bind.NONE, false);
    }

    public static boolean shouldRaiseShield(
            boolean hasShield,
            boolean attackerNear,
            boolean attackerHasAxe,
            boolean dropOnAxe,
            boolean incomingProjectile,
            boolean blockProjectiles
    ) {
        if (!hasShield) {
            return false;
        }
        boolean meleeThreat = attackerNear && !(dropOnAxe && attackerHasAxe);
        boolean projThreat = blockProjectiles && incomingProjectile;
        return meleeThreat || projThreat;
    }

    private void releaseShield(Minecraft mc) {
        if (holdingUse && mc != null && mc.options != null) {
            mc.options.keyUse.setDown(false);
        }
        holdingUse = false;
        releaseAtMs = 0L;
    }

    @Override
    protected void onDisable() {
        releaseShield(Minecraft.getInstance());
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null || mc.options == null) {
            releaseShield(mc);
            return;
        }
        LocalPlayer self = mc.player;
        if (!self.isAlive() || Module.isScreenBlocking(mc, false) || mc.options.keyAttack.isDown()) {
            releaseShield(mc);
            return;
        }
        boolean hasShield = self.getMainHandItem().is(Items.SHIELD) || self.getOffhandItem().is(Items.SHIELD);
        if (!hasShield) {
            releaseShield(mc);
            return;
        }

        double maxDistSq = range.get() * range.get();
        boolean attackerNear = false;
        boolean attackerAxe = false;
        EntityCache cache = EntityCache.getInstance();
        List<? extends Player> players = cache.isValidFor(mc.level) ? cache.getPlayers() : mc.level.players();
        for (int i = 0, n = players.size(); i < n; i++) {
            Player p = players.get(i);
            if (p == self || !p.isAlive() || p.isSpectator()) {
                continue;
            }
            if (ignoreFriends.get() && FriendManager.getInstance().isFriend(p)) {
                continue;
            }
            if (self.distanceToSqr(p) <= maxDistSq && (p.isSwinging() || p.getLookAngle().dot(self.position().subtract(p.position()).normalize()) > 0.35)) {
                ItemStack held = p.getMainHandItem();
                String path = held.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(held.getItem()).getPath();
                if (path.endsWith("_axe")) {
                    attackerAxe = true;
                }
                attackerNear = true;
                if (!attackerAxe) {
                    break;
                }
            }
        }

        boolean projThreat = false;
        if (blockProjectiles.get()) {
            List<Entity> all = cache.isValidFor(mc.level) ? cache.getProjectiles() : null;
            Iterable<Entity> iter = all != null ? all : mc.level.entitiesForRendering();
            Vec3 selfCenter = self.position().add(0.0, self.getBbHeight() * 0.5, 0.0);
            for (Entity e : iter) {
                if (!(e instanceof Projectile proj) || proj instanceof net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl) {
                    continue;
                }
                if (proj instanceof AbstractArrow arrow && arrow.onGround()) {
                    continue;
                }
                Vec3 v = proj.getDeltaMovement();
                if (v.lengthSqr() < 0.04) {
                    continue;
                }
                Vec3 toSelf = selfCenter.subtract(proj.position());
                double distSq = toSelf.lengthSqr();
                if (distSq <= 100.0 && v.normalize().dot(toSelf.normalize()) > 0.72) {
                    projThreat = true;
                    break;
                }
            }
        }

        long now = System.currentTimeMillis();
        if (shouldRaiseShield(true, attackerNear, attackerAxe, dropOnAxe.get(), projThreat, blockProjectiles.get())) {
            releaseAtMs = now + Math.round(holdTime.get() * 1000.0);
            mc.options.keyUse.setDown(true);
            holdingUse = true;
        } else if (holdingUse) {
            if (attackerAxe && dropOnAxe.get() || now >= releaseAtMs) {
                releaseShield(mc);
            } else {
                mc.options.keyUse.setDown(true);
            }
        }
    }
}
