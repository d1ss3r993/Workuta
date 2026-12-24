package dev.workutadlc.cosmetic;

import org.junit.jupiter.api.Test;
import static dev.workutadlc.cosmetic.CosmeticCatalog.*;
import static org.junit.jupiter.api.Assertions.*;

class CosmeticCatalogTest {
    @Test void everyWearableHasGeometryTextureAndIcon() {
        assertTrue(entries().size() >= 145, "original Warecode cosmetics must stay in catalog");
        assertEquals(entries().size(), entries().stream().map(e -> e.index).distinct().count());
        for (var item : entries()) {
            assertNotNull(model(item.index), item.name);
            assertFalse(model(item.index).topLevelBones.isEmpty(), item.name);
            CosmeticAnimations.apply(item.index, item, model(item.index));
            String root = "/assets/workutadlc/textures/cosmetics/";
            assertNotNull(getClass().getResource(root + "cosmetic_" + item.index + ".png"), item.name);
            assertNotNull(getClass().getResource(root + "icons/" + item.index + ".png"), item.name);
        }
    }

    @Test void importedPackContentIsAbsent() {
        assertEquals(146, entries().size());
        assertTrue(entries().stream().allMatch(e -> e.index >= 14 && e.index <= 168));
    }

    @Test void hoverDoesNotChangeEquippedItemsAndSelectionsRoundTrip() {
        var previous = save();
        try {
            for (var a : Audience.values()) clear(a);
            var me = Audience.SELF;
            assertTrue(toggle(me, get(14)));
            assertEquals(java.util.List.of(15), selection(me, get(15)));
            assertTrue(equipped(me, get(14)));
            assertTrue(toggle(me, get(15)));
            assertFalse(equipped(me, get(14)));
            assertTrue(selection(Audience.FRIENDS, null).isEmpty());
            var stored = save();
            clear(me);
            load(stored);
            assertTrue(equipped(me, get(15)));
        } finally {
            load(previous);
        }
    }
}
