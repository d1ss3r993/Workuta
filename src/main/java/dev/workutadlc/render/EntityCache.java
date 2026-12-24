package dev.workutadlc.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.entity.vehicle.minecart.MinecartHopper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Single-pass per-tick entity classification cache so combat and render modules
 * never scan {@code level.entitiesForRendering()} redundantly each tick/frame.
 */
public final class EntityCache {
    private static final EntityCache INSTANCE = new EntityCache();

    private final List<Player> players = new ArrayList<>(16);
    private final List<LivingEntity> living = new ArrayList<>(64);
    private final List<ItemEntity> items = new ArrayList<>(64);
    private final List<Entity> projectiles = new ArrayList<>(32);
    private final List<Entity> explosives = new ArrayList<>(16);
    private final List<EndCrystal> endCrystals = new ArrayList<>(16);
    private final List<Entity> minecartContainers = new ArrayList<>(16);

    private final List<Player> playersView = Collections.unmodifiableList(players);
    private final List<LivingEntity> livingView = Collections.unmodifiableList(living);
    private final List<ItemEntity> itemsView = Collections.unmodifiableList(items);
    private final List<Entity> projectilesView = Collections.unmodifiableList(projectiles);
    private final List<Entity> explosivesView = Collections.unmodifiableList(explosives);
    private final List<EndCrystal> endCrystalsView = Collections.unmodifiableList(endCrystals);
    private final List<Entity> minecartContainersView = Collections.unmodifiableList(minecartContainers);

    private ClientLevel activeLevel;

    private EntityCache() {
    }

    public static EntityCache getInstance() {
        return INSTANCE;
    }

    public void update(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            clear();
            return;
        }
        activeLevel = mc.level;
        players.clear();
        living.clear();
        items.clear();
        projectiles.clear();
        explosives.clear();
        endCrystals.clear();
        minecartContainers.clear();

        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == null || e.isRemoved()) {
                continue;
            }
            if (e instanceof Player p) {
                players.add(p);
                living.add(p);
            } else if (e instanceof LivingEntity le) {
                living.add(le);
                if (e instanceof Creeper) {
                    explosives.add(e);
                }
            } else if (e instanceof ItemEntity item) {
                items.add(item);
            } else if (e instanceof EndCrystal crystal) {
                endCrystals.add(crystal);
            } else if (e instanceof PrimedTnt) {
                explosives.add(e);
            } else if (e instanceof Projectile) {
                projectiles.add(e);
            } else if (e instanceof MinecartChest || e instanceof MinecartHopper) {
                minecartContainers.add(e);
            }
        }
    }

    public void clear() {
        activeLevel = null;
        players.clear();
        living.clear();
        items.clear();
        projectiles.clear();
        explosives.clear();
        endCrystals.clear();
        minecartContainers.clear();
    }

    public boolean isValidFor(ClientLevel level) {
        return level != null && activeLevel == level;
    }

    public List<Player> getPlayers() {
        return playersView;
    }

    public List<LivingEntity> getLiving() {
        return livingView;
    }

    public List<ItemEntity> getItems() {
        return itemsView;
    }

    public List<Entity> getProjectiles() {
        return projectilesView;
    }

    public List<Entity> getExplosives() {
        return explosivesView;
    }

    public List<EndCrystal> getEndCrystals() {
        return endCrystalsView;
    }

    public List<Entity> getMinecartContainers() {
        return minecartContainersView;
    }
}
