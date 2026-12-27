package dev.workutadlc.cosmetic;

import org.junit.jupiter.api.Test;
import static dev.workutadlc.cosmetic.CosmeticCatalog.*;
import static org.junit.jupiter.api.Assertions.*;

class CosmeticCatalogTest {
    @Test void presetsAreIndependentSnapshotsAndFavoritesRoundTrip() {
        var previous = save();
        try {
            load(new com.google.gson.JsonObject());
            toggle(Audience.SELF, get(14));
            toggleFavorite(get(168));
            savePreset(Audience.SELF, 0);
            toggle(Audience.SELF, get(15));
            savePreset(Audience.SELF, 1);
            var stored = save();
            load(new com.google.gson.JsonObject());
            assertFalse(favorite(get(168)));
            load(stored);
            assertTrue(favorite(get(168)));
            assertTrue(preset(Audience.FRIENDS, 0).isEmpty());
            assertEquals(java.util.List.of(14), preset(Audience.SELF, 0));
            assertEquals(java.util.List.of(15), preset(Audience.SELF, 1));
            apply(Audience.FRIENDS, preset(Audience.SELF, 0));
            assertTrue(equipped(Audience.FRIENDS, get(14)));
            assertTrue(equipped(Audience.SELF, get(15)));
            assertThrows(UnsupportedOperationException.class, () -> preset(Audience.SELF, 0).clear());
        } finally { load(previous); }
    }

    @Test void oldAndDamagedConfigsRemainUsable() {
        var previous = save();
        try {
            load(com.google.gson.JsonParser.parseString("""
                    {"SELF":[14, null, 2000, 15, -1, 14.8, 1e50], "FRIENDS":[14],
                     "presets":{"SELF":[{},[null,168]], "OTHERS":false}, "favorites":[99.5,null]}
                    """).getAsJsonObject());
            assertEquals(java.util.List.of(15), selection(Audience.SELF, null));
            assertTrue(preset(Audience.SELF, 0).isEmpty());
            assertEquals(java.util.List.of(168), preset(Audience.SELF, 1));
            assertEquals(java.util.List.of(14), selection(Audience.FRIENDS, null));
            assertNull(model(2000));
        } finally { load(previous); }
    }

    @Test void previewAndCommitAgreeAtTheLimit() {
        var previous = save();
        try {
            var unique = new java.util.LinkedHashMap<String,CosmeticDef>();
            for (var item : entries()) unique.putIfAbsent(item.type,item);
            var samples = java.util.List.copyOf(unique.values());
            assertTrue(samples.size() > LIMIT);
            var who = Audience.SELF;
            apply(who, samples.stream().limit(LIMIT).map(item -> item.index).toList());
            var full = selection(who, null);
            assertEquals(LIMIT,full.size());
            assertSame(full, selection(who, samples.get(LIMIT)));
            assertFalse(toggle(who, samples.get(LIMIT)));
            assertTrue(canEquip(who, samples.getFirst()));
            assertEquals(full, selection(who, null));
        } finally { load(previous); }
    }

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
