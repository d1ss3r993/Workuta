package dev.workutadlc.gui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.workutadlc.config.PulseConfig;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Coordinates normalized positions, snap-grid quantization, magnetic alignment guides,
 * and live editor hit-bounds for all draggable HUD elements.
 */
public final class HudDragManager {
    public record Anchor(float normX, float normY) {
    }

    public record Bounds(String id, String label, float x, float y, float w, float h) {
        public boolean contains(float px, float py) {
            return px >= x && px <= x + w && py >= y && py <= y + h;
        }
    }

    public record SnapResult(float x, float y, float guideX, float guideY) {
    }

    private static final HudDragManager INSTANCE = new HudDragManager();
    private static final float MAGNET_THRESHOLD = 5.5f;

    private final Map<String, Anchor> anchors = new LinkedHashMap<>();
    private final Map<String, Bounds> renderedBounds = new LinkedHashMap<>();

    private static final int UNDO_LIMIT = 24;
    private final ArrayDeque<Map<String, Anchor>> undo = new ArrayDeque<>();
    private final ArrayDeque<Map<String, Anchor>> redo = new ArrayDeque<>();
    private Map<String, Anchor> beforeEdit;
    private final Map<String, Anchor> defaults;

    HudDragManager() {
        resetAll(false);
        defaults = Map.copyOf(anchors);
    }

    public static HudDragManager getInstance() {
        return INSTANCE;
    }

    // Capture once per gesture. Mouse move events must not become individual undo steps.
    void beginEdit() {
        if (beforeEdit == null) beforeEdit = Map.copyOf(anchors);
    }

    void finishEdit() {
        if (beforeEdit == null) return;
        if (!beforeEdit.equals(anchors)) {
            if (undo.size() >= UNDO_LIMIT) undo.removeFirst();
            undo.addLast(beforeEdit);
            redo.clear();
        }
        beforeEdit = null;
    }

    boolean canUndo() { return !undo.isEmpty(); }
    boolean canRedo() { return !redo.isEmpty(); }
    void undo() { restore(undo, redo); }
    void redo() { restore(redo, undo); }

    private void restore(ArrayDeque<Map<String, Anchor>> from, ArrayDeque<Map<String, Anchor>> to) {
        if (from.isEmpty() || beforeEdit != null) return;
        to.addLast(Map.copyOf(anchors));
        anchors.clear();
        anchors.putAll(from.removeLast());
        PulseConfig.getInstance().markDirty();
    }

    void restoreDefault(String id) {
        if (id != null && !defaults.containsKey(id)) return;
        beginEdit();
        if (id == null) resetAll(false);
        else anchors.put(id, defaults.get(id));
        finishEdit();
        PulseConfig.getInstance().markDirty();
    }

    private void clearHistory() {
        undo.clear();
        redo.clear();
        beforeEdit = null;
    }

    public void resetAll() {
        clearHistory();
        resetAll(true);
    }

    private void resetAll(boolean markDirty) {
        anchors.clear();
        anchors.put("coordinates",new Anchor(.015f,.075f));
        anchors.put("watermark", new Anchor(0.015f, 0.020f));
        anchors.put("arraylist", new Anchor(0.985f, 0.020f));
        anchors.put("target_hud", new Anchor(0.585f, 0.560f));
        anchors.put("potion_hud", new Anchor(0.015f, 0.140f));
        anchors.put("keybinds_hud", new Anchor(0.015f, 0.360f));
        anchors.put("inventory_hud", new Anchor(.500f, .826f));
        anchors.put("prism_armor", new Anchor(.975f, .947f));
        anchors.put("armor_hud", new Anchor(0.500f, 0.885f));
        anchors.put("armor_vertical", new Anchor(0.985f, 0.5f));
        anchors.put("keystrokes", new Anchor(0.015f, 0.580f));
        anchors.put("funtime_hud", new Anchor(0.500f, 0.765f));
        anchors.put("media_hud", new Anchor(0.015f, 0.780f));
        if (markDirty) {
            PulseConfig.getInstance().markDirty();
        }
    }

    public boolean atDefault(String id) {
        return getAnchor(id).equals(defaults.get(id));
    }

    public Anchor getAnchor(String id) {
        return anchors.getOrDefault(id, new Anchor(0.5f, 0.5f));
    }

