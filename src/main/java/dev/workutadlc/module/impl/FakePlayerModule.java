package dev.workutadlc.module.impl;

import com.mojang.authlib.GameProfile;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.mixin.MannequinAccessor;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Misc module: spawns a real Mannequin entity in Singleplayer (normal hits, knockback/armor testing)
 * and a jitter-free visual dummy on Multiplayer servers without sending invalid packets.
 */
public final class FakePlayerModule extends Module {
    public static final int FAKE_ENTITY_ID = -133742;

    private final ModeSetting spawnMode = addSetting(new ModeSetting(
            "Spawn Mode", "Where the dummy spawns relative to you",
            List.of("In Front", "At Self"), "In Front"
    ));
    private final BooleanSetting copyArmor = addSetting(new BooleanSetting(
            "Copy Armor", "Copy your current armor & held items onto the bot", true
    ));
    private final BooleanSetting autoHeal = addSetting(new BooleanSetting(
            "Auto Heal", "Restore dummy health automatically after hits", true
    ));
    private final NumberSetting health = addSetting(new NumberSetting(
            "Health", "Dummy HP value for testing TargetHUD & damage", 2.0, 20.0, 1.0, 20.0, " HP"
    ));

    private StationaryFakePlayer visualBot;
    private ClientLevel spawnedClientLevel;
    private volatile UUID serverMannequinUuid;
    private volatile int serverMannequinId = -1;
    private volatile boolean spawnPending;
    private volatile boolean serverMannequinDied;
    private volatile boolean serverMannequinGoneOnServer;
    private volatile boolean serverCheckPending;
    private long lastServerCheckMs;
    private int spawnSyncGraceTicks = 0;
    private final AtomicInteger spawnEpoch = new AtomicInteger();
    private static volatile boolean serverStoppingHookRegistered;

    public FakePlayerModule() {
        super("fake_player", "FakePlayer", "Real Mannequin in Singleplayer & visual test bot on servers",
                Category.MISC, Bind.NONE, false);
        registerServerStoppingHook();
    }

