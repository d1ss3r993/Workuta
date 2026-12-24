package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Render module: multi-select lists for disabling visual clutter (HurtCam, Fire, Fog, Weather,
 * Crystal Particles, CameraClip) and lowering volume of loud PvP / environment sounds
 * (Crystals, Tridents, Pearls, Totems, Shield/Mace, Weather).
 */
public final class NoRenderModule extends Module {
    public static final String OPT_HURT_CAM = "HurtCam";
    public static final String OPT_FIRE = "Fire Overlay";
    public static final String OPT_WATER = "Water Overlay";
    public static final String OPT_TOTEM_POP = "Totem Pop";
    public static final String OPT_BOSS_BAR = "BossBar";
    public static final String OPT_PORTAL = "Portal";
    public static final String OPT_NAUSEA = "Nausea";
    public static final String OPT_BLINDNESS = "Blindness";
    public static final String OPT_VIGNETTE = "Vignette";
    public static final String OPT_SCOREBOARD = "Scoreboard";
    public static final String OPT_NO_FOG = "No Fog";
    public static final String OPT_WEATHER = "Weather";
    public static final String OPT_PUMPKIN = "Pumpkin";
    public static final String OPT_BLOCK_BREAK = "Block Break";
    public static final String OPT_CRYSTAL_PARTICLES = "Crystal Particles";
    public static final String OPT_DYNAMIC_FOV = "Dynamic FOV";
    public static final String OPT_CAMERA_CLIP = "Camera Clip";

    public static final String SND_CRYSTALS = "Crystals";
    public static final String SND_TRIDENT = "Trident";
    public static final String SND_PEARLS = "Pearls";
    public static final String SND_TOTEMS = "Totems";
    public static final String SND_SHIELD_MACE = "Shield / Mace";
    public static final String SND_WEATHER = "Weather / Thunder";

    private final MultiSelectSetting remove = addSetting(new MultiSelectSetting(
            "Remove",
            "Overlays, particles, fog & camera restrictions to remove or bypass",
            List.of(
                    OPT_HURT_CAM, OPT_FIRE, OPT_WATER, OPT_TOTEM_POP, OPT_BOSS_BAR,
                    OPT_PORTAL, OPT_NAUSEA, OPT_BLINDNESS, OPT_VIGNETTE, OPT_SCOREBOARD,
                    OPT_NO_FOG, OPT_WEATHER, OPT_PUMPKIN, OPT_BLOCK_BREAK,
                    OPT_CRYSTAL_PARTICLES, OPT_DYNAMIC_FOV, OPT_CAMERA_CLIP
            ),
            Set.of(
                    OPT_HURT_CAM, OPT_FIRE, OPT_TOTEM_POP, OPT_PORTAL, OPT_NAUSEA,
                    OPT_BLINDNESS, OPT_VIGNETTE, OPT_PUMPKIN, OPT_CRYSTAL_PARTICLES, OPT_CAMERA_CLIP
            )
    ));

    private final NumberSetting cameraDist = addSetting(new NumberSetting(
            "Camera Dist", "Third-person camera distance when Camera Clip is active", 2.0, 8.0, 0.5, 4.0, "m"
    ), () -> remove.isSelected(OPT_CAMERA_CLIP));

    private final MultiSelectSetting quietSounds = addSetting(new MultiSelectSetting(
            "Quiet Sounds",
            "World sound categories to attenuate using Sound Volume",
            List.of(SND_CRYSTALS, SND_TRIDENT, SND_PEARLS, SND_TOTEMS, SND_SHIELD_MACE, SND_WEATHER),
            Set.of(SND_CRYSTALS, SND_TRIDENT, SND_PEARLS)
    ));

    private final NumberSetting soundVolume = addSetting(new NumberSetting(
            "Sound Volume", "Volume multiplier for selected quiet sounds", 0.0, 100.0, 5.0, 25.0, "%"
    ), () -> quietSounds.getSelectedCount() > 0);

