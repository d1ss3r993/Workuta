package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.util.HealthResolver;
import dev.workutadlc.util.KillFeedParser;
import it.unimi.dsi.fastutil.ints.IntList;
import local.killeffect.WorkutaDLCKillEffectBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Render module: 23 cinematic 3D death effects (all 13 bundled engine/TCC Bus effects
 * plus native RenderPearl Sky Lightning & Soul Ascent 3D effects) with multiplayer
 * server teleport, vanish, spectator-swap, and RU/EN kill-feed string detection.
 */
public final class KillEffectModule extends Module {
    public static final String MODE_TCC_BUS = "TCC Bus";
    public static final String MODE_PRISON_REALM = "Prison Realm";
    public static final String MODE_SKY_LIGHTNING = "Sky Lightning";
    public static final String MODE_SOUL_ASCENT = "Soul Ascent";

    private static final int HELIX_SAMPLES = 25;
    private static final long SELF_ATTACK_WINDOW_MS = 3500L;
    private static final long RECENT_COMBAT_WINDOW_MS = 4500L;
    private static final long TRIGGER_DEDUP_MS = 2000L;

    private static final List<String> ALL_MODES = buildAllModes();

    private static List<String> buildAllModes() {
        List<String> modes = new ArrayList<>(WorkutaDLCKillEffectBridge.MODE_NAMES.size() + 3);
        for (String name : WorkutaDLCKillEffectBridge.MODE_NAMES) {
            modes.add(name);
            if ("Shahed".equals(name)) {
                modes.add(MODE_TCC_BUS);
            }
        }
        modes.add(MODE_SKY_LIGHTNING);
        modes.add(MODE_SOUL_ASCENT);
        modes.addAll(FinishMeshes.MODES);
        return List.copyOf(modes);
    }

    private record BoltSegment(float x0, float y0, float z0, float x1, float y1, float z1, float width) {
    }

    private record NativeKillEffect(
            double x, double y, double z, boolean skyLightning, long startMs, List<BoltSegment> bolt, String model,
            net.minecraft.world.entity.player.PlayerSkin skin, LivingEntityRenderState snapshot, int hiddenId
    ) {
    }

    public static boolean showingFigure(net.minecraft.world.entity.Entity entity) {
        if (NATIVE_EFFECTS.isEmpty() || entity.isAlive()) return false;
        int id=entity.getId();
        for (var effect : NATIVE_EFFECTS) if (effect.hiddenId()==id && id!=-1) return true;
        return false;
    }

    private static final class TrackedTarget {
        final int entityId;
        LivingEntity entity;
        String name;
        Vec3 lastPos;
        boolean lastOnGround;
        float lastYaw;
        float lastHealth;
        float maxHealth;
        long lastSeenMs;
        long lastAttackedBySelfMs;
        long lastHurtMs;
        boolean wasSpectator;
        boolean wasInvisible;
        LivingEntityRenderState cachedTccSnapshot;
        long lastSnapshotMs;

        TrackedTarget(LivingEntity entity, long now) {
            this.entityId = entity.getId();
            updateFrom(entity, now);
        }

        void updateFrom(LivingEntity entity, long now) {
            this.entity = entity;
            String n = entity.getName().getString();
            if (n != null && !n.isBlank()) {
                this.name = n;
            }
            this.lastPos = entity.position();
            this.lastOnGround = entity.onGround();
            this.lastYaw = entity.getYRot();
            this.lastHealth = HealthResolver.resolve(entity).total();
            this.maxHealth = Math.max(20.0f, entity.getMaxHealth());
            this.lastSeenMs = now;
            this.wasSpectator = entity.isSpectator();
            this.wasInvisible = entity.isInvisible();
        }
    }

    private final ModeSetting effect = addSetting(new ModeSetting(
            "Effect", "Visual 3D death effect style",
            ALL_MODES,
            "Shahed"
    ));
    private final BooleanSetting playersOnly = addSetting(new BooleanSetting(
            "Players Only", "Only trigger kill effects on players & test bots", false
    ));
    private final BooleanSetting serverDetect = addSetting(new BooleanSetting(
            "Server Detect", "Trigger kill effects when servers teleport, vanish, or switch killed targets to spectator", true
    ));
    private final BooleanSetting chatKillFeed = addSetting(new BooleanSetting(
            "Chat Kill Feed", "Trigger kill effects from RU/EN server kill & duel messages in chat, actionbar, or title", true
    ));
    private final BooleanSetting onlyMyKills = addSetting(new BooleanSetting(
            "Only My Kills", "Only trigger kill effects for targets you recently attacked or damaged", false
    ));
    private final BooleanSetting sound = addSetting(new BooleanSetting(
            "Sound", "Play cinematic kill effect audio", true
    ));
    private final NumberSetting volume = addSetting(new NumberSetting(
            "Volume", "Kill effect audio volume", 0.1, 2.0, 0.1, 1.0, "x"
    ));
    private final BooleanSetting starBurst = addSetting(new BooleanSetting(
            "Star Burst", "Emit extra star sparks on compatible effects", true
    ));
    private final ModeSetting shahedPaint = addSetting(new ModeSetting(
            "Shahed Paint", "Airframe paint finish for Shahed mode",
            List.of("Gray", "Black"),
            "Gray"
    ));
    private final BooleanSetting themeColor = addSetting(new BooleanSetting(
            "Theme Color", "Tint effect particles using active Material You theme colors", false
    ));