    public float resolveX(String id, float elemW, float screenW) {
        Anchor a = getAnchor(id);
        float maxW = Math.max(0.0f, screenW - elemW);
        float raw = a.normX() * maxW;
        return clamp(raw, 4.0f, Math.max(4.0f, screenW - elemW - 4.0f));
    }

    public float resolveY(String id, float elemH, float screenH) {
        Anchor a = getAnchor(id);
        float maxH = Math.max(0.0f, screenH - elemH);
        float raw = a.normY() * maxH;
        return clamp(raw, 4.0f, Math.max(4.0f, screenH - elemH - 4.0f));
    }

    public void setPositionFromPixels(String id, float px, float py, float elemW, float elemH, float screenW, float screenH) {
        if (!Float.isFinite(px) || !Float.isFinite(py) || !defaults.containsKey(id)) return;
        float maxW = Math.max(1.0f, screenW - elemW);
        float maxH = Math.max(1.0f, screenH - elemH);
        float nx = clamp(px / maxW, 0.0f, 1.0f);
        float ny = clamp(py / maxH, 0.0f, 1.0f);
        anchors.put(id, new Anchor(nx, ny));
        PulseConfig.getInstance().markDirty();
    }

    public void clearRenderedBounds() {
        renderedBounds.clear();
    }

    // Geometry only, in vanilla GUI units. A hidden or cleared chat stops submitting lines.
    private float chatRight, chatHeight;
    private long chatDrawnAt;

    public void noteChat(float right, float height) {
        chatRight = right;
        chatHeight = height;
        chatDrawnAt = System.nanoTime();
    }

    public float chatBottom(float x, float screenH, float unit) {
        if (chatHeight <= 0 || System.nanoTime() - chatDrawnAt >= 200_000_000L
                || x >= chatRight * unit + 4) return 0;
        return Math.max(0, screenH - 40 * unit);
    }

    /** Move only the rendered bounds. Never write a temporary offset into the user's anchor. */
    public float avoidChat(float x, float y, float height, float screenH, float unit, boolean typing) {
        float limit = screenH - (typing ? 16 * unit : 0) - 4;
        float top = Math.min(y,limit-height);
        float bottom = chatBottom(x, screenH, unit);
        if (bottom > 0 && top < bottom + 8
                && top + height > bottom - chatHeight * unit - 4) {
            // Prefer a stable spot under the messages. Leave room for snow and the input line.
            float below = bottom + 9;
            top = below + height <= limit ? below : bottom - chatHeight * unit - height - 5;
        }
        return Math.max(4,top);
    }

    public void recordBounds(String id, String label, float x, float y, float w, float h) {
        renderedBounds.put(id, new Bounds(id, label, x, y, w, h));
    }

    public Collection<Bounds> getRenderedBounds() {
        return renderedBounds.values();
    }

    public Bounds findTopmostAt(float px, float py) {
        Bounds found = null;
        for (Bounds b : renderedBounds.values()) {
            if (b.contains(px, py)) {
                found = b;
            }
        }
        return found;
    }

