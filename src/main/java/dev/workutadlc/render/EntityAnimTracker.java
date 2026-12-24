package dev.workutadlc.render;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Per-entity animation state tracker (inspired by Rockstar's EspAnimationState) providing
 * smooth pop-in/fade-out spring scaling, wrap-safe angular interpolation, and health bar smoothing
 * with automatic eviction on world/dimension switches.
 */
public final class EntityAnimTracker {
    public static final class Entry {
        public float visibility;
        public float popScale;
        public float popVel;
        public float smoothHealth = -1.0f;
        public float smoothYawDeg;
        public boolean yawInitialized;
        public float hurtFlash;
        public long lastSeenMs;
    }

    private final Map<Integer, Entry> entries = new HashMap<>();
    private ClientLevel lastLevel;
    private float smoothLerpRate = 0.28f;
    private float yawLerpRate = 0.25f;

    public Entry getOrCreate(int id) {
        return entries.computeIfAbsent(id, _ -> new Entry());
    }

    public Entry get(int id) {
        return entries.get(id);
    }

    public void markSeen(int id, long nowMs, float targetHp, float targetYawDeg, boolean isHurt) {
        Entry e = getOrCreate(id);
        e.lastSeenMs = nowMs;
        if (e.smoothHealth < 0.0f) {
            e.smoothHealth = targetHp;
        } else {
            e.smoothHealth = Mth.lerp(smoothLerpRate, e.smoothHealth, targetHp);
        }
        if (!e.yawInitialized) {
            e.smoothYawDeg = targetYawDeg;
            e.yawInitialized = true;
        } else {
            float delta = Mth.wrapDegrees(targetYawDeg - e.smoothYawDeg);
            e.smoothYawDeg = Mth.wrapDegrees(e.smoothYawDeg + delta * yawLerpRate);
        }
        if (isHurt) {
            e.hurtFlash = 1.0f;
        }
    }

    public void updateAll(float dt, long nowMs, ClientLevel currentLevel) {
        if (currentLevel != lastLevel) {
            entries.clear();
            lastLevel = currentLevel;
            return;
        }
        float clampedDt = Math.max(0.0005f, Math.min(0.05f, dt));
        smoothLerpRate = 1.0f - (float) Math.exp(-clampedDt * 19.7f);
        yawLerpRate = 1.0f - (float) Math.exp(-clampedDt * 17.3f);
        float visRate = 1.0f - (float) Math.exp(-clampedDt * 12.0f);
        float hurtDecay = (float) Math.exp(-clampedDt * 7.5f);

        Iterator<Map.Entry<Integer, Entry>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            Entry e = it.next().getValue();
            boolean active = (nowMs - e.lastSeenMs) < 90L;
            float targetVis = active ? 1.0f : 0.0f;
            e.visibility += (targetVis - e.visibility) * visRate;

            // Spring overshoot 0.72 -> 1.0
            float targetScale = active ? 1.0f : 0.72f;
            float stiffness = 240.0f;
            float damping = 22.0f;
            float force = (targetScale - e.popScale) * stiffness - e.popVel * damping;
            e.popVel += force * clampedDt;
            e.popScale = Mth.clamp(e.popScale + e.popVel * clampedDt, 0.0f, 1.35f);
            e.hurtFlash *= hurtDecay;

            if (!active && e.visibility < 0.015f && (nowMs - e.lastSeenMs) > 350L) {
                it.remove();
            }
        }
    }

    public void clear() {
        entries.clear();
        lastLevel = null;
    }

    public int size() {
        return entries.size();
    }
}
