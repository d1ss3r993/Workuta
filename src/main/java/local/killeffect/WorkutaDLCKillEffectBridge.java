package local.killeffect;

import dev.workutadlc.WorkutaDLCClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Deque;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/**
 * Bridge between WorkutaDLC's KillEffectModule and the bundled local.killeffect 3D engine.
 */
public final class WorkutaDLCKillEffectBridge {
    public static final List<String> MODE_NAMES = List.of(
            "Shahed",
            "Prison Realm",
            "Singularity",
            "Lightning",
            "Shockwave",
            "Spirit",
            "Burn",
            "Freeze",
            "Kneel",
            "Knockout",
            "Throw",
            "Telekinesis"
    );

    private static volatile boolean initialized;
    private static Field instanceField;
    private static Field configField;
    private static Field effectsField;
    private static Field renderEffectsField;
    private static Field recentHitsField;
    private static Field triggeredDeathsField;
    private static Field trackedLevelField;
    private static Field hiddenTargetField;
    private static Field hiddenUntilNanosField;
    private static Method setLevelMethod;
    private static Method addEffectMethod;
    private static Method siteOfMethod;
    private static Constructor<?> siteCtor;

    private WorkutaDLCKillEffectBridge() {
    }

    public static EffectMode resolveMode(String name) {
        if (name == null || name.isBlank()) {
            return EffectMode.SHAHED;
        }
        String norm = name.trim().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        return switch (norm) {
            case "SHAHED" -> EffectMode.SHAHED;
            case "PRISON_REALM", "PRISON" -> EffectMode.PRISON_REALM;
            case "SINGULARITY" -> EffectMode.SINGULARITY;
            case "LIGHTNING" -> EffectMode.LIGHTNING;
            case "SHOCKWAVE" -> EffectMode.SHOCKWAVE;
            case "SPIRIT" -> EffectMode.SPIRIT;
            case "BURN" -> EffectMode.BURN;
            case "FREEZE" -> EffectMode.FREEZE;
            case "KNEEL" -> EffectMode.KNEEL;
            case "KNOCKOUT" -> EffectMode.KNOCKOUT;
            case "THROW" -> EffectMode.THROW;
            case "TELEKINESIS" -> EffectMode.TELEKINESIS;
            default -> EffectMode.SHAHED;
        };
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        try {
            instanceField = KillEffectClient.class.getDeclaredField("instance");
            instanceField.setAccessible(true);
            configField = KillEffectClient.class.getDeclaredField("config");
            configField.setAccessible(true);
            effectsField = KillEffectClient.class.getDeclaredField("effects");
            effectsField.setAccessible(true);
            renderEffectsField = KillEffectClient.class.getDeclaredField("renderEffects");
            renderEffectsField.setAccessible(true);
            recentHitsField = KillEffectClient.class.getDeclaredField("recentHits");
            recentHitsField.setAccessible(true);
            triggeredDeathsField = KillEffectClient.class.getDeclaredField("triggeredDeaths");
            triggeredDeathsField.setAccessible(true);
            trackedLevelField = KillEffectClient.class.getDeclaredField("trackedLevel");
            trackedLevelField.setAccessible(true);
            setLevelMethod = KillEffectClient.class.getDeclaredMethod("setLevel", ClientLevel.class);
            setLevelMethod.setAccessible(true);
            hiddenTargetField = ParticleEffect.class.getDeclaredField("hiddenTarget");
            hiddenTargetField.setAccessible(true);
            hiddenUntilNanosField = ParticleEffect.class.getDeclaredField("hiddenUntilNanos");
            hiddenUntilNanosField.setAccessible(true);
            Class<?> siteClass = Class.forName("local.killeffect.KillEffectClient$Site");
            siteOfMethod = siteClass.getDeclaredMethod("of", LivingEntity.class);
            siteOfMethod.setAccessible(true);
            siteCtor = siteClass.getDeclaredConstructor(Vec3.class, boolean.class);
            siteCtor.setAccessible(true);
            addEffectMethod = KillEffectClient.class.getDeclaredMethod(
                    "addEffect", Minecraft.class, LivingEntity.class, siteClass);
            addEffectMethod.setAccessible(true);

            KillEffectClient client = new KillEffectClient();
            client.onInitializeClient();

            try {
                Field toggleKeyField = GameCompat.class.getDeclaredField("toggleKey");
                toggleKeyField.setAccessible(true);
                toggleKeyField.set(null, null);
            } catch (Throwable t) {
                WorkutaDLCClient.LOGGER.warn("Failed to neutralize bundled KillEffect toggle key", t);
            }

            EffectConfig cfg = (EffectConfig) configField.get(client);
            if (cfg != null) {
                cfg.enabled = false;
                cfg.requireNetherite = false;
            }
            initialized = true;
        } catch (Throwable t) {
            if (Minecraft.getInstance() != null) {
                WorkutaDLCClient.LOGGER.warn("WorkutaDLCKillEffectBridge.init failed", t);
            }
        }
    }

