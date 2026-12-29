package dev.workutadlc.cosmetic;

import com.google.gson.*;
import dev.workutadlc.cosmetic.geo.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class CosmeticCatalog {
    public enum Audience { SELF, FRIENDS, OTHERS }
    // Masks and watches never displace a garment, regardless of load order.
    private static final int STANDARD_SLOTS = 5;
    public static final int LIMIT = STANDARD_SLOTS + 2;
    private static final Map<Integer, CosmeticDef> items = new LinkedHashMap<>();
    private static final Map<Integer, CosmeticRenderer.PreviewBounds> bounds = new HashMap<>();
    private static final Map<Integer, GeoModel> models = new HashMap<>();
    private static final Map<Audience, Map<String,Integer>> outfits = new EnumMap<>(Audience.class);
    public static final int SLOTS = 3;
    private static final Set<Integer> favorites = new LinkedHashSet<>();
    private static final Map<Audience, List<List<Integer>>> presets = new EnumMap<>(Audience.class);
    private static final Map<Audience, List<Integer>> current = new EnumMap<>(Audience.class);
    private static long revision;
    private static final List<CosmeticDef> catalog;

    static {
        for (Audience audience : Audience.values()) {
            outfits.put(audience, new LinkedHashMap<>());
            current.put(audience, List.of());
            presets.put(audience, new ArrayList<>(Collections.nCopies(SLOTS, List.of())));
        }
        for (int id = 14; id <= 168; id++) {
            String file = "/assets/workutadlc/cosmetics/models/cosmetic_" + id + ".json";
            try (var in = CosmeticCatalog.class.getResourceAsStream(file)) {
                if (in == null) continue;
                var json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                var def = CosmeticDef.fromJson(json.getAsJsonObject(), id);
                if (def == null || def.rawModelJson == null) continue;
                items.put(id, def);
            } catch (IOException | RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(CosmeticCatalog.class).warn("Skipped {}", file, e);
            }
        }
        for(int i=0;i<WristWatch.NAMES.size();i++) {
            int id=WristWatch.FIRST+i;
            items.put(id,CosmeticDef.watch(id,WristWatch.NAMES.get(i)));
        }
        catalog = List.copyOf(items.values());
    }

    private CosmeticCatalog() {}
    public static synchronized int ownWatch() {
        return outfits.get(Audience.SELF).getOrDefault("watch", -1);
    }
    public static List<CosmeticDef> entries() { return catalog; }
    public static CosmeticDef get(int index) { return items.get(index); }
    public static synchronized GeoModel model(int index) {
        var item = items.get(index);
        return item == null || item.rawModelJson == null ? null : models.computeIfAbsent(index, id -> {
            GeoModel model = GeoModelParser.parse(item.rawModelJson);
            bounds.put(id, CosmeticRenderer.measure(item, model));
            return model;
        });
    }

    static boolean hasMask(List<Integer> selection) {
        for (int id : selection) {
            var item = get(id);
            if (item != null && CosmeticDef.MASK.equals(item.type)) return true;
        }
        return false;
    }

    public static synchronized CosmeticRenderer.PreviewBounds previewBounds(List<Integer> selection) {
        var result = CosmeticRenderer.PreviewBounds.EMPTY;
        boolean masked = hasMask(selection);
        for (int id : selection) {
            if (model(id) == null) continue;
            var item = bounds.get(id);
            float lift = masked ? get(id).bowlerLift(false) : 0;
            if (lift > 0) item = new CosmeticRenderer.PreviewBounds(item.radius(), item.height() + lift);
            result = result.union(item);
        }
        return result;
    }

    public static synchronized boolean equipped(Audience who, CosmeticDef def) {
        return Objects.equals(outfits.get(who).get(def.type), def.index);
    }

    public static synchronized boolean toggle(Audience who, CosmeticDef def) {
        var set = outfits.get(who);
        if (equipped(who, def)) set.remove(def.type);
        else {
            if (!fits(set, def)) return false;
            set.put(def.type, def.index);
        }
        changed(who);
        return true;
    }

    private static void changed(Audience who) {
        current.put(who, List.copyOf(outfits.get(who).values()));
        revision++;
    }

    public static synchronized long revision() { return revision; }
    public static synchronized boolean favorite(CosmeticDef item) { return favorites.contains(item.index); }

    public static synchronized void toggleFavorite(CosmeticDef item) {
        if (!favorites.add(item.index)) favorites.remove(item.index);
        revision++;
    }

    public static synchronized void clear(Audience who) {
        outfits.get(who).clear();
        changed(who);
    }

    public static synchronized boolean canEquip(Audience who, CosmeticDef item) {
        return fits(outfits.get(who), item);
    }

    private static boolean fits(Map<String, Integer> outfit, CosmeticDef item) {
        if ("watch".equals(item.type) || CosmeticDef.MASK.equals(item.type) || outfit.containsKey(item.type)) return true;
        int standard = outfit.size() - (outfit.containsKey(CosmeticDef.MASK) ? 1 : 0);
        if (outfit.containsKey("watch")) standard--;
        return standard < STANDARD_SLOTS;
    }

    public static synchronized List<Integer> selection(Audience who, CosmeticDef preview) {
        if (preview == null || equipped(who, preview) || !canEquip(who, preview)) return current.get(who);
        var copy = new LinkedHashMap<>(outfits.get(who));
        copy.put(preview.type, preview.index);
        return List.copyOf(copy.values());
    }

    /** Slot selections are unique by type. The order in which they were equipped is immaterial. */
    public static boolean sameOutfit(List<Integer> a, List<Integer> b) {
        return a == b || (a.size() == b.size() && a.containsAll(b));
    }

    public static synchronized List<Integer> preset(Audience who, int slot) {
        return presets.get(who).get(slot);
    }

    public static synchronized void savePreset(Audience who, int slot) {
        if (!current.get(who).isEmpty()) presets.get(who).set(slot, current.get(who));
    }

    public static synchronized void apply(Audience who, List<Integer> ids) {
        var set = outfits.get(who);
        set.clear();
        for (int id : ids) {
            CosmeticDef def = get(id);
            if (def != null && fits(set, def)) set.put(def.type, def.index);
        }
        changed(who);
    }

    private static JsonArray encode(Collection<Integer> ids) {
        JsonArray result = new JsonArray();
        ids.forEach(result::add);
        return result;
    }

    // Old config files contain just the audience arrays. Ignore missing or damaged slots.
    private static List<Integer> readIds(JsonElement saved, boolean outfit) {
        if (saved == null || !saved.isJsonArray()) return List.of();
        var ids = new LinkedHashMap<String, Integer>();
        for (var value : saved.getAsJsonArray()) {
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) continue;
            double id = value.getAsDouble();
            if (id != (int)id) continue;
            var item = get((int)id);
            if (item == null) continue;
            String key = outfit ? item.type : Integer.toString(item.index);
            if (!outfit || fits(ids, item)) ids.put(key, item.index);
        }
        return List.copyOf(ids.values());
    }

    public static synchronized JsonObject save() {
        var result = new JsonObject();
        var slots = new JsonObject();
        for (var who : Audience.values()) {
            result.add(who.name(), encode(current.get(who)));
            var saved = new JsonArray();
            for (var outfit : presets.get(who)) saved.add(encode(outfit));
            slots.add(who.name(), saved);
        }
        result.add("presets", slots);
        result.add("favorites", encode(favorites));
        return result;
    }

    public static synchronized void load(JsonObject json) {
        if (json == null) return;
        favorites.clear();
        favorites.addAll(readIds(json.get("favorites"), false));
        var slots = json.has("presets") && json.get("presets").isJsonObject()
                ? json.getAsJsonObject("presets") : new JsonObject();
        for (var who : Audience.values()) {
            apply(who, readIds(json.get(who.name()), true));
            var saved = slots.has(who.name()) && slots.get(who.name()).isJsonArray()
                    ? slots.getAsJsonArray(who.name()) : new JsonArray();
            for (int i=0; i<SLOTS; i++) {
                presets.get(who).set(i, i < saved.size() ? readIds(saved.get(i), true) : List.of());
            }
        }
    }
}
