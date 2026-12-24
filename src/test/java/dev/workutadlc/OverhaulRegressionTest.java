package dev.workutadlc;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.bind.BindMode;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.NoJumpDelayModule;
import dev.workutadlc.module.impl.TrajectoriesModule;
import dev.workutadlc.module.impl.WorldParticlesModule;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.Setting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.theme.M3ThemePreset;
import dev.workutadlc.theme.TonalPalette;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OverhaulRegressionTest {
    @BeforeAll
    static void initModules() {
        ModuleManager.getInstance().init();
    }

    @AfterEach
    void resetSingletons() {
        PanicManager.getInstance().resetForTest();
        FriendManager.getInstance().clear();
        FriendManager.getInstance().setMiddleClickAddQuiet(true);
        EntityCache.getInstance().clear();
    }

    private static Setting<?> findSetting(Module m, String name) {
        for (Setting<?> s : m.getSettings()) {
            if (name.equals(s.getName())) {
                return s;
            }
        }
        return null;
    }

    @Test
    void mergedWorldParticlesIncludesFirefliesAndRemovedDeadModules() {
        ModuleManager mm = ModuleManager.getInstance();
        assertNull(mm.getById("fireflies"));
        assertNull(mm.getById("predictions"));
        assertNull(mm.getById("skeleton_esp"));
        assertNull(mm.getById("motion_lines"));
        assertNull(mm.getById("up_wind"));

        WorldParticlesModule wp = mm.getWorldParticles();
        assertNotNull(wp);
        Setting<?> styleSetting = findSetting(wp, "Style");
        assertInstanceOf(ModeSetting.class, styleSetting);
        ModeSetting mode = (ModeSetting) styleSetting;
        assertTrue(mode.getModes().contains("Fireflies"));
        String prev = mode.get();
        try {
            mode.setValue("Fireflies");
            assertEquals("Fireflies", mode.get());
        } finally {
            mode.setValueQuiet(prev);
        }
    }

    @Test
    void mergedTrajectoriesPhysicsAndIncomingSettingsWorkCleanly() {
        TrajectoriesModule traj = ModuleManager.getInstance().getTrajectories();
        assertNotNull(traj);
        assertInstanceOf(BooleanSetting.class, findSetting(traj, "Incoming"));
        assertInstanceOf(MultiSelectSetting.class, findSetting(traj, "Projectiles"));
        assertInstanceOf(BooleanSetting.class, findSetting(traj, "Show Timer"));

        // Potion throws apply a -20 degree pitch offset (upward arc when aiming horizontally)
        TrajectoriesModule.ProjectileSpec potionSpec =
                new TrajectoriesModule.ProjectileSpec(0.5f, 0.05, 0.99, true, -20.0f);
        Vec3 vGround = TrajectoriesModule.computeInitialThrowVelocity(0.0f, 0.0f, potionSpec, new Vec3(0.2, 0.3, 0.0), true);
        Vec3 vAir = TrajectoriesModule.computeInitialThrowVelocity(0.0f, 0.0f, potionSpec, new Vec3(0.2, 0.3, 0.0), false);
        assertEquals(0.2, vGround.x, 1e-4);
        assertEquals(Math.sin(Math.toRadians(20.0)) * 0.5, vGround.y, 1e-4);
        assertEquals(vGround.y + 0.3, vAir.y, 1e-4);
    }

    @Test
    void noJumpDelayHasZeroSettingsAndZeroDelay() {
        NoJumpDelayModule njd = ModuleManager.getInstance().getNoJumpDelay();
        assertNotNull(njd);
        assertEquals(0, njd.getSettings().size());
        assertEquals(0, njd.getTargetDelay());
    }

    @Test
    void tonalPaletteClampsOutOfGamutSafelyAndThemeSwitchResetsBlurVariant() {
        int outOfGamut = TonalPalette.fromHueAndChroma(145.0f, 0.45f).tone(75);
        assertEquals(255, ColorUtil.alpha(outOfGamut));
        assertTrue(ColorUtil.green(outOfGamut) > ColorUtil.red(outOfGamut));
        assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(
                TonalPalette.extractHueDegrees(outOfGamut) - 145.0f)) < 5.0f);

        M3ThemeManager tm = M3ThemeManager.getInstance();
        M3ThemePreset origPreset = tm.getPreset();
        TonalPalette.SchemeVariant origVariant = tm.getSchemeVariant();
        try {
            tm.setPreset(M3ThemePreset.FROST_BLUR);
            assertEquals(TonalPalette.SchemeVariant.BLUR, tm.getSchemeVariant());
            tm.setPreset(M3ThemePreset.VIOLET_EXPRESSIVE);
            assertEquals(TonalPalette.SchemeVariant.EXPRESSIVE, tm.getSchemeVariant());
        } finally {
            tm.applyFullImmediate(origPreset, origVariant, tm.isDarkMode(), tm.getDpiScaleMode(),
                    tm.getManualDpiScale(), tm.isCustomThemeActive(), tm.getCustomHueDeg(),
                    tm.getCustomChroma(), tm.getCustomTertiaryShiftDeg(), tm.getCustomSurfaceTint());
        }
    }

    @Test
    void pulseConfigSurvivesCorruptSectionAndDoesNotPersistHoldEnabled(@TempDir Path dir) {
        ModuleManager mm = ModuleManager.getInstance();
        NoJumpDelayModule mod = mm.getNoJumpDelay();
        Bind prevBind = mod.getBind();
        boolean prevEnabled = mod.isRawEnabled();
        try {
            mod.setBindQuiet(new Bind(Bind.InputType.KEY, 75, BindMode.HOLD));
            mod.setEnabledQuiet(true);

            JsonObject saved = PulseConfig.getInstance().serialize(false);
            Path cfgFile = dir.resolve("test-config.json");
            PulseConfig.getInstance().save(cfgFile);
            assertTrue(cfgFile.toFile().isFile());

            // Verify client disk load resets HOLD modules to disabled
            mod.setEnabledQuiet(true);
            PulseConfig.getInstance().load(cfgFile);
            assertFalse(mod.isRawEnabled(), "BindMode.HOLD module must not persist as enabled on disk load");

            // Corrupt the theme section while keeping friends & modules intact
            JsonObject loadedRoot = saved.deepCopy();
            loadedRoot.addProperty("theme", "corrupted-scalar");
            JsonArray friends = new JsonArray();
            friends.add("TestFriend");
            loadedRoot.add("friends", friends);

            mod.setEnabledQuiet(true);
            PulseConfig.getInstance().deserialize(loadedRoot, true);

            assertFalse(mod.isRawEnabled(), "BindMode.HOLD module must not persist as enabled");
            assertEquals(List.of("TestFriend"), FriendManager.getInstance().getFriends());
        } finally {
            mod.setBindQuiet(prevBind);
            mod.setEnabledQuiet(prevEnabled);
        }
    }

    @Test
    void friendPanicGuardAndEntityCacheLifecycle() {
        // FriendManager middle-click must refuse when panicked
        PanicManager.getInstance().activatePanic();
        assertFalse(FriendManager.getInstance().handleMiddleClick());
        PanicManager.getInstance().resetForTest();

        EntityCache cache = EntityCache.getInstance();
        assertFalse(cache.isValidFor(null));
        cache.clear();
        assertTrue(cache.getPlayers().isEmpty());
        assertTrue(cache.getLiving().isEmpty());
        assertTrue(cache.getItems().isEmpty());
        assertTrue(cache.getEndCrystals().isEmpty());
    }
}