    private final Map<Integer, TrackedTarget> trackedTargets = new HashMap<>();
    private final Map<String, TrackedTarget> recentVanishedByName = new HashMap<>();
    private final Map<Integer, TrackedTarget> pendingVanishes = new LinkedHashMap<>();
    private final Map<Integer, Long> lastTriggeredById = new HashMap<>();
    private final Map<String, Long> lastTriggeredByName = new HashMap<>();
    private final Set<Integer> presentIdsScratch = new HashSet<>();
    private ClientLevel lastLevel;
    private Vec3 lastSelfPos;
    private long localTeleportSuppressUntilMs;

    private static final CopyOnWriteArrayList<NativeKillEffect> NATIVE_EFFECTS = new CopyOnWriteArrayList<>();
    private final Vector3f camRight = new Vector3f();
    private final Vector3f camUp = new Vector3f();
    private final Quaternionf crystalQuat = new Quaternionf();
    private final float[] hx = new float[HELIX_SAMPLES];
    private final float[] hy = new float[HELIX_SAMPLES];
    private final float[] hz = new float[HELIX_SAMPLES];
    private final float[] hhw = new float[HELIX_SAMPLES];
    private final int[] hBody = new int[HELIX_SAMPLES];
    private final int[] hCore = new int[HELIX_SAMPLES];

    public KillEffectModule() {
        super("kill_effect", "KillEffect",
                "23 3D kill effects (Shahed, TCC Bus, Sky Lightning, Soul Ascent) with server vanish/teleport & chat kill detection",
                Category.RENDER, Bind.NONE, false);
    }

    public static boolean hasActiveEffect() {
        return TccBusKillEffect.hasActiveEffects()
                || PrisonRealmKillEffect.hasActiveEffects()
                || WorkutaDLCKillEffectBridge.hasActiveEffects()
                || !NATIVE_EFFECTS.isEmpty();
    }

    public ModeSetting getEffectSetting() {
        return effect;
    }

    private boolean isNativeMode() {
        return effect.is(MODE_SKY_LIGHTNING) || effect.is(MODE_SOUL_ASCENT) || FinishMeshes.MODES.contains(effect.get());
    }

    private boolean isEligibleTarget(LivingEntity living, Entity self) {
        if (living == null || living == self) {
            return false;
        }
        return !playersOnly.get() || living instanceof Avatar;
    }

    public static boolean shouldTriggerTeleportKill(
            boolean recentCombat,
            double jumpDistSq,
            float prevHp,
            float curHp,
            float maxHp,
            boolean nowSpectator,
            boolean nowInvisible,
            boolean hasLootNearby,
            long msSinceSelfAttack
    ) {
        if (!recentCombat) {
            return false;
        }
        if (nowSpectator) {
            return true;
        }
        if (nowInvisible && hasLootNearby && msSinceSelfAttack <= SELF_ATTACK_WINDOW_MS) {
            return true;
        }
        if (jumpDistSq >= 14.0 * 14.0) {
            float resolvedMax = Math.max(1.0f, maxHp);
            boolean hpResetUp = curHp >= prevHp + 4.0f
                    || (curHp >= resolvedMax - 0.5f && prevHp <= resolvedMax - 2.5f);
            if (hpResetUp || hasLootNearby) {
                return true;
            }
            // Far spawn/lobby teleport right after our attack without self-damage (vs Ender Pearl's 5 HP cost)
            return jumpDistSq >= 48.0 * 48.0
                    && msSinceSelfAttack <= 2500L
                    && curHp >= prevHp - 0.5f;
        }
        return false;
    }

    public static boolean shouldTriggerVanishKill(
            boolean localPlayerTeleported,
            double distToLastPosSq,
            long msSinceSelfAttack,
            long msSinceHurt,
            boolean onlyMyKillsSetting,
            boolean hasLootNearby,
            float lastHp
    ) {
        if (localPlayerTeleported || distToLastPosSq > 24.0 * 24.0) {
            return false;
        }
        if (msSinceSelfAttack <= SELF_ATTACK_WINDOW_MS) {
            return true;
        }
        if (onlyMyKillsSetting) {
            return false;
        }
        return distToLastPosSq <= 16.0 * 16.0
                && msSinceHurt <= 1500L
                && (hasLootNearby || lastHp <= 8.0f);
    }

    @Override
    protected void onEnable() {
        syncBridgeConfig();
    }

    @Override
    protected void onDisable() {
        clearTracking();
        NATIVE_EFFECTS.clear();
        WorkutaDLCKillEffectBridge.disableAndClear();
        TccBusKillEffect.clear();
        PrisonRealmKillEffect.clear();
    }

