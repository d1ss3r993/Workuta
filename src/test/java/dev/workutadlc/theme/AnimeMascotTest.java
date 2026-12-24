package dev.workutadlc.theme;

import com.google.gson.JsonObject;
import dev.workutadlc.config.PulseConfig;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnimeMascotTest {

    @Test
    void fiveGeneratedCharactersExistAndHaveValidMetadata() {
        assertEquals(5, AnimeMascot.characters().size());
        Set<AnimeMascot> set = new HashSet<>(AnimeMascot.characters());
        assertTrue(set.contains(AnimeMascot.MIKU));
        assertTrue(set.contains(AnimeMascot.CHOCOLA));
        assertTrue(set.contains(AnimeMascot.VANILLA));
        assertTrue(set.contains(AnimeMascot.TETO));
        assertTrue(set.contains(AnimeMascot.REM));

        for (AnimeMascot m : AnimeMascot.characters()) {
            assertNotNull(m.getTextureId());
            assertNotEquals("", m.getName(false));
            assertNotEquals("", m.getName(true));
        }
    }

    @Test
    void allMascotPngAndMcmetaResourcesAreValidTransparentRgbaPortraits() throws Exception {
        for (AnimeMascot m : AnimeMascot.characters()) {
            String pngPath = "assets/workutadlc/textures/gui/mascots/" + m.getId() + ".png";
            String metaPath = pngPath + ".mcmeta";

            try (InputStream metaIn = AnimeMascotTest.class.getClassLoader().getResourceAsStream(metaPath)) {
                assertNotNull(metaIn, "Missing mcmeta for " + m.getId());
            }

            try (InputStream in = AnimeMascotTest.class.getClassLoader().getResourceAsStream(pngPath)) {
                assertNotNull(in, "Missing cutout PNG for " + m.getId());
                BufferedImage img = ImageIO.read(in);
                assertNotNull(img, "Failed to decode PNG for " + m.getId());
                assertEquals(512, img.getWidth(), "Expected 512px width for " + m.getId());
                assertEquals(768, img.getHeight(), "Expected 768px height for " + m.getId());
                assertTrue(img.getColorModel().hasAlpha(), "Expected RGBA alpha channel for " + m.getId());

                int transparent = 0;
                int opaque = 0;
                for (int y = 0; y < img.getHeight(); y += 4) {
                    for (int x = 0; x < img.getWidth(); x += 4) {
                        int a = (img.getRGB(x, y) >>> 24) & 0xFF;
                        if (a < 16) transparent++;
                        else if (a > 240) opaque++;
                    }
                }
                assertTrue(transparent > 500, "Expected removed transparent background for " + m.getId());
                assertTrue(opaque > 500, "Expected solid foreground character for " + m.getId());
            }
        }
    }

    @Test
    void overlayRectAndConfigPersistenceWork() {
        float[] right = AnimeMascot.computeOverlayRect(960f, 540f, AnimeMascot.MascotSide.RIGHT, 1.0f, 1.0f);
        float[] left = AnimeMascot.computeOverlayRect(960f, 540f, AnimeMascot.MascotSide.LEFT, 1.0f, 1.0f);
        assertEquals(2.0f / 3.0f, right[2] / right[3], 0.02f);
        assertTrue(right[0] > 500.0f && right[0] + right[2] <= 960.0f);
        assertTrue(left[0] >= 0.0f && left[0] < 100.0f);

        M3ThemeManager tm = M3ThemeManager.getInstance();
        AnimeMascot prevMascot = tm.getClickGuiMascot();
        AnimeMascot.MascotSide prevSide = tm.getMascotSide();
        float prevScale = tm.getMascotScale();
        float prevAlpha = tm.getMascotAlpha();
        try {
            tm.setClickGuiMascot(AnimeMascot.CHOCOLA);
            tm.setMascotSide(AnimeMascot.MascotSide.LEFT);
            tm.setMascotScale(1.30f);
            tm.setMascotAlpha(0.85f);

            JsonObject json = PulseConfig.getInstance().serialize(false);
            tm.setClickGuiMascot(AnimeMascot.NONE);
            tm.setMascotSide(AnimeMascot.MascotSide.RIGHT);
            tm.setMascotScale(0.70f);
            tm.setMascotAlpha(0.50f);

            PulseConfig.getInstance().deserialize(json, false);
            assertEquals(AnimeMascot.CHOCOLA, tm.getClickGuiMascot());
            assertEquals(AnimeMascot.MascotSide.LEFT, tm.getMascotSide());
            assertEquals(1.30f, tm.getMascotScale(), 0.02f);
            assertEquals(0.85f, tm.getMascotAlpha(), 0.02f);
        } finally {
            tm.setClickGuiMascot(prevMascot);
            tm.setMascotSide(prevSide);
            tm.setMascotScale(prevScale);
            tm.setMascotAlpha(prevAlpha);
        }
    }
}
