package dev.workutadlc.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.bind.BindManager;
import dev.workutadlc.bind.BindMode;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.gui.HudDragManager;
import dev.workutadlc.gui.PulseLocalization;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.AutoSwapModule;
import dev.workutadlc.module.impl.DiscordRpcModule;
import dev.workutadlc.module.impl.KillAuraModule;
import dev.workutadlc.module.impl.killaura.CustomRotationProfile;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ColorSetting;
import dev.workutadlc.module.setting.KeybindSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.module.setting.Setting;
import dev.workutadlc.render.HardwareProfile;
import dev.workutadlc.theme.AnimeMascot;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.theme.MenuBackdrop;
import dev.workutadlc.theme.M3ThemePreset;
import dev.workutadlc.theme.SeasonalTheme;
import dev.workutadlc.theme.TonalPalette;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Persists Material You themes, Custom Theme Studio slots, HUD drag coordinates, keybinds, and settings.
 */
public final class PulseConfig {
    private static final PulseConfig INSTANCE = new PulseConfig();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final ExecutorService WRITER_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "workutadlc-config-writer");
        t.setDaemon(true);
        return t;
    });

    private boolean dirty;
    private long lastDirtyMillis;

    private PulseConfig() {
    }

    public static PulseConfig getInstance() {
        return INSTANCE;
    }

    private Path getDefaultPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("workutadlc.json");
    }

    public void markDirty() {
        dirty = true;
        lastDirtyMillis = System.currentTimeMillis();
    }

    public void tickFlush() {
        if (dirty && System.currentTimeMillis() - lastDirtyMillis >= 600L) saveAsync();
    }

    public void load() {
        Path primary = getDefaultPath();
        if (Files.exists(primary) || Files.isRegularFile(backup(primary))) {
            load(primary);
            return;
        }
        Path legacy = primary.resolveSibling("pulse.json");
        if (Files.exists(legacy) && loadWithRecovery(legacy) && !PanicManager.isPanicked()
                && enqueueSave(primary).join()) {
            try {
                Files.move(legacy, legacy.resolveSibling("pulse.json.migrated"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                dev.workutadlc.WorkutaDLCClient.LOGGER.warn("Cannot archive migrated config {}", legacy, e);
            }
        }
    }

    private static Path backup(Path path) {
        return path.resolveSibling(path.getFileName() + ".bak");
    }

    public void load(Path path) {
        loadWithRecovery(path);
    }

    private boolean loadWithRecovery(Path path) {
        Path bak = backup(path);
        if (Files.isRegularFile(path)) {
            try {
                String raw = Files.readString(path, StandardCharsets.UTF_8);
                deserialize(JsonParser.parseString(raw).getAsJsonObject(), true);
                // Keep the last usable startup snapshot until the next successful load.
                try {
                    ConfigFiles.write(bak, raw);
                } catch (IOException e) {
                    dev.workutadlc.WorkutaDLCClient.LOGGER.warn("Cannot back up config {}", path, e);
                }
                return true;
            } catch (Exception e) {
                dev.workutadlc.WorkutaDLCClient.LOGGER.warn("Cannot load config {}", path, e);
                try {
                    Files.copy(path, path.resolveSibling(path.getFileName() + ".corrupt.bak"),
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException failure) {
                    dev.workutadlc.WorkutaDLCClient.LOGGER.warn("Cannot preserve damaged config {}", path, failure);
                }
            }
        }
        if (!Files.isRegularFile(bak)) return false;
        try {
            String raw = Files.readString(bak, StandardCharsets.UTF_8);
            deserialize(JsonParser.parseString(raw).getAsJsonObject(), true);
            dev.workutadlc.WorkutaDLCClient.LOGGER.info("Recovered configuration from {}", bak);
            markDirty();
            return true;
        } catch (Exception e) {
            dev.workutadlc.WorkutaDLCClient.LOGGER.warn("Cannot read config backup {}", bak, e);
            return false;
        }
    }

    public void saveAsync() {
        if (PanicManager.isPanicked()) {
            dirty = false;
            return;
        }
        enqueueSave(getDefaultPath());
    }

    public void save() {
        if (PanicManager.isPanicked()) {
            dirty = false;
            return;
        }
        save(getDefaultPath());
    }

    public void save(Path path) {
        enqueueSave(path).join();
    }

    // Capture game state on the caller's thread. The shutdown write must finish
    // after all older autosaves, even if a disk write is still in progress.
    synchronized CompletableFuture<Boolean> enqueueSave(Path path) {
        String json = GSON.toJson(serialize(true));
        dirty = false;
        return CompletableFuture.supplyAsync(() -> {
            try {
                ConfigFiles.write(path, json);
                return true;
            } catch (IOException e) {
                dev.workutadlc.WorkutaDLCClient.LOGGER.warn("Failed to save config to {}", path, e);
                return false;
            }
        }, WRITER_EXECUTOR);
    }

    private final java.util.Set<String> favorites = new java.util.LinkedHashSet<>();

    public boolean isFavorite(String id) { return favorites.contains(id); }
    public int favoriteCount() { return favorites.size(); }

    public void toggleFavorite(String id) {
        if (!favorites.add(id)) favorites.remove(id);
        markDirty();
    }

    public JsonObject serialize(boolean includeClickGuiKey) {
        JsonObject root = new JsonObject();
        M3ThemeManager theme = M3ThemeManager.getInstance();

        JsonObject themeObj = new JsonObject();
        JsonArray pins = new JsonArray();
        favorites.forEach(pins::add);
        themeObj.add("favorites", pins);
        themeObj.addProperty("clickGuiScale", theme.getClickGuiScale());
        themeObj.addProperty("clickLayout",theme.clickLayout().name());
        themeObj.addProperty("sideAtmosphere",theme.sideAtmosphere());
        themeObj.addProperty("menuCategory",theme.menuCategory().name());
        themeObj.addProperty("winterLayoutVersion",1);
        themeObj.addProperty("snow",theme.snow());
        themeObj.addProperty("motion",theme.motion());
        themeObj.addProperty("edgeSoftness",theme.edgeSoftness());
        themeObj.addProperty("preset", theme.getPreset().name());
        themeObj.addProperty("schemeVariant", theme.getSchemeVariant().name());
        themeObj.addProperty("darkMode", theme.prefersDarkMode());
        themeObj.addProperty("liquidGlass", theme.isLiquidGlass());
        themeObj.addProperty("blurEnabled", theme.isBlurEnabled());
        themeObj.addProperty("blurStrength", theme.getBlurStrength());
        themeObj.addProperty("glassStyle", theme.isGlassStyle());
        themeObj.addProperty("surfaceAlpha", theme.getSurfaceAlpha());
        themeObj.addProperty("customThemeActive", theme.isCustomThemeActive());
        themeObj.addProperty("customHueDeg", theme.getCustomHueDeg());
        themeObj.addProperty("customChroma", theme.getCustomChroma());
        themeObj.addProperty("customTertiaryShiftDeg", theme.getCustomTertiaryShiftDeg());
        themeObj.addProperty("customSurfaceTint", theme.getCustomSurfaceTint());
        themeObj.addProperty("seasonalMode", theme.getSeasonalMode().name());
        themeObj.addProperty("customMainMenu", theme.isCustomMainMenuEnabled());
        themeObj.addProperty("menuMusicEnabled", theme.isMenuMusicEnabled());
        themeObj.addProperty("menuBackdrop", theme.getMenuBackdrop().name());
        themeObj.addProperty("clickGuiMascot", theme.getClickGuiMascot().getId());
        themeObj.addProperty("mascotSide", theme.getMascotSide().name());
        themeObj.addProperty("mascotScale", theme.getMascotScale());
        themeObj.addProperty("mascotAlpha", theme.getMascotAlpha());

        JsonArray customArr = new JsonArray();
        for (M3ThemeManager.CustomThemeSlot slot : theme.getSavedCustomThemes()) {
            JsonObject sObj = new JsonObject();
            sObj.addProperty("name", slot.name());
            sObj.addProperty("hueDeg", slot.hueDeg());
            sObj.addProperty("chroma", slot.chroma());
            sObj.addProperty("tertiaryShiftDeg", slot.tertiaryShiftDeg());
            sObj.addProperty("surfaceTint", slot.surfaceTint());
            sObj.addProperty("variant", slot.variant().name());
            customArr.add(sObj);
        }
        themeObj.add("savedCustomThemes", customArr);
        root.add("theme", themeObj);

        root.add("cosmetics", dev.workutadlc.cosmetic.CosmeticCatalog.save());
        root.add("hudPositions", HudDragManager.getInstance().serializeToJson());

        JsonArray friendsArr = new JsonArray();
        for (String friend : FriendManager.getInstance().getFriends()) {
            friendsArr.add(friend);
        }
        root.add("friends", friendsArr);
        root.addProperty("middleClickFriend", FriendManager.getInstance().isMiddleClickAdd());

        if (includeClickGuiKey && BindManager.getInstance().getClickGuiKeyMapping() != null) {
            InputConstants.Key key = BindManager.getInstance().getClickGuiBoundKey();
            JsonObject guiKey = new JsonObject();
            guiKey.addProperty("type", key.getType().name());
            guiKey.addProperty("code", key.getValue());
            root.add("clickGuiKey", guiKey);
        }

        JsonObject modulesObj = new JsonObject();
        for (Module module : ModuleManager.getInstance().getComponents()) {
            JsonObject mObj = new JsonObject();
            // A gesture is a one-shot action. Restoring it would force the camera on login.
            boolean persistEnabled = !(module instanceof dev.workutadlc.module.impl.EmotesModule)
                    && module.isRawEnabled()
                    && !(module instanceof dev.workutadlc.module.impl.KillAuraModule aura && aura.neuroSettings().training.teaching())
                    && (!includeClickGuiKey || module.getBind() == null || module.getBind().mode() != BindMode.HOLD);
            mObj.addProperty("enabled", persistEnabled);

            JsonObject bindObj = new JsonObject();
            bindObj.addProperty("type", module.getBind().type().name());
            bindObj.addProperty("code", module.getBind().code());
            bindObj.addProperty("mode", module.getBind().mode().name());
            bindObj.addProperty("modifiers", module.getBind().modifiers());
            mObj.add("bind", bindObj);

            JsonObject settingsObj = new JsonObject();
            for (Setting<?> s : module.getSettings()) {
                switch (s) {
                    case BooleanSetting bs -> settingsObj.addProperty(s.getName(), bs.get());
                    case NumberSetting ns -> settingsObj.addProperty(s.getName(), ns.get());
                    case ModeSetting ms -> settingsObj.addProperty(s.getName(), ms.get());
                    case MultiSelectSetting mss -> {
                        JsonArray arr = new JsonArray();
                        for (String opt : mss.getOptions()) {
                            if (mss.isSelected(opt)) {
                                arr.add(opt);
                            }
                        }
                        settingsObj.add(s.getName(), arr);
                    }
                    case ColorSetting cs -> settingsObj.addProperty(s.getName(), cs.get());
                    case KeybindSetting ks -> {
                        JsonObject kbObj = new JsonObject();
                        kbObj.addProperty("type", ks.get().type().name());
                        kbObj.addProperty("code", ks.get().code());
                        kbObj.addProperty("mode", ks.get().mode().name());
                        kbObj.addProperty("modifiers", ks.get().modifiers());
                        settingsObj.add(s.getName(), kbObj);
                    }
                    default -> {
                    }
                }
            }
            mObj.add("settings", settingsObj);
            modulesObj.add(module.getId(), mObj);
        }
        root.add("modules", modulesObj);
        root.add("customRotation", CustomRotationProfile.get().toJson());

        AutoSwapModule autoSwap = ModuleManager.getInstance().getAutoSwap();
        if (autoSwap != null) {
            JsonArray swapArr = new JsonArray();
            for (AutoSwapModule.WheelEntry e : autoSwap.getEntries()) {
                JsonObject eObj = new JsonObject();
                eObj.addProperty("itemId", e.itemId());
                eObj.addProperty("matchName", e.matchName());
                eObj.addProperty("displayName", e.displayName());
                eObj.addProperty("hasCustomName", e.hasCustomName());
                swapArr.add(eObj);
            }
            root.add("autoSwapWheel", swapArr);
        }

        root.addProperty("activeConfig", ConfigManager.getInstance().getActiveConfigName());
        root.addProperty("language", PulseLocalization.getLanguage().name());
        root.addProperty("performanceMode", HardwareProfile.getInstance().getMode().name());
        if (includeClickGuiKey) {
            // Personal presets belong to this installation. Shared configs contain only the current tuning.
            var aura = ModuleManager.getInstance().getKillAura();
            if (aura != null) root.add("rotationPresets", aura.rotationPresets().toJson());
            DiscordRpcModule rpc = ModuleManager.getInstance().getDiscordRpc();
            if (rpc != null) {
                root.addProperty("discordClientId", rpc.getCustomClientId());
                root.addProperty("discordLogoAsset", rpc.getLogoAsset());
            }
        }
        return root;
    }

    public void deserialize(JsonObject root, boolean applyClickGuiKey) {
        if (root == null) {
            return;
        }
        try {
            if (root.has("theme") && root.get("theme").isJsonObject()) {
                JsonObject t = root.getAsJsonObject("theme");
                M3ThemePreset preset = M3ThemePreset.VIOLET_EXPRESSIVE;
                if (t.has("preset")) {
                    try {
                        preset = M3ThemePreset.valueOf(t.get("preset").getAsString());
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                TonalPalette.SchemeVariant variant = TonalPalette.SchemeVariant.EXPRESSIVE;
                if (t.has("schemeVariant")) {
                    try {
                        variant = TonalPalette.SchemeVariant.valueOf(t.get("schemeVariant").getAsString());
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                boolean dark = !t.has("darkMode") || t.get("darkMode").getAsBoolean();
                boolean customActive = t.has("customThemeActive") && t.get("customThemeActive").getAsBoolean();
                float customHue = t.has("customHueDeg") ? t.get("customHueDeg").getAsFloat() : 278.0f;
                float customChroma = t.has("customChroma") ? t.get("customChroma").getAsFloat() : 0.82f;
                float customShift = t.has("customTertiaryShiftDeg") ? t.get("customTertiaryShiftDeg").getAsFloat() : 60.0f;
                float customTint = t.has("customSurfaceTint") ? t.get("customSurfaceTint").getAsFloat() : 0.42f;
                boolean blurEnabled = !t.has("blurEnabled") || t.get("blurEnabled").getAsBoolean();
                int blurStrength = t.has("blurStrength") ? t.get("blurStrength").getAsInt() : 2;
                boolean glassStyle = !t.has("glassStyle") || t.get("glassStyle").getAsBoolean();
                float surfaceAlpha = t.has("surfaceAlpha") ? t.get("surfaceAlpha").getAsFloat() : 0.88f;

                boolean customMainMenu = !t.has("customMainMenu") || t.get("customMainMenu").getAsBoolean();
                boolean menuMusicEnabled = !t.has("menuMusicEnabled") || t.get("menuMusicEnabled").getAsBoolean();
                SeasonalTheme.SeasonalMode seasonalMode = SeasonalTheme.SeasonalMode.AUTO;
                if (t.has("seasonalMode")) {
                    try {
                        seasonalMode = SeasonalTheme.SeasonalMode.valueOf(t.get("seasonalMode").getAsString());
                    } catch (IllegalArgumentException ignored) {
                    }
                }

                AnimeMascot mascot = AnimeMascot.MIKU;
                if (t.has("clickGuiMascot")) {
                    mascot = AnimeMascot.byId(t.get("clickGuiMascot").getAsString());
                }
                AnimeMascot.MascotSide mSide = AnimeMascot.MascotSide.RIGHT;
                if (t.has("mascotSide")) {
                    try {
                        mSide = AnimeMascot.MascotSide.valueOf(t.get("mascotSide").getAsString());
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                float mScale = t.has("mascotScale") ? t.get("mascotScale").getAsFloat() : 1.0f;
                float mAlpha = t.has("mascotAlpha") ? t.get("mascotAlpha").getAsFloat() : 0.96f;

                M3ThemeManager themeMgr = M3ThemeManager.getInstance();
                themeMgr.setClickGuiScale(t.has("clickGuiScale") && t.get("clickGuiScale").isJsonPrimitive()
                        && t.getAsJsonPrimitive("clickGuiScale").isNumber() ? t.get("clickGuiScale").getAsInt() : 100);
                favorites.clear();
                if (t.has("favorites") && t.get("favorites").isJsonArray()) {
                    for (JsonElement pin : t.getAsJsonArray("favorites")) {
                        if (pin.isJsonPrimitive() && pin.getAsJsonPrimitive().isString()) favorites.add(pin.getAsString());
                    }
                }
                themeMgr.setSideAtmosphere(t.has("sideAtmosphere") && t.get("sideAtmosphere").isJsonPrimitive()
                        && t.get("sideAtmosphere").getAsBoolean());
                if (t.has("menuCategory") && t.get("menuCategory").isJsonPrimitive()) {
                    String savedTab = t.get("menuCategory").getAsString();
                    for (var category : dev.workutadlc.module.Category.values()) {
                        if (category.name().equals(savedTab)) themeMgr.setMenuCategory(category);
                    }
                }
                String layout=t.has("clickLayout") && t.get("clickLayout").isJsonPrimitive()
                        ?t.get("clickLayout").getAsString():"FROST";
                themeMgr.setClickLayout("PANELS".equals(layout)?M3ThemeManager.ClickLayout.PANELS
                        :"CLASSIC".equals(layout) && t.has("winterLayoutVersion")?M3ThemeManager.ClickLayout.CLASSIC
                        :M3ThemeManager.ClickLayout.FROST);
                themeMgr.setSnow(t.has("snow")?t.get("snow").getAsInt():80);
                themeMgr.setMotion(t.has("motion")?t.get("motion").getAsInt():100);
                themeMgr.setEdgeSoftness(t.has("edgeSoftness")?t.get("edgeSoftness").getAsInt():3);
                themeMgr.setBlurEnabled(blurEnabled);
                themeMgr.setBlurStrength(blurStrength);
                themeMgr.setGlassStyle(glassStyle);
                themeMgr.setSurfaceAlpha(surfaceAlpha);
                themeMgr.setCustomMainMenuEnabled(customMainMenu);
                themeMgr.setMenuMusicEnabled(menuMusicEnabled);
                themeMgr.setMenuBackdrop(MenuBackdrop.parse(t.has("menuBackdrop") && t.get("menuBackdrop").isJsonPrimitive()
                        ? t.get("menuBackdrop").getAsString() : ""));
                themeMgr.setClickGuiMascot(mascot);
                themeMgr.setMascotSide(mSide);
                themeMgr.setMascotScale(mScale);
                themeMgr.setMascotAlpha(mAlpha);
                themeMgr.applyFullImmediate(
                        preset, variant, dark, M3ThemeManager.DpiScaleMode.SYNC_MC, 1f,
                        customActive, customHue, customChroma, customShift, customTint
                );
                if (t.has("liquidGlass") && t.get("liquidGlass").getAsBoolean()) {
                    themeMgr.setStyle(M3ThemeManager.Style.LIQUID_GLASS);
                }
                themeMgr.setSeasonalModeImmediate(seasonalMode);

                if (t.has("savedCustomThemes") && t.get("savedCustomThemes").isJsonArray()) {
                    List<M3ThemeManager.CustomThemeSlot> loadedSlots = new ArrayList<>();
                    for (JsonElement elem : t.getAsJsonArray("savedCustomThemes")) {
                        if (!elem.isJsonObject()) {
                            continue;
                        }
                        JsonObject so = elem.getAsJsonObject();
                        try {
                            String name = so.has("name") ? so.get("name").getAsString() : "Custom";
                            float hue = so.get("hueDeg").getAsFloat();
                            float ch = so.get("chroma").getAsFloat();
                            float sh = so.get("tertiaryShiftDeg").getAsFloat();
                            float ti = so.get("surfaceTint").getAsFloat();
                            TonalPalette.SchemeVariant sv = so.has("variant")
                                    ? TonalPalette.SchemeVariant.valueOf(so.get("variant").getAsString())
                                    : TonalPalette.SchemeVariant.EXPRESSIVE;
                            loadedSlots.add(new M3ThemeManager.CustomThemeSlot(name, hue, ch, sh, ti, sv));
                        } catch (Exception ignored) {
                        }
                    }
                    M3ThemeManager.getInstance().setSavedCustomThemes(loadedSlots);
                }
            }
        } catch (Exception e) {
            dev.workutadlc.WorkutaDLCClient.LOGGER.warn("Failed to deserialize theme section", e);
        }

        try {
            if (root.has("cosmetics") && root.get("cosmetics").isJsonObject()) {
                dev.workutadlc.cosmetic.CosmeticCatalog.load(root.getAsJsonObject("cosmetics"));
            }
            if (root.has("hudPositions") && root.get("hudPositions").isJsonObject()) {
                HudDragManager.getInstance().deserializeFromJson(root.getAsJsonObject("hudPositions"));
            }
        } catch (Exception e) {
            dev.workutadlc.WorkutaDLCClient.LOGGER.warn("Failed to deserialize HUD positions section", e);
        }

        try {
            if (root.has("friends") && root.get("friends").isJsonArray()) {
                List<String> loadedFriends = new ArrayList<>();
                for (JsonElement elem : root.getAsJsonArray("friends")) {
                    if (elem.isJsonPrimitive()) {
                        loadedFriends.add(elem.getAsString());
                    }
                }
                FriendManager.getInstance().setFriends(loadedFriends);
            }
            if (root.has("middleClickFriend")) {
                FriendManager.getInstance().setMiddleClickAddQuiet(root.get("middleClickFriend").getAsBoolean());
            }
        } catch (Exception e) {
            dev.workutadlc.WorkutaDLCClient.LOGGER.warn("Failed to deserialize friends section", e);
        }

        if (applyClickGuiKey && root.has("clickGuiKey") && root.get("clickGuiKey").isJsonObject()) {
            JsonObject k = root.getAsJsonObject("clickGuiKey");
            try {
                InputConstants.Type type = InputConstants.Type.valueOf(k.get("type").getAsString());
                int code = k.get("code").getAsInt();
                BindManager.getInstance().setClickGuiKey(type, code);
            } catch (Exception ignored) {
            }
        }

        try {
            if (applyClickGuiKey) {
                if (root.has("activeConfig")) {
                    ConfigManager.getInstance().setActiveConfigNameQuiet(root.get("activeConfig").getAsString());
                }
                if (root.has("language")) {
                    try {
                        PulseLocalization.setLanguageQuiet(
                                PulseLocalization.Language.valueOf(root.get("language").getAsString()));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                if (root.has("discordLogoAsset") && root.get("discordLogoAsset").isJsonPrimitive()) {
                    DiscordRpcModule rpc = ModuleManager.getInstance().getDiscordRpc();
                    if (rpc != null) rpc.setLogoAsset(root.get("discordLogoAsset").getAsString());
                }
                if (root.has("discordClientId")) {
                    DiscordRpcModule rpc = ModuleManager.getInstance().getDiscordRpc();
                    if (rpc != null) {
                        rpc.setCustomClientIdQuiet(root.get("discordClientId").getAsString());
                    }
                }
            }
            if (root.has("performanceMode")) {
                try {
                    HardwareProfile.getInstance().setModeQuiet(
                            HardwareProfile.PerformanceMode.valueOf(root.get("performanceMode").getAsString()));
                } catch (IllegalArgumentException ignored) {
                }
            }
        } catch (Exception e) {
            dev.workutadlc.WorkutaDLCClient.LOGGER.warn("Failed to deserialize preferences section", e);
        }

        if (root.has("modules") && root.get("modules").isJsonObject()) {
            JsonObject modulesObj = root.getAsJsonObject("modules");
            for (Module module : ModuleManager.getInstance().getComponents()) {
                JsonElement elem = modulesObj.get(module.getId());
                if (elem == null || !elem.isJsonObject()) {
                    if (!applyClickGuiKey) {
                        try {
                            module.resetToDefaults();
                        } catch (Throwable t) {
                            dev.workutadlc.WorkutaDLCClient.LOGGER.warn("Failed to reset missing module {}", module.getId(), t);
                        }
                    }
                    continue;
                }
                JsonObject mObj = elem.getAsJsonObject();
                try {
                    if (mObj.has("bind") && mObj.get("bind").isJsonObject()) {
                    JsonObject bObj = mObj.getAsJsonObject("bind");
                    try {
                        Bind.InputType type = Bind.InputType.valueOf(bObj.get("type").getAsString());
                        int code = bObj.get("code").getAsInt();
                        BindMode mode = BindMode.valueOf(bObj.get("mode").getAsString());
                        int mods = bObj.has("modifiers") ? bObj.get("modifiers").getAsInt() : 0;
                        module.setBindQuiet(new Bind(type, code, mode, mods));
                    } catch (Exception ignored) {
                    }
                }
                if (mObj.has("settings") && mObj.get("settings").isJsonObject()) {
                    JsonObject sObj = mObj.getAsJsonObject("settings");
                    if (module instanceof KillAuraModule aura && sObj.has("Rotation")) {
                        // Older profiles predate the editor. Never inherit the last profile's manual tuning.
                        aura.resetRotationTuningQuiet();
                    }
                    for (Setting<?> s : module.getSettings()) {
                        JsonElement val = sObj.get(s.getName());
                        // Previous clients stored the aura sprint option as a separate switch or mode.
                        if ("kill_aura".equals(module.getId()) && "Options".equals(s.getName())
                                && val != null && val.isJsonArray() && sObj.has("Sprint Reset")
                                && sObj.get("Sprint Reset").isJsonPrimitive()) {
                            var selected = val.getAsJsonArray().deepCopy();
                            var key = new com.google.gson.JsonPrimitive("Sprint Reset");
                            String reset = sObj.get("Sprint Reset").getAsString();
                            selected.remove(key);
                            if ("Rage".equals(reset) || "Legit".equals(reset) || "true".equals(reset)) selected.add(key);
                            val = selected;
                        }
                        if ((val == null || val.isJsonNull()) && s instanceof MultiSelectSetting mss) {
                            boolean anyLegacy = false;
                            List<String> migrated = new ArrayList<>();
                            for (String opt : mss.getOptions()) {
                                JsonElement legacyVal = sObj.get(opt);
                                if (legacyVal != null && legacyVal.isJsonPrimitive()) {
                                    try {
                                        if (legacyVal.getAsBoolean()) {
                                            migrated.add(opt);
                                        }
                                        anyLegacy = true;
                                    } catch (Exception ignored) {
                                    }
                                } else if (mss.isSelected(opt)) {
                                    migrated.add(opt);
                                }
                            }
                            if (anyLegacy) {
                                mss.setSelectedValuesQuiet(migrated);
                            }
                            continue;
                        }
                        if (val == null || val.isJsonNull()) {
                            continue;
                        }
                        try {
                            switch (s) {
                                case BooleanSetting bs -> bs.setValueQuiet(val.getAsBoolean());
                                case NumberSetting ns -> ns.setValueQuiet(val.getAsDouble());
                                case ModeSetting ms -> {
                                    String rawMode = val.getAsString();
                                    if ("kill_aura".equals(module.getId()) && "Move Fix".equals(s.getName())
                                            && "Smart".equalsIgnoreCase(rawMode)) {
                                        rawMode = "Focused";
                                    }
                                    if ("kill_aura".equals(module.getId()) && "Rotation".equals(s.getName())) {
                                        rawMode = dev.workutadlc.module.impl.killaura.KillAuraRotationEngine.savedMode(rawMode);
                                    }
                                    if ("ambience".equals(module.getId()) && "Режим".equals(s.getName())) {
                                        if ("Chroma".equalsIgnoreCase(rawMode)) {
                                            rawMode = "Theme";
                                        } else if ("Static".equalsIgnoreCase(rawMode) || "Gradient".equalsIgnoreCase(rawMode)) {
                                            rawMode = "Custom";
                                        }
                                    }
                                    ms.setValueQuiet(rawMode);
                                }
                                case MultiSelectSetting mss -> {
                                    if (val.isJsonArray()) {
                                        List<String> loaded = new ArrayList<>();
                                        for (JsonElement item : val.getAsJsonArray()) {
                                            if (item.isJsonPrimitive()) {
                                                loaded.add(item.getAsString());
                                            }
                                        }
                                        mss.setSelectedValuesQuiet(loaded);
                                    }
                                }
                                case ColorSetting cs -> cs.setValueQuiet(val.getAsInt());
                                case KeybindSetting ks -> {
                                    if (val.isJsonObject()) {
                                        JsonObject kbObj = val.getAsJsonObject();
                                        Bind.InputType type = Bind.InputType.valueOf(kbObj.get("type").getAsString());
                                        int code = kbObj.get("code").getAsInt();
                                        BindMode mode = BindMode.valueOf(kbObj.get("mode").getAsString());
                                        int mods = kbObj.has("modifiers") ? kbObj.get("modifiers").getAsInt() : 0;
                                        ks.setValueQuiet(new Bind(type, code, mode, mods));
                                    }
                                }
                                default -> {
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }
                }
                    if (module == ModuleManager.getInstance().getInterfaceModule()) {
                        module.setBindQuiet(Bind.NONE);
                        module.setEnabledQuiet(true);
                    } else if (mObj.has("enabled")) {
                        boolean persisted = !(module instanceof dev.workutadlc.module.impl.EmotesModule)
                                && mObj.get("enabled").getAsBoolean();
                        if (applyClickGuiKey && module.getBind() != null && module.getBind().mode() == BindMode.HOLD) {
                            persisted = false;
                        }
                        module.setEnabledQuiet(persisted);
                    }
                } catch (Throwable t) {
                    dev.workutadlc.WorkutaDLCClient.LOGGER.warn("Failed to deserialize module {}", module.getId(), t);
                }
            }
        }

        if (root.has("autoSwapWheel") && root.get("autoSwapWheel").isJsonArray()) {
            AutoSwapModule autoSwap = ModuleManager.getInstance().getAutoSwap();
            if (autoSwap != null) {
                List<AutoSwapModule.WheelEntry> loadedEntries = new ArrayList<>();
                for (JsonElement elem : root.getAsJsonArray("autoSwapWheel")) {
                    if (!elem.isJsonObject()) {
                        continue;
                    }
                    JsonObject eo = elem.getAsJsonObject();
                    try {
                        String itemId = eo.has("itemId") ? eo.get("itemId").getAsString() : "";
                        String matchName = eo.has("matchName") ? eo.get("matchName").getAsString() : "";
                        String displayName = eo.has("displayName") ? eo.get("displayName").getAsString() : "";
                        boolean hasCustomName = eo.has("hasCustomName") && eo.get("hasCustomName").getAsBoolean();
                        if (!itemId.isBlank()) {
                            loadedEntries.add(new AutoSwapModule.WheelEntry(itemId, matchName, displayName, hasCustomName));
                        }
                    } catch (Exception ignored) {
                    }
                }
                autoSwap.setEntriesQuiet(loadedEntries);
            }
        }

        if (applyClickGuiKey) {
            var aura = ModuleManager.getInstance().getKillAura();
            if (aura != null) aura.rotationPresets().fromJson(root.get("rotationPresets"));
        }
        if (root.has("customRotation") && root.get("customRotation").isJsonObject()) {
            try {
                CustomRotationProfile.get().fromJson(root.getAsJsonObject("customRotation"));
            } catch (Exception e) {
                dev.workutadlc.WorkutaDLCClient.LOGGER.warn("Failed to deserialize custom rotation section", e);
            }
        }
    }
}