    private void clearTracking() {
        trackedTargets.clear();
        recentVanishedByName.clear();
        pendingVanishes.clear();
        lastTriggeredById.clear();
        lastTriggeredByName.clear();
        lastSelfPos = null;
    }

    public void onLocalPlayerTeleport(Vec3 newPos) {
        if (!isEnabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (lastSelfPos == null || newPos == null || lastSelfPos.distanceToSqr(newPos) > 12.0 * 12.0) {
            localTeleportSuppressUntilMs = Math.max(localTeleportSuppressUntilMs, now + 1000L);
            pendingVanishes.clear();
        }
    }

    public void onAttack(Player attacker, Entity target) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player != attacker || !(target instanceof LivingEntity living)) {
            return;
        }
        if (!isEligibleTarget(living, mc.player) || living.isSpectator()) {
            return;
        }
        long now = System.currentTimeMillis();
        TrackedTarget t = upsertTarget(living, now);
        t.lastAttackedBySelfMs = now;
        t.lastHurtMs = now;
        maybeRefreshSnapshot(mc, t, living, now);
    }

    public void onDamageEvent(ClientLevel level, LivingEntity target, Entity attacker) {
        if (!isEnabled() || target == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || !isEligibleTarget(target, mc.player)) {
            return;
        }
        long now = System.currentTimeMillis();
        TrackedTarget t = upsertTarget(target, now);
        t.lastHurtMs = now;
        boolean bySelf = attacker == mc.player
                || (attacker instanceof TraceableEntity traceable && traceable.getOwner() == mc.player);
        if (bySelf) {
            t.lastAttackedBySelfMs = now;
            maybeRefreshSnapshot(mc, t, target, now);
        }
    }

    public void onEntitiesRemoving(ClientLevel level, IntList entityIds) {
        if (!isEnabled() || level == null || entityIds == null || entityIds.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level != level) {
            return;
        }
        long now = System.currentTimeMillis();
        List<TrackedTarget> matched = new ArrayList<>();
        for (int i = 0; i < entityIds.size(); i++) {
            int id = entityIds.getInt(i);
            TrackedTarget t = trackedTargets.remove(id);
            Entity e = level.getEntity(id);
            if (e instanceof LivingEntity living && isEligibleTarget(living, mc.player)) {
                if (t == null) {
                    t = new TrackedTarget(living, now);
                } else {
                    t.updateFrom(living, now);
                }
                maybeRefreshSnapshot(mc, t, living, now);
            }
            if (t != null) {
                t.lastSeenMs = now;
                if (t.name != null && !t.name.isBlank()) {
                    recentVanishedByName.put(t.name.toLowerCase(Locale.ROOT), t);
                }
                matched.add(t);
            }
        }
        // Mass entity removal (>= 4 tracked targets in one packet) indicates chunk unload / arena reset
        if (serverDetect.get() && !matched.isEmpty() && matched.size() < 4 && now >= localTeleportSuppressUntilMs) {
            for (TrackedTarget t : matched) {
                pendingVanishes.put(t.entityId, t);
            }
        }
    }

    public void onServerMessage(Component message, boolean isPlayerChat) {
        if (!isEnabled() || !chatKillFeed.get() || message == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) {
            return;
        }
        String selfName = mc.player.getName().getString();
        KillFeedParser.KillEvent event = KillFeedParser.parse(message.getString(), selfName, isPlayerChat);
        if (event == null) {
            return;
        }
        if (onlyMyKills.get() && !event.selfIsKiller()) {
            return;
        }
        long now = System.currentTimeMillis();
        TrackedTarget target = resolveTargetForKillEvent(mc, event, now);
        if (target == null || target.entity == null || target.lastPos == null) {
            return;
        }
        if (mc.player.position().distanceToSqr(target.lastPos) > 48.0 * 48.0) {
            return;
        }
        boolean actuallyDying = !target.entity.isRemoved()
                && (!target.entity.isAlive() || target.entity.getHealth() <= 0.0f || target.entity.deathTime > 0);
        pendingVanishes.remove(target.entityId);
        triggerKillEffect(mc, target, target.lastPos, target.lastOnGround, target.lastYaw, actuallyDying, now);
    }

    private TrackedTarget resolveTargetForKillEvent(Minecraft mc, KillFeedParser.KillEvent event, long now) {
        if (event.victim() != null) {
            String key = event.victim().toLowerCase(Locale.ROOT);
            for (TrackedTarget t : pendingVanishes.values()) {
                if (t.name != null && t.name.equalsIgnoreCase(event.victim())) {
                    return t;
                }
            }
            for (TrackedTarget t : trackedTargets.values()) {
                if (t.name != null && t.name.equalsIgnoreCase(event.victim())) {
                    return t;
                }
            }
            TrackedTarget vanished = recentVanishedByName.get(key);
            if (vanished != null && (now - vanished.lastSeenMs) <= RECENT_COMBAT_WINDOW_MS) {
                return vanished;
            }
            if (mc.level != null) {
                EntityCache cache = EntityCache.getInstance();
                Iterable<? extends Entity> living = cache.isValidFor(mc.level)
                        ? cache.getLiving()
                        : mc.level.entitiesForRendering();
                for (Entity e : living) {
                    if (e instanceof LivingEntity livingEnt && isEligibleTarget(livingEnt, mc.player)
                            && livingEnt.getName().getString().equalsIgnoreCase(event.victim())) {
                        return upsertTarget(livingEnt, now);
                    }
                }
            }
            return null;
        }
        if (!event.selfIsKiller()) {
            return null;
        }
        // Winner banner without victim name: pick the most recently self-attacked opponent
        TrackedTarget best = null;
        long bestAttackMs = 0L;
        for (TrackedTarget t : pendingVanishes.values()) {
            if ((now - t.lastAttackedBySelfMs) <= RECENT_COMBAT_WINDOW_MS && t.lastAttackedBySelfMs > bestAttackMs) {
                best = t;
                bestAttackMs = t.lastAttackedBySelfMs;
            }
        }
        for (TrackedTarget t : trackedTargets.values()) {
            if ((now - t.lastAttackedBySelfMs) <= RECENT_COMBAT_WINDOW_MS && t.lastAttackedBySelfMs > bestAttackMs) {
                best = t;
                bestAttackMs = t.lastAttackedBySelfMs;
            }
        }
        for (TrackedTarget t : recentVanishedByName.values()) {
            if ((now - t.lastAttackedBySelfMs) <= RECENT_COMBAT_WINDOW_MS && t.lastAttackedBySelfMs > bestAttackMs) {
                best = t;
                bestAttackMs = t.lastAttackedBySelfMs;
            }
        }
        return best;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (!isEnabled()) {
            return;
        }
        syncBridgeConfig();
        TccBusKillEffect.tick(mc);
        PrisonRealmKillEffect.tick(mc);
        if (mc == null || mc.level == null || mc.player == null) {
            clearTracking();
            NATIVE_EFFECTS.clear();
            lastLevel = null;
            return;
        }

        long now = System.currentTimeMillis();
        NATIVE_EFFECTS.removeIf(ef -> (now - ef.startMs()) > (ef.skyLightning() ? 1600L : 2600L));
        if (lastLevel != mc.level) {
            NATIVE_EFFECTS.clear();
            clearTracking();
            lastLevel = mc.level;
            lastSelfPos = mc.player.position();
            localTeleportSuppressUntilMs = now + 1200L;
            return;
        }

        Vec3 selfPos = mc.player.position();
        boolean localTeleported = now < localTeleportSuppressUntilMs
                || (lastSelfPos != null && selfPos.distanceToSqr(lastSelfPos) > 12.0 * 12.0);
        if (localTeleported) {
            localTeleportSuppressUntilMs = Math.max(localTeleportSuppressUntilMs, now + 1000L);
            pendingVanishes.clear();
        }
        lastSelfPos = selfPos;

        // 1. Flush packet-removed entities that didn't result from our own teleport/world unload
        if (!pendingVanishes.isEmpty()) {
            if (!localTeleported && serverDetect.get()) {
                for (TrackedTarget t : pendingVanishes.values()) {
                    if (t.lastPos == null) {
                        continue;
                    }
                    double distSq = t.lastPos.distanceToSqr(selfPos);
                    boolean hasLoot = distSq <= 24.0 * 24.0 && hasNearbyDroppedItem(mc.level, t.lastPos, 4.5);
                    if (shouldTriggerVanishKill(
                            false,
                            distSq,
                            now - t.lastAttackedBySelfMs,
                            now - t.lastHurtMs,
                            onlyMyKills.get(),
                            hasLoot,
                            t.lastHealth
                    )) {
                        triggerKillEffect(mc, t, t.lastPos, t.lastOnGround, t.lastYaw, false, now);
                    }
                }
            }
            pendingVanishes.clear();
        }

        // 2. Scan currently loaded living entities
        presentIdsScratch.clear();
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> livingEntities = cache.isValidFor(mc.level)
                ? cache.getLiving()
                : mc.level.entitiesForRendering();
        for (Entity e : livingEntities) {
            if (!(e instanceof LivingEntity living) || !isEligibleTarget(living, mc.player)) {
                continue;
            }
            int id = living.getId();
            presentIdsScratch.add(id);
            TrackedTarget existing = trackedTargets.get(id);
            boolean dying = !living.isAlive() || living.getHealth() <= 0.0f || living.deathTime > 0;
            float curHp = HealthResolver.resolve(living).total();
            float maxHp = Math.max(20.0f, living.getMaxHealth());

            if (existing != null) {
                if (living.hurtTime > 0 || curHp < existing.lastHealth - 0.3f) {
                    existing.lastHurtMs = now;
                }
            }

            if (dying) {
                if (existing != null) {
                    boolean allowed = !onlyMyKills.get() || (now - existing.lastAttackedBySelfMs) <= 5000L;
                    if (allowed) {
                        triggerKillEffect(mc, existing, living.position(), living.onGround(), living.getYRot(), true, now);
                    }
                    trackedTargets.remove(id);
                }
                continue;
            }

            if (existing != null && serverDetect.get() && !localTeleported) {
                double jumpDistSq = existing.lastPos != null ? existing.lastPos.distanceToSqr(living.position()) : 0.0;
                boolean nowSpec = !existing.wasSpectator && living.isSpectator();
                boolean nowInvis = !existing.wasInvisible && living.isInvisible();
                boolean recentSelf = (now - existing.lastAttackedBySelfMs) <= SELF_ATTACK_WINDOW_MS;
                boolean recentCombat = recentSelf || (!onlyMyKills.get()
                        && (now - existing.lastHurtMs) <= 2200L
                        && existing.lastPos != null
                        && existing.lastPos.distanceToSqr(selfPos) <= 20.0 * 20.0);
                boolean hasLoot = existing.lastPos != null
                        && (jumpDistSq >= 14.0 * 14.0 || nowInvis)
                        && hasNearbyDroppedItem(mc.level, existing.lastPos, 4.5);

                if (shouldTriggerTeleportKill(
                        recentCombat,
                        jumpDistSq,
                        existing.lastHealth,
                        curHp,
                        maxHp,
                        nowSpec,
                        nowInvis,
                        hasLoot,
                        now - existing.lastAttackedBySelfMs
                )) {
                    Vec3 deathPos = existing.lastPos != null ? existing.lastPos : living.position();
                    triggerKillEffect(mc, existing, deathPos, existing.lastOnGround, existing.lastYaw, false, now);
                    existing.lastAttackedBySelfMs = 0L;
                    existing.lastHurtMs = 0L;
                }
            }

            if (!living.isSpectator() && selfPos.distanceToSqr(living.position()) <= 52.0 * 52.0) {
                TrackedTarget t = upsertTarget(living, now);
                if (living.hurtTime > 0 && t.lastHurtMs == 0L) {
                    t.lastHurtMs = now;
                }
                if ((now - t.lastAttackedBySelfMs) <= SELF_ATTACK_WINDOW_MS) {
                    maybeRefreshSnapshot(mc, t, living, now);
                }
            } else if (existing != null && living.isSpectator()) {
                existing.wasSpectator = true;
            }
        }

        // 3. Fallback vanish check for entities removed without ClientboundRemoveEntitiesPacket
        Iterator<Map.Entry<Integer, TrackedTarget>> it = trackedTargets.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, TrackedTarget> entry = it.next();
            if (presentIdsScratch.contains(entry.getKey())) {
                continue;
            }
            TrackedTarget t = entry.getValue();
            it.remove();
            if (t.name != null && !t.name.isBlank()) {
                recentVanishedByName.put(t.name.toLowerCase(Locale.ROOT), t);
            }
            if (serverDetect.get() && !localTeleported && t.lastPos != null) {
                double distSq = t.lastPos.distanceToSqr(selfPos);
                boolean hasLoot = distSq <= 24.0 * 24.0 && hasNearbyDroppedItem(mc.level, t.lastPos, 4.5);
                if (shouldTriggerVanishKill(
                        false,
                        distSq,
                        now - t.lastAttackedBySelfMs,
                        now - t.lastHurtMs,
                        onlyMyKills.get(),
                        hasLoot,
                        t.lastHealth
                )) {
                    triggerKillEffect(mc, t, t.lastPos, t.lastOnGround, t.lastYaw, false, now);
                }
            }
        }

        recentVanishedByName.values().removeIf(t -> (now - t.lastSeenMs) > RECENT_COMBAT_WINDOW_MS);
        lastTriggeredById.values().removeIf(ts -> (now - ts) > TRIGGER_DEDUP_MS);
        lastTriggeredByName.values().removeIf(ts -> (now - ts) > TRIGGER_DEDUP_MS);
    }

    private TrackedTarget upsertTarget(LivingEntity living, long now) {
        TrackedTarget t = trackedTargets.get(living.getId());
        if (t == null) {
            t = new TrackedTarget(living, now);
            trackedTargets.put(living.getId(), t);
        } else {
            t.updateFrom(living, now);
        }
        return t;
    }

    private void maybeRefreshSnapshot(Minecraft mc, TrackedTarget t, LivingEntity living, long now) {
        if (!effect.is(MODE_TCC_BUS) && !effect.is(MODE_PRISON_REALM)) {
            return;
        }
        if (t.cachedTccSnapshot == null || (now - t.lastSnapshotMs) >= 400L) {
            LivingEntityRenderState snap = TccBusKillEffect.captureSnapshotSafe(mc, living);
            if (snap != null) {
                t.cachedTccSnapshot = snap;
                t.lastSnapshotMs = now;
            }
        }
    }

    private void triggerKillEffect(
            Minecraft mc,
            TrackedTarget target,
            Vec3 pos,
            boolean onGround,
            float yaw,
            boolean hideVanillaEntity,
            long now
    ) {
        Long prevIdTs = lastTriggeredById.get(target.entityId);
        if (prevIdTs != null && (now - prevIdTs) < TRIGGER_DEDUP_MS) {
            return;
        }
        String nameKey = target.name != null && !target.name.isBlank()
                ? target.name.toLowerCase(Locale.ROOT)
                : null;
        if (nameKey != null) {
            Long prevNameTs = lastTriggeredByName.get(nameKey);
            if (prevNameTs != null && (now - prevNameTs) < TRIGGER_DEDUP_MS) {
                return;
            }
            lastTriggeredByName.put(nameKey, now);
        }
        lastTriggeredById.put(target.entityId, now);

        Vec3 spawnPos = pos != null ? pos : target.entity.position();
        if (effect.is(MODE_TCC_BUS)) {
            TccBusKillEffect.spawn(
                    mc,
                    target.entity,
                    spawnPos,
                    yaw,
                    target.cachedTccSnapshot,
                    sound.get(),
                    volume.getFloat(),
                    hideVanillaEntity
            );
        } else if (effect.is(MODE_PRISON_REALM)) {
            PrisonRealmKillEffect.spawn(
                    mc,
                    target.entity,
                    spawnPos,
                    yaw,
                    target.cachedTccSnapshot,
                    sound.get(),
                    volume.getFloat(),
                    themeColor.get(),
                    starBurst.get(),
                    hideVanillaEntity
            );
        } else if (effect.is(MODE_SKY_LIGHTNING)) {
            spawnSkyLightning(mc, spawnPos.x, spawnPos.y, spawnPos.z);
        } else if (effect.is(MODE_SOUL_ASCENT)) {
            spawnSoulAscent(mc, spawnPos.x, spawnPos.y, spawnPos.z);
        } else if (FinishMeshes.MODES.contains(effect.get())) {
            boolean figure=FinishMeshes.hasFigure(effect.get());
            var skin=figure && target.entity instanceof net.minecraft.client.entity.ClientAvatarEntity avatar
                    ? avatar.getSkin() : null;
            var snapshot=figure && skin==null ? TccBusKillEffect.captureSnapshotSafe(mc,target.entity) : null;
            if (NATIVE_EFFECTS.size()>=24) NATIVE_EFFECTS.removeFirst();
            NATIVE_EFFECTS.add(new NativeKillEffect(spawnPos.x,spawnPos.y,spawnPos.z,false,
                    System.currentTimeMillis(),List.of(),effect.get(),skin,snapshot,
                    hideVanillaEntity && (skin!=null || snapshot!=null) ? target.entityId : -1));
            if (sound.get() && mc.level != null) mc.level.playLocalSound(spawnPos.x,spawnPos.y,spawnPos.z,
                    SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,volume.getFloat(),.85f,false);
        } else {
            WorkutaDLCKillEffectBridge.triggerManualDeathAt(mc, target.entity, spawnPos, onGround, hideVanillaEntity);
        }

        HitMarkerModule hitMarker = ModuleManager.getInstance().getHitMarker();
        if (hitMarker != null && hitMarker.isEnabled()) {
            hitMarker.onTargetKilled(target.entityId);
        }
        CrystalAuraModule crystalAura = ModuleManager.getInstance().getCrystalAura();
        if (crystalAura != null && crystalAura.isEnabled()) {
            crystalAura.onExternalKillConfirmed(spawnPos);
        }
    }

    private static boolean hasNearbyDroppedItem(ClientLevel level, Vec3 center, double radius) {
        double rSq = radius * radius;
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> items = cache.isValidFor(level)
                ? cache.getItems()
                : level.entitiesForRendering();
        for (Entity e : items) {
            if (e instanceof ItemEntity item && item.isAlive() && item.position().distanceToSqr(center) <= rSq) {
                return true;
            }
        }
        return false;
    }

    private void spawnSkyLightning(Minecraft mc, double x, double y, double z) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        List<BoltSegment> segs = new ArrayList<>(32);
        float px = 0.0f, py = 0.0f, pz = 0.0f;
        int steps = 16;
        for (int i = 1; i <= steps; i++) {
            float u = i / (float) steps;
            float nx = px + (float) rng.nextDouble(-0.55, 0.55);
            float ny = u * 18.0f;
            float nz = pz + (float) rng.nextDouble(-0.55, 0.55);
            segs.add(new BoltSegment(px, py, pz, nx, ny, nz, 0.14f * (1.0f - u * 0.4f)));
            if (i >= 3 && i <= 12 && rng.nextDouble() < 0.45) {
                float bx = nx + (float) rng.nextDouble(-1.8, 1.8);
                float by = ny - (float) rng.nextDouble(0.8, 2.2);
                float bz = nz + (float) rng.nextDouble(-1.8, 1.8);
                segs.add(new BoltSegment(nx, ny, nz, bx, by, bz, 0.055f));
            }
            px = nx; py = ny; pz = nz;
        }
        NATIVE_EFFECTS.add(new NativeKillEffect(x, y, z, true, System.currentTimeMillis(), segs, null,null,null,-1));
        if (sound.get() && mc.level != null) {
            mc.level.playLocalSound(x, y, z,
                    SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, volume.getFloat(), 1.0f, false);
            mc.level.playLocalSound(x, y, z,
                    SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, volume.getFloat(), 1.1f, false);
        }
    }

    private void spawnSoulAscent(Minecraft mc, double x, double y, double z) {
        NATIVE_EFFECTS.add(new NativeKillEffect(x, y + 0.3, z, false, System.currentTimeMillis(), List.of(), null,null,null,-1));
        if (sound.get() && mc.level != null) {
            mc.level.playLocalSound(x, y, z,
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, volume.getFloat() * 1.1f, 1.25f, false);
        }
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        if (NATIVE_EFFECTS.isEmpty()) {
            return;
        }
        long now = ctx.nowMs();
        NATIVE_EFFECTS.removeIf(ef -> (now - ef.startMs()) > (ef.skyLightning() ? 1600L : 2600L));
        if (NATIVE_EFFECTS.isEmpty()) {
            return;
        }

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        double cx = ctx.camX(), cy = ctx.camY(), cz = ctx.camZ();
        ctx.fillCameraBasis(camRight, camUp);
        for (var ef:NATIVE_EFFECTS) {
            if (!FinishMeshes.hasFigure(ef.model())) continue;
            float age=(now-ef.startMs())/2600f;
            if(age<0 || age>=1) continue;
            float x=(float)(ef.x()-cx),y=(float)(ef.y()-cy),z=(float)(ef.z()-cz);
            float lift=FinishMeshes.lift(ef.model(),age);
            var skin=ef.skin();
            if(skin!=null) {
                var texture=skin.body().texturePath();
                boolean slim=skin.model()==net.minecraft.world.entity.player.PlayerModelType.SLIM;
                ctx.collector().submitCustomGeometry(ctx.poseStack(),RenderTypes.entityTranslucent(texture),(pose,v)->
                        FinishFigure.render(pose,v,x,y+lift,z,age,ef.model(),slim));
            } else if (ef.snapshot()!=null && age<.87f) {
                var state=ef.snapshot();
                state.bodyRot=-(float)Math.toDegrees(Math.atan2(-x,-z));
                state.walkAnimationSpeed=0;
                ctx.mc().getEntityRenderDispatcher().submit(state,ctx.cameraState(),x,y+lift,z,ctx.poseStack(),ctx.collector());
            }
            ctx.collector().submitCustomGeometry(ctx.poseStack(),Draw3D.worldAdditive(),(pose,v)->{
                boolean angel="Ascension".equals(ef.model()),ice="Ice Statue".equals(ef.model());
                float flash=1-Math.min(1,Math.abs(age-(angel?.37f:.22f))*9);
                int tone=angel?0xffffda8e:ice?0xff67e8ff:0xffff5213;
                float alpha=Math.min(1,(1-age)*4)*(.47f+.44f*flash);
                Draw3D.emitAdditiveGlowDisc(pose,v,x,y+(angel?lift+1.39f:ice?.71f:.26f),z,
                        camRight.x,camRight.y,camRight.z,camUp.x,camUp.y,camUp.z,
                        1.68f+flash*.78f,ColorUtil.scaleAlpha(tone,alpha*.67f),tone&0xffffff,32);
                if (angel) {
                    Draw3D.emitAdditiveGlowDisc(pose,v,x,y+lift+2.18f,z,
                            camRight.x,camRight.y,camRight.z,camUp.x,camUp.y,camUp.z,
                            .69f,ColorUtil.scaleAlpha(0xffffc250,alpha),0x00ff8422,24);
                } else {
                    Draw3D.emitAdditiveGlowDisc(pose,v,x,y+.019f,z,1,0,0,0,0,1,
                            ice?1.45f:2.24f,ColorUtil.scaleAlpha(tone,alpha),tone&0xffffff,40);
                }
            });
        }

        ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
            for (NativeKillEffect ef : NATIVE_EFFECTS) {
                if (ef.model()!=null) continue;
                float ox = (float) (ef.x() - cx);
                float oy = (float) (ef.y() - cy);
                float oz = (float) (ef.z() - cz);
                if (ef.skyLightning()) {
                    float t = (now - ef.startMs()) / 1600.0f;
                    float flash = (float) Math.pow(1.0f - t, 1.8) * (0.75f + 0.25f * (float) Math.sin(t * 50.0f));
                    int boltCol = themeColor.get() ? scheme.primary() : 0xFF7DD3FC;
                    int coreCol = ColorUtil.scaleAlpha(0xFFFFFFFF, 0.96f * flash);
                    int outerCol = ColorUtil.scaleAlpha(boltCol, 0.72f * flash);
                    for (BoltSegment seg : ef.bolt()) {
                        Draw3D.emitBeamRibbon(pose, vc,
                                ox + seg.x0(), oy + seg.y0(), oz + seg.z0(),
                                ox + seg.x1(), oy + seg.y1(), oz + seg.z1(),
                                seg.width() * 1.9f, seg.width() * 1.9f, outerCol, outerCol);
                        Draw3D.emitBeamRibbon(pose, vc,
                                ox + seg.x0(), oy + seg.y0(), oz + seg.z0(),
                                ox + seg.x1(), oy + seg.y1(), oz + seg.z1(),
                                seg.width() * 0.55f, seg.width() * 0.55f, coreCol, coreCol);
                    }
                    float ringR = 0.4f + t * 4.2f;
                    Draw3D.emitGroundRing(pose, vc, ox, oy + 0.04f, oz,
                            Math.max(0.1f, ringR - 0.55f), ringR,
                            ColorUtil.withAlpha(boltCol, 0), ColorUtil.scaleAlpha(boltCol, 0.85f * (1.0f - t)), 36);
                } else {
                    float t = (now - ef.startMs()) / 2600.0f;
                    float fade = t < 0.12f ? t / 0.12f : (float) Math.pow(1.0f - (t - 0.12f) / 0.88f, 1.4);
                    int c1 = themeColor.get() ? scheme.primary() : scheme.tertiary();
                    int c2 = scheme.secondary();
                    float soulY = oy + t * 5.2f;
                    Draw3D.emitGroundRing(pose, vc, ox, soulY, oz, 0.35f, 0.95f,
                            ColorUtil.withAlpha(c1, 0), ColorUtil.scaleAlpha(c1, 0.78f * fade), 32);
                    for (int s = 0; s < HELIX_SAMPLES; s++) {
                        float u = s / (float) (HELIX_SAMPLES - 1);
                        double angle = u * Math.PI * 4.0 + t * 6.0;
                        float r = 0.75f * (1.0f - u * 0.4f);
                        hx[s] = ox + (float) Math.cos(angle) * r;
                        hy[s] = oy + u * (t * 5.5f);
                        hz[s] = oz + (float) Math.sin(angle) * r;
                        hhw[s] = 0.042f;
                        int grad = ColorUtil.lerp(c1, c2, u);
                        hBody[s] = ColorUtil.scaleAlpha(grad, 0.85f * fade * u);
                        hCore[s] = ColorUtil.scaleAlpha(ColorUtil.lerp(grad, 0xFFFFFFFF, 0.5f), 0.92f * fade * u);
                    }
                    Draw3D.emitSmoothRibbonStrip(pose, vc, hx, hy, hz, hhw, hBody, hCore, HELIX_SAMPLES, false);
                }
            }
        });

        ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(), (pose, vc) -> {
            for (NativeKillEffect ef : NATIVE_EFFECTS) {
                if (ef.skyLightning()) continue;
                if (ef.model()!=null) {
                    FinishMeshes.draw(pose,vc,(float)(ef.x()-cx),(float)(ef.y()-cy),(float)(ef.z()-cz),
                            (now-ef.startMs())/2600f,ef.model(),themeColor.get()?scheme.primary():0);
                    continue;
                }
                float t = (now - ef.startMs()) / 2600.0f;
                float fade = (1.0f - t * t);
                int c = themeColor.get() ? scheme.primary() : scheme.tertiary();
                crystalQuat.identity().rotateY(t * 5.5f);
                Draw3D.emitOctahedronCrystal(pose, vc,
                        (float) (ef.x() - cx), (float) (ef.y() + t * 5.2f - cy), (float) (ef.z() - cz),
                        crystalQuat, 0.24f, 0.52f, ColorUtil.scaleAlpha(c, 0.94f * fade));
            }
        });

        if (starBurst.get()) {
            ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldBillboard(Draw3D.STAR_TEX), (pose, vc) -> {
                for (NativeKillEffect ef : NATIVE_EFFECTS) {
                    if(FinishMeshes.hasFigure(ef.model())) continue;
                    float life = ef.skyLightning() ? 1600.0f : 2600.0f;
                    float t = (now - ef.startMs()) / life;
                    float flash = (1.0f - t);
                    float yOff = ef.model()!=null ? .8f : ef.skyLightning() ? 0.45f : (t * 5.2f);
                    int col = themeColor.get() ? scheme.primary() : (ef.skyLightning() ? 0xFFE0F2FE : scheme.tertiary());
                    Draw3D.emitBillboard(pose, vc,
                            (float) (ef.x() - cx), (float) (ef.y() + yOff - cy), (float) (ef.z() - cz),
                            camRight.x, camRight.y, camRight.z, camUp.x, camUp.y, camUp.z,
                            ef.skyLightning() ? 1.4f * flash : 0.72f * flash,
                            ColorUtil.scaleAlpha(col, 0.92f * flash), t * 3.0f);
                }
            });
        }
    }

    private void syncBridgeConfig() {
        String primaryHex = "";
        String starHex = "#FFDB80";
        if (themeColor.get()) {
            M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
            primaryHex = toHexRgb(scheme.primary());
            starHex = toHexRgb(scheme.tertiary());
        }
        WorkutaDLCKillEffectBridge.syncConfig(
                isEnabled() && !effect.is(MODE_TCC_BUS) && !effect.is(MODE_PRISON_REALM) && !isNativeMode(),
                effect.get(),
                playersOnly.get(),
                sound.get(),
                volume.getFloat(),
                starBurst.get(),
                shahedPaint.get(),
                primaryHex,
                starHex
        );
    }

    private static String toHexRgb(int argb) {
        return String.format("#%06X", argb & 0x00FFFFFF);
    }
}