    public NoRenderModule() {
        super("no_render", "NoRender", "Hide overlays, Crystal particles, Fog, Weather & lower PvP sound volume",
                Category.RENDER, Bind.NONE, false);
    }

    public MultiSelectSetting getRemoveSetting() { return remove; }
    public MultiSelectSetting getQuietSoundsSetting() { return quietSounds; }

    public boolean hideHurtCam() { return remove.isSelected(OPT_HURT_CAM); }
    public boolean hideFire() { return remove.isSelected(OPT_FIRE); }
    public boolean hideWater() { return remove.isSelected(OPT_WATER); }
    public boolean hideTotemPop() { return remove.isSelected(OPT_TOTEM_POP); }
    public boolean hideBossBar() { return remove.isSelected(OPT_BOSS_BAR); }
    public boolean hidePortal() { return remove.isSelected(OPT_PORTAL); }
    public boolean hideNausea() { return remove.isSelected(OPT_NAUSEA); }
    public boolean hideBlindness() { return remove.isSelected(OPT_BLINDNESS); }
    public boolean hideVignette() { return remove.isSelected(OPT_VIGNETTE); }
    public boolean hideScoreboard() { return remove.isSelected(OPT_SCOREBOARD); }
    public boolean hideFog() { return remove.isSelected(OPT_NO_FOG); }
    public boolean hideWeather() { return remove.isSelected(OPT_WEATHER); }
    public boolean hidePumpkin() { return remove.isSelected(OPT_PUMPKIN); }
    public boolean hideBlockBreak() { return remove.isSelected(OPT_BLOCK_BREAK); }
    public boolean hideCrystalParticles() { return remove.isSelected(OPT_CRYSTAL_PARTICLES); }
    public boolean hideDynamicFov() { return remove.isSelected(OPT_DYNAMIC_FOV); }
    public boolean isCameraClip() { return remove.isSelected(OPT_CAMERA_CLIP); }
    public float getCameraDistance() { return cameraDist.getFloat(); }

    public static boolean matchesQuietSoundCategory(String soundPath, Set<String> activeCategories) {
        if (soundPath == null || soundPath.isEmpty() || activeCategories == null || activeCategories.isEmpty()) {
            return false;
        }
        String p = soundPath.toLowerCase(Locale.ROOT);
        if (activeCategories.contains(SND_CRYSTALS)
                && (p.contains("explode") || p.contains("respawn_anchor.deplete") || p.contains("end_crystal"))) {
            return true;
        }
        if (activeCategories.contains(SND_TRIDENT) && p.contains("trident")) {
            return true;
        }
        if (activeCategories.contains(SND_PEARLS)
                && (p.contains("ender_pearl") || p.contains("player.teleport")
                || p.contains("enderman.teleport") || p.contains("chorus_fruit.teleport"))) {
            return true;
        }
        if (activeCategories.contains(SND_TOTEMS) && p.contains("totem.use")) {
            return true;
        }
        if (activeCategories.contains(SND_SHIELD_MACE)
                && (p.contains("shield.block") || p.contains("shield.break")
                || p.contains("mace.smash") || p.contains("wind_charge") || p.contains("breeze.wind_burst"))) {
            return true;
        }
        return activeCategories.contains(SND_WEATHER)
                && (p.contains("weather.rain") || p.contains("lightning_bolt"));
    }

    public float getSoundVolumeMultiplier(Identifier soundId) {
        if (!isEnabled() || soundId == null || "workutadlc".equals(soundId.getNamespace())) {
            return 1.0f;
        }
        if (quietSounds.getSelectedCount() == 0) {
            return 1.0f;
        }
        if (!matchesQuietSoundCategory(soundId.getPath(), quietSounds.get())) {
            return 1.0f;
        }
        return Mth.clamp(soundVolume.getFloat() / 100.0f, 0.0f, 1.0f);
    }
}