    public static SnapResult snapPosition(
            String draggingId,
            float rawX, float rawY,
            float w, float h,
            float screenW, float screenH,
            Collection<Bounds> otherBounds,
            boolean snapGrid,
            float gridSize
    ) {
        float bestDx = MAGNET_THRESHOLD + 0.001f;
        float bestX = rawX;
        float guideX = Float.NaN;

        float bestDy = MAGNET_THRESHOLD + 0.001f;
        float bestY = rawY;
        float guideY = Float.NaN;

        // Screen center magnets
        float centerTargetX = (screenW - w) * 0.5f;
        float dxCenter = Math.abs(rawX - centerTargetX);
        if (dxCenter < bestDx) {
            bestDx = dxCenter;
            bestX = centerTargetX;
            guideX = screenW * 0.5f;
        }
        float centerTargetY = (screenH - h) * 0.5f;
        float dyCenter = Math.abs(rawY - centerTargetY);
        if (dyCenter < bestDy) {
            bestDy = dyCenter;
            bestY = centerTargetY;
            guideY = screenH * 0.5f;
        }

        // Screen 10dp margin magnets
        if (Math.abs(rawX - 10.0f) < bestDx) {
            bestDx = Math.abs(rawX - 10.0f);
            bestX = 10.0f;
            guideX = 10.0f;
        }
        if (Math.abs((rawX + w) - (screenW - 10.0f)) < bestDx) {
            bestDx = Math.abs((rawX + w) - (screenW - 10.0f));
            bestX = screenW - 10.0f - w;
            guideX = screenW - 10.0f;
        }
        if (Math.abs(rawY - 10.0f) < bestDy) {
            bestDy = Math.abs(rawY - 10.0f);
            bestY = 10.0f;
            guideY = 10.0f;
        }
        if (Math.abs((rawY + h) - (screenH - 10.0f)) < bestDy) {
            bestDy = Math.abs((rawY + h) - (screenH - 10.0f));
            bestY = screenH - 10.0f - h;
            guideY = screenH - 10.0f;
        }

        // Sibling element edges & centers (zero heap allocation per candidate)
        if (otherBounds != null) {
            for (Bounds other : otherBounds) {
                if (other.id().equals(draggingId)) {
                    continue;
                }
                float ox = other.x();
                float ow = other.w();
                float oy = other.y();
                float oh = other.h();

                for (int i = 0; i < 5; i++) {
                    float snapX = switch (i) {
                        case 0 -> ox;
                        case 1 -> ox + ow - w;
                        case 2 -> ox + ow * 0.5f - w * 0.5f;
                        case 3 -> ox + ow + 6.0f;
                        default -> ox - w - 6.0f;
                    };
                    float gx = switch (i) {
                        case 0, 4 -> ox;
                        case 1, 3 -> ox + ow;
                        default -> ox + ow * 0.5f;
                    };
                    float dx = Math.abs(rawX - snapX);
                    if (dx < bestDx) {
                        bestDx = dx;
                        bestX = snapX;
                        guideX = gx;
                    }

                    float snapY = switch (i) {
                        case 0 -> oy;
                        case 1 -> oy + oh - h;
                        case 2 -> oy + oh * 0.5f - h * 0.5f;
                        case 3 -> oy + oh + 6.0f;
                        default -> oy - h - 6.0f;
                    };
                    float gy = switch (i) {
                        case 0, 4 -> oy;
                        case 1, 3 -> oy + oh;
                        default -> oy + oh * 0.5f;
                    };
                    float dy = Math.abs(rawY - snapY);
                    if (dy < bestDy) {
                        bestDy = dy;
                        bestY = snapY;
                        guideY = gy;
                    }
                }
            }
        }

        float step = Math.max(2.0f, gridSize);
        if (Float.isNaN(guideX) && snapGrid) {
            bestX = Math.round(bestX / step) * step;
        }
        if (Float.isNaN(guideY) && snapGrid) {
            bestY = Math.round(bestY / step) * step;
        }

        bestX = clamp(bestX, 4.0f, Math.max(4.0f, screenW - w - 4.0f));
        bestY = clamp(bestY, 4.0f, Math.max(4.0f, screenH - h - 4.0f));
        return new SnapResult(bestX, bestY, guideX, guideY);
    }

    public JsonObject serializeToJson() {
        JsonObject obj = new JsonObject();
        for (Map.Entry<String, Anchor> entry : anchors.entrySet()) {
            JsonObject pos = new JsonObject();
            pos.addProperty("x", entry.getValue().normX());
            pos.addProperty("y", entry.getValue().normY());
            obj.add(entry.getKey(), pos);
        }
        return obj;
    }

    public void deserializeFromJson(JsonObject obj) {
        clearHistory();
        if (obj == null) {
            return;
        }
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            if (!defaults.containsKey(entry.getKey()) || !entry.getValue().isJsonObject()) {
                continue;
            }
            JsonObject pos = entry.getValue().getAsJsonObject();
            if (pos.has("x") && pos.has("y")) {
                try {
                    float rawX = pos.get("x").getAsFloat();
                    float rawY = pos.get("y").getAsFloat();
                    if (!Float.isFinite(rawX) || !Float.isFinite(rawY)) continue;
                    float nx = clamp(rawX, 0.0f, 1.0f);
                    float ny = clamp(rawY, 0.0f, 1.0f);
                    anchors.put(entry.getKey(), new Anchor(nx, ny));
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }
}