    private static synchronized void registerServerStoppingHook() {
        if (serverStoppingHookRegistered) {
            return;
        }
        try {
            ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
                var mm = dev.workutadlc.module.ModuleManager.getInstance();
                FakePlayerModule fp = mm != null ? mm.getFakePlayer() : null;
                if (fp != null) {
                    UUID id = fp.serverMannequinUuid;
                    fp.spawnEpoch.incrementAndGet();
                    fp.serverMannequinUuid = null;
                    fp.serverMannequinId = -1;
                    fp.spawnPending = false;
                    if (id != null && server != null) {
                        for (ServerLevel sl : server.getAllLevels()) {
                            Entity e = sl.getEntity(id);
                            if (e != null) {
                                e.remove(Entity.RemovalReason.DISCARDED);
                            }
                        }
                    }
                }
            });
            serverStoppingHookRegistered = true;
        } catch (Throwable ignored) {
        }
    }

    public static boolean isVisualFakePlayer(Entity entity) {
        return entity != null && entity.getId() == FAKE_ENTITY_ID;
    }

    public static boolean isFakePlayer(Entity entity) {
        if (entity == null) {
            return false;
        }
        if (entity.getId() == FAKE_ENTITY_ID) {
            return true;
        }
        dev.workutadlc.module.ModuleManager mm = dev.workutadlc.module.ModuleManager.getInstance();
        FakePlayerModule mod = mm != null ? mm.getFakePlayer() : null;
        return mod != null && mod.serverMannequinId > 0 && entity.getId() == mod.serverMannequinId;
    }

    public static boolean shouldDelayRespawnForKillEffect(boolean killEffectActive) {
        return killEffectActive;
    }

    public static boolean shouldRespawnServerMannequin(
            boolean spawnPending,
            boolean hasTrackedUuid,
            boolean clientEntityMissing,
            int syncGraceTicks,
            boolean clientSawDeath,
            boolean serverConfirmedGone,
            boolean killEffectActive
    ) {
        if (spawnPending || shouldDelayRespawnForKillEffect(killEffectActive)) {
            return false;
        }
        if (!hasTrackedUuid) {
            return true;
        }
        if (!clientEntityMissing || syncGraceTicks > 0) {
            return false;
        }
        return clientSawDeath || serverConfirmedGone;
    }

    @Override
    protected void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.level != null && mc.player != null
                && !shouldDelayRespawnForKillEffect(KillEffectModule.hasActiveEffect())) {
            spawnDummy(mc, mc.level, mc.player);
        }
    }

    @Override
    protected void onDisable() {
        despawnDummy(Minecraft.getInstance());
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            visualBot = null;
            spawnedClientLevel = null;
            serverMannequinUuid = null;
            serverMannequinId = -1;
            spawnPending = false;
            serverMannequinDied = false;
            serverMannequinGoneOnServer = false;
            serverCheckPending = false;
            lastServerCheckMs = 0L;
            spawnSyncGraceTicks = 0;
            spawnEpoch.incrementAndGet();
            return;
        }

        if (mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null) {
            if (visualBot != null) {
                despawnVisualBot();
            }
            if (spawnedClientLevel != mc.level) {
                despawnServerMannequin(mc.getSingleplayerServer());
                spawnPending = false;
                serverMannequinDied = false;
                serverMannequinGoneOnServer = false;
                serverCheckPending = false;
                lastServerCheckMs = 0L;
                spawnSyncGraceTicks = 0;
            }
            if (spawnSyncGraceTicks > 0) {
                spawnSyncGraceTicks--;
            }

            Entity clientBot = serverMannequinId > 0 ? mc.level.getEntity(serverMannequinId) : null;
            if (clientBot instanceof LivingEntity living) {
                if (!living.isAlive() || living.getHealth() <= 0.0f || living.deathTime > 0 || clientBot.isRemoved()) {
                    serverMannequinDied = true;
                }
            }
            boolean missingClientEntity = serverMannequinId > 0 && (clientBot == null || clientBot.isRemoved());
            if (!spawnPending && serverMannequinUuid != null && missingClientEntity
                    && spawnSyncGraceTicks == 0 && !serverMannequinDied && !serverMannequinGoneOnServer) {
                requestServerAliveCheck(mc.getSingleplayerServer(), serverMannequinUuid);
            }

            if (shouldRespawnServerMannequin(
                    spawnPending,
                    serverMannequinUuid != null,
                    missingClientEntity,
                    spawnSyncGraceTicks,
                    serverMannequinDied,
                    serverMannequinGoneOnServer,
                    KillEffectModule.hasActiveEffect()
            )) {
                serverMannequinDied = false;
                serverMannequinGoneOnServer = false;
                spawnServerMannequin(mc, mc.level, mc.player);
                return;
            }
            if (autoHeal.get() && serverMannequinUuid != null && serverMannequinId > 0) {
                float targetHp = health.getFloat();
                if (clientBot instanceof Mannequin cm && cm.isAlive() && cm.getHealth() > 0.0f
                        && cm.deathTime == 0 && cm.hurtTime == 0
                        && Math.abs(cm.getHealth() - targetHp) > 0.05f) {
                    IntegratedServer server = mc.getSingleplayerServer();
                    UUID targetUuid = serverMannequinUuid;
                    var dim = mc.level.dimension();
                    server.execute(() -> {
                        ServerLevel sl = server.getLevel(dim);
                        if (sl != null) {
                            Entity e = sl.getEntity(targetUuid);
                            if (e instanceof Mannequin m && m.isAlive() && m.getHealth() > 0.0f
                                    && m.deathTime == 0 && m.hurtTime == 0
                                    && Math.abs(m.getHealth() - targetHp) > 0.05f) {
                                m.setHealth(targetHp);
                            }
                        }
                    });
                }
            }
        } else {
            if (serverMannequinUuid != null && mc.getSingleplayerServer() != null) {
                despawnServerMannequin(mc.getSingleplayerServer());
            }
            if (visualBot == null || spawnedClientLevel != mc.level || visualBot.isRemoved()) {
                if (shouldDelayRespawnForKillEffect(KillEffectModule.hasActiveEffect())) {
                    return;
                }
                spawnVisualDummy(mc.level, mc.player);
                return;
            }
            if (visualBot.hurtTime == 0) {
                float targetHp = health.getFloat();
                if ((autoHeal.get() && Math.abs(visualBot.getHealth() - targetHp) > 0.05f)
                        || visualBot.getHealth() > targetHp + 0.05f) {
                    visualBot.setHealth(targetHp);
                }
            }
            visualBot.lockTransform();
        }
    }

    private void requestServerAliveCheck(IntegratedServer server, UUID targetUuid) {
        if (server == null || targetUuid == null || serverCheckPending) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        if (nowMs - lastServerCheckMs < 400L) {
            return;
        }
        lastServerCheckMs = nowMs;
        serverCheckPending = true;
        final int checkEpoch = spawnEpoch.get();
        try {
            server.execute(() -> {
                try {
                    if (spawnEpoch.get() != checkEpoch) {
                        return;
                    }
                    boolean alive = false;
                    for (ServerLevel sl : server.getAllLevels()) {
                        Entity e = sl.getEntity(targetUuid);
                        if (e != null && e.isAlive() && !e.isRemoved()) {
                            alive = true;
                            break;
                        }
                    }
                    if (!alive && spawnEpoch.get() == checkEpoch) {
                        serverMannequinGoneOnServer = true;
                    }
                } finally {
                    serverCheckPending = false;
                }
            });
        } catch (Throwable ignored) {
            serverCheckPending = false;
        }
    }

    public void onClientHit(Player attacker, Entity target) {
        if (!isEnabled() || visualBot == null || target != visualBot) {
            return;
        }
        visualBot.hurtTime = 10;
        visualBot.hurtDuration = 10;
        float dmg = (attacker != null && !attacker.onGround() && attacker.fallDistance > 0.05) ? 6.0f : 4.0f;
        float nextHp = visualBot.getHealth() - dmg;
        if (nextHp <= 0.0f) {
            nextHp = autoHeal.get() ? health.getFloat() : 1.0f;
        }
        visualBot.setHealth(Math.max(0.5f, Math.min(20.0f, nextHp)));
    }

    private void spawnDummy(Minecraft mc, ClientLevel level, LocalPlayer player) {
        if (mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null) {
            spawnServerMannequin(mc, level, player);
        } else {
            spawnVisualDummy(level, player);
        }
    }

    private void spawnServerMannequin(Minecraft mc, ClientLevel clientLevel, LocalPlayer player) {
        IntegratedServer server = mc.getSingleplayerServer();
        if (server == null) {
            return;
        }
        despawnServerMannequin(server);

        double[] coords = computeSpawnTransform(player);
        double sx = coords[0], sy = coords[1], sz = coords[2];
        float yaw = (float) coords[3];
        GameProfile profile = player.getGameProfile();
        float targetHp = health.getFloat();
        boolean copyEq = copyArmor.get();
        var dim = clientLevel.dimension();

        // Snapshot equipment stacks safely on client thread before posting to server thread
        EquipmentSlot[] slots = EquipmentSlot.values();
        net.minecraft.world.item.ItemStack[] copiedStacks = new net.minecraft.world.item.ItemStack[slots.length];
        if (copyEq) {
            for (int i = 0; i < slots.length; i++) {
                copiedStacks[i] = player.getItemBySlot(slots[i]).copy();
            }
        }

        spawnedClientLevel = clientLevel;
        serverMannequinDied = false;
        serverMannequinGoneOnServer = false;
        serverCheckPending = false;
        lastServerCheckMs = 0L;
        spawnPending = true;
        final int epoch = spawnEpoch.incrementAndGet();
        server.execute(() -> {
            try {
                if (!isEnabled() || spawnEpoch.get() != epoch) {
                    return;
                }
                ServerLevel sl = server.getLevel(dim);
                if (sl == null) {
                    return;
                }
                Mannequin bot = new Mannequin(EntityTypes.MANNEQUIN, sl);
                ((MannequinAccessor) bot).pulse$setProfile(ResolvableProfile.createResolved(profile));
                ((MannequinAccessor) bot).pulse$setImmovable(true);
                ((MannequinAccessor) bot).pulse$setHideDescription(true);
                bot.setCustomName(Component.literal("WorkutaDLCBot"));
                bot.setCustomNameVisible(true);
                bot.setPos(sx, sy, sz);
                bot.setYRot(yaw);
                bot.setXRot(0.0f);
                bot.setYHeadRot(yaw);
                bot.setYBodyRot(yaw);
                bot.setHealth(targetHp);
                if (copyEq) {
                    for (int i = 0; i < slots.length; i++) {
                        if (!copiedStacks[i].isEmpty()) {
                            bot.setItemSlot(slots[i], copiedStacks[i]);
                        }
                    }
                }
                sl.addFreshEntity(bot);
                if (spawnEpoch.get() == epoch && isEnabled()) {
                    serverMannequinUuid = bot.getUUID();
                    serverMannequinId = bot.getId();
                    spawnSyncGraceTicks = 15;
                } else {
                    bot.remove(Entity.RemovalReason.DISCARDED);
                }
            } finally {
                spawnPending = false;
            }
        });
    }

    private void spawnVisualDummy(ClientLevel level, LocalPlayer player) {
        despawnVisualBot();
        double[] coords = computeSpawnTransform(player);
        GameProfile profile = new GameProfile(
                UUID.nameUUIDFromBytes("WorkutaDLCBot".getBytes(StandardCharsets.UTF_8)),
                "WorkutaDLCBot"
        );
        StationaryFakePlayer bot = new StationaryFakePlayer(
                level, profile, coords[0], coords[1], coords[2], (float) coords[3]
        );
        bot.setId(FAKE_ENTITY_ID);
        bot.setHealth(health.getFloat());
        bot.setAbsorptionAmount(0.0f);
        if (copyArmor.get()) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                bot.setItemSlot(slot, player.getItemBySlot(slot).copy());
            }
        }
        level.addEntity(bot);
        this.visualBot = bot;
        this.spawnedClientLevel = level;
    }

    private double[] computeSpawnTransform(LocalPlayer player) {
        double sx = player.getX();
        double sy = player.getY();
        double sz = player.getZ();
        float bodyYaw = player.getYRot();
        if (spawnMode.is("In Front")) {
            double rad = Math.toRadians(player.getYRot());
            sx += -Math.sin(rad) * 2.5;
            sz += Math.cos(rad) * 2.5;
            bodyYaw = player.getYRot() + 180.0f;
        }
        return new double[]{sx, sy, sz, bodyYaw};
    }

    private void despawnDummy(Minecraft mc) {
        despawnVisualBot();
        if (mc != null && mc.getSingleplayerServer() != null) {
            despawnServerMannequin(mc.getSingleplayerServer());
        } else {
            serverMannequinUuid = null;
            serverMannequinId = -1;
            spawnPending = false;
            serverMannequinDied = false;
            serverMannequinGoneOnServer = false;
            serverCheckPending = false;
            lastServerCheckMs = 0L;
        }
        spawnedClientLevel = null;
    }

    private void despawnVisualBot() {
        if (spawnedClientLevel != null && visualBot != null) {
            try {
                spawnedClientLevel.removeEntity(FAKE_ENTITY_ID, Entity.RemovalReason.DISCARDED);
            } catch (Throwable ignored) {
            }
        }
        visualBot = null;
    }

    private void despawnServerMannequin(IntegratedServer server) {
        spawnEpoch.incrementAndGet();
        UUID oldUuid = serverMannequinUuid;
        serverMannequinUuid = null;
        serverMannequinId = -1;
        spawnPending = false;
        serverMannequinDied = false;
        serverMannequinGoneOnServer = false;
        serverCheckPending = false;
        lastServerCheckMs = 0L;
        spawnSyncGraceTicks = 0;
        if (oldUuid != null && server != null) {
            server.execute(() -> {
                for (ServerLevel sl : server.getAllLevels()) {
                    Entity e = sl.getEntity(oldUuid);
                    if (e != null) {
                        e.remove(Entity.RemovalReason.DISCARDED);
                    }
                }
            });
        }
    }

    private static final class StationaryFakePlayer extends RemotePlayer {
        private final double anchorX;
        private final double anchorY;
        private final double anchorZ;
        private final float anchorYaw;

        StationaryFakePlayer(ClientLevel level, GameProfile profile, double x, double y, double z, float yaw) {
            super(level, profile);
            this.anchorX = x;
            this.anchorY = y;
            this.anchorZ = z;
            this.anchorYaw = yaw;
            this.setNoGravity(true);
            lockTransform();
        }

        void lockTransform() {
            this.setDeltaMovement(Vec3.ZERO);
            this.setPos(anchorX, anchorY, anchorZ);
            this.xo = anchorX;
            this.yo = anchorY;
            this.zo = anchorZ;
            this.xOld = anchorX;
            this.yOld = anchorY;
            this.zOld = anchorZ;
            this.setYRot(anchorYaw);
            this.setXRot(0.0f);
            this.setYHeadRot(anchorYaw);
            this.setYBodyRot(anchorYaw);
            this.yRotO = anchorYaw;
            this.xRotO = 0.0f;
            this.yHeadRotO = anchorYaw;
            this.yBodyRotO = anchorYaw;
        }

        @Override
        public PlayerSkin getSkin() {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.player instanceof AbstractClientPlayer local) {
                return local.getSkin();
            }
            return super.getSkin();
        }

        @Override
        public void tick() {
            this.tickCount++;
            if (this.hurtTime > 0) {
                this.hurtTime--;
            }
            lockTransform();
        }

        @Override
        public void aiStep() {
            // Stay completely anchored with zero drift or bobbing
        }
    }
}