    public static void syncConfig(
            boolean enabled,
            String modeName,
            boolean playersOnly,
            boolean sounds,
            float volume,
            boolean starBurst,
            String shahedPaintName,
            String colorHex,
            String starColorHex
    ) {
        if (!initialized) {
            return;
        }
        try {
            KillEffectClient inst = (KillEffectClient) instanceField.get(null);
            if (inst == null) {
                return;
            }
            EffectConfig cfg = (EffectConfig) configField.get(inst);
            if (cfg == null) {
                return;
            }
            boolean wasEnabled = cfg.enabled;
            cfg.enabled = enabled;
            cfg.mode = resolveMode(modeName);
            cfg.targets = playersOnly
                    ? EnumSet.of(EffectConfig.Target.PLAYERS)
                    : EnumSet.allOf(EffectConfig.Target.class);
            cfg.sounds = sounds;
            cfg.volume = Math.max(0.0f, Math.min(2.0f, volume));
            cfg.starBurst = starBurst;
            cfg.shahedPaint = "Black".equalsIgnoreCase(shahedPaintName)
                    ? EffectConfig.ShahedPaint.BLACK
                    : EffectConfig.ShahedPaint.GRAY;
            cfg.requireNetherite = false;
            cfg.color = colorHex == null ? "" : colorHex;
            cfg.starColor = (starColorHex == null || starColorHex.isBlank()) ? "#FFDB80" : starColorHex;
            if (wasEnabled && !enabled) {
                clearActiveEffects(inst);
            }
        } catch (Throwable t) {
            WorkutaDLCClient.LOGGER.warn("WorkutaDLCKillEffectBridge.syncConfig failed", t);
        }
    }

    public static boolean hasActiveEffects() {
        if (!initialized) {
            return false;
        }
        try {
            KillEffectClient inst = (KillEffectClient) instanceField.get(null);
            if (inst != null && effectsField != null) {
                Collection<?> effects = (Collection<?>) effectsField.get(inst);
                if (effects != null && !effects.isEmpty()) {
                    return true;
                }
            }
            if (renderEffectsField != null) {
                Collection<?> renderFx = (Collection<?>) renderEffectsField.get(null);
                if (renderFx != null && !renderFx.isEmpty()) {
                    return true;
                }
            }
        } catch (Throwable t) {
            WorkutaDLCClient.LOGGER.warn("WorkutaDLCKillEffectBridge.hasActiveEffects failed", t);
        }
        return false;
    }

    public static void disableAndClear() {
        if (!initialized) {
            return;
        }
        try {
            KillEffectClient inst = (KillEffectClient) instanceField.get(null);
            if (inst == null) {
                return;
            }
            EffectConfig cfg = (EffectConfig) configField.get(inst);
            if (cfg != null) {
                cfg.enabled = false;
            }
            clearActiveEffects(inst);
        } catch (Throwable t) {
            WorkutaDLCClient.LOGGER.warn("WorkutaDLCKillEffectBridge.disableAndClear failed", t);
        }
    }

    public static boolean triggerManualDeath(Minecraft mc, LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        return triggerManualDeathAt(mc, entity, entity.position(), entity.onGround(), true);
    }

    @SuppressWarnings("unchecked")
    public static boolean triggerManualDeathAt(
            Minecraft mc,
            LivingEntity entity,
            Vec3 deathFeet,
            boolean onGround,
            boolean hideVanillaEntity
    ) {
        if (!initialized || mc == null || entity == null || mc.level == null) {
            return false;
        }
        try {
            KillEffectClient inst = (KillEffectClient) instanceField.get(null);
            if (inst == null) {
                return false;
            }
            EffectConfig cfg = (EffectConfig) configField.get(inst);
            if (cfg == null || !cfg.enabled) {
                return false;
            }
            setLevelMethod.invoke(inst, mc.level);

            long nowNanos = System.nanoTime();
            IdentityHashMap<LivingEntity, Long> triggered =
                    (IdentityHashMap<LivingEntity, Long>) triggeredDeathsField.get(inst);
            if (triggered != null) {
                Long prevNanos = triggered.get(entity);
                if (prevNanos != null && (nowNanos - prevNanos) < 1_500_000_000L) {
                    return false;
                }
                triggered.put(entity, nowNanos);
            }
            LinkedHashMap<?, ?> hits = (LinkedHashMap<?, ?>) recentHitsField.get(inst);
            if (hits != null) {
                hits.remove(entity);
            }

            Object site = (deathFeet != null && siteCtor != null)
                    ? siteCtor.newInstance(deathFeet, onGround)
                    : siteOfMethod.invoke(null, entity);

            boolean wasInvisible = entity.isInvisible();
            if (wasInvisible) {
                entity.setInvisible(false);
            }
            try {
                addEffectMethod.invoke(inst, mc, entity, site);
            } finally {
                if (wasInvisible) {
                    entity.setInvisible(true);
                }
            }

            if (!hideVanillaEntity) {
                Deque<ParticleEffect> effects = (Deque<ParticleEffect>) effectsField.get(inst);
                ParticleEffect added = effects != null ? effects.peekLast() : null;
                if (added != null) {
                    hiddenTargetField.set(added, null);
                    hiddenUntilNanosField.setLong(added, 0L);
                }
            }
            return true;
        } catch (Throwable t) {
            WorkutaDLCClient.LOGGER.warn("WorkutaDLCKillEffectBridge.triggerManualDeathAt failed", t);
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static void clearActiveEffects(KillEffectClient inst) throws IllegalAccessException {
        ClientLevel level = (ClientLevel) trackedLevelField.get(inst);
        Deque<ParticleEffect> effects = (Deque<ParticleEffect>) effectsField.get(inst);
        if (effects != null) {
            if (level != null) {
                for (ParticleEffect fx : effects) {
                    fx.clear(level);
                }
            }
            effects.clear();
        }
        renderEffectsField.set(null, List.of());
        LinkedHashMap<?, ?> hits = (LinkedHashMap<?, ?>) recentHitsField.get(inst);
        if (hits != null) {
            hits.clear();
        }
        IdentityHashMap<?, ?> deaths = (IdentityHashMap<?, ?>) triggeredDeathsField.get(inst);
        if (deaths != null) {
            deaths.clear();
        }
    }
}
