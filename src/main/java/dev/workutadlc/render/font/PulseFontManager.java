package dev.workutadlc.render.font;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2fc;

import java.awt.AWTError;
import java.awt.HeadlessException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Manages cached oversampled high-DPI TrueType font atlases across weights and DPI scale buckets.
 */
public final class PulseFontManager {
    private static final PulseFontManager INSTANCE = new PulseFontManager();
    private static final int MAX_CACHED_FACES = 16;

    private record FaceKey(PulseFontFace.Weight weight, int bakedPixelSize) {
    }

    private static final class PendingClose {
        final PulseFontFace face;
        int ticksRemaining;

        PendingClose(PulseFontFace face, int ticksRemaining) {
            this.face = face;
            this.ticksRemaining = ticksRemaining;
        }
    }

    private final List<PendingClose> deferredClosures = new ArrayList<>();

    private final Map<FaceKey, PulseFontFace> cache = new LinkedHashMap<>(24, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<FaceKey, PulseFontFace> eldest) {
            if (size() > MAX_CACHED_FACES) {
                deferredClosures.add(new PendingClose(eldest.getValue(), 12));
                return true;
            }
            return false;
        }
    };
    private boolean awtBroken;
    private PulseFontFace.Weight lastWeight;
    private int lastTargetSize = -1;
    private PulseFontFace lastFace;

    private PulseFontManager() {
    }

    public static PulseFontManager getInstance() {
        return INSTANCE;
    }

    private int chooseBakedPixelSize(float physicalPixelsPerDp) {
        int raw = Math.round(16.0f * physicalPixelsPerDp * 1.4f);
        int bucket = ((raw + 3) / 4) * 4;
        return Math.max(18, Math.min(56, bucket));
    }

    private PulseFontFace getFace(PulseFontFace.Weight weight, float physicalPixelsPerDp) {
        if (awtBroken) {
            return null;
        }
        int targetSize = chooseBakedPixelSize(physicalPixelsPerDp);
        if (lastFace != null && lastWeight == weight && lastTargetSize == targetSize) {
            return lastFace;
        }
        FaceKey key = new FaceKey(weight, targetSize);
        PulseFontFace existing = cache.get(key);
        if (existing != null) {
            lastWeight = weight;
            lastTargetSize = targetSize;
            lastFace = existing;
            return existing;
        }
        try {
            PulseFontFace created = new PulseFontFace(weight, targetSize);
            cache.put(key, created);
            lastWeight = weight;
            lastTargetSize = targetSize;
            lastFace = created;
            return created;
        } catch (AWTError | HeadlessException err) {
            awtBroken = true;
            dev.workutadlc.WorkutaDLCClient.LOGGER.warn("AWT headless font rendering unavailable, falling back to MC font", err);
            return null;
        } catch (Throwable t) {
            dev.workutadlc.WorkutaDLCClient.LOGGER.warn("Failed to build PulseFontFace weight={} size={}", weight, targetSize, t);
            return null;
        }
    }

    public PulseFontFace resolveFace(boolean bold, float physicalPixelsPerDp) {
        return getFace(bold ? PulseFontFace.Weight.BOLD : PulseFontFace.Weight.REGULAR, physicalPixelsPerDp);
    }

    public float measureWidth(String text, float logicalSize, boolean bold, float physicalPixelsPerDp, Font fallbackFont) {
        PulseFontFace face = getFace(bold ? PulseFontFace.Weight.BOLD : PulseFontFace.Weight.REGULAR, physicalPixelsPerDp);
        if (face != null) {
            return face.measureWidth(text, logicalSize);
        }
        if (fallbackFont == null || text == null) {
            return 0.0f;
        }
        return fallbackFont.width(text) * (logicalSize / 9.0f);
    }

    public float lineHeight(float logicalSize, boolean bold, float physicalPixelsPerDp) {
        PulseFontFace face = getFace(bold ? PulseFontFace.Weight.BOLD : PulseFontFace.Weight.REGULAR, physicalPixelsPerDp);
        if (face != null) {
            return face.lineHeight(logicalSize);
        }
        return logicalSize * 1.25f;
    }

    public String truncate(String text, float maxWidth, float logicalSize, boolean bold, float physicalPixelsPerDp, Font fallbackFont) {
        PulseFontFace face = getFace(bold ? PulseFontFace.Weight.BOLD : PulseFontFace.Weight.REGULAR, physicalPixelsPerDp);
        if (face != null) {
            return face.truncate(text, maxWidth, logicalSize);
        }
        if (text == null || text.isEmpty()) {
            return "";
        }
        if (fallbackFont == null) {
            return text;
        }
        float scale = logicalSize / 9.0f;
        int scaledMax = Math.max(0, Math.round(maxWidth / Math.max(0.01f, scale)));
        if (fallbackFont.width(text) <= scaledMax) {
            return text;
        }
        int ellW = fallbackFont.width("...");
        if (scaledMax <= ellW) {
            return "";
        }
        return fallbackFont.plainSubstrByWidth(text, scaledMax - ellW) + "...";
    }

    public void draw(
            GuiGraphicsExtractor extractor,
            Matrix3x2fc pose,
            ScreenRectangle scissorArea,
            String text,
            float x,
            float y,
            float logicalSize,
            int color,
            boolean bold,
            float physicalPixelsPerDp,
            Font fallbackFont
    ) {
        PulseFontFace face = getFace(bold ? PulseFontFace.Weight.BOLD : PulseFontFace.Weight.REGULAR, physicalPixelsPerDp);
        if (face != null) {
            face.draw(extractor, pose, scissorArea, text, x, y, logicalSize, color);
            return;
        }
        if (fallbackFont != null && text != null) {
            if (scissorArea != null) {
                extractor.enableScissor(scissorArea.left(), scissorArea.top(), scissorArea.right(), scissorArea.bottom());
            }
            extractor.pose().pushMatrix();
            extractor.pose().set(pose);
            float s = logicalSize / 9.0f;
            extractor.pose().translate(x, y);
            extractor.pose().scale(s, s);
            extractor.text(fallbackFont, text, 0, 0, color, false);
            extractor.pose().popMatrix();
            if (scissorArea != null) {
                extractor.disableScissor();
            }
        }
    }

    public void tickDeferredDisposals() {
        if (deferredClosures.isEmpty()) {
            return;
        }
        Iterator<PendingClose> it = deferredClosures.iterator();
        while (it.hasNext()) {
            PendingClose pc = it.next();
            pc.ticksRemaining--;
            if (pc.ticksRemaining <= 0) {
                pc.face.close();
                it.remove();
            }
        }
    }

    public void close() {
        lastFace = null;
        lastTargetSize = -1;
        for (PulseFontFace face : cache.values()) {
            face.close();
        }
        cache.clear();
        for (PendingClose pc : deferredClosures) {
            pc.face.close();
        }
        deferredClosures.clear();
    }
}
