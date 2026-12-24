package dev.workutadlc.cosmetic;

import com.google.gson.*;
import dev.workutadlc.cosmetic.geo.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class CosmeticCatalog {
    public enum Audience { SELF, FRIENDS, OTHERS }
    public static final int LIMIT = 5;
    private static final Map<Integer, CosmeticDef> items = new LinkedHashMap<>();
    private static final Map<Integer, GeoModel> models = new HashMap<>();
    private static final Map<Audience, Map<String,Integer>> outfits = new EnumMap<>(Audience.class);
    private static final List<CosmeticDef> catalog;

    static {
        for (Audience audience : Audience.values()) outfits.put(audience, new LinkedHashMap<>());
        for (int id = 14; id <= 167; id++) {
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
        catalog = List.copyOf(items.values());
    }

    private CosmeticCatalog() {}
    public static List<CosmeticDef> entries() { return catalog; }
    public static CosmeticDef get(int index) { return items.get(index); }
    public static synchronized GeoModel model(int index) {
        return models.computeIfAbsent(index, id -> GeoModelParser.parse(items.get(id).rawModelJson));
    }

    public static synchronized boolean equipped(Audience who, CosmeticDef def) {
        return Objects.equals(outfits.get(who).get(def.type), def.index);
    }

    public static synchronized boolean toggle(Audience who, CosmeticDef def) {
        var set = outfits.get(who);
        if (equipped(who, def)) set.remove(def.type);
        else {
            if (set.size() >= LIMIT && !set.containsKey(def.type)) return false;
            set.put(def.type, def.index);
        }
        return true;
    }

    public static synchronized void clear(Audience who) { outfits.get(who).clear(); }
    public static synchronized List<Integer> selection(Audience who, CosmeticDef preview) {
        var set = outfits.get(who);
        if (preview == null) return List.copyOf(set.values());
        var copy = new LinkedHashMap<>(set);
        copy.put(preview.type, preview.index);
        return List.copyOf(copy.values());
    }

    public static synchronized JsonObject save() {
        var result = new JsonObject();
        outfits.forEach((audience, outfit) -> {
            var ids = new JsonArray();
            outfit.values().forEach(ids::add);
            result.add(audience.name(), ids);
        });
        return result;
    }

    public static synchronized void load(JsonObject json) {
        for (var audience : Audience.values()) {
            var set = outfits.get(audience);
            set.clear();
            var saved = json.get(audience.name());
            if (saved == null || !saved.isJsonArray()) continue;
            for (var id : saved.getAsJsonArray()) {
                if (!id.isJsonPrimitive() || !id.getAsJsonPrimitive().isNumber()) continue;
                var def = get(id.getAsInt());
                if (def != null && set.size() < LIMIT) set.put(def.type, def.index);
            }
        }
    }
}
