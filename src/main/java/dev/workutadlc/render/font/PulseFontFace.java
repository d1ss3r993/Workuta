package dev.workutadlc.render.font;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.workutadlc.mixin.GuiGraphicsExtractorAccessor;
import dev.workutadlc.render.TextBatchRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2fc;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * High-DPI rasterized TrueType font atlas rendered via RenderPearl's linear-filtered TEXT_PIPELINE.
 */
public final class PulseFontFace implements AutoCloseable {
    public enum Weight {
        REGULAR(Font.PLAIN),
        BOLD(Font.BOLD);

        final int awtStyle;

        Weight(int awtStyle) {
            this.awtStyle = awtStyle;
        }
    }

    private record Glyph(float advance, float width, float height, float u0, float v0, float u1, float v1) {
    }

    static {
        if (System.getProperty("java.awt.headless") == null) {
            System.setProperty("java.awt.headless", "true");
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("mac") && System.getProperty("apple.awt.UIElement") == null) {
            System.setProperty("apple.awt.UIElement", "true");
        }
    }

    private static final String[] PREFERRED_FAMILIES = {
            "Onest",
            "Segoe UI Variable Text",
            "Segoe UI",
            "Google Sans",
            "SF Pro Text",
            "SF Pro Display",
            "Helvetica Neue",
            "Inter",
            "Roboto",
            "Ubuntu",
            "Noto Sans",
            "Cantarell",
            "Liberation Sans",
            "DejaVu Sans",
            "Calibri",
            Font.SANS_SERIF
    };

    private static final int PADDING = 3;
    private static final AtomicInteger NEXT_TEXTURE_INSTANCE = new AtomicInteger();

    private final Weight weight;
    private final int bakedPixelSize;
    private final float ascent;
    private final float lineHeight;
    private final Map<Character, Glyph> glyphs = new HashMap<>();
    private final Glyph[] latinGlyphs = new Glyph[256];
    private final Glyph[] cyrillicGlyphs = new Glyph[256];
    private final Identifier textureId;
    private final DynamicTexture texture;
    private final TextureSetup textureSetup;
    private boolean closed;

