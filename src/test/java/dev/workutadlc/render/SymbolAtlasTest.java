package dev.workutadlc.render;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.util.HashSet;
import static org.junit.jupiter.api.Assertions.*;

class SymbolAtlasTest {
    @Test
    void atlasContainsEveryModuleAndControlWithClearPadding() throws Exception {
        var url = getClass().getResource("/assets/workutadlc/textures/gui/symbols.png");
        assertNotNull(url);
        var image = ImageIO.read(url);
        assertEquals(1024, image.getWidth());
        assertEquals(512, image.getHeight());
        var controls = new HashSet<Integer>();
        for (PulseIcon icon : PulseIcon.values()) {
            assertTrue(icon.cell >= 99 && icon.cell < 128);
            assertTrue(controls.add(icon.cell));
        }
        for (int cell = 0; cell < 128; cell++) {
            int visible = 0;
            for (int y = 0; y < 64; y++) {
                for (int x = 0; x < 64; x++) {
                    int alpha = image.getRGB(cell % 16 * 64 + x, cell / 16 * 64 + y) >>> 24;
                    if (alpha == 0) continue;
                    assertTrue(x >= 8 && x < 56 && y >= 8 && y < 56);
                    if (alpha >= 128) visible++;
                }
            }
            assertTrue(visible > 40, "Empty symbol " + cell);
        }
    }
}