    public PulseFontFace(Weight weight, int bakedPixelSize) {
        this.weight = weight;
        this.bakedPixelSize = Math.max(14, Math.min(64, bakedPixelSize));

        Font awtFont = resolveFont(weight, this.bakedPixelSize);
        List<Character> chars = collectCharset();

        // Measure metrics with a temporary 1x1 graphics context
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gProbe = probe.createGraphics();
        configureHints(gProbe);
        gProbe.setFont(awtFont);
        FontMetrics metrics = gProbe.getFontMetrics();
        this.ascent = metrics.getAscent();
        this.lineHeight = metrics.getHeight();

        record GlyphBox(char ch, int w, int h, int advance) {
        }
        List<GlyphBox> boxes = new ArrayList<>(chars.size());
        int totalArea = 0;
        for (char c : chars) {
            int adv = Math.max(1, metrics.charWidth(c));
            int gw = adv + PADDING * 2 + 2;
            int gh = Math.max(1, metrics.getHeight()) + PADDING * 2;
            boxes.add(new GlyphBox(c, gw, gh, adv));
            totalArea += gw * gh;
        }
        gProbe.dispose();

        int atlasSize = chooseAtlasSize(totalArea);
        BufferedImage atlasImg = null;
        Graphics2D g = null;
        while (true) {
            glyphs.clear();
            java.util.Arrays.fill(latinGlyphs, null);
            java.util.Arrays.fill(cyrillicGlyphs, null);
            atlasImg = new BufferedImage(atlasSize, atlasSize, BufferedImage.TYPE_INT_ARGB);
            g = atlasImg.createGraphics();
            configureHints(g);
            g.setFont(awtFont);
            g.setColor(Color.WHITE);

            int penX = 2;
            int penY = 2;
            int rowHeight = 0;
            boolean overflow = false;

            for (GlyphBox box : boxes) {
                if (penX + box.w + 2 > atlasSize) {
                    penX = 2;
                    penY += rowHeight + 2;
                    rowHeight = 0;
                }
                if (penY + box.h + 2 > atlasSize) {
                    overflow = true;
                    break;
                }
                g.drawString(String.valueOf(box.ch), penX + PADDING, penY + PADDING + metrics.getAscent());

                float invW = 1.0f / atlasSize;
                float invH = 1.0f / atlasSize;
                float gx0 = penX + PADDING - 0.5f;
                float gy0 = penY + PADDING - 0.5f;
                float gw = box.w - PADDING * 2 + 1.0f;
                float gh = box.h - PADDING * 2 + 1.0f;

                Glyph glyph = new Glyph(
                        box.advance,
                        gw,
                        gh,
                        gx0 * invW,
                        gy0 * invH,
                        (gx0 + gw) * invW,
                        (gy0 + gh) * invH
                );
                glyphs.put(box.ch, glyph);
                if (box.ch < 256) {
                    latinGlyphs[box.ch] = glyph;
                } else if (box.ch >= 0x0400 && box.ch <= 0x04FF) {
                    cyrillicGlyphs[box.ch - 0x0400] = glyph;
                }

                penX += box.w + 2;
                rowHeight = Math.max(rowHeight, box.h);
            }
            g.dispose();
            if (!overflow || atlasSize >= 4096) {
                break;
            }
            atlasSize *= 2;
        }

        NativeImage nativeImage = new NativeImage(atlasSize, atlasSize, false);
        if (atlasImg.getRaster().getDataBuffer() instanceof DataBufferInt dbi) {
            int[] src = dbi.getData();
            for (int y = 0; y < atlasSize; y++) {
                int rowOff = y * atlasSize;
                for (int x = 0; x < atlasSize; x++) {
                    int a = (src[rowOff + x] >>> 24) & 0xFF;
                    nativeImage.setPixel(x, y, (a << 24) | 0x00FFFFFF);
                }
            }
        } else {
            for (int y = 0; y < atlasSize; y++) {
                for (int x = 0; x < atlasSize; x++) {
                    int a = (atlasImg.getRGB(x, y) >>> 24) & 0xFF;
                    nativeImage.setPixel(x, y, (a << 24) | 0x00FFFFFF);
                }
            }
        }

        String suffix = weight.name().toLowerCase(Locale.ROOT) + "_" + this.bakedPixelSize
                + "_" + NEXT_TEXTURE_INSTANCE.incrementAndGet();
        this.textureId = Identifier.fromNamespaceAndPath("workutadlc", "font_" + suffix);
        this.texture = new DynamicTexture(() -> "workutadlc:font_" + suffix, nativeImage);
        Minecraft.getInstance().getTextureManager().register(this.textureId, this.texture);
        this.textureSetup = TextureSetup.singleTexture(
                this.texture.getTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)
        );
    }

    private static int chooseAtlasSize(int area) {
        int needed = (int) (area * 1.45);
        int size = 512;
        while (size * size < needed && size < 2048) {
            size *= 2;
        }
        return size;
    }

    private static void configureHints(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    }

    private static Font resolveFont(Weight weight, int pixelSize) {
        try {
            String[] available = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
            for (String candidate : PREFERRED_FAMILIES) {
                for (String avail : available) {
                    if (avail.equalsIgnoreCase(candidate)) {
                        Font font=new Font(avail,weight.awtStyle,pixelSize);
                        if(font.canDisplayUpTo("Клиент Ёё 0123456789")<0) return font;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return new Font(Font.SANS_SERIF, weight.awtStyle, pixelSize);
    }

    private static List<Character> collectCharset() {
        java.util.LinkedHashSet<Character> set = new java.util.LinkedHashSet<>(560);
        for (char c = 0x0020; c <= 0x00FF; c++) {
            set.add(c);
        }
        for (char c = 0x0400; c <= 0x04FF; c++) {
            set.add(c);
        }
        char[] extras = {'•', '✓', '✕', '›', '‹', '★', '→', '←', '↑', '↓', '—', '…', '×', '∞', '♪', '♥', '❤'};
        for (char e : extras) {
            set.add(e);
        }
        return new ArrayList<>(set);
    }

    // Like the atlas, this scratch builder is used only during render extraction.
    private final TextBatchRenderState.Builder line = new TextBatchRenderState.Builder(32);

    private Glyph resolveFallback() {
        Glyph fallback = latinGlyphs['?'];
        if (fallback == null) {
            fallback = latinGlyphs[' '];
        }
        if (fallback == null) {
            fallback = glyphs.get('?');
        }
        return fallback;
    }

    private Glyph lookupGlyph(char c, Glyph fallback) {
        Glyph g;
        if (c < 256) {
            g = latinGlyphs[c];
        } else if (c >= 0x0400 && c <= 0x04FF) {
            g = cyrillicGlyphs[c - 0x0400];
        } else {
            g = glyphs.get(c);
        }
        return g != null ? g : fallback;
    }

    public float measureWidth(String text, float logicalSize) {
        if (text == null || text.isEmpty()) {
            return 0.0f;
        }
        float scale = logicalSize / bakedPixelSize;
        float width = 0.0f;
        Glyph fallback = resolveFallback();
        for (int i = 0, len = text.length(); i < len; i++) {
            Glyph g = lookupGlyph(text.charAt(i), fallback);
            if (g != null) {
                width += g.advance() * scale;
            }
        }
        return width;
    }

    public float lineHeight(float logicalSize) {
        return lineHeight * (logicalSize / bakedPixelSize);
    }

    public String truncate(String text, float maxWidth, float logicalSize) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        float scale = logicalSize / bakedPixelSize;
        Glyph fallback = resolveFallback();
        float total = 0.0f;
        for (int i = 0; i < text.length(); i++) {
            Glyph g = lookupGlyph(text.charAt(i), fallback);
            if (g == null) continue;
            float advance = g.advance() * scale;
            if (total + advance > maxWidth) {
                Glyph dots = lookupGlyph('…', fallback);
                float dotWidth = dots == null ? 0 : dots.advance() * scale;
                if (dotWidth >= maxWidth) return "";
                // Only backtrack the few glyphs needed to make room for the ellipsis.
                int end = i;
                while (end > 0 && total + dotWidth > maxWidth + 1e-4f) {
                    Glyph tail = lookupGlyph(text.charAt(--end), fallback);
                    if (tail != null) total -= tail.advance() * scale;
                }
                if (end > 0 && Character.isSurrogatePair(text.charAt(end - 1), text.charAt(end))) end--;
                return text.substring(0, end) + "…";
            }
            total += advance;
        }
        return text;
    }

    public TextureSetup getTextureSetup() {
        return textureSetup;
    }

    public void appendQuads(
            TextBatchRenderState.Builder builder,
            String text,
            float x,
            float y,
            float logicalSize,
            int color
    ) {
        if (closed || text == null || text.isEmpty() || ((color >>> 24) & 0xFF) == 0) {
            return;
        }
        float scale = logicalSize / bakedPixelSize;
        float cursorX = x;
        float topY = y - 0.5f * scale;
        Glyph fallback = resolveFallback();

        for (int i = 0, len = text.length(); i < len; i++) {
            char c = text.charAt(i);
            Glyph g = lookupGlyph(c, fallback);
            if (g == null) {
                continue;
            }
            if (!Character.isWhitespace(c)) {
                float qx0 = cursorX - 0.5f * scale;
                float qy0 = topY;
                float qx1 = qx0 + g.width() * scale;
                float qy1 = qy0 + g.height() * scale;
                builder.append(qx0, qy0, qx1, qy1, g.u0(), g.v0(), g.u1(), g.v1(), color);
            }
            cursorX += g.advance() * scale;
        }
    }

    public void draw(
            GuiGraphicsExtractor extractor,
            Matrix3x2fc pose,
            ScreenRectangle scissorArea,
            String text,
            float x,
            float y,
            float logicalSize,
            int color
    ) {
        if (closed || text == null || text.isEmpty() || ((color >>> 24) & 0xFF) == 0) {
            return;
        }
        // Keep very long user-provided lines out of the retained buffer.
        TextBatchRenderState.Builder builder = text.length() <= 512 ? line : new TextBatchRenderState.Builder(text.length());
        builder.reset();
        appendQuads(builder, text, x, y, logicalSize, color);
        TextBatchRenderState batch = builder.build(pose, textureSetup, scissorArea);
        if (batch != null) {
            GuiRenderState renderState = ((GuiGraphicsExtractorAccessor) extractor).pulse$getGuiRenderState();
            renderState.addGuiElement(batch);
        }
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            try {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.getTextureManager() != null) {
                    mc.getTextureManager().release(textureId);
                }
            } catch (Throwable ignored) {
            }
            texture.close();
        }
    }
}
