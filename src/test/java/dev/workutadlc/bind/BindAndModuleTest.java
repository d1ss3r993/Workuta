package dev.workutadlc.bind;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.config.ConfigManager;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.gui.HudDragManager;
import dev.workutadlc.media.MediaPlayerService;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.AimAssistModule;
import dev.workutadlc.module.impl.AirStuckModule;
import dev.workutadlc.module.impl.AmbienceModule;
import dev.workutadlc.module.impl.ArrowsModule;
import dev.workutadlc.module.impl.AutoRespawnModule;
import dev.workutadlc.module.impl.AutoSwapModule;
import dev.workutadlc.module.impl.AutoToolModule;
import dev.workutadlc.module.impl.AutoTotemModule;
import dev.workutadlc.module.impl.ChatHelperModule;
import dev.workutadlc.module.impl.ClientSoundModule;
import dev.workutadlc.module.impl.DiscordRpcModule;
import dev.workutadlc.module.impl.FakePlayerModule;
import dev.workutadlc.module.impl.FuntimeHelperModule;
import dev.workutadlc.module.impl.GuiMoveModule;
import dev.workutadlc.module.impl.InterfaceModule;
import dev.workutadlc.module.impl.ItemScrollerModule;
import dev.workutadlc.module.impl.KillEffectModule;
import dev.workutadlc.module.impl.MaceHelperModule;
import dev.workutadlc.module.impl.MiddleClickFunctionModule;
import dev.workutadlc.module.impl.NameTagsModule;
import dev.workutadlc.module.impl.NoFriendDamageModule;
import dev.workutadlc.module.impl.NoPushModule;
import dev.workutadlc.module.impl.ParticlesModule;
import dev.workutadlc.module.impl.TapModule;
import dev.workutadlc.module.impl.TrajectoriesModule;
import dev.workutadlc.module.impl.TriggerBotModule;
import dev.workutadlc.module.impl.ViewModelModule;
import dev.workutadlc.module.setting.KeybindSetting;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.theme.M3ThemePreset;
import dev.workutadlc.theme.TonalPalette;
import dev.workutadlc.util.HealthResolver;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import net.minecraft.world.inventory.ContainerInput;

import static org.junit.jupiter.api.Assertions.*;

class BindAndModuleTest {
    @BeforeAll
    static void setupModules() {
        ModuleManager.getInstance().init();
    }

    @Test
    void everyCategoryHasModulesAndAllRequestedModulesExist() {
        for (Category category : Category.values()) {
            List<Module> list = ModuleManager.getInstance().getModules(category);
            assertFalse(list.isEmpty(), "Expected at least 1 module in category " + category);
        }
        ModuleManager mm = ModuleManager.getInstance();
        assertEquals(102, mm.getModules().size());
        assertEquals(33, mm.getModules(Category.RENDER).size());
        assertNotNull(mm.getScaffold());
        assertNotNull(mm.getAimAssist());
        assertNotNull(mm.getTriggerBot());
        assertNotNull(mm.getMaceHelper());
        assertNull(mm.getById("shield_breaker"));
        assertNotNull(mm.getAutoTotem());
        assertNotNull(mm.getCrystalAura());
        assertNull(mm.getById("rocket_mace"));
        assertNotNull(mm.getKillAura());
        assertNotNull(mm.getElytraTarget());
        assertNotNull(mm.getAutoMace());
        assertNull(mm.getById("totem_mace"));
        assertNull(mm.getById("elytra_recast"));
        assertNotNull(mm.getTap());
        assertNotNull(mm.getNoFriendDamage());
        assertNull(mm.getById("neuro_aura"));
        assertNull(mm.getById("hitbox"));
        assertNotNull(mm.getAutoSprint());
        assertNotNull(mm.getNoJumpDelay());
        assertTrue(mm.getNoJumpDelay().getSettings().isEmpty(), "NoJumpDelay should have no slider setting");
        assertEquals(0, mm.getNoJumpDelay().getTargetDelay());
        assertNotNull(mm.getGuiMove());
        assertNotNull(mm.getNoPush());
        assertNotNull(mm.getAirStuck());
        assertNotNull(mm.getElytraBooster());
        assertNotNull(mm.getTargetPearl());
        assertNotNull(mm.getNoWeb());
        assertNotNull(mm.getPulseEmu());
        assertNull(mm.getById("up_wind"));
        assertNotNull(mm.getInterfaceModule());
        assertNotNull(mm.getFullbright());
        assertNotNull(mm.getNameTags());
        assertNotNull(mm.getEntityEsp());
        assertNotNull(mm.getArrows());
        assertNotNull(mm.getTargetEsp());
        assertNull(mm.getById("target_circle"));
        assertNotNull(mm.getJumpCircles());
        assertNotNull(mm.getTrails());
        assertNotNull(mm.getChinaHat());
        assertNotNull(mm.getTrajectories());
        assertNull(mm.getById("predictions"));
        assertNotNull(mm.getParticles());
        assertNotNull(mm.getWorldParticles());
        assertNotNull(mm.getCrosshair());
        assertNotNull(mm.getNoRender());
        assertNotNull(mm.getViewModel());
        assertNull(mm.getById("world_time"));
        assertNotNull(mm.getHitBubbles());
        assertNotNull(mm.getDamageNumbers());
        assertNotNull(mm.getItemEsp());
        assertNotNull(mm.getStorageEsp());
        assertNotNull(mm.getBlockOverlay());
        assertNotNull(mm.getTracers());
        assertNull(mm.getById("custom_fog"));
        assertNotNull(mm.getFreecam());
        assertNotNull(mm.getFreeLook());
        assertNotNull(mm.getKillEffect());
        assertNotNull(mm.getAmbience());
        assertNotNull(mm.getWings());
        assertNull(mm.getById("halo"));
        assertNull(mm.getById("breadcrumbs"));
        assertNull(mm.getById("fireflies"));
        assertNotNull(mm.getHitMarker());
        assertNull(mm.getById("damage_vignette"));
        assertNull(mm.getById("radar"));
        assertNull(mm.getById("motion_lines"));
        assertNotNull(mm.getSwingOrbit());
        assertNull(mm.getById("skeleton_esp"));
        assertNotNull(mm.getAspectRatio());
        assertNotNull(mm.getEmotes());
        assertNotNull(mm.getSoundEsp());
        assertNotNull(mm.getTntTimer());
        assertNotNull(mm.getZoom());
        assertNotNull(mm.getFuntimeHelper());
        assertNotNull(mm.getAutoSwap());
        assertNotNull(mm.getChestStealer());
        assertNotNull(mm.getItemScroller());
        assertNotNull(mm.getAutoTool());
        assertNull(mm.getById("middle_click_pearl"));
        assertNotNull(mm.getMiddleClickFunction());
        assertNotNull(mm.getClientSound());
        assertNotNull(mm.getFakePlayer());
        assertNotNull(mm.getDiscordRpc());
        assertNotNull(mm.getChatHelper());
        assertNotNull(mm.getPanic());
        assertNotNull(mm.getAutoRespawn());
        assertNull(mm.getById("fps_benchmark"));
        assertNull(mm.getById("no_demo"));
        assertNotNull(mm.getScreenshotProtector());

        boolean hasWindCharge = mm.getFuntimeHelper().getSettings().stream()
                .anyMatch(s -> s instanceof KeybindSetting && s.getName().equals("Порыв ветра"));
        assertTrue(hasWindCharge, "FuntimeHelper must include Порыв ветра bind setting");

        boolean hasHudScale = mm.getInterfaceModule().getSettings().stream()
                .anyMatch(s -> s.getName().equals("HUD Scale"));
        assertTrue(hasHudScale, "Interface must include HUD Scale setting");
    }

    @Test
    void bindFormatsKeysAndMouseButtonsCleanly() {
        Bind keyBind = Bind.ofKey(InputConstants.KEY_R, BindMode.TOGGLE);
        assertTrue(keyBind.isBound());
        assertEquals("R", keyBind.getKeyDisplayName());
        assertEquals("0", Bind.ofKey(InputConstants.KEY_0, BindMode.TOGGLE).getKeyDisplayName());
        assertEquals("1", Bind.ofKey(InputConstants.KEY_1, BindMode.TOGGLE).getKeyDisplayName());
        assertEquals("9", Bind.ofKey(InputConstants.KEY_9, BindMode.TOGGLE).getKeyDisplayName());
        assertEquals("NUM0", Bind.ofKey(InputConstants.KEY_NUMPAD0, BindMode.TOGGLE).getKeyDisplayName());

        assertEquals("MB4", Bind.ofMouse(InputConstants.MOUSE_BUTTON_4, BindMode.TOGGLE).getKeyDisplayName());
        Bind mouseBind = Bind.ofMouse(InputConstants.MOUSE_BUTTON_5, BindMode.HOLD);
        assertEquals("MB5", mouseBind.getKeyDisplayName());
        assertEquals("MB5 • H", mouseBind.getCompactLabel());
        assertEquals("NONE", Bind.NONE.getKeyDisplayName());
    }

    @Test
    void toggleHoldCustomThemesAndHudPositionsRoundTripConfig() {
        Module fullbright = ModuleManager.getInstance().getFullbright();
        fullbright.setEnabledQuiet(false);
        fullbright.setBindQuiet(Bind.ofKey(InputConstants.KEY_G, BindMode.TOGGLE));

        BindManager.getInstance().onKeyEvent(InputConstants.KEY_G, InputConstants.PRESS);
        assertTrue(fullbright.isEnabled());
        BindManager.getInstance().onKeyEvent(InputConstants.KEY_G, InputConstants.RELEASE);
        assertTrue(fullbright.isEnabled());
        BindManager.getInstance().onKeyEvent(InputConstants.KEY_G, InputConstants.PRESS);
        assertFalse(fullbright.isEnabled());

        fullbright.setBindQuiet(Bind.ofMouse(InputConstants.MOUSE_BUTTON_4, BindMode.HOLD));
        BindManager.getInstance().onMouseButton(InputConstants.MOUSE_BUTTON_4, InputConstants.PRESS);
        assertTrue(fullbright.isEnabled());
        BindManager.getInstance().onMouseButton(InputConstants.MOUSE_BUTTON_4, InputConstants.RELEASE);
        assertFalse(fullbright.isEnabled());

        M3ThemeManager tm = M3ThemeManager.getInstance();
        tm.applyFullImmediate(
                M3ThemePreset.COBALT_PIXEL,
                TonalPalette.SchemeVariant.AMOLED,
                true,
                M3ThemeManager.DpiScaleMode.MANUAL,
                1.50f,
                true,
                215.0f,
                0.90f,
                -45.0f,
                0.65f
        );
        tm.setSavedCustomThemes(List.of(
                new M3ThemeManager.CustomThemeSlot("Cyber", 215.0f, 0.90f, -45.0f, 0.65f, TonalPalette.SchemeVariant.AMOLED)
        ));
        HudDragManager.getInstance().setPositionFromPixels("target_hud", 160.0f, 120.0f, 100.0f, 40.0f, 500.0f, 300.0f);
        FriendManager fm = FriendManager.getInstance();
        fm.setFriends(List.of("Alice", "Bob"));
        fm.setMiddleClickAddQuiet(false);
        fullbright.setEnabledQuiet(true);

        KeybindSetting trapkaBind = (KeybindSetting) ModuleManager.getInstance().getFuntimeHelper().getSettings().stream()
                .filter(s -> s instanceof KeybindSetting && s.getName().equals("Трапка"))
                .findFirst()
                .orElseThrow();
        trapkaBind.setValue(Bind.ofKey(InputConstants.KEY_V, BindMode.TOGGLE));

        JsonObject snapshot = PulseConfig.getInstance().serialize(false);

        tm.applyImmediate(M3ThemePreset.VIOLET_EXPRESSIVE, true, M3ThemeManager.DpiScaleMode.AUTO, 1.00f);
        tm.setSavedCustomThemes(List.of());
        HudDragManager.getInstance().resetAll();
        fm.setFriends(List.of());
        fm.setMiddleClickAddQuiet(true);
        fullbright.setEnabledQuiet(false);
        fullbright.setBindQuiet(Bind.NONE);
        trapkaBind.setValue(Bind.NONE);

        PulseConfig.getInstance().deserialize(snapshot, false);

        assertEquals(M3ThemePreset.COBALT_PIXEL, tm.getPreset());
        assertEquals(TonalPalette.SchemeVariant.AMOLED, tm.getSchemeVariant());
        assertTrue(tm.isCustomThemeActive());
        assertEquals(215.0f, tm.getCustomHueDeg(), 0.01f);
        assertEquals(0.90f, tm.getCustomChroma(), 0.01f);
        assertEquals(-45.0f, tm.getCustomTertiaryShiftDeg(), 0.01f);
        assertEquals(0.65f, tm.getCustomSurfaceTint(), 0.01f);
        assertEquals(1, tm.getSavedCustomThemes().size());
        assertEquals("Cyber", tm.getSavedCustomThemes().getFirst().name());
        assertEquals(160.0f, HudDragManager.getInstance().resolveX("target_hud", 100.0f, 500.0f), 1.0f);
        assertEquals(120.0f, HudDragManager.getInstance().resolveY("target_hud", 40.0f, 300.0f), 1.0f);

        assertTrue(fullbright.isEnabled());
        assertEquals(Bind.InputType.MOUSE, fullbright.getBind().type());
        assertEquals(InputConstants.MOUSE_BUTTON_4, fullbright.getBind().code());
        assertEquals(BindMode.HOLD, fullbright.getBind().mode());
        assertEquals(InputConstants.KEY_V, trapkaBind.get().code());
        assertEquals(List.of("Alice", "Bob"), fm.getFriends());
        assertFalse(fm.isMiddleClickAdd());
        fm.setFriends(List.of());
        fm.setMiddleClickAddQuiet(true);
    }

    @Test
    void aimGcdTriggerCritsAndRadialSectorSelectionWorkCorrectly() {
        float q = AimAssistModule.quantizeGcd(1.2345f, 0.5);
        double f = 0.5 * 0.6 + 0.2;
        double gcd = f * f * f * 1.2;
        assertEquals(0.0, Math.abs(q / gcd - Math.round(q / gcd)), 1e-4);
        assertEquals(0.0f, AimAssistModule.quantizeGcd(0.0f, 0.5));

        assertTrue(TriggerBotModule.shouldAttackForCrits("Off", true, 0.0f, false, false));
        assertFalse(TriggerBotModule.shouldAttackForCrits("Normal", true, 0.0f, false, false));
        assertTrue(TriggerBotModule.shouldAttackForCrits("Normal", false, 0.2f, false, false));
        assertTrue(TriggerBotModule.shouldAttackForCrits("Smart", true, 0.0f, false, false));
        assertFalse(TriggerBotModule.shouldAttackForCrits("Smart", true, 0.0f, true, false));
        assertFalse(TriggerBotModule.shouldAttackForCrits("Smart", false, 0.0f, true, false));
        assertTrue(TriggerBotModule.shouldAttackForCrits("Smart", false, 0.15f, true, false));

        assertTrue(TriggerBotModule.isAttackCooldownReady(true, true, 0.0f, 0.96f));
        assertFalse(TriggerBotModule.isAttackCooldownReady(true, false, 0.0f, 0.96f));
        assertFalse(TriggerBotModule.isAttackCooldownReady(false, true, 0.5f, 0.96f));
        assertTrue(TriggerBotModule.isAttackCooldownReady(false, true, 0.98f, 0.96f));

        assertEquals(3.0, TriggerBotModule.MAX_REACH, 1e-6);
        assertTrue(TriggerBotModule.isWithinReach(2.95, 2.90));
        assertTrue(TriggerBotModule.isWithinReach(3.0, 3.0));
        assertFalse(TriggerBotModule.isWithinReach(3.05, 3.0));
        assertFalse(TriggerBotModule.isWithinReach(6.0, 5.7));
        Vec3 eye = new Vec3(0.0, 1.62, 0.0);
        assertEquals(3.0, TriggerBotModule.distanceToBox(eye, new AABB(-0.3, 0.0, 3.0, 0.3, 1.8, 3.6)), 1e-6);
        assertEquals(6.0, TriggerBotModule.distanceToBox(eye, new AABB(-0.3, 0.0, 6.0, 0.3, 1.8, 6.6)), 1e-6);
        assertTrue(ModuleManager.getInstance().getAimAssist().getSettings().stream()
                .anyMatch(s -> s.getName().equals("Distance")));

        assertEquals(-1, AutoSwapModule.selectSector(4.0f, 5.0f, 12.0f));
        assertEquals(0, AutoSwapModule.selectSector(0.0f, -35.0f, 12.0f));
        assertEquals(1, AutoSwapModule.selectSector(35.0f, 20.0f, 12.0f));
        assertEquals(2, AutoSwapModule.selectSector(-35.0f, 20.0f, 12.0f));

        // Dynamic N-sector AutoSwap wheel, ClickGUI dropdown removal, custom item matching & config persistence
        AutoSwapModule autoSwap = ModuleManager.getInstance().getAutoSwap();
        List<String> swapSettings = autoSwap.getSettings().stream().map(s -> s.getName()).toList();
        assertEquals(List.of("Wheel Bind", "Wheel Radius", "Work In GUI"), swapSettings);
        assertEquals(-1, AutoSwapModule.selectSector(0.0f, -40.0f, 12.0f, 0));
        assertEquals(0, AutoSwapModule.selectSector(10.0f, 40.0f, 12.0f, 1));
        assertEquals(0, AutoSwapModule.selectSector(0.0f, -40.0f, 12.0f, 4));
        assertEquals(1, AutoSwapModule.selectSector(40.0f, 0.0f, 12.0f, 4));
        assertEquals(2, AutoSwapModule.selectSector(0.0f, 40.0f, 12.0f, 4));
        assertEquals(3, AutoSwapModule.selectSector(-40.0f, 0.0f, 12.0f, 4));
        assertEquals(3, AutoSwapModule.selectSector(0.0f, 40.0f, 12.0f, 6));

        AutoSwapModule.WheelEntry krush = new AutoSwapModule.WheelEntry(
                "minecraft:totem_of_undying",
                AutoSwapModule.normalizeName("§cТалисман Крушителя"),
                AutoSwapModule.cleanDisplayLabel("§cТалисман Крушителя"),
                true
        );
        AutoSwapModule.WheelEntry sphere = new AutoSwapModule.WheelEntry(
                "minecraft:player_head",
                AutoSwapModule.normalizeName("[★] Сфера Андромеды"),
                AutoSwapModule.cleanDisplayLabel("[★] Сфера Андромеды"),
                true
        );
        assertEquals("Сфера Андромеды", sphere.displayName());
        assertTrue(AutoSwapModule.matches(krush, "minecraft:totem_of_undying", "§cТалисман Крушителя", true));
        assertFalse(AutoSwapModule.matches(krush, "minecraft:totem_of_undying", "Талисман Вихря", true));
        assertFalse(AutoSwapModule.matches(krush, "minecraft:totem_of_undying", "Totem of Undying", false));
        assertTrue(AutoSwapModule.matches(sphere, "minecraft:player_head", "[★] Сфера Андромеды", true));
        assertFalse(AutoSwapModule.matches(sphere, "minecraft:player_head", "[★] Сфера Химеры", true));

        autoSwap.setEntriesQuiet(List.of());
        assertTrue(autoSwap.addEntry(krush));
        assertFalse(autoSwap.addEntry(krush)); // duplicate rejected
        assertTrue(autoSwap.addEntry(sphere));
        for (int i = 0; i < 6; i++) {
            assertTrue(autoSwap.addEntry(new AutoSwapModule.WheelEntry("minecraft:stone_" + i, "", "Item " + i, false)));
        }
        assertFalse(autoSwap.addEntry(new AutoSwapModule.WheelEntry("minecraft:extra", "", "Extra", false))); // max 8 cap

        JsonObject swapSnap = PulseConfig.getInstance().serialize(false);
        assertTrue(autoSwap.removeEntry(0));
        autoSwap.setEntriesQuiet(List.of());
        assertTrue(autoSwap.getEntries().isEmpty());
        PulseConfig.getInstance().deserialize(swapSnap, false);
        assertEquals(8, autoSwap.getEntries().size());
        assertEquals(krush, autoSwap.getEntries().getFirst());
        autoSwap.setEntriesQuiet(List.of());

        // GuiMove Stop -> Swap -> Resume gate + multi-AC timings
        GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
        List<String> gmSettings = guiMove.getSettings().stream().map(s -> s.getName()).toList();
        assertEquals(List.of("Mode", "Allow Sneak", "Stop On Click", "Stop Ticks"), gmSettings);
        assertEquals(List.of("Universal", "Funtime", "Grim", "Matrix", "SpookyTime"), guiMove.getModeSetting().getModes());

        var uniTiming = GuiMoveModule.resolveModeTiming("Universal", true, 0);
        assertFalse(uniTiming.pauseBeforeClick());
        assertTrue(uniTiming.allowSprintInGui());
        var ftTiming = GuiMoveModule.resolveModeTiming("Funtime", false, 0);
        assertTrue(ftTiming.pauseBeforeClick());
        assertEquals(2, ftTiming.stopTicks());
        assertEquals(1, ftTiming.clickIntervalTicks());
        assertFalse(ftTiming.allowSprintInGui());
        assertTrue(ftTiming.sendStopSprintPacket());
        var grimTiming = GuiMoveModule.resolveModeTiming("Grim", false, 0);
        assertTrue(grimTiming.cancelCloseWhileQueued());
        assertTrue(grimTiming.allowSprintInGui());
        var matrixTiming = GuiMoveModule.resolveModeTiming("Matrix", false, 0);
        assertEquals(1, matrixTiming.stopTicks());
        assertFalse(matrixTiming.allowSprintInGui());
        var spookyTiming = GuiMoveModule.resolveModeTiming("SpookyTime", false, 0);
        assertEquals(2, spookyTiming.clickIntervalTicks());
        assertFalse(spookyTiming.allowSprintInGui());
        assertTrue(GuiMoveModule.shouldPauseForClick(true, true, false, true, false));
        assertFalse(GuiMoveModule.shouldPauseForClick(true, true, false, false, false));
        assertFalse(GuiMoveModule.shouldPauseForClick(true, true, true, true, true));
        assertFalse(GuiMoveModule.shouldPauseForClick(true, false, false, true, false));
        assertFalse(GuiMoveModule.shouldPauseForClick(false, true, false, true, false));
        assertTrue(GuiMoveModule.shouldPauseForClick(true, true, false, false, true));

        Deque<GuiMoveModule.PendingClick> queue = new ArrayDeque<>();
        queue.addLast(new GuiMoveModule.PendingClick(0, 12, 40, ContainerInput.SWAP, null));
        assertTrue(GuiMoveModule.isDuplicateSwap(queue, 0, 12, 40, ContainerInput.SWAP));
        assertFalse(GuiMoveModule.isDuplicateSwap(queue, 0, 13, 40, ContainerInput.SWAP));
        assertFalse(GuiMoveModule.isDuplicateSwap(queue, 0, 12, 40, ContainerInput.QUICK_MOVE));
    }

    @Test
    void maceFallTimeAutoTotemPriorityAndCrystalDamageWorkCorrectly() {
        double shortFall = MaceHelperModule.predictFallTimeSeconds(70.0, 0.0, 64.0);
        double longFall = MaceHelperModule.predictFallTimeSeconds(140.0, 0.0, 64.0);
        assertTrue(shortFall < 2.0, "Short fall should be < 2.0s, was " + shortFall);
        assertTrue(longFall >= 2.0, "Long fall should be >= 2.0s, was " + longFall);

        assertEquals(3.0, MaceHelperModule.MIN_MACE_HEIGHT, 1e-6);
        assertEquals(3.5, MaceHelperModule.heightAboveTarget(67.5, 64.0), 1e-6);
        assertEquals(0.0, MaceHelperModule.heightAboveTarget(50.0, 64.0), 1e-6);
        assertFalse(MaceHelperModule.hasRequiredMaceHeight(true, false, false, 6.0, 6.0));
        assertFalse(MaceHelperModule.hasRequiredMaceHeight(false, true, false, 6.0, 6.0));
        assertFalse(MaceHelperModule.hasRequiredMaceHeight(false, false, true, 6.0, 6.0));
        assertFalse(MaceHelperModule.hasRequiredMaceHeight(false, false, false, 2.5, 2.9));
        assertFalse(MaceHelperModule.hasRequiredMaceHeight(false, false, false, 15.0, 0.0));
        assertTrue(MaceHelperModule.hasRequiredMaceHeight(false, false, false, 0.2, 3.0));
        assertTrue(MaceHelperModule.hasRequiredMaceHeight(false, false, false, 4.5, 1.0));

        assertTrue(MaceHelperModule.shouldSwapBeforeAttack(true, true, false, false, false, true));
        assertTrue(MaceHelperModule.shouldSwapBeforeAttack(true, true, false, true, false, true));
        assertFalse(MaceHelperModule.shouldSwapBeforeAttack(true, true, false, false, false, false));
        assertFalse(MaceHelperModule.shouldSwapBeforeAttack(true, true, false, true, true, true));
        assertFalse(MaceHelperModule.shouldSwapBeforeAttack(true, true, true, false, false, true));
        assertFalse(MaceHelperModule.shouldSwapBeforeAttack(true, false, false, false, false, true));
        assertFalse(ModuleManager.getInstance().getMaceHelper().getSettings().stream()
                .anyMatch(s -> s.getName().equals("Перка в игрока")));
        assertEquals(60, MaceHelperModule.FUNTIME_DELAY_MS);
        assertEquals(0.06, MaceHelperModule.FUNTIME_DELAY_SECONDS, 1e-6);
        assertFalse(ModuleManager.getInstance().getMaceHelper().getSettings().stream()
                .anyMatch(s -> s.getName().equals("Funtime Delay")));

        assertEquals(2, AutoTotemModule.selectBestTotemSlot(
                List.of(true, false, true),
                List.of(true, false, false),
                true
        ));
        assertEquals(0, AutoTotemModule.selectBestTotemSlot(
                List.of(true, false, false),
                List.of(true, false, false),
                true
        ));

        // MaceHelper full airtime loop from takeoff (including upward climb before apex)
        double apexY = MaceHelperModule.predictApexY(64.0, 0.8);
        assertTrue(apexY > 67.0 && apexY < 68.0, "Jump/wind climb apex at vy=0.8 should be ~67.17, was " + apexY);
        double loopFromTakeoff = MaceHelperModule.computeTotalLoopSeconds(0.05, 64.0, 0.8, 64.0);
        assertTrue(loopFromTakeoff > 0.5, "Total takeoff loop should include climb + fall: " + loopFromTakeoff);

        // MaceHelper Funtime targeting: TargetESP -> Last Attacked -> Crosshair (never random bystanders), and pause while eating/healing
        assertEquals("espEnemy", MaceHelperModule.selectFuntimeTarget("espEnemy", "lastHitEnemy", "crosshairEnemy"));
        assertEquals("lastHitEnemy", MaceHelperModule.selectFuntimeTarget(null, "lastHitEnemy", "crosshairEnemy"));
        assertEquals("crosshairEnemy", MaceHelperModule.selectFuntimeTarget(null, null, "crosshairEnemy"));
        assertNull(MaceHelperModule.selectFuntimeTarget(null, null, null));
        assertTrue(MaceHelperModule.shouldPauseFuntimeSwapForItemUse(true, false));
        assertFalse(MaceHelperModule.shouldPauseFuntimeSwapForItemUse(false, false));
        assertFalse(MaceHelperModule.shouldPauseFuntimeSwapForItemUse(true, true));

        // AutoTotem Triggers MultiSelect & Fall Height slider + removed settings check
        AutoTotemModule autoTotem = ModuleManager.getInstance().getAutoTotem();
        List<String> atNames = autoTotem.getSettings().stream()
                .map(dev.workutadlc.module.setting.Setting::getName)
                .toList();
        assertFalse(atNames.contains("Non-Enchanted First"));
        assertFalse(atNames.contains("Save Talismans"));
        assertFalse(atNames.contains("Include Absorption"));
        assertFalse(atNames.contains("Fall Protection"));
        assertTrue(atNames.contains("Triggers"));
        assertTrue(atNames.contains("Fall Height"));

        var atTriggers = (dev.workutadlc.module.setting.MultiSelectSetting) autoTotem.getSettings().stream()
                .filter(s -> s instanceof dev.workutadlc.module.setting.MultiSelectSetting && s.getName().equals("Triggers"))
                .findFirst().orElseThrow();
        assertEquals(List.of("Mace", "Crystal", "Anchor", "Fall"), atTriggers.getOptions());
        assertTrue(AutoTotemModule.shouldTriggerFall(5.0, 0.0, 5.0));
        assertTrue(AutoTotemModule.shouldTriggerFall(3.2, -0.6, 5.0));
        assertFalse(AutoTotemModule.shouldTriggerFall(1.0, 0.0, 5.0));

        assertTrue(AutoTotemModule.isTotemPopped(true, true, 4, 3));
        assertFalse(AutoTotemModule.isTotemPopped(true, true, 4, 4));
    }

    @Test
    void tapInterfaceDspSoundAndHudGridSnapWorkCorrectly() {
        assertTrue(TapModule.shouldTriggerSTap(true, true));
        assertFalse(TapModule.shouldTriggerSTap(true, false));
        assertTrue(TapModule.shouldTriggerShiftTap(true, false, 0.15, false, false));
        assertFalse(TapModule.shouldTriggerShiftTap(true, true, 0.0, false, false));
        assertFalse(TapModule.shouldTriggerShiftTap(true, false, 0.25, true, false));
        assertFalse(TapModule.shouldTriggerShiftTap(true, false, 0.25, false, true));

        Input wSprint = new Input(true, false, true, false, false, false, true);
        Input sTapped = TapModule.applyTapInput(wSprint, true, false);
        assertFalse(sTapped.forward());
        assertTrue(sTapped.backward());
        assertFalse(sTapped.sprint());
        assertTrue(sTapped.left());
        Input shiftTapped = TapModule.applyTapInput(wSprint, false, true);
        assertTrue(shiftTapped.forward());
        assertTrue(shiftTapped.shift());

        assertTrue(InterfaceModule.isArmorLow(85, 100, 15.0f));
        assertFalse(InterfaceModule.isArmorLow(84, 100, 15.0f));
        assertFalse(InterfaceModule.isArmorLow(0, 0, 15.0f));

        assertTrue(InterfaceModule.shouldWarnEffect(MobEffectCategory.BENEFICIAL, 80, false, 100));
        assertTrue(InterfaceModule.shouldWarnEffect(MobEffectCategory.NEUTRAL, 60, false, 100));
        assertFalse(InterfaceModule.shouldWarnEffect(MobEffectCategory.HARMFUL, 40, false, 100));
        assertFalse(InterfaceModule.shouldWarnEffect(MobEffectCategory.BENEFICIAL, 40, true, 100));
        assertFalse(InterfaceModule.shouldWarnEffect(MobEffectCategory.BENEFICIAL, 200, false, 100));

        assertEquals("∞", InterfaceModule.formatDuration(-1, true));
        assertEquals("1:05", InterfaceModule.formatDuration(65 * 20, false));
        assertEquals("0:09", InterfaceModule.formatDuration(9 * 20, false));
        assertEquals("", InterfaceModule.romanAmplifier(0));
        assertEquals("II", InterfaceModule.romanAmplifier(1));
        assertEquals("IV", InterfaceModule.romanAmplifier(3));

        Deque<Long> clicks = new ArrayDeque<>(List.of(1000L, 1800L, 2100L, 2400L));
        assertEquals(3, InterfaceModule.countRecentClicks(clicks, 2500L));

        // ClientSound OGG packs (ThunderHack + LiquidBounce): all 5 packs x 5 events map to valid registered OGG assets
        JsonObject soundsJson;
        try (InputStream sj = BindAndModuleTest.class.getClassLoader().getResourceAsStream("assets/workutadlc/sounds.json")) {
            assertNotNull(sj, "assets/workutadlc/sounds.json missing from classpath");
            soundsJson = JsonParser.parseReader(new InputStreamReader(sj, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        for (String pack : List.of("ThunderHack", "LiquidSoft", "Pop", "Glass", "ApplePay")) {
            for (ClientSoundModule.SoundEvent ev : ClientSoundModule.SoundEvent.values()) {
                ClientSoundModule.SoundSpec spec = ClientSoundModule.resolveSound(pack, ev);
                assertNotNull(spec);
                assertFalse(spec.soundId().isEmpty(), pack + "/" + ev + " empty soundId");
                assertTrue(spec.pitch() > 0.0f && spec.gain() > 0.0f, pack + "/" + ev + " invalid pitch/gain");
                assertTrue(soundsJson.has(spec.soundId()), "sounds.json missing key " + spec.soundId());
                String resPath = "assets/workutadlc/sounds/" + spec.soundId() + ".ogg";
                try (InputStream oggIn = BindAndModuleTest.class.getClassLoader().getResourceAsStream(resPath)) {
                    assertNotNull(oggIn, "Missing classpath OGG: " + resPath);
                    byte[] bytes = oggIn.readAllBytes();
                    assertTrue(bytes.length > 1000, resPath + " too small: " + bytes.length);
                    assertEquals('O', (char) bytes[0], resPath + " missing OggS header");
                    assertEquals('g', (char) bytes[1], resPath + " missing OggS header");
                    assertEquals('g', (char) bytes[2], resPath + " missing OggS header");
                    assertEquals('S', (char) bytes[3], resPath + " missing OggS header");
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        }

        // HudDragManager grid snapping + screen center magnet + sibling magnet
        HudDragManager.SnapResult gridSnap = HudDragManager.snapPosition(
                "watermark", 37.0f, 62.0f, 80.0f, 20.0f, 640.0f, 360.0f, List.of(), true, 8.0f
        );
        assertEquals(40.0f, gridSnap.x(), 0.01f);
        assertEquals(64.0f, gridSnap.y(), 0.01f);

        HudDragManager.SnapResult centerSnap = HudDragManager.snapPosition(
                "armor_hud", 272.0f, 200.0f, 100.0f, 30.0f, 640.0f, 360.0f, List.of(), true, 8.0f
        );
        assertEquals(270.0f, centerSnap.x(), 0.01f);
        assertEquals(320.0f, centerSnap.guideX(), 0.01f);

        HudDragManager.Bounds sibling = new HudDragManager.Bounds("potion_hud", "Potion HUD", 20.0f, 50.0f, 90.0f, 60.0f);
        HudDragManager.SnapResult sibEdgeSnap = HudDragManager.snapPosition(
                "keybinds_hud", 21.5f, 118.0f, 80.0f, 40.0f, 640.0f, 360.0f, List.of(sibling), false, 8.0f
        );
        assertEquals(20.0f, sibEdgeSnap.x(), 0.01f);
        assertEquals(116.0f, sibEdgeSnap.y(), 0.01f);

        HudDragManager.SnapResult sibCenterSnap = HudDragManager.snapPosition(
                "keybinds_hud", 24.0f, 118.0f, 80.0f, 40.0f, 640.0f, 360.0f, List.of(sibling), false, 8.0f
        );
        assertEquals(25.0f, sibCenterSnap.x(), 0.01f);
        assertEquals(65.0f, sibCenterSnap.guideX(), 0.01f);

        // FuntimeHelper two-row pill layout split & Wind Charge delay
        assertEquals(3, FuntimeHelperModule.computeTopRowCount(7));
        assertEquals(4, FuntimeHelperModule.computeTopRowCount(8));
        assertEquals(2, FuntimeHelperModule.computeTopRowCount(5));
        assertEquals(4, FuntimeHelperModule.computeTopRowCount(4));
        assertEquals(0, FuntimeHelperModule.computeWindDelayTicks(0.0));
        assertEquals(1, FuntimeHelperModule.computeWindDelayTicks(0.05));
        assertEquals(2, FuntimeHelperModule.computeWindDelayTicks(0.10));
        assertEquals(4, FuntimeHelperModule.computeWindDelayTicks(0.20));
        assertEquals(0, ModuleManager.getInstance().getFuntimeHelper().getWindChargeDelayTicks());
        assertEquals(89.5f, FuntimeHelperModule.SILENT_DOWN_PITCH, 0.001f);
        assertEquals(87.5f, FuntimeHelperModule.MIN_THROW_PITCH, 0.001f);

        double gcd05 = 0.15; // (0.5 * 0.6 + 0.2)^3 * 1.2
        float p1 = FuntimeHelperModule.stepSilentPitch(0.0f, FuntimeHelperModule.SILENT_DOWN_PITCH, 34.0f, 0.5);
        float p2 = FuntimeHelperModule.stepSilentPitch(p1, FuntimeHelperModule.SILENT_DOWN_PITCH, 34.0f, 0.5);
        float p3 = FuntimeHelperModule.stepSilentPitch(p2, FuntimeHelperModule.SILENT_DOWN_PITCH, 34.0f, 0.5);
        assertTrue(p1 > 30.0f && p1 <= 34.0f, "First pitch step should be <= 34 deg, was " + p1);
        assertEquals(0.0, Math.abs(p1 / gcd05 - Math.round(p1 / gcd05)), 1e-4);
        assertEquals(0.0, Math.abs((p2 - p1) / gcd05 - Math.round((p2 - p1) / gcd05)), 1e-4);
        assertEquals(0.0, Math.abs((p3 - p2) / gcd05 - Math.round((p3 - p2) / gcd05)), 1e-4);
        assertTrue(p3 >= FuntimeHelperModule.MIN_THROW_PITCH && p3 <= 90.0f, "Final throw pitch out of range: " + p3);
    }

    @Test
    void newVisualModuleHelpersWorkCorrectly() {
        assertEquals(0.0f, ArrowsModule.relativeYawRadians(0, 0, 0.0f, 0, 10), 0.02f);
        assertEquals((float) (Math.PI * 0.5), ArrowsModule.relativeYawRadians(0, 0, 0.0f, -10, 0), 0.02f);
        assertEquals((float) (-Math.PI * 0.5), ArrowsModule.relativeYawRadians(0, 0, 0.0f, 10, 0), 0.02f);

        Vec3 stepped = TrajectoriesModule.stepProjectileVelocity(new Vec3(1.0, 0.5, 0.0), 0.99, 0.05);
        assertEquals(0.99, stepped.x, 1e-6);
        assertEquals(0.5 * 0.99 - 0.05, stepped.y, 1e-6);

        // Smooth AimAssist convergence (no overshoot, decelerates near target) & FakePlayer guard
        float v = 0.0f;
        float err = 20.0f;
        for (int i = 0; i < 80; i++) {
            v = AimAssistModule.computeSmoothVelocity(v, err, 140.0f, 0.7f, 0.016f);
            assertTrue(v >= 0.0f && v <= 145.0f);
            err -= v * 0.016f;
            assertTrue(err >= -0.05f, "Smooth AimAssist overshot target: err=" + err);
        }
        assertTrue(err < 2.0f, "AimAssist should smoothly converge near target, err=" + err);
        assertTrue(FakePlayerModule.FAKE_ENTITY_ID < 0);
        assertFalse(FakePlayerModule.isFakePlayer(null));
        assertFalse(FakePlayerModule.isVisualFakePlayer(null));

        // TargetESP presets in UI order
        ModuleManager mm = ModuleManager.getInstance();
        assertEquals(List.of("Argent", "Birds", "Scan", "Cards", "Glass Trails", "Dust"), mm.getTargetEsp().getStyleSetting().getModes());
        dev.workutadlc.gui.PulseLocalization.Language prevLocLang = dev.workutadlc.gui.PulseLocalization.getLanguage();
        try {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.RU);
            assertEquals("Птицы", dev.workutadlc.gui.PulseLocalization.optionLabel("Birds"));
            assertEquals("Кольцо", dev.workutadlc.gui.PulseLocalization.optionLabel("Circle"));
            assertEquals("Квадрат", dev.workutadlc.gui.PulseLocalization.optionLabel("Square"));
            assertEquals("Кристаллы", dev.workutadlc.gui.PulseLocalization.optionLabel("Crystals"));
            assertEquals("Слепота", dev.workutadlc.gui.PulseLocalization.settingLabel("Blindness"));
        } finally {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(prevLocLang);
        }
        assertEquals(10, mm.getParticles().getShapeSetting().getModes().size());
        assertFalse(mm.getNoRender().hideFog());
        assertTrue(mm.getNoRender().hideBlindness());

        // NoPush ("Вода", "Игроки", "Удочки", without "Все остальное") & reworked AirStuck
        NoPushModule noPush = mm.getNoPush();
        List<String> noPushNames = noPush.getSettings().stream().map(s -> s.getName()).toList();
        assertTrue(noPushNames.contains("Вода"));
        assertTrue(noPushNames.contains("Игроки"));
        assertTrue(noPushNames.contains("Удочки"));
        assertFalse(noPushNames.contains("Все остальное"));

        AirStuckModule airStuck = mm.getAirStuck();
        assertEquals(List.of("Freeze", "Strict", "Hover", "ReallyWorld", "RwTest"), airStuck.getModeSetting().getModes());
        assertTrue(AirStuckModule.shouldCancelOutgoing("Freeze", true, true, true, false, false));
        assertFalse(AirStuckModule.shouldCancelOutgoing("Freeze", true, true, true, true, false));
        assertTrue(AirStuckModule.shouldCancelOutgoing("Freeze", false, true, true, true, false));
        assertTrue(AirStuckModule.shouldCancelOutgoing("Freeze", true, true, false, false, true));
        assertFalse(AirStuckModule.shouldCancelOutgoing("Freeze", true, false, false, false, true));
        assertTrue(AirStuckModule.shouldCancelOutgoing("Strict", true, false, true, true, false));
        assertTrue(AirStuckModule.shouldCancelOutgoing("Strict", true, false, false, false, true));
        assertFalse(AirStuckModule.shouldCancelOutgoing("Hover", false, true, true, false, false));
        assertFalse(AirStuckModule.shouldCancelOutgoing("Hover", false, true, false, false, true));

        assertFalse(AirStuckModule.hasExceededDuration(200, 0.0));
        assertFalse(AirStuckModule.hasExceededDuration(39, 2.0));
        assertTrue(AirStuckModule.hasExceededDuration(40, 2.0));

        // FriendManager + chat commands + NoFriendDamage module
        FriendManager fm = FriendManager.getInstance();
        fm.setFriends(List.of());
        assertTrue(fm.add("Steve"));
        assertFalse(fm.add("steve"));
        assertTrue(fm.isFriend("STEVE"));
        assertTrue(fm.handleChatCommand(".friend add Alex"));
        assertTrue(fm.isFriend("alex"));
        assertTrue(fm.handleChatCommand(".f del steve"));
        assertFalse(fm.isFriend("Steve"));
        assertFalse(fm.handleChatCommand("hello world"));
        assertTrue(fm.handleChatCommand(".friend clear"));
        assertEquals(0, fm.size());
        fm.setFriends(List.of());

        NoFriendDamageModule nfd = mm.getNoFriendDamage();
        List<String> nfdSettings = nfd.getSettings().stream().map(s -> s.getName()).toList();
        assertTrue(nfdSettings.contains("Cancel Attacks"));
        assertTrue(nfdSettings.contains("Cancel Swing"));
        assertTrue(nfdSettings.contains("Alert"));

        // ViewModel 14 swing styles & swing duration scaling + Particles Count slider
        ViewModelModule vm = mm.getViewModel();
        assertEquals(14, vm.getSwingStyleSetting().getModes().size());
        assertEquals(12, ViewModelModule.computeSwingDuration(6, 0.5));
        assertEquals(6, ViewModelModule.computeSwingDuration(6, 1.0));
        assertEquals(3, ViewModelModule.computeSwingDuration(6, 2.0));

        ParticlesModule pm = mm.getParticles();
        assertEquals("Count", pm.getCountSetting().getName());
        assertEquals(50.0, pm.getCountSetting().get(), 0.01);
        assertEquals(10.0, pm.getCountSetting().getMin(), 0.01);
        assertEquals(250.0, pm.getCountSetting().getMax(), 0.01);

        // Ambience (screenshot 1 settings + color computation)
        AmbienceModule amb = mm.getAmbience();
        List<String> ambNames = amb.getSettings().stream().map(s -> s.getName()).toList();
        assertTrue(ambNames.containsAll(List.of(
                "Туман", "Время", "Небо", "Цвет мира", "Режим",
                "Первый цвет", "Второй цвет", "Интенсивность", "Мягкость", "Покрытие", "Скорость", "Даунскейл"
        )));
        assertEquals(0xFF112233, AmbienceModule.computeLiveColor("Static", 0xFF112233, 0xFF445566, 1.0, 1000L, 0xFFABCDEF));
        assertEquals(0xFFABCDEF, AmbienceModule.computeLiveColor("Theme", 0xFF112233, 0xFF445566, 1.0, 1000L, 0xFFABCDEF));

        // ChatHelper (screenshot 2 settings + pure parsers & rewriters)
        ChatHelperModule ch = mm.getChatHelper();
        List<String> chNames = ch.getSettings().stream().map(s -> s.getName()).toList();
        assertEquals(List.of("ah me", "pay full", "Телепорт к пати", "Больше истории чата", "GPS координаты"), chNames);
        assertEquals("ah Notch", ChatHelperModule.rewriteCommandPure("ah me", "Notch", 0L, true, true));
        assertEquals("pay Alex 250000", ChatHelperModule.rewriteCommandPure("pay Alex full", "Notch", 250000L, true, true));
        assertEquals("", ChatHelperModule.rewriteCommandPure("pay Alex full", "Notch", -1L, true, true));
        assertEquals(1500000L, ChatHelperModule.parseBalanceFromText("Ваш баланс: 1.5m монет"));
        assertArrayEquals(new int[]{-420, 68, 1250}, ChatHelperModule.parseCoordinatesFromText("Иди на X: -420, Y: 68, Z: 1250"));
        assertArrayEquals(new int[]{120, 70, -340}, ChatHelperModule.parseCoordinatesFromText("корды 120 70 -340"));

        // ItemScroller, KillEffect & DiscordRPC
        ItemScrollerModule is = mm.getItemScroller();
        is.setEnabledQuiet(true);
        assertTrue(is.canQuickMove(5, true, 1000L));
        assertFalse(is.canQuickMove(5, false, 1000L));
        is.recordMove(5, 1000L);
        assertFalse(is.canQuickMove(5, true, 1200L));
        assertTrue(is.canQuickMove(6, true, 1200L));
        is.setEnabledQuiet(false);

        KillEffectModule ke = mm.getKillEffect();
        assertEquals(15, ke.getEffectSetting().getModes().size());

        assertEquals("450485984333660181", DiscordRpcModule.DEFAULT_CLIENT_ID);
        var rpcLogo = new DiscordRpcModule();
        assertEquals("workutadlc_logo", rpcLogo.getLogoAsset());
        assertTrue(rpcLogo.setLogoAsset("https://example.org/workuta.png"));
        assertFalse(rpcLogo.setLogoAsset("file:///C:/logo.png"));
        assertFalse(rpcLogo.setLogoAsset("http://example.org/logo.png"));
        assertFalse(rpcLogo.setLogoAsset("https://user@example.org/logo.png"));
        assertEquals("https://example.org/workuta.png", rpcLogo.getLogoAsset());
        for (Module module : mm.getModules()) {
            assertTrue(dev.workutadlc.render.ModuleIcons.hasIcon(module.getId()), module.getId());
        }

        assertEquals("В главном меню", DiscordRpcModule.resolveServerLabel(false, true, false, null));
        assertEquals("Одиночная игра", DiscordRpcModule.resolveServerLabel(true, true, true, null));
        assertEquals("Сервер: mc.funtime.su", DiscordRpcModule.resolveServerLabel(true, true, false, "mc.funtime.su:25565"));
        assertEquals("В игре", DiscordRpcModule.resolveServerLabel(true, false, false, "mc.funtime.su"));

        JsonObject rpcPayload = DiscordRpcModule.buildActivityPayload(
                1234L, "Сервер: mc.funtime.su", "WorkutaDLC 26.3 • Violet", 1700000000L, true,
                rpcLogo.getLogoAsset(), "WorkutaDLC 26.3 • Violet", "https://mc-heads.net/avatar/Steve/128", "Steve", "n1"
        );
        assertEquals("SET_ACTIVITY", rpcPayload.get("cmd").getAsString());
        JsonObject activityObj = rpcPayload.getAsJsonObject("args").getAsJsonObject("activity");
        assertEquals(0, activityObj.get("type").getAsInt());
        JsonObject assetsObj = activityObj.getAsJsonObject("assets");
        assertEquals(rpcLogo.getLogoAsset(), assetsObj.get("large_image").getAsString());
        assertEquals("WorkutaDLC 26.3 • Violet", assetsObj.get("large_text").getAsString());
        assertEquals("https://mc-heads.net/avatar/Steve/128", assetsObj.get("small_image").getAsString());
        assertEquals("Steve", assetsObj.get("small_text").getAsString());

        List<Path> unixCandidates = DiscordRpcModule.resolveUnixSocketCandidates(Map.of(
                "XDG_RUNTIME_DIR", "/run/user/1000",
                "TMPDIR", "/var/folders/xx"
        ));
        assertTrue(unixCandidates.contains(Path.of("/run/user/1000/discord-ipc-0")));
        assertTrue(unixCandidates.contains(Path.of("/run/user/1000/app/com.discordapp.Discord/discord-ipc-0")));
        assertTrue(unixCandidates.contains(Path.of("/run/user/1000/snap.discord/discord-ipc-0")));
        assertTrue(unixCandidates.contains(Path.of("/var/folders/xx/discord-ipc-0")));
        assertTrue(unixCandidates.contains(Path.of("/tmp/discord-ipc-9")));

        byte[] frame = DiscordRpcModule.encodeIpcFrame(1, "{\"ok\":true}");
        assertEquals(8 + 11, frame.length);
        assertArrayEquals(new int[]{1, 11}, DiscordRpcModule.decodeIpcHeader(frame));

        // Scoreboard HP resolver (SIDEBAR + BELOW_NAME + LIST)
        assertEquals(20.0f, HealthResolver.parseHealthFromSidebarLine("§7sashxzq §a20§c♥", "sashxzq"), 0.01f);
        assertEquals(14.5f, HealthResolver.parseHealthFromSidebarLine("sashxzq 14.5❤", "sashxzq"), 0.01f);
        assertEquals(24.0f, HealthResolver.parseHealthFromSidebarLine("sashxzq 20+4♥", "sashxzq"), 0.01f);
        assertEquals(17.5f, HealthResolver.parseHealthFromSidebarLine("sashxzq: 17,5 хп", "sashxzq"), 0.01f);
        assertEquals(-1.0f, HealthResolver.parseHealthFromSidebarLine("sashxzq123 20♥", "sashxzq"), 0.01f);
        assertEquals(-1.0f, HealthResolver.parseHealthFromSidebarLine("Time Left: 34:47", "sashxzq"), 0.01f);
        assertEquals(16.0f, HealthResolver.parseObjectiveHealth("health", "❤", 16, 20.0f), 0.01f);
        assertEquals(10.0f, HealthResolver.parseObjectiveHealth("hp_pct", "HP %", 50, 20.0f), 0.01f);
        assertEquals(-1.0f, HealthResolver.parseObjectiveHealth("kills", "Kills", 12, 20.0f), 0.01f);

        HealthResolver.ParsedSidebarHealth pair14Plus4 = HealthResolver.parseHealthPairFromSidebarLine("sashxzq 14 + 4♥", "sashxzq");
        assertNotNull(pair14Plus4);
        assertEquals(14.0f, pair14Plus4.health(), 0.01f);
        assertEquals(4.0f, pair14Plus4.absorption(), 0.01f);
        assertTrue(pair14Plus4.hasExplicitBonus());
        assertEquals(18.0f, pair14Plus4.total(), 0.01f);

        HealthResolver.ResolvedHealth explicitRes = HealthResolver.combineScoreboardHealth(pair14Plus4, 0.0f, 20.0f);
        assertEquals(14.0f, explicitRes.health(), 0.01f);
        assertEquals(4.0f, explicitRes.absorption(), 0.01f);
        assertEquals(2.0f, explicitRes.goldenHearts(), 0.01f);

        HealthResolver.ResolvedHealth keepVanillaAbs = HealthResolver.combineScoreboardHealth(
                new HealthResolver.ParsedSidebarHealth(14.0f, 0.0f, false), 4.0f, 20.0f);
        assertEquals(14.0f, keepVanillaAbs.health(), 0.01f);
        assertEquals(4.0f, keepVanillaAbs.absorption(), 0.01f);

        HealthResolver.ResolvedHealth overflowRes = HealthResolver.combineScoreboardHealth(
                new HealthResolver.ParsedSidebarHealth(24.0f, 0.0f, false), 2.0f, 20.0f);
        assertEquals(20.0f, overflowRes.health(), 0.01f);
        assertEquals(4.0f, overflowRes.absorption(), 0.01f);

        assertEquals(new InterfaceModule.GoldenHeartsLayout(0, false, 0, 0), InterfaceModule.computeGoldenHearts(0.0f, 8));
        assertEquals(new InterfaceModule.GoldenHeartsLayout(0, true, 1, 0), InterfaceModule.computeGoldenHearts(1.0f, 8));
        assertEquals(new InterfaceModule.GoldenHeartsLayout(1, true, 2, 0), InterfaceModule.computeGoldenHearts(3.0f, 8));
        assertEquals(new InterfaceModule.GoldenHeartsLayout(2, false, 2, 0), InterfaceModule.computeGoldenHearts(4.0f, 8));
        assertEquals(new InterfaceModule.GoldenHeartsLayout(8, false, 8, 0), InterfaceModule.computeGoldenHearts(16.0f, 8));
        assertEquals(new InterfaceModule.GoldenHeartsLayout(8, false, 8, 2), InterfaceModule.computeGoldenHearts(20.0f, 8));

        // HealthResolver fast stripFormatting + NameTags fast helpers & settings
        String plain = "Steve 20";
        assertSame(plain, HealthResolver.stripFormatting(plain));
        assertEquals("sashxzq 20♥", HealthResolver.stripFormatting("§7sashxzq §a20§c♥"));
        assertEquals("Red", HealthResolver.stripFormatting("§x§F§F§0§0§0§0Red"));
        assertEquals("trail§", HealthResolver.stripFormatting("trail§"));

        assertEquals("20.0", NameTagsModule.formatTenths(20.0f));
        assertEquals("14.5", NameTagsModule.formatTenths(14.5f));
        assertEquals("20.0", NameTagsModule.formatTenths(19.96f));
        assertEquals("0.0", NameTagsModule.formatTenths(0.0f));
        assertEquals("0m", NameTagsModule.formatMeters(0.4));
        assertEquals("13m", NameTagsModule.formatMeters(12.6));

        List<String> ntSettings = mm.getNameTags().getSettings().stream().map(s -> s.getName()).toList();
        assertTrue(ntSettings.contains("Max Distance"));
        assertTrue(ntSettings.contains("Item Distance"));
    }

    @Test
    void configManagerSavesLoadsDeletesAndResetsProfiles(@TempDir Path tempDir) {
        assertEquals("funtime_pvp", ConfigManager.sanitizeConfigName("funtime_pvp"));
        assertEquals("фантайм_1", ConfigManager.sanitizeConfigName("фантайм_1"));
        assertEquals("легит", ConfigManager.sanitizeConfigName("../легит"));
        assertEquals("my-cfg", ConfigManager.sanitizeConfigName(" my-cfg.json "));
        assertEquals("evil", ConfigManager.sanitizeConfigName("../evil"));
        assertNull(ConfigManager.sanitizeConfigName("   "));
        assertTrue(ConfigManager.isValidNameChar('a'));
        assertTrue(ConfigManager.isValidNameChar('Я'));
        assertTrue(ConfigManager.isValidNameChar('5'));
        assertTrue(ConfigManager.isValidNameChar('_'));
        assertTrue(ConfigManager.isValidNameChar('-'));
        assertFalse(ConfigManager.isValidNameChar('/'));
        assertFalse(ConfigManager.isValidNameChar('.'));
        assertFalse(ConfigManager.isValidNameChar(' '));

        ConfigManager cm = ConfigManager.getInstance();
        M3ThemeManager tm = M3ThemeManager.getInstance();
        Module fullbright = ModuleManager.getInstance().getFullbright();

        fullbright.setEnabledQuiet(true);
        tm.setPreset(M3ThemePreset.CRIMSON_BERRY);
        assertTrue(cm.saveConfig("funtime", tempDir));
        assertEquals("funtime", cm.getActiveConfigName());

        // Config must be AES-256-GCM encrypted on disk (not readable/editable JSON)
        Path savedPath = tempDir.resolve("funtime" + ConfigManager.CONFIG_EXT);
        assertTrue(java.nio.file.Files.isRegularFile(savedPath));
        String onDisk = "";
        try {
            onDisk = java.nio.file.Files.readString(savedPath, StandardCharsets.UTF_8);
        } catch (Exception e) {
            fail(e);
        }
        assertTrue(onDisk.startsWith(ConfigManager.CIPHER_PREFIX));
        assertFalse(onDisk.contains("fullbright"));

        List<ConfigManager.ConfigEntry> saved = cm.listConfigs(tempDir);
        assertEquals(1, saved.size());
        assertEquals("funtime", saved.getFirst().name());
        assertFalse(saved.getFirst().author().isBlank());

        fullbright.setEnabledQuiet(false);
        tm.setPreset(M3ThemePreset.OCEAN_TEAL);
        assertFalse(fullbright.isEnabled());
        assertEquals(M3ThemePreset.OCEAN_TEAL, tm.getPreset());

        assertTrue(cm.loadConfig("funtime", tempDir));
        assertTrue(fullbright.isEnabled());
        assertEquals(M3ThemePreset.CRIMSON_BERRY, tm.getPreset());
        assertEquals("funtime", cm.getActiveConfigName());

        // Hand-tampered or plaintext config must be rejected by loadConfig and listConfigs
        try {
            java.nio.file.Files.writeString(savedPath, onDisk + "X", StandardCharsets.UTF_8);
        } catch (Exception e) {
            fail(e);
        }
        assertFalse(cm.loadConfig("funtime", tempDir));
        assertTrue(cm.listConfigs(tempDir).isEmpty());

        assertTrue(cm.deleteConfig("funtime", tempDir));
        assertTrue(cm.listConfigs(tempDir).isEmpty());
        assertEquals("", cm.getActiveConfigName());

        cm.resetToDefault();
        assertEquals(M3ThemePreset.VIOLET_EXPRESSIVE, tm.getPreset());
        assertFalse(fullbright.isEnabled());
        assertEquals("", cm.getActiveConfigName());
    }

    @Test
    void mediaPlayerAndPlatformParsersWorkCorrectly() {
        // MediaPlayerService LRC parser, title cleaner, rounded cover mask & Interface list settings
        InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
        var hudElems = (dev.workutadlc.module.setting.MultiSelectSetting) ui.getSettings().stream()
                .filter(s -> s instanceof dev.workutadlc.module.setting.MultiSelectSetting && s.getName().equals("HUD Elements"))
                .findFirst().orElseThrow();
        var hudOpts = (dev.workutadlc.module.setting.MultiSelectSetting) ui.getSettings().stream()
                .filter(s -> s instanceof dev.workutadlc.module.setting.MultiSelectSetting && s.getName().equals("HUD Options"))
                .findFirst().orElseThrow();
        assertTrue(hudElems.getOptions().contains("Media Player"));
        assertTrue(hudElems.isSelected("Media Player"));
        assertTrue(hudOpts.getOptions().contains("Media Lyrics"));
        assertTrue(hudOpts.isSelected("Media Lyrics"));

        String sampleLrc = """
                [ar:M83]
                [00:12.34]First line
                [00:15.500]Second line
                [00:05.00][00:25.00]Chorus
                """;
        List<MediaPlayerService.LyricLine> parsed = MediaPlayerService.parseLrc(sampleLrc);
        assertEquals(4, parsed.size());
        assertEquals(5_000L, parsed.get(0).timeMs());
        assertEquals("Chorus", parsed.get(0).text());
        assertEquals(12_340L, parsed.get(1).timeMs());
        assertEquals("First line", parsed.get(1).text());
        assertEquals(15_500L, parsed.get(2).timeMs());
        assertEquals(25_000L, parsed.get(3).timeMs());

        assertEquals("•••", MediaPlayerService.resolveCurrentLyric(parsed, List.of(), 1_000L, 60_000L));
        assertEquals("Chorus", MediaPlayerService.resolveCurrentLyric(parsed, List.of(), 6_000L, 60_000L));
        assertEquals("First line", MediaPlayerService.resolveCurrentLyric(parsed, List.of(), 13_000L, 60_000L));
        assertEquals("Chorus", MediaPlayerService.resolveCurrentLyric(parsed, List.of(), 26_000L, 60_000L));
        assertEquals("Line B", MediaPlayerService.resolveCurrentLyric(List.of(), List.of("Line A", "Line B", "Line C"), 30_000L, 60_000L));

        assertEquals(8_155L, MediaPlayerService.computeRealPositionMs(3_155L, 1_000_000L, 1_005_000L, 100_000L, true, 1.0));
        assertEquals(10_655L, MediaPlayerService.computeRealPositionMs(3_155L, 1_000_000L, 1_005_000L, 100_000L, true, 1.5));
        assertEquals(10_000L, MediaPlayerService.computeRealPositionMs(8_000L, 1_000_000L, 1_005_000L, 10_000L, true, 1.0));
        assertEquals(3_155L, MediaPlayerService.computeRealPositionMs(3_155L, 1_000_000L, 1_005_000L, 100_000L, false, 1.0));
        assertEquals(3_155L, MediaPlayerService.computeRealPositionMs(3_155L, 0L, 1_005_000L, 100_000L, true, 1.0));

        MediaPlayerService.MediaSnapshot rateSnap = new MediaPlayerService.MediaSnapshot(
                true, "Track", "Artist", true, 10_000L, 60_000L, 1.5, 2_000_000L
        );
        assertEquals(13_000L, rateSnap.interpolatedPosMs(2_002_000L));

        assertEquals(0.0f, InterfaceModule.computeMarqueeOffset(90.0f, 120.0f, 3_000L, 30.0f, 500L, 24.0f), 1e-4f);
        assertEquals(0.0f, InterfaceModule.computeMarqueeOffset(180.0f, 120.0f, 500L, 30.0f, 500L, 24.0f), 1e-4f);
        assertEquals(30.0f, InterfaceModule.computeMarqueeOffset(180.0f, 120.0f, 1_500L, 30.0f, 500L, 24.0f), 1e-4f);
        // cycle = 180 + 24 = 204; elapsed - pause = 7500ms -> 7.5 * 30 = 225 -> 225 % 204 = 21
        assertEquals(21.0f, InterfaceModule.computeMarqueeOffset(180.0f, 120.0f, 8_000L, 30.0f, 500L, 24.0f), 1e-3f);

        assertEquals("в коже", MediaPlayerService.cleanTrackTitleForSearch("в коже (Super Slowed)"));
        assertEquals("Song Name", MediaPlayerService.cleanTrackTitleForSearch("Song Name (feat. X) [Official Video]"));

        assertTrue(MediaPlayerService.isReasonableTrackMatch("типичная ситуация", "madk1d", "Типичная Ситуация", "madk1d"));
        assertTrue(MediaPlayerService.isReasonableTrackMatch("Midnight City (Remix)", "M83", "Midnight City", "M83"));
        assertFalse(MediaPlayerService.isReasonableTrackMatch("планета", "норман грейсон", "Unrelated Song", "Random Artist"));

        MediaPlayerService.ParsedMedia mpris = MediaPlayerService.parseMprisLine(
                "Playing\tMidnight City\tM83\t64000000\t243000000\tfile:///tmp/cover.png"
        );
        assertTrue(mpris.active());
        assertTrue(mpris.playing());
        assertEquals("Midnight City", mpris.title());
        assertEquals("M83", mpris.artist());
        assertEquals(64_000L, mpris.posMs());
        assertEquals(243_000L, mpris.durMs());
        assertEquals("file:///tmp/cover.png", mpris.artUrl());
        assertFalse(MediaPlayerService.parseMprisLine("Stopped\tTrack\tArtist\t0\t1000\t").active());

        MediaPlayerService.ParsedMedia macPaused = MediaPlayerService.parseMacOsLine(
                "paused\tStarboy\tThe Weeknd\t12,5\t230,4\thttps://i.scdn.co/image/abc"
        );
        assertTrue(macPaused.active());
        assertFalse(macPaused.playing());
        assertEquals("Starboy", macPaused.title());
        assertEquals(12_500L, macPaused.posMs());
        assertEquals(230_400L, macPaused.durMs());
        assertEquals("https://i.scdn.co/image/abc", macPaused.artUrl());

        java.awt.image.BufferedImage testImg = new java.awt.image.BufferedImage(32, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int py = 0; py < 32; py++) {
            for (int px = 0; px < 32; px++) {
                testImg.setRGB(px, py, 0xFFFF8844);
            }
        }
        int[] rounded = MediaPlayerService.buildRoundedCoverPixels(testImg, 32, 8.0f);
        assertEquals(32 * 32, rounded.length);
        assertEquals(0, (rounded[0] >>> 24) & 0xFF);
        assertEquals(255, (rounded[16 * 32 + 16] >>> 24) & 0xFF);
    }

    @Test
    void panicHidesAllModulesAndReternRestoresThem() {
        ModuleManager mm = ModuleManager.getInstance();
        Module fullbright = mm.getFullbright();
        Module sprint = mm.getAutoSprint();
        Module panic = mm.getPanic();
        boolean prevFb = fullbright.isEnabled();
        boolean prevSprint = sprint.isEnabled();

        PanicManager.getInstance().resetForTest();
        fullbright.setEnabledQuiet(true);
        sprint.setEnabledQuiet(false);
        try {
            assertFalse(PanicManager.isPanicked());
            assertTrue(fullbright.isEnabled());
            assertFalse(sprint.isEnabled());

            // Enabling PanicModule hides every module and resets PanicModule itself to disabled
            panic.setEnabled(true);
            assertTrue(PanicManager.isPanicked());
            assertFalse(panic.isEnabled());
            for (Module m : mm.getModules()) {
                assertFalse(m.isEnabled(), "Module still active during Panic: " + m.getId());
            }

            // Regular chat does not restore; .retern restores and consumes chat command
            assertFalse(PanicManager.getInstance().handleChatCommand("hello world"));
            assertTrue(PanicManager.isPanicked());

            assertTrue(PanicManager.getInstance().handleChatCommand(".retern"));
            assertFalse(PanicManager.isPanicked());
            assertTrue(fullbright.isEnabled(), "Fullbright should be restored after .retern");
            assertFalse(sprint.isEnabled(), "AutoSprint should remain off after .retern");
            assertFalse(panic.isEnabled());

            // History filter helper matches panic & return commands
            assertTrue(PanicManager.isPanicChatCommand(".retern"));
            assertTrue(PanicManager.isPanicChatCommand("  .RETURN "));
            assertTrue(PanicManager.isPanicChatCommand(".panic"));
            assertFalse(PanicManager.isPanicChatCommand("gg"));
        } finally {
            PanicManager.getInstance().resetForTest();
            fullbright.setEnabledQuiet(prevFb);
            sprint.setEnabledQuiet(prevSprint);
            panic.setEnabledQuiet(false);
        }
    }

    @Test
    void modulesSortedAlphabeticallyAndNewQolModulesWork() {
        ModuleManager mm = ModuleManager.getInstance();
        List<Module> all = mm.getModules();
        for (int i = 1; i < all.size(); i++) {
            assertTrue(all.get(i - 1).getName().compareToIgnoreCase(all.get(i).getName()) <= 0,
                    "Global modules not sorted alphabetically at " + all.get(i - 1).getName() + " -> " + all.get(i).getName());
        }
        for (Category c : Category.values()) {
            List<Module> list = mm.getModules(c);
            for (int i = 1; i < list.size(); i++) {
                assertTrue(list.get(i - 1).getName().compareToIgnoreCase(list.get(i).getName()) <= 0,
                        "Category " + c + " not sorted alphabetically at " + list.get(i - 1).getName() + " -> " + list.get(i).getName());
            }
        }

        // AutoRespawn helpers
        assertEquals(0, AutoRespawnModule.computeDelayTicks(0.0));
        assertEquals(4, AutoRespawnModule.computeDelayTicks(0.2));
        assertEquals(60, AutoRespawnModule.computeDelayTicks(5.0));
        String deathMsg = AutoRespawnModule.formatDeathCoords(10, 64, -20, "the_nether");
        assertTrue(deathMsg.contains("10, 64, -20") && deathMsg.contains("the_nether"));

        // AutoTool slot selection + low durability protection
        float[] speeds = {1.0f, 6.0f, 9.0f, 4.0f};
        int[] remDur = {-1, 120, 3, 50};
        assertEquals(1, AutoToolModule.pickBestToolSlot(speeds, remDur, 0, true));
        assertEquals(2, AutoToolModule.pickBestToolSlot(speeds, remDur, 0, false));

        // MiddleClickFunction context resolution (Elytra -> Peaceful Friend -> Ground XP -> Sky Pearl)
        assertEquals(MiddleClickFunctionModule.Action.FIREWORK, MiddleClickFunctionModule.resolveAction(
                true, true, true, false, false, true, true, true, true, true, true, true, true));
        assertEquals(MiddleClickFunctionModule.Action.FRIEND, MiddleClickFunctionModule.resolveAction(
                false, false, true, false, false, false, true, true, true, true, true, true, true));
        assertEquals(MiddleClickFunctionModule.Action.NONE, MiddleClickFunctionModule.resolveAction(
                false, false, true, true, false, false, true, true, true, true, true, true, true));
        assertEquals(MiddleClickFunctionModule.Action.EXPERIENCE, MiddleClickFunctionModule.resolveAction(
                false, false, false, false, true, false, true, true, true, true, true, true, true));
        assertEquals(MiddleClickFunctionModule.Action.FIREWORK, MiddleClickFunctionModule.resolveAction(
                true, false, false, false, false, true, true, true, true, true, true, true, true));
        assertEquals(MiddleClickFunctionModule.Action.PEARL, MiddleClickFunctionModule.resolveAction(
                false, false, false, false, false, true, true, true, true, true, true, true, true));
        assertTrue(MiddleClickFunctionModule.isTargetAttackingPlayer(true, 40, false, 3.0));
        assertTrue(MiddleClickFunctionModule.isTargetAttackingPlayer(false, 500, true, 3.2));
        assertFalse(MiddleClickFunctionModule.isTargetAttackingPlayer(false, 500, false, 3.2));
        assertEquals(2, MiddleClickFunctionModule.nextRestoreTicks(0, true, 2));
        assertEquals(2, MiddleClickFunctionModule.nextRestoreTicks(1, true, 2));
        assertEquals(1, MiddleClickFunctionModule.nextRestoreTicks(2, false, 2));
        assertEquals(0, MiddleClickFunctionModule.nextRestoreTicks(1, false, 2));
        assertEquals(0, MiddleClickFunctionModule.nextRestoreTicks(0, false, 2));
    }

    @Test
    void arrayListFilterBlurThemeAndFuntimeAuctionWork() {
        // 1. ArrayList category filter (e.g. hiding Render/Visuals)
        assertTrue(InterfaceModule.shouldShowInArrayList(Category.COMBAT, true, true, false, true, true));
        assertFalse(InterfaceModule.shouldShowInArrayList(Category.RENDER, true, true, false, true, true));
        assertFalse(InterfaceModule.shouldShowInArrayList(Category.MISC, true, true, true, true, false));
        assertTrue(InterfaceModule.shouldShowInArrayList(null, false, false, false, false, false));

        // 2. M3ThemeManager Blur & Glass + Frost Blur + PulseConfig roundtrip
        dev.workutadlc.theme.M3ThemeManager theme = dev.workutadlc.theme.M3ThemeManager.getInstance();
        M3ThemePreset prevPreset = theme.getPreset();
        TonalPalette.SchemeVariant prevVariant = theme.getSchemeVariant();
        boolean prevBlur = theme.isBlurEnabled();
        int prevBlurStrength = theme.getBlurStrength();
        boolean prevGlass = theme.isGlassStyle();
        float prevAlpha = theme.getSurfaceAlpha();
        try {
            theme.setPreset(M3ThemePreset.FROST_BLUR);
            assertEquals(TonalPalette.SchemeVariant.BLUR, theme.getSchemeVariant());
            assertTrue(theme.isBlurVariant());
            assertTrue(theme.isBlurEnabled());
            assertTrue(theme.isGlassStyle());
            assertEquals(0.34f, theme.getEffectiveMenuScrimAlpha(), 0.001f);
            assertEquals(0.76f, theme.getEffectiveHudAlpha(), 0.001f);
            assertEquals(0.065f, theme.getEffectiveGlassSheenAlpha(), 0.001f);

            theme.setBlurStrength(0);
            assertEquals(1, theme.getBlurStrength());
            theme.setBlurStrength(12);
            assertEquals(6, theme.getBlurStrength());
            theme.setBlurStrength(3);
            assertEquals(3, theme.getBlurStrength());

            theme.setSchemeVariant(TonalPalette.SchemeVariant.EXPRESSIVE);
            theme.setBlurEnabled(false);
            theme.setGlassStyle(true);
            theme.setSurfaceAlpha(0.72f);
            assertEquals(0.72f, theme.getEffectiveHudAlpha(), 0.001f);

            theme.setSurfaceAlpha(0.10f);
            assertEquals(0.55f, theme.getSurfaceAlpha(), 0.001f);
            theme.setSurfaceAlpha(1.50f);
            assertEquals(0.98f, theme.getSurfaceAlpha(), 0.001f);

            theme.setSurfaceAlpha(0.72f);
            theme.setGlassStyle(false);
            assertEquals(0.94f, theme.getEffectiveHudAlpha(), 0.001f);

            JsonObject snapshot = PulseConfig.getInstance().serialize(false);
            theme.setBlurEnabled(true);
            theme.setBlurStrength(5);
            theme.setGlassStyle(true);
            theme.setSurfaceAlpha(0.90f);
            PulseConfig.getInstance().deserialize(snapshot, false);

            assertFalse(theme.isBlurEnabled());
            assertEquals(3, theme.getBlurStrength());
            assertFalse(theme.isGlassStyle());
            assertEquals(0.72f, theme.getSurfaceAlpha(), 0.001f);
        } finally {
            theme.setPreset(prevPreset);
            theme.setSchemeVariant(prevVariant);
            theme.setBlurEnabled(prevBlur);
            theme.setBlurStrength(prevBlurStrength);
            theme.setGlassStyle(prevGlass);
            theme.setSurfaceAlpha(prevAlpha);
        }

        // 3. FunTime Auction title, price parsing, and CHEAP/DEAL slot classification
        assertTrue(FuntimeHelperModule.isAuctionTitle("§6Аукцион | Поиск"));
        assertTrue(FuntimeHelperModule.isAuctionTitle("Auction House [AH]"));
        assertFalse(FuntimeHelperModule.isAuctionTitle("Большой сундук"));

        assertEquals(120_000L, FuntimeHelperModule.parseAuctionPrice(List.of(
                "§7Продавец: §fPlayer_99",
                "§aЦена: §f120 000$",
                "§7Истекает: §e11 ч. 20 мин."
        )));
        assertEquals(1_500_000L, FuntimeHelperModule.parseAuctionPrice(List.of("Стоимость: §e1.5кк")));
        assertEquals(1_250_000L, FuntimeHelperModule.parseAuctionPrice(List.of("$1,250,000")));
        assertEquals(500_000L, FuntimeHelperModule.parseAuctionPrice(List.of("Цена: 500к$")));
        assertEquals(150L, FuntimeHelperModule.parseAuctionPrice(List.of("Цена: 150.00$")));
        assertEquals(-1L, FuntimeHelperModule.parseAuctionPrice(List.of("Продавец: Player_2026", "Прочность: 100/100")));

        // Uniform prices -> no misleading highlights
        assertTrue(FuntimeHelperModule.classifyAuctionSlots(List.of(
                new FuntimeHelperModule.AuctionLot(0, 100_000L, 1),
                new FuntimeHelperModule.AuctionLot(1, 100_000L, 1)
        ), true).isEmpty());

        // Mixed prices (per item comparison):
        // slot 0: 640k / 64 = 10k/item -> CHEAP (green)
        // slot 1: 120k / 10 = 12k/item -> DEAL (blue)
        // slot 2..4: 20k, 21k, 22k/item -> regular (none)
        Map<Integer, FuntimeHelperModule.AuctionTier> tiers = FuntimeHelperModule.classifyAuctionSlots(List.of(
                new FuntimeHelperModule.AuctionLot(0, 640_000L, 64),
                new FuntimeHelperModule.AuctionLot(1, 120_000L, 10),
                new FuntimeHelperModule.AuctionLot(2, 20_000L, 1),
                new FuntimeHelperModule.AuctionLot(3, 21_000L, 1),
                new FuntimeHelperModule.AuctionLot(4, 22_000L, 1)
        ), true);
        assertEquals(FuntimeHelperModule.AuctionTier.CHEAP, tiers.get(0));
        assertEquals(FuntimeHelperModule.AuctionTier.DEAL, tiers.get(1));
        assertNull(tiers.get(2));
        assertNull(tiers.get(3));
        assertNull(tiers.get(4));

        // 4. Expanded FunTime Helper PvP items & Donate potions (after cleanup)
        assertEquals(19, FuntimeHelperModule.HelperItem.values().length);
        assertTrue(FuntimeHelperModule.matchesPotionKeywords("§cЗелье Ассасина", List.of(), "ассасин", "assassin"));
        assertTrue(FuntimeHelperModule.matchesPotionKeywords("§bЗелье Радиации", List.of("§7Эффект"), "радиац", "radiation"));
        assertFalse(FuntimeHelperModule.matchesPotionKeywords("§fПузырёк воды", List.of("Обычное зелье"), "ассасин", "гнев"));

        // 5. PulseLocalization bilingual RU <-> EN & Spring stability
        dev.workutadlc.gui.PulseLocalization.Language prevLang = dev.workutadlc.gui.PulseLocalization.getLanguage();
        try {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.RU);
            for (Module m : ModuleManager.getInstance().getModules()) {
                String desc = dev.workutadlc.gui.PulseLocalization.moduleDescription(m);
                assertNotNull(desc);
                assertFalse(desc.isBlank(), "Blank localization for " + m.getId());
            }
            assertEquals("Визуалы", dev.workutadlc.gui.PulseLocalization.categoryName(Category.RENDER));
            assertEquals("Булава", dev.workutadlc.gui.PulseLocalization.optionLabel("Mace"));

            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.EN);
            assertEquals("Visuals", dev.workutadlc.gui.PulseLocalization.categoryName(Category.RENDER));
            assertEquals("Mace", dev.workutadlc.gui.PulseLocalization.optionLabel("Mace"));
            assertEquals("Triggers", dev.workutadlc.gui.PulseLocalization.settingLabel("Triggers"));
        } finally {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(prevLang);
        }

        dev.workutadlc.render.anim.SpringAnimation spring = new dev.workutadlc.render.anim.SpringAnimation(0.0f,
                dev.workutadlc.render.anim.SpringAnimation.SPATIAL_FAST);
        spring.setTarget(1.0f);
        float v1 = spring.update(2.0f);
        assertTrue(Float.isFinite(v1));
        float v2 = spring.update(Float.NaN);
        assertTrue(Float.isFinite(v2));
    }

    @Test
    void modifierChordBindsSupportDisplayPriorityHoldReleaseAndConfigRoundTrip() {
        Bind ctrlR = Bind.ofKey(InputConstants.KEY_R, BindMode.TOGGLE, Bind.MOD_CTRL);
        assertEquals("CTRL+R", ctrlR.getKeyDisplayName());
        assertEquals("CTRL+SHIFT+F",
                Bind.ofKey(InputConstants.KEY_F, BindMode.TOGGLE, Bind.MOD_CTRL | Bind.MOD_SHIFT).getKeyDisplayName());
        assertEquals("ALT+MB4",
                Bind.ofMouse(InputConstants.MOUSE_BUTTON_4, BindMode.TOGGLE, Bind.MOD_ALT).getKeyDisplayName());
        assertEquals("LCTRL",
                Bind.ofKey(InputConstants.KEY_LCONTROL, BindMode.TOGGLE, Bind.MOD_CTRL).getKeyDisplayName());

        Module modA = ModuleManager.getInstance().getFullbright();
        Module modB = ModuleManager.getInstance().getNoPush();
        Bind prevA = modA.getBind();
        Bind prevB = modB.getBind();
        boolean prevAEnabled = modA.isEnabled();
        boolean prevBEnabled = modB.isEnabled();

        KeybindSetting trapkaBind = (KeybindSetting) ModuleManager.getInstance().getFuntimeHelper().getSettings().stream()
                .filter(s -> s instanceof KeybindSetting && s.getName().equals("Трапка"))
                .findFirst()
                .orElseThrow();
        Bind prevTrapka = trapkaBind.get();

        try {
            BindManager bm = BindManager.getInstance();
            bm.resetModifierState();

            modA.setEnabledQuiet(false);
            modB.setEnabledQuiet(false);
            modA.setBindQuiet(Bind.ofKey(InputConstants.KEY_R, BindMode.TOGGLE));
            modB.setBindQuiet(Bind.ofKey(InputConstants.KEY_R, BindMode.TOGGLE, Bind.MOD_CTRL));

            // Plain R triggers A only
            bm.onKeyEvent(InputConstants.KEY_R, InputConstants.PRESS, 0);
            assertTrue(modA.isEnabled());
            assertFalse(modB.isEnabled());

            // Ctrl + R triggers B ONLY (chord takes priority over plain R)
            bm.onKeyEvent(InputConstants.KEY_R, InputConstants.PRESS, Bind.MOD_CTRL);
            assertTrue(modA.isEnabled());
            assertTrue(modB.isEnabled());

            // Without a conflicting chord on R, plain R still fires while holding Ctrl (PvP sprint compatibility)
            modB.setBindQuiet(Bind.NONE);
            bm.onKeyEvent(InputConstants.KEY_R, InputConstants.PRESS, Bind.MOD_CTRL);
            assertFalse(modA.isEnabled());

            // HOLD chord bind releases when either the main key OR the modifier is released
            modB.setEnabledQuiet(false);
            modB.setBindQuiet(Bind.ofKey(InputConstants.KEY_G, BindMode.HOLD, Bind.MOD_CTRL));
            bm.onKeyEvent(InputConstants.KEY_LCONTROL, InputConstants.PRESS, Bind.MOD_CTRL);
            bm.onKeyEvent(InputConstants.KEY_G, InputConstants.PRESS, Bind.MOD_CTRL);
            assertTrue(modB.isEnabled());
            bm.onKeyEvent(InputConstants.KEY_LCONTROL, InputConstants.RELEASE, 0);
            assertFalse(modB.isEnabled());

            // Config roundtrip for module chord bind and KeybindSetting chord bind
            modB.setBindQuiet(Bind.ofKey(InputConstants.KEY_R, BindMode.TOGGLE, Bind.MOD_CTRL));
            trapkaBind.setValue(Bind.ofKey(InputConstants.KEY_F, BindMode.TOGGLE, Bind.MOD_SHIFT));
            JsonObject snapshot = PulseConfig.getInstance().serialize(false);

            modB.setBindQuiet(Bind.NONE);
            trapkaBind.setValue(Bind.NONE);
            PulseConfig.getInstance().deserialize(snapshot, false);

            assertEquals(Bind.MOD_CTRL, modB.getBind().modifiers());
            assertEquals("CTRL+R", modB.getBind().getKeyDisplayName());
            assertEquals(Bind.MOD_SHIFT, trapkaBind.get().modifiers());
            assertEquals("SHIFT+F", trapkaBind.get().getKeyDisplayName());
        } finally {
            BindManager.getInstance().resetModifierState();
            modA.setBindQuiet(prevA);
            modB.setBindQuiet(prevB);
            modA.setEnabledQuiet(prevAEnabled);
            modB.setEnabledQuiet(prevBEnabled);
            trapkaBind.setValue(prevTrapka);
        }
    }

    @Test
    void funtimeNewWipePotionsAndConsumableHoldUseWorkCorrectly() {
        FuntimeHelperModule ft = ModuleManager.getInstance().getFuntimeHelper();
        List<String> settingNames = ft.getSettings().stream()
                .filter(s -> s instanceof KeybindSetting)
                .map(dev.workutadlc.module.setting.Setting::getName)
                .toList();

        for (String expected : List.of(
                "Золотое яблоко", "Зелье Ассасина", "Зелье Палладина",
                "Зелье Гнева", "Зелье Снотворки", "Зелье Радиации"
        )) {
            assertTrue(settingNames.contains(expected), "Missing FuntimeHelper bind setting: " + expected);
        }
        for (String removed : List.of(
                "Перка", "Зелье Киллера", "Зелье Медика", "Зелье Агента",
                "Зелье Отрыжки", "Серная кислота", "Вспышка",
                "Зелье Победителя", "Зелье Силы", "Зелье Скорости",
                "Зелье Титана", "Зелье Вампира", "Зелье Левиафана",
                "Зелье Очищения", "Моча Флеша", "Зелье Невидимости", "Зелье Огнестойкости"
        )) {
            assertFalse(settingNames.contains(removed), "Unexpected removed FuntimeHelper bind setting: " + removed);
        }

        assertTrue(FuntimeHelperModule.matchesPotionKeywords("§cЗелье Ассасина", List.of(), "ассасин", "assassin"));
        assertTrue(FuntimeHelperModule.matchesPotionKeywords("§bЗелье Палладина", List.of(), "паладин", "палладин", "paladin"));
        assertTrue(FuntimeHelperModule.matchesPotionKeywords("§4Зелье Гнева", List.of(), "гнев", "ярост", "wrath", "rage"));
        assertTrue(FuntimeHelperModule.matchesPotionKeywords("§dЗелье Снотворки", List.of(), "снотвор", "sleep"));
        assertTrue(FuntimeHelperModule.matchesPotionKeywords("§aЗелье Радиации", List.of(), "радиац", "radiation"));

        assertTrue(FuntimeHelperModule.requiresHoldUse(FuntimeHelperModule.HelperItem.CHORUS, null));
        assertTrue(FuntimeHelperModule.requiresHoldUse(FuntimeHelperModule.HelperItem.CHARGA, null));
        assertTrue(FuntimeHelperModule.requiresHoldUse(FuntimeHelperModule.HelperItem.GOLDEN_APPLE, null));
        assertFalse(FuntimeHelperModule.requiresHoldUse(FuntimeHelperModule.HelperItem.TRAPKA, null));
        assertFalse(FuntimeHelperModule.requiresHoldUse(FuntimeHelperModule.HelperItem.WIND_CHARGE, null));
        assertFalse(FuntimeHelperModule.requiresHoldUse(FuntimeHelperModule.HelperItem.POTION_ASSASSIN, null));
    }

    @Test
    void screenshotStealthMultiSelectConfigAndLanguageRoundtripWorkCorrectly() {
        // 1. MultiSelectSetting & InterfaceModule ArrayList Categories + AutoTotem Triggers roundtrip
        ModuleManager mm = ModuleManager.getInstance();
        InterfaceModule ui = mm.getInterfaceModule();
        var alCats = (dev.workutadlc.module.setting.MultiSelectSetting) ui.getSettings().stream()
                .filter(s -> s instanceof dev.workutadlc.module.setting.MultiSelectSetting
                        && s.getName().equals("ArrayList Categories"))
                .findFirst().orElseThrow();
        var prevAl = alCats.get();
        dev.workutadlc.gui.PulseLocalization.Language prevLang = dev.workutadlc.gui.PulseLocalization.getLanguage();
        dev.workutadlc.module.impl.ScreenshotProtectorModule sp = mm.getScreenshotProtector();
        boolean prevSp = sp.isEnabled();

        try {
            alCats.setSelectedValuesQuiet(List.of("Combat", "Render"));
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.EN);
            JsonObject snap = PulseConfig.getInstance().serialize(false);

            alCats.setSelectedValuesQuiet(List.of("Misc"));
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.RU);
            PulseConfig.getInstance().deserialize(snap, true);

            assertTrue(alCats.isSelected("Combat"));
            assertTrue(alCats.isSelected("Render"));
            assertFalse(alCats.isSelected("Misc"));
            assertEquals(dev.workutadlc.gui.PulseLocalization.Language.EN, dev.workutadlc.gui.PulseLocalization.getLanguage());

            // 2. ScreenshotProtector state machine + VisualStealth suppression
            dev.workutadlc.module.impl.ScreenshotProtectorModule.resetCaptureState();
            sp.setEnabledQuiet(false);

            assertFalse(dev.workutadlc.module.impl.ScreenshotProtectorModule.interceptGrab(null, null, 1, null));
            assertFalse(dev.workutadlc.render.VisualStealth.isHudSuppressed());

            sp.setEnabledQuiet(true);
            assertTrue(dev.workutadlc.module.impl.ScreenshotProtectorModule.interceptGrab(null, null, 1, null));
            assertTrue(dev.workutadlc.module.impl.ScreenshotProtectorModule.beginCleanFrameIfPending());
            assertTrue(dev.workutadlc.render.VisualStealth.isScreenshotCleanFrameActive());
            assertTrue(dev.workutadlc.render.VisualStealth.isHudSuppressed());
            assertTrue(dev.workutadlc.render.VisualStealth.isClickGuiSuppressed());
            assertTrue(dev.workutadlc.render.VisualStealth.isWorldVisualSuppressed());

            dev.workutadlc.module.impl.ScreenshotProtectorModule.resetCaptureState();
            assertFalse(dev.workutadlc.render.VisualStealth.isScreenshotCleanFrameActive());
            assertFalse(dev.workutadlc.render.VisualStealth.isHudSuppressed());

            // 4. AimAssist pause guard during Wind Charge
            assertFalse(mm.getFuntimeHelper().isWindChargeBusy());
            assertFalse(AimAssistModule.shouldPauseForWindCharge(false, false, false));
            assertTrue(AimAssistModule.shouldPauseForWindCharge(true, false, false));
            assertTrue(AimAssistModule.shouldPauseForWindCharge(false, true, false));
            assertTrue(AimAssistModule.shouldPauseForWindCharge(false, false, true));

            // 5. AirStuck Catch Moment & 1-tick Crits helpers
            AirStuckModule airStuck = mm.getAirStuck();
            List<String> airSettings = airStuck.getSettings().stream()
                    .map(dev.workutadlc.module.setting.Setting::getName)
                    .toList();
            assertTrue(airSettings.contains("Catch Moment"));
            assertTrue(airSettings.contains("Crits"));

            assertFalse(AirStuckModule.isFallingMoment(true, false, false, false, -0.2, 0.0f));
            assertFalse(AirStuckModule.isFallingMoment(false, false, false, false, 0.25, 0.0f));
            assertFalse(AirStuckModule.isFallingMoment(false, true, false, false, -0.1, 0.5f));
            assertFalse(AirStuckModule.isFallingMoment(false, false, true, false, -0.1, 0.5f));
            assertFalse(AirStuckModule.isFallingMoment(false, false, false, true, -0.1, 0.5f));
            assertTrue(AirStuckModule.isFallingMoment(false, false, false, false, -0.08, 0.0f));
            assertTrue(AirStuckModule.isFallingMoment(false, false, false, false, 0.0, 0.2f));

            assertFalse(AirStuckModule.isFreezeEffectivelyActive(true, true, false, 0));
            assertTrue(AirStuckModule.isFreezeEffectivelyActive(true, true, true, 0));
            assertFalse(AirStuckModule.isFreezeEffectivelyActive(true, true, true, 1));
            assertFalse(AirStuckModule.isFreezeEffectivelyActive(false, false, true, 0));

            // 6. AirStuck Mace Moment height-above-ground catch check
            assertTrue(airSettings.contains("Mace Moment"));
            assertTrue(airSettings.contains("Mace Height"));
            assertFalse(AirStuckModule.shouldCatchMaceMoment(true, false, false, false, -0.35, 3.0f, 1.4, 1.5));
            assertFalse(AirStuckModule.shouldCatchMaceMoment(false, false, false, false, 0.2, 3.0f, 1.4, 1.5));
            assertFalse(AirStuckModule.shouldCatchMaceMoment(false, false, false, false, -0.35, 1.0f, 1.4, 1.5));
            assertFalse(AirStuckModule.shouldCatchMaceMoment(false, false, false, false, -0.35, 3.0f, 4.0, 1.5));
            assertFalse(AirStuckModule.shouldCatchMaceMoment(false, true, false, false, -0.35, 3.0f, 1.4, 1.5));
            assertTrue(AirStuckModule.shouldCatchMaceMoment(false, false, false, false, -0.35, 3.0f, 1.45, 1.5));
            assertTrue(AirStuckModule.shouldCatchMaceMoment(false, false, false, false, -0.80, 5.0f, 1.85, 1.5));

            // 7. Visual Emotes: Газява, Кирики, Питбайк пердит, Get Griddy, Поссать, Всё сразу (+ radial wheel, OGG soundtrack)
            dev.workutadlc.module.impl.EmotesModule emotes = mm.getEmotes();
            assertEquals(List.of("Газява", "Кирики", "Питбайк пердит", "Get Griddy", "Поссать", "Всё сразу"),
                    emotes.getEmoteSetting().getModes());

            List<String> emoteSettingNames = emotes.getSettings().stream()
                    .map(dev.workutadlc.module.setting.Setting::getName)
                    .toList();
            assertTrue(emoteSettingNames.contains("Wheel Bind"));
            assertTrue(emoteSettingNames.contains("Wheel Radius"));
            List<String> emoteKeybinds = emotes.getSettings().stream()
                    .filter(s -> s instanceof KeybindSetting)
                    .map(dev.workutadlc.module.setting.Setting::getName)
                    .toList();
            assertEquals(List.of("Wheel Bind"), emoteKeybinds);
            assertFalse(emoteSettingNames.contains("Duration"));
            assertFalse(emoteSettingNames.contains("First Person"));
            assertTrue(dev.workutadlc.module.impl.EmotesModule.allowsFirstPerson("Поссать"));
            assertFalse(dev.workutadlc.module.impl.EmotesModule.allowsFirstPerson("Газява"));
            assertFalse(dev.workutadlc.module.impl.EmotesModule.allowsFirstPerson("Get Griddy"));

            assertEquals(11.35, dev.workutadlc.module.impl.EmotesModule.durationForEmote("Get Griddy"), 1e-6);
            assertEquals(30.0, dev.workutadlc.module.impl.EmotesModule.durationForEmote("Всё сразу"), 1e-6);
            assertEquals(15.0, dev.workutadlc.module.impl.EmotesModule.durationForEmote("Газява"), 1e-6);
            assertEquals(15.0, dev.workutadlc.module.impl.EmotesModule.durationForEmote("Кирики"), 1e-6);
            assertEquals(15.0, dev.workutadlc.module.impl.EmotesModule.durationForEmote("Питбайк пердит"), 1e-6);
            assertEquals(15.0, dev.workutadlc.module.impl.EmotesModule.durationForEmote("Поссать"), 1e-6);
            assertEquals(0.0f, dev.workutadlc.module.impl.EmotesModule.computeMusicFadeMultiplier(0.0f, 11.35, 0.45f, 0.65f), 1e-5f);
            assertEquals(1.0f, dev.workutadlc.module.impl.EmotesModule.computeMusicFadeMultiplier(5.0f, 11.35, 0.45f, 0.65f), 1e-5f);
            assertEquals(0.0f, dev.workutadlc.module.impl.EmotesModule.computeMusicFadeMultiplier(11.35f, 11.35, 0.45f, 0.65f), 1e-5f);

            assertFalse(dev.workutadlc.module.impl.EmotesModule.hasEmoteExpired(5.0f, 0.0));
            assertFalse(dev.workutadlc.module.impl.EmotesModule.hasEmoteExpired(5.0f, 12.0));
            assertTrue(dev.workutadlc.module.impl.EmotesModule.hasEmoteExpired(12.0f, 12.0));

            assertEquals(0, dev.workutadlc.media.EmoteAudioPlayer.toMciVolume(-1.0f));
            assertEquals(750, dev.workutadlc.media.EmoteAudioPlayer.toMciVolume(0.75f));
            assertEquals(1000, dev.workutadlc.media.EmoteAudioPlayer.toMciVolume(2.0f));

            for (String oggPath : List.of(
                    dev.workutadlc.media.EmoteAudioPlayer.COMBO_RESOURCE_PATH,
                    dev.workutadlc.media.EmoteAudioPlayer.GRIDDY_RESOURCE_PATH
            )) {
                try (InputStream oggStream = dev.workutadlc.media.EmoteAudioPlayer.class.getResourceAsStream(oggPath)) {
                    assertNotNull(oggStream, "OGG missing on classpath: " + oggPath);
                    byte[] bytes = oggStream.readAllBytes();
                    assertTrue(bytes.length > 50_000, oggPath + " too small");
                    assertEquals('O', (char) bytes[0]);
                    assertEquals('g', (char) bytes[1]);
                    assertEquals('g', (char) bytes[2]);
                    assertEquals('S', (char) bytes[3]);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
            try (InputStream sj = BindAndModuleTest.class.getClassLoader().getResourceAsStream("assets/workutadlc/sounds.json")) {
                assertNotNull(sj);
                JsonObject soundsObj = JsonParser.parseReader(new InputStreamReader(sj, StandardCharsets.UTF_8)).getAsJsonObject();
                assertTrue(soundsObj.has("emote_combo"), "sounds.json must declare emote_combo");
                assertTrue(soundsObj.has("emote_griddy"), "sounds.json must declare emote_griddy");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            assertNotNull(dev.workutadlc.render.EmotesRenderLayer.class.getResource("/assets/workutadlc/textures/entity/emote_white.png"));

            var colaDrink = dev.workutadlc.module.impl.EmotesModule.computeLimbPose("Газява", 1.5f, 0.0f, 0.0f);
            assertTrue(colaDrink.headX() < -0.3f);
            assertTrue(colaDrink.rightArmX() < -1.5f);
            assertFalse(colaDrink.overrideLegs());

            var kirikiPose = dev.workutadlc.module.impl.EmotesModule.computeLimbPose("Кирики", 0.9f, 0.0f, 0.0f);
            assertTrue(kirikiPose.leftArmX() < -0.8f);
            assertTrue(kirikiPose.rightArmX() < -1.2f);
            assertFalse(kirikiPose.overrideLegs());

            var bikePose = dev.workutadlc.module.impl.EmotesModule.computeLimbPose("Питбайк пердит", 1.2f, 0.2f, 2.0f);
            assertTrue(bikePose.overrideLegs());
            assertTrue(bikePose.rightLegX() < -1.0f);
            assertTrue(bikePose.leftLegX() < -1.0f);
            assertTrue(bikePose.seatOffsetY() > 0.1f);

            var griddyWingsOut = dev.workutadlc.module.impl.EmotesModule.computeLimbPose("Get Griddy", 1.42f, 0.1f, 0.0f);
            assertTrue(griddyWingsOut.overrideLegs());
            assertTrue(griddyWingsOut.seatOffsetY() >= 0.0f);
            assertTrue(griddyWingsOut.rightArmZ() > 0.45f && griddyWingsOut.leftArmZ() < -0.45f);

            var griddyScoopIn = dev.workutadlc.module.impl.EmotesModule.computeLimbPose("Get Griddy", 1.77f, 0.1f, 0.0f);
            assertTrue(griddyScoopIn.overrideLegs());
            assertTrue(griddyScoopIn.rightArmX() < -0.45f && griddyScoopIn.leftArmX() < -0.45f);
            assertTrue(griddyScoopIn.bodyX() > 0.14f);

            var griddyGoggles = dev.workutadlc.module.impl.EmotesModule.computeLimbPose("Get Griddy", 3.55f, 0.1f, 0.0f);
            assertTrue(griddyGoggles.overrideLegs());
            assertTrue(griddyGoggles.rightArmX() < -1.8f && griddyGoggles.leftArmX() < -1.8f);

            var peePose = dev.workutadlc.module.impl.EmotesModule.computeLimbPose("Поссать", 1.2f, 0.0f, 0.0f);
            assertTrue(peePose.overrideLegs());
            assertTrue(peePose.rightLegZ() > 0.1f);
            assertTrue(peePose.leftLegZ() < -0.1f);
            assertTrue(peePose.rightArmX() < -0.4f && peePose.leftArmX() < -0.4f);
            assertTrue(peePose.headX() > 0.15f);
            assertFalse(dev.workutadlc.module.impl.EmotesModule.isPeeStreamActive(0.1f));
            assertTrue(dev.workutadlc.module.impl.EmotesModule.isPeeStreamActive(1.0f));

            var comboPose = dev.workutadlc.module.impl.EmotesModule.computeLimbPose("Всё сразу", 0.9f, 0.2f, 1.0f);
            assertTrue(comboPose.overrideLegs());
            assertTrue(comboPose.seatOffsetY() > 0.1f);
            assertTrue(comboPose.leftArmX() < -0.8f);
            assertTrue(comboPose.rightArmX() < -1.5f);
        } finally {
            dev.workutadlc.module.impl.ScreenshotProtectorModule.resetCaptureState();
            sp.setEnabledQuiet(prevSp);
            alCats.setSelectedValuesQuiet(prevAl);
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(prevLang);
        }
    }

    @Test
    void mediaLyricsValidationAndZeroDelaySwapsWorkCorrectly() {
        // 1. Track metadata normalization & query splitting
        MediaPlayerService.TrackQuery splitQuery = MediaPlayerService.resolveTrackQuery(
                "M83 - Midnight City (Official Video) | M83VEVO", ""
        );
        assertEquals("Midnight City", splitQuery.title());
        assertEquals("M83", splitQuery.artist());
        assertEquals("madk1d", MediaPlayerService.cleanArtistForSearch("madk1d - Topic"));
        assertEquals("", MediaPlayerService.cleanArtistForSearch("YouTube Music"));

        // 2. Wrong artist / wrong title / instrumental / duration-mismatch lyrics must be rejected
        assertTrue(MediaPlayerService.scoreLyricsCandidate(
                "Love", "Artist A", 180_000L, "Love", "Artist B", 180.0, false, true) < 0.0);
        assertTrue(MediaPlayerService.scoreLyricsCandidate(
                "Midnight City", "M83", 243_000L, "Midnight City", "M83", 243.0, true, true) < 0.0);
        assertTrue(MediaPlayerService.scoreLyricsCandidate(
                "Midnight City", "M83", 243_000L, "Wait", "M83", 243.0, false, true) < 0.0);
        assertTrue(MediaPlayerService.scoreLyricsCandidate(
                "Track", "", 180_000L, "Track", "Someone", 240.0, false, true) < 0.0);
        assertTrue(MediaPlayerService.scoreLyricsCandidate(
                "Track", "", 180_000L, "Track", "Someone", 182.0, false, true) > 0.0);

        double syncedCloseScore = MediaPlayerService.scoreLyricsCandidate(
                "типичная ситуация", "madk1d", 150_000L, "Типичная Ситуация", "madk1d, Someone", 151.0, false, true);
        double plainFarScore = MediaPlayerService.scoreLyricsCandidate(
                "типичная ситуация", "madk1d", 150_000L, "Типичная Ситуация", "madk1d, Someone", 160.0, false, false);
        assertTrue(syncedCloseScore > 0.0);
        assertTrue(plainFarScore > 0.0);
        assertTrue(syncedCloseScore > plainFarScore);

        assertFalse(MediaPlayerService.isReasonableTrackMatch("Love", "Artist A", "Love", "Artist B"));

        // 3. Zero-delay helper / swap defaults & immediate restore helpers
        assertTrue(FuntimeHelperModule.shouldRestoreImmediately(0, false));
        assertFalse(FuntimeHelperModule.shouldRestoreImmediately(0, true));
        assertFalse(FuntimeHelperModule.shouldRestoreImmediately(1, false));
        assertEquals(0, MiddleClickFunctionModule.nextRestoreTicks(0, true, 0));

        ModuleManager mm = ModuleManager.getInstance();
        var ftReturnDelay = (dev.workutadlc.module.setting.NumberSetting) mm.getFuntimeHelper().getSettings().stream()
                .filter(s -> s instanceof dev.workutadlc.module.setting.NumberSetting && s.getName().equals("Return Delay"))
                .findFirst()
                .orElseThrow();
        assertEquals(0.0, ftReturnDelay.get(), 1e-6);
        assertEquals(0.0, ftReturnDelay.getMin(), 1e-6);

        var mcReturnDelay = (dev.workutadlc.module.setting.NumberSetting) mm.getMiddleClickFunction().getSettings().stream()
                .filter(s -> s instanceof dev.workutadlc.module.setting.NumberSetting && s.getName().equals("Задержка возврата"))
                .findFirst()
                .orElseThrow();
        assertEquals(0.0, mcReturnDelay.get(), 1e-6);
        assertEquals(0.0, mcReturnDelay.getMin(), 1e-6);

        var gmStopTicks = (dev.workutadlc.module.setting.NumberSetting) mm.getGuiMove().getSettings().stream()
                .filter(s -> s instanceof dev.workutadlc.module.setting.NumberSetting && s.getName().equals("Stop Ticks"))
                .findFirst()
                .orElseThrow();
        assertEquals(0.0, gmStopTicks.get(), 1e-6);
        assertEquals(0.0, gmStopTicks.getMin(), 1e-6);
    }

    @Test
    void altTabAndFocusLossPreventAccidentalAltBindActivation() {
        assertTrue(BindManager.isAltKey(InputConstants.KEY_LALT));
        assertTrue(BindManager.isAltKey(InputConstants.KEY_RALT));
        assertFalse(BindManager.isAltKey(InputConstants.KEY_R));

        assertTrue(BindManager.shouldFireDeferredAltTap(true, false, 80L, 1000L, 0L));
        assertFalse(BindManager.shouldFireDeferredAltTap(false, false, 80L, 1000L, 0L));
        assertFalse(BindManager.shouldFireDeferredAltTap(true, true, 80L, 1000L, 0L));
        assertFalse(BindManager.shouldFireDeferredAltTap(true, false, 600L, 1000L, 0L));
        assertFalse(BindManager.shouldFireDeferredAltTap(true, false, 80L, 1000L, 1200L));

        Module fullbright = ModuleManager.getInstance().getFullbright();
        Bind prevBind = fullbright.getBind();
        boolean prevEnabled = fullbright.isEnabled();
        BindManager bm = BindManager.getInstance();
        try {
            bm.resetModifierState();
            fullbright.setEnabledQuiet(false);
            fullbright.setBindQuiet(Bind.ofKey(InputConstants.KEY_LALT, BindMode.TOGGLE));

            // 1. Clean standalone Alt tap stages on RELEASE and fires after 55ms tick confirmation
            bm.onKeyEvent(InputConstants.KEY_LALT, InputConstants.PRESS, 0);
            assertFalse(fullbright.isEnabled());
            bm.onKeyEvent(InputConstants.KEY_LALT, InputConstants.RELEASE, 0);
            assertFalse(fullbright.isEnabled());
            bm.processDeferredAltTap(null, System.currentTimeMillis() + 65L);
            assertTrue(fullbright.isEnabled());

            // 2. SDL3 Alt-Tab race: synthetic KEY_UP(LALT) arrives BEFORE onWindowFocusChanged(false) -> cancelled!
            fullbright.setEnabledQuiet(false);
            bm.onKeyEvent(InputConstants.KEY_LALT, InputConstants.PRESS, Bind.MOD_ALT);
            bm.onKeyEvent(InputConstants.KEY_LALT, InputConstants.RELEASE, 0);
            bm.onWindowFocusChanged(false, System.currentTimeMillis());
            bm.processDeferredAltTap(null, System.currentTimeMillis() + 80L);
            assertFalse(fullbright.isEnabled());
            bm.onWindowFocusChanged(true, System.currentTimeMillis() + 100L);

            // 3. Alt + Tab combo cancels pending Alt activation even before focus drops
            bm.resetModifierState();
            fullbright.setEnabledQuiet(false);
            bm.onKeyEvent(InputConstants.KEY_LALT, InputConstants.PRESS, Bind.MOD_ALT);
            bm.onKeyEvent(InputConstants.KEY_TAB, InputConstants.PRESS, Bind.MOD_ALT);
            bm.onKeyEvent(InputConstants.KEY_LALT, InputConstants.RELEASE, 0);
            bm.processDeferredAltTap(null, System.currentTimeMillis() + 80L);
            assertFalse(fullbright.isEnabled());

            // 4. Alt -> Window focus lost -> focus regained -> lingering Alt release does not fire
            bm.onKeyEvent(InputConstants.KEY_LALT, InputConstants.PRESS, Bind.MOD_ALT);
            bm.onWindowFocusChanged(false, 1000L);
            bm.onWindowFocusChanged(true, 1100L);
            bm.onKeyEvent(InputConstants.KEY_LALT, InputConstants.RELEASE, 0);
            bm.processDeferredAltTap(null, 1200L);
            assertFalse(fullbright.isEnabled());
        } finally {
            bm.resetModifierState();
            fullbright.setBindQuiet(prevBind);
            fullbright.setEnabledQuiet(prevEnabled);
        }
    }

    @Test
    void crystalAuraCpvpLogicSilentRotationAndAutoTotemSynergyWorkCorrectly() {
        ModuleManager mm = ModuleManager.getInstance();
        dev.workutadlc.module.impl.CrystalAuraModule ca = mm.getCrystalAura();
        assertNotNull(ca);
        assertEquals(Category.COMBAT, ca.getCategory());

        List<String> caSettingNames = ca.getSettings().stream()
                .map(dev.workutadlc.module.setting.Setting::getName)
                .toList();
        for (String expected : List.of(
                "Min Damage", "Max Self Damage", "Place Range", "Break Range",
                "Rotation Speed", "Smoothness", "Pearl Drop Height", "Features"
        )) {
            assertTrue(caSettingNames.contains(expected), "Missing CrystalAura setting: " + expected);
        }

        // Rule 1 & Hit-Pop knockup crystal height eligibility
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.isEnemyAboveObsidian(65.0, 64));
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.isEnemyAboveObsidian(67.2, 64));
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.isEnemyAboveObsidian(64.9, 64));
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.isEnemyAboveObsidian(64.0, 64));
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.isCrystalHeightValid(64.4, 0.0, true, 64, true));
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.isCrystalHeightValid(64.35, 0.25, false, 64, true));
        assertTrue(ca.getFeaturesSetting().getOptions().contains("Hit Pop"));

        // Rule 2: Respawn Anchor when enemy is lower, boxed in blocks, or terrain dig needed
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.shouldUseAnchor(70.0, 66.0, false, false));
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.shouldUseAnchor(64.0, 64.0, true, false));
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.shouldUseAnchor(68.0, 68.0, false, true));
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.shouldUseAnchor(64.0, 67.0, false, false));
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.shouldPrioritizeAnchor(70.0, 66.0, false, false));
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.shouldPrioritizeAnchor(64.0, 67.0, false, false));

        // Own crystal bases must not falsely trigger Rapid Shield
        java.util.Map<net.minecraft.core.BlockPos, Long> ownBases = new java.util.HashMap<>();
        net.minecraft.core.BlockPos obbyPos = new net.minecraft.core.BlockPos(10, 64, 10);
        ownBases.put(obbyPos, 1000L);
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.isOwnCrystalPlacement(ownBases, obbyPos.above(), 1500L));
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.isOwnCrystalPlacement(
                ownBases, new net.minecraft.core.BlockPos(14, 65, 14), 1500L));
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.isOwnCrystalPlacement(ownBases, obbyPos.above(), 3000L));

        // Entity hitbox & velocity-envelope exclusion for crystal columns and setup blocks
        AABB standingEnemy = new AABB(10.2, 65.0, 10.2, 10.8, 66.8, 10.8);
        AABB sameBlockCrystal = new AABB(10.0, 65.0, 10.0, 11.0, 67.0, 11.0);
        AABB adjacentClearCrystal = new AABB(11.0, 65.0, 10.0, 12.0, 67.0, 11.0);
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.doesBoxOverlapEntity(sameBlockCrystal, standingEnemy, Vec3.ZERO));
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.doesBoxOverlapEntity(adjacentClearCrystal, standingEnemy, Vec3.ZERO));
        AABB edgeEnemy = new AABB(10.38, 65.0, 10.2, 10.98, 66.8, 10.8);
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.doesBoxOverlapEntity(adjacentClearCrystal, edgeEnemy, Vec3.ZERO));
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.doesBoxOverlapEntity(
                adjacentClearCrystal, standingEnemy, new Vec3(0.25, 0.0, 0.0)));

        // Rule 4: Pearl straight down when high above ground & opponent
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.shouldPearlDown(8, 6.0, 6.0, false));
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.shouldPearlDown(8, 6.0, 6.0, true));
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.shouldPearlDown(3, 6.0, 6.0, false));

        // Rule 5: Rapid crystal spam detection over 1200ms window
        Deque<Long> spawns = new ArrayDeque<>();
        spawns.addLast(1000L);
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.isRapidCrystalSpam(spawns, 1200L));
        spawns.addLast(1300L);
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.isRapidCrystalSpam(spawns, 1500L));
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.isRapidCrystalSpam(spawns, 3000L));

        // Smooth silent rotation math & wrap-around
        float[] straightDown = dev.workutadlc.module.impl.CrystalAuraModule.computeLookAngles(
                new Vec3(0.0, 70.0, 0.0), new Vec3(0.0, 64.0, 0.001));
        assertTrue(straightDown[1] > 88.0f);

        float[] stepWrapped = dev.workutadlc.module.impl.CrystalAuraModule.stepSmoothRotation(
                170.0f, 10.0f, -170.0f, 40.0f, 45.0f, 0.45f, 0.5);
        assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(stepWrapped[0] - 170.0f)) > 5.0f);
        assertTrue(stepWrapped[1] > 10.0f && stepWrapped[1] <= 40.0f);

        // Vanilla explosion damage & protection reduction
        double rawDirect = dev.workutadlc.module.impl.CrystalAuraModule.calculateRawExplosionDamage(0.5, 6.0f, 1.0);
        double rawBlocked = dev.workutadlc.module.impl.CrystalAuraModule.calculateRawExplosionDamage(0.5, 6.0f, 0.25);
        assertTrue(rawDirect > 60.0);
        assertTrue(rawBlocked < rawDirect * 0.4);
        double armored = dev.workutadlc.module.impl.CrystalAuraModule.applyArmorAndProtection(rawDirect, 20.0, 12.0, 16);
        assertTrue(armored > 0.0 && armored < rawDirect * 0.35, "Expected armored < 35% of raw, got " + armored);

        // AutoTotem forced synergy when CrystalAura is active
        assertTrue(AutoTotemModule.isForcedByCrystalAura(true));
        assertFalse(AutoTotemModule.isForcedByCrystalAura(false));

        // Post-kill fire extinguish trigger, item priority scoring & feature toggle
        assertTrue(ca.getFeaturesSetting().getOptions().contains(dev.workutadlc.module.impl.CrystalAuraModule.FEAT_EXTINGUISH));
        assertTrue(ca.getFeaturesSetting().isSelected(dev.workutadlc.module.impl.CrystalAuraModule.FEAT_EXTINGUISH));
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.shouldTriggerKillExtinguish(true, false, 0.0f, 1, false));
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.shouldTriggerKillExtinguish(true, true, 0.0f, 0, false));
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.shouldTriggerKillExtinguish(true, true, 10.0f, 1, false));
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.shouldTriggerKillExtinguish(true, true, 20.0f, 0, true));
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.shouldTriggerKillExtinguish(true, true, 20.0f, 0, false));
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.shouldTriggerKillExtinguish(false, false, 0.0f, 1, true));

        double urgentLootScore = dev.workutadlc.module.impl.CrystalAuraModule.scoreFireExtinguishTarget(0.25, 4.0, 9.0);
        double plainFireScore = dev.workutadlc.module.impl.CrystalAuraModule.scoreFireExtinguishTarget(
                Double.POSITIVE_INFINITY, 0.5, 4.0);
        assertTrue(urgentLootScore > plainFireScore,
                "Expected fire under dropped item (" + urgentLootScore + ") > plain fire (" + plainFireScore + ")");

        // Localization check
        dev.workutadlc.gui.PulseLocalization.Language prevLang = dev.workutadlc.gui.PulseLocalization.getLanguage();
        try {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.RU);
            assertFalse(dev.workutadlc.gui.PulseLocalization.moduleDescription(ca).isBlank());
            assertEquals("Нижняя позиция", dev.workutadlc.gui.PulseLocalization.optionLabel("Low Ground"));
            assertEquals("Подброс ударом", dev.workutadlc.gui.PulseLocalization.optionLabel("Hit Pop"));
            assertEquals("Перка вниз", dev.workutadlc.gui.PulseLocalization.optionLabel("Pearl Down"));
            assertEquals("Щит при спаме", dev.workutadlc.gui.PulseLocalization.optionLabel("Rapid Shield"));
            assertEquals("Тушение огня", dev.workutadlc.gui.PulseLocalization.optionLabel("Extinguish Fire"));
        } finally {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(prevLang);
        }
    }

    @Test
    void killEffectEngineModesLocalizationAndSettingsWorkCorrectly() {
        ModuleManager mm = ModuleManager.getInstance();
        dev.workutadlc.module.impl.KillEffectModule ke = mm.getKillEffect();
        assertNotNull(ke);
        assertEquals(Category.RENDER, ke.getCategory());

        List<String> expectedModes = List.of(
                "Shahed", "TCC Bus", "Prison Realm", "Singularity", "Lightning", "Shockwave",
                "Spirit", "Burn", "Freeze", "Kneel", "Knockout", "Throw", "Telekinesis",
                "Sky Lightning", "Soul Ascent"
        );
        assertEquals(expectedModes, ke.getEffectSetting().getModes());
        assertEquals("Shahed", ke.getEffectSetting().get());

        assertEquals(local.killeffect.EffectMode.SHAHED, local.killeffect.WorkutaDLCKillEffectBridge.resolveMode("Shahed"));
        assertEquals(local.killeffect.EffectMode.PRISON_REALM,
                local.killeffect.WorkutaDLCKillEffectBridge.resolveMode("Prison Realm"));
        assertEquals(local.killeffect.EffectMode.SINGULARITY,
                local.killeffect.WorkutaDLCKillEffectBridge.resolveMode("Singularity"));
        assertEquals(local.killeffect.EffectMode.TELEKINESIS,
                local.killeffect.WorkutaDLCKillEffectBridge.resolveMode("Telekinesis"));
        assertEquals(local.killeffect.EffectMode.SHAHED,
                local.killeffect.WorkutaDLCKillEffectBridge.resolveMode("unknown_mode"));

        dev.workutadlc.gui.PulseLocalization.Language prevLang = dev.workutadlc.gui.PulseLocalization.getLanguage();
        try {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.RU);
            assertEquals("Шахед", dev.workutadlc.gui.PulseLocalization.optionLabel("Shahed"));
            assertEquals("Бусик ТЦК", dev.workutadlc.gui.PulseLocalization.optionLabel("TCC Bus"));
            assertEquals("Тюремное царство", dev.workutadlc.gui.PulseLocalization.optionLabel("Prison Realm"));
            assertEquals("Сингулярность", dev.workutadlc.gui.PulseLocalization.optionLabel("Singularity"));
            assertEquals("Телекинез", dev.workutadlc.gui.PulseLocalization.optionLabel("Telekinesis"));
            assertEquals("Окрас Шахеда", dev.workutadlc.gui.PulseLocalization.settingLabel("Shahed Paint"));
            assertEquals("Вспышка звёзд", dev.workutadlc.gui.PulseLocalization.settingLabel("Star Burst"));
        } finally {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(prevLang);
        }

        assertNotNull(getClass().getClassLoader().getResource("assets/killeffect_java/textures/effect/shahed_blast.png"));
        assertNotNull(getClass().getClassLoader().getResource("assets/killeffect_java/sounds.json"));
        assertNotNull(getClass().getClassLoader().getResource("killeffect.mixins.json"));

        // TCC Bus 3D choreographer timeline across all phases
        var f0 = dev.workutadlc.module.impl.TccBusKillEffect.evaluateTimeline(0.0);
        assertEquals(dev.workutadlc.module.impl.TccBusKillEffect.Phase.APPROACH, f0.phase());
        assertEquals(-12.0, f0.vanX(), 1e-4);
        assertEquals(0.0, f0.doorOpen(), 1e-4);
        assertTrue(f0.targetVisible());
        assertFalse(f0.officersVisible());

        var f1 = dev.workutadlc.module.impl.TccBusKillEffect.evaluateTimeline(1.65);
        assertEquals(dev.workutadlc.module.impl.TccBusKillEffect.Phase.UNLOAD, f1.phase());
        assertEquals(0.0, f1.vanX(), 1e-4);
        assertTrue(f1.doorOpen() > 0.5);
        assertTrue(f1.officersVisible());
        assertTrue(f1.targetVisible());

        var f2 = dev.workutadlc.module.impl.TccBusKillEffect.evaluateTimeline(2.5);
        assertEquals(dev.workutadlc.module.impl.TccBusKillEffect.Phase.GRAB, f2.phase());
        assertTrue(f2.officersVisible());
        assertTrue(f2.targetVisible());

        var f3 = dev.workutadlc.module.impl.TccBusKillEffect.evaluateTimeline(3.9);
        assertEquals(dev.workutadlc.module.impl.TccBusKillEffect.Phase.SHOVE, f3.phase());
        assertFalse(f3.targetVisible());

        var f4 = dev.workutadlc.module.impl.TccBusKillEffect.evaluateTimeline(4.3);
        assertEquals(dev.workutadlc.module.impl.TccBusKillEffect.Phase.DOOR_SLAM, f4.phase());
        assertTrue(f4.doorOpen() < 0.3);
        assertFalse(f4.targetVisible());
        assertFalse(f4.officersVisible());

        var f5 = dev.workutadlc.module.impl.TccBusKillEffect.evaluateTimeline(5.2);
        assertEquals(dev.workutadlc.module.impl.TccBusKillEffect.Phase.DRIVE_AWAY, f5.phase());
        assertTrue(f5.vanX() > 2.0);
        assertFalse(f5.targetVisible());

        var f6 = dev.workutadlc.module.impl.TccBusKillEffect.evaluateTimeline(6.0);
        assertEquals(dev.workutadlc.module.impl.TccBusKillEffect.Phase.DONE, f6.phase());
        assertEquals(0.0f, f6.alpha(), 1e-4f);

        // FakePlayer respawn pause while any kill effect is active
        assertTrue(FakePlayerModule.shouldDelayRespawnForKillEffect(true));
        assertFalse(FakePlayerModule.shouldDelayRespawnForKillEffect(false));
        assertFalse(KillEffectModule.hasActiveEffect());
    }

    @Test
    void auditVisualEnhancementsAndBugfixesHold() {
        ModuleManager mm = ModuleManager.getInstance();

        // New visual modules: SoundESP & TNTTimer
        dev.workutadlc.module.impl.SoundEspModule soundEsp = mm.getSoundEsp();
        dev.workutadlc.module.impl.TntTimerModule tntTimer = mm.getTntTimer();
        assertNotNull(soundEsp);
        assertNotNull(tntTimer);
        assertEquals(Category.RENDER, soundEsp.getCategory());
        assertEquals(Category.RENDER, tntTimer.getCategory());
        assertTrue(soundEsp.getSettings().stream().anyMatch(s -> s.getName().equals("Max Distance")));
        assertTrue(soundEsp.getSettings().stream().anyMatch(s -> s.getName().equals("3D Rings")));
        assertTrue(tntTimer.getSettings().stream().anyMatch(s -> s.getName().equals("Blast Ring")));
        assertTrue(tntTimer.getSettings().stream().anyMatch(s -> s.getName().equals("Creepers")));

        // EntityAnimTracker lifecycle: markSeen, updateAll smoothing, and clear
        dev.workutadlc.render.EntityAnimTracker tracker = new dev.workutadlc.render.EntityAnimTracker();
        long t0 = 1_000_000L;
        tracker.markSeen(42, t0, 18.0f, 90.0f, true);
        assertEquals(1, tracker.size());
        tracker.updateAll(0.016f, t0 + 16L, null);
        dev.workutadlc.render.EntityAnimTracker.Entry entry = tracker.get(42);
        assertNotNull(entry);
        assertTrue(entry.visibility > 0.0f);
        assertEquals(18.0f, entry.smoothHealth, 0.01f);
        assertTrue(entry.hurtFlash > 0.0f);
        for (int i = 0; i < 8; i++) {
            tracker.updateAll(0.05f, t0 + 500L + i * 50L, null);
        }
        assertEquals(0, tracker.size());
        tracker.markSeen(7, t0, 20.0f, 0.0f, false);
        tracker.clear();
        assertEquals(0, tracker.size());

        // Bind null-type safety and modifier-key chord normalization
        Bind invalidNull = new Bind(null, 65, BindMode.TOGGLE, 0);
        assertFalse(invalidNull.isBound());
        Bind modChord = Bind.ofKey(InputConstants.KEY_LSHIFT, BindMode.TOGGLE, Bind.MOD_CTRL);
        assertTrue(modChord.matchesExact(Bind.InputType.KEY, InputConstants.KEY_LSHIFT, Bind.MOD_CTRL | Bind.MOD_SHIFT));

        // Setting validation & quiet updates
        java.util.concurrent.atomic.AtomicBoolean changedFired = new java.util.concurrent.atomic.AtomicBoolean(false);
        dev.workutadlc.module.setting.NumberSetting num = new dev.workutadlc.module.setting.NumberSetting(
                "Speed", "desc", 0.0, 10.0, 0.5, 5.0, ""
        );
        num.setValueQuiet(8.0);
        assertEquals(8.0, num.get(), 1e-4);
        num.setValue(Double.NaN);
        assertEquals(5.0, num.get(), 1e-4);
        num.setValue(Double.POSITIVE_INFINITY);
        assertEquals(5.0, num.get(), 1e-4);

        dev.workutadlc.module.setting.ColorSetting color = new dev.workutadlc.module.setting.ColorSetting(
                "Glow", "desc", 0xFF112233
        );
        color.setValue(0xFF445566);
        assertEquals(0xFF445566, color.get());
        color.setValue(null);
        assertEquals(0xFF112233, color.get());

        dev.workutadlc.module.setting.MultiSelectSetting multi = new dev.workutadlc.module.setting.MultiSelectSetting(
                "Targets", "desc", List.of("Players", "Mobs"), java.util.Set.of("Players")
        );
        multi.setOnChanged(v -> changedFired.set(true));
        multi.setSelectedValuesQuiet(List.of("Players", "Mobs"));
        assertFalse(changedFired.get());
        assertEquals(java.util.Set.of("Players", "Mobs"), multi.get());

        // ChatHelper anti-spoofing and word-boundary matching
        assertTrue(ChatHelperModule.looksLikePlayerChatPrefix("<Steve> hello"));
        assertFalse(ChatHelperModule.looksLikePlayerChatPrefix("[Server] Alex teleported to you"));
        assertTrue(ChatHelperModule.containsWordIgnoreCase("teleported to alex", "Alex"));
        assertFalse(ChatHelperModule.containsWordIgnoreCase("alexander joined", "Alex"));

        // AutoTool effective speed scoring with Efficiency & harvest check
        float eff5 = AutoToolModule.computeEffectiveSpeed(8.0f, 5, true, true);
        float eff0 = AutoToolModule.computeEffectiveSpeed(8.0f, 0, true, true);
        float wrongTool = AutoToolModule.computeEffectiveSpeed(8.0f, 5, false, true);
        assertTrue(eff5 > eff0);
        assertTrue(eff0 > wrongTool);

        // HealthResolver Unicode case-expansion safety (Turkish dotted-I '\u0130')
        assertEquals(1, HealthResolver.indexOfPlayerName("\u0130Player \u2665 20", "Player"));

        // PanicManager mod history detection
        assertTrue(PanicManager.isModHistoryLine(".f add Alex"));
        assertTrue(PanicManager.isModHistoryLine(".config load test"));
        assertTrue(PanicManager.isModHistoryLine(".cfg save"));
        assertTrue(PanicManager.isModHistoryLine(".panic"));
        assertFalse(PanicManager.isModHistoryLine("hello everyone"));

        // PulseLocalization EN reverse lookup for Russian-defined settings and Emotes options
        dev.workutadlc.gui.PulseLocalization.Language prevLang = dev.workutadlc.gui.PulseLocalization.getLanguage();
        try {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.EN);
            assertEquals("Fog", dev.workutadlc.gui.PulseLocalization.settingLabel("\u0422\u0443\u043c\u0430\u043d"));
            assertEquals("FizzCola", dev.workutadlc.gui.PulseLocalization.optionLabel("\u0413\u0430\u0437\u044f\u0432\u0430"));
        } finally {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(prevLang);
        }

        // TriggerBot & AimAssist pause when eating/using any item
        assertTrue(TriggerBotModule.shouldPauseForItemUse(true, false, false, false));
        assertTrue(TriggerBotModule.shouldPauseForItemUse(false, true, false, false));
        assertTrue(TriggerBotModule.shouldPauseForItemUse(false, false, true, true));
        assertFalse(TriggerBotModule.shouldPauseForItemUse(false, false, true, false));
        assertFalse(TriggerBotModule.shouldPauseForItemUse(false, false, false, true));

        assertTrue(AimAssistModule.shouldPauseForItemUse(true, false, false, false));
        assertTrue(AimAssistModule.shouldPauseForItemUse(false, true, false, false));
        assertTrue(AimAssistModule.shouldPauseForItemUse(false, false, true, true));
        assertFalse(AimAssistModule.shouldPauseForItemUse(false, false, true, false));
        assertFalse(AimAssistModule.shouldPauseForItemUse(false, false, false, true));

        // High-resolution effect textures & bilinear .png.mcmeta descriptors
        ClassLoader cl = getClass().getClassLoader();
        for (String name : List.of("bloom.png", "star.png", "ring.png", "snowflake.png")) {
            assertNotNull(cl.getResource("assets/workutadlc/textures/effect/" + name), "Missing " + name);
            assertNotNull(cl.getResource("assets/workutadlc/textures/effect/" + name + ".mcmeta"), "Missing " + name + ".mcmeta");
        }
    }

    @Test
    void serverKillDetectionKillFeedParserAndStringsWorkCorrectly() {
        // 1. RU & EN kill-feed / duel-feed / banner parsing
        var ruFp1 = dev.workutadlc.util.KillFeedParser.parse("\u00a7a\u0412\u044b \u0443\u0431\u0438\u043b\u0438 \u00a7c[VIP] Enemy123", "D1sser", false);
        assertNotNull(ruFp1);
        assertEquals("D1sser", ruFp1.killer());
        assertEquals("Enemy123", ruFp1.victim());
        assertTrue(ruFp1.selfIsKiller());

        var ruFp2 = dev.workutadlc.util.KillFeedParser.parse("\u0412\u044b \u043f\u043e\u0431\u0435\u0434\u0438\u043b\u0438 Enemy123", "D1sser", false);
        assertNotNull(ruFp2);
        assertEquals("Enemy123", ruFp2.victim());
        assertTrue(ruFp2.selfIsKiller());

        var enFp1 = dev.workutadlc.util.KillFeedParser.parse("You killed [MVP+] Enemy123", "D1sser", false);
        assertNotNull(enFp1);
        assertEquals("Enemy123", enFp1.victim());
        assertTrue(enFp1.selfIsKiller());

        var enFp2 = dev.workutadlc.util.KillFeedParser.parse("Eliminated Enemy123", "D1sser", false);
        assertNotNull(enFp2);
        assertEquals("Enemy123", enFp2.victim());
        assertTrue(enFp2.selfIsKiller());

        var ruPassive1 = dev.workutadlc.util.KillFeedParser.parse("Enemy123 \u0431\u044b\u043b \u0443\u0431\u0438\u0442 \u0438\u0433\u0440\u043e\u043a\u043e\u043c [\u0414\u0440\u0430\u043a\u043e\u043d] D1sser", "D1sser", false);
        assertNotNull(ruPassive1);
        assertEquals("D1sser", ruPassive1.killer());
        assertEquals("Enemy123", ruPassive1.victim());
        assertTrue(ruPassive1.selfIsKiller());

        var ruPassive2 = dev.workutadlc.util.KillFeedParser.parse("Enemy123 \u043f\u043e\u0433\u0438\u0431 \u043e\u0442 \u0440\u0443\u043a D1sser", "D1sser", false);
        assertNotNull(ruPassive2);
        assertEquals("D1sser", ruPassive2.killer());
        assertEquals("Enemy123", ruPassive2.victim());

        var enPassive1 = dev.workutadlc.util.KillFeedParser.parse("Enemy123 was slain by D1sser using Sword", "D1sser", false);
        assertNotNull(enPassive1);
        assertEquals("D1sser", enPassive1.killer());
        assertEquals("Enemy123", enPassive1.victim());

        var enPassive2 = dev.workutadlc.util.KillFeedParser.parse("Enemy123 was knocked into the void by D1sser", "D1sser", false);
        assertNotNull(enPassive2);
        assertEquals("D1sser", enPassive2.killer());
        assertEquals("Enemy123", enPassive2.victim());

        var ruActive1 = dev.workutadlc.util.KillFeedParser.parse("\u2694 [PvP] D1sser \u0443\u0431\u0438\u043b \u0438\u0433\u0440\u043e\u043a\u0430 Enemy123", "D1sser", false);
        assertNotNull(ruActive1);
        assertEquals("D1sser", ruActive1.killer());
        assertEquals("Enemy123", ruActive1.victim());

        var ruActive2 = dev.workutadlc.util.KillFeedParser.parse("D1sser \u043e\u0442\u043f\u0440\u0430\u0432\u0438\u043b \u043d\u0430 \u0441\u043f\u0430\u0432\u043d Enemy123", "D1sser", false);
        assertNotNull(ruActive2);
        assertEquals("D1sser", ruActive2.killer());
        assertEquals("Enemy123", ruActive2.victim());

        var enActive = dev.workutadlc.util.KillFeedParser.parse("D1sser defeated Enemy123", "D1sser", false);
        assertNotNull(enActive);
        assertEquals("D1sser", enActive.killer());
        assertEquals("Enemy123", enActive.victim());

        var duelFeed = dev.workutadlc.util.KillFeedParser.parse("D1sser vs Enemy123 \u2764 14.5/20", "D1sser", false);
        assertNotNull(duelFeed);
        assertEquals("D1sser", duelFeed.killer());
        assertEquals("Enemy123", duelFeed.victim());
        assertNull(dev.workutadlc.util.KillFeedParser.parse("Match started: D1sser vs Enemy123", "D1sser", false));

        var winnerRu = dev.workutadlc.util.KillFeedParser.parse("\u041f\u043e\u0431\u0435\u0434\u0438\u0442\u0435\u043b\u044c: D1sser", "D1sser", false);
        assertNotNull(winnerRu);
        assertEquals("D1sser", winnerRu.killer());
        assertTrue(winnerRu.selfIsKiller());

        var winnerEn = dev.workutadlc.util.KillFeedParser.parse("Winner: D1sser", "D1sser", false);
        assertNotNull(winnerEn);
        assertEquals("D1sser", winnerEn.killer());
        assertTrue(winnerEn.selfIsKiller());

        assertTrue(dev.workutadlc.util.KillFeedParser.parse("\u041f\u043e\u0431\u0435\u0434\u0430!", "D1sser", false).selfIsKiller());
        assertTrue(dev.workutadlc.util.KillFeedParser.parse("Victory!", "D1sser", false).selfIsKiller());

        // Anti-spoof & self-death rejection
        assertNull(dev.workutadlc.util.KillFeedParser.parse("<Steve> D1sser \u0443\u0431\u0438\u043b Enemy123", "D1sser", false));
        assertNull(dev.workutadlc.util.KillFeedParser.parse("[G] Steve: D1sser killed Enemy123", "D1sser", false));
        assertNull(dev.workutadlc.util.KillFeedParser.parse("D1sser killed Enemy123", "D1sser", true));
        assertNull(dev.workutadlc.util.KillFeedParser.parse("\u0412\u044b \u0443\u043c\u0435\u0440\u043b\u0438", "D1sser", false));
        assertNull(dev.workutadlc.util.KillFeedParser.parse("D1sser \u0431\u044b\u043b \u0443\u0431\u0438\u0442 \u0438\u0433\u0440\u043e\u043a\u043e\u043c Enemy123", "D1sser", false));

        // 2. Teleport vs Ender Pearl vs Spectator kill discrimination
        assertFalse(KillEffectModule.shouldTriggerTeleportKill(true, 30.0 * 30.0, 20.0f, 15.0f, 20.0f, false, false, false, 400L));
        assertTrue(KillEffectModule.shouldTriggerTeleportKill(true, 22.0 * 22.0, 4.0f, 20.0f, 20.0f, false, false, false, 400L));
        assertTrue(KillEffectModule.shouldTriggerTeleportKill(true, 0.0, 8.0f, 8.0f, 20.0f, true, false, false, 400L));
        assertTrue(KillEffectModule.shouldTriggerTeleportKill(true, 18.0 * 18.0, 20.0f, 20.0f, 20.0f, false, false, true, 400L));
        assertTrue(KillEffectModule.shouldTriggerTeleportKill(true, 60.0 * 60.0, 20.0f, 20.0f, 20.0f, false, false, false, 400L));
        assertFalse(KillEffectModule.shouldTriggerTeleportKill(false, 25.0 * 25.0, 4.0f, 20.0f, 20.0f, true, false, true, 9000L));

        // 3. Vanish/despawn discrimination
        assertTrue(KillEffectModule.shouldTriggerVanishKill(false, 5.0 * 5.0, 300L, 300L, true, false, 10.0f));
        assertFalse(KillEffectModule.shouldTriggerVanishKill(true, 5.0 * 5.0, 300L, 300L, false, true, 4.0f));
        assertFalse(KillEffectModule.shouldTriggerVanishKill(false, 40.0 * 40.0, 300L, 300L, false, true, 4.0f));
        assertFalse(KillEffectModule.shouldTriggerVanishKill(false, 6.0 * 6.0, 5000L, 400L, true, true, 4.0f));
        assertTrue(KillEffectModule.shouldTriggerVanishKill(false, 8.0 * 8.0, 5000L, 500L, false, true, 16.0f));

        // 4. Localization & KillEffect new settings
        KillEffectModule ke = ModuleManager.getInstance().getKillEffect();
        assertNotNull(ke);
        assertTrue(ke.getSettings().stream().anyMatch(s -> s.getName().equals("Server Detect")));
        assertTrue(ke.getSettings().stream().anyMatch(s -> s.getName().equals("Chat Kill Feed")));
        assertTrue(ke.getSettings().stream().anyMatch(s -> s.getName().equals("Only My Kills")));

        dev.workutadlc.gui.PulseLocalization.Language prevLang = dev.workutadlc.gui.PulseLocalization.getLanguage();
        try {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.RU);
            assertEquals("\u0414\u0435\u0442\u0435\u043a\u0442 \u0422\u041f / \u0438\u0441\u0447\u0435\u0437\u043d.",
                    dev.workutadlc.gui.PulseLocalization.settingLabel("Server Detect"));
            assertEquals("\u041a\u0438\u043b\u043b-\u0447\u0430\u0442 / \u0442\u0438\u0442\u043b\u044b",
                    dev.workutadlc.gui.PulseLocalization.settingLabel("Chat Kill Feed"));
            assertEquals("\u0422\u043e\u043b\u044c\u043a\u043e \u043c\u043e\u0438 \u043a\u0438\u043b\u043b\u044b",
                    dev.workutadlc.gui.PulseLocalization.settingLabel("Only My Kills"));
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.EN);
            assertEquals("Server Detect", dev.workutadlc.gui.PulseLocalization.settingLabel("Server Detect"));
            assertEquals("Chat Kill Feed", dev.workutadlc.gui.PulseLocalization.settingLabel("Chat Kill Feed"));
            assertEquals("Only My Kills", dev.workutadlc.gui.PulseLocalization.settingLabel("Only My Kills"));
        } finally {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(prevLang);
        }
    }

    @Test
    void emotesMusicNoRenderListsAmbienceVisibilityAndFogFixesWorkCorrectly() {
        ModuleManager mm = ModuleManager.getInstance();

        // 1. Emotes music initial volume never drops to 0 when volume setting > 0
        assertTrue(dev.workutadlc.module.impl.EmotesModule.computeInitialMusicVolume(0.75f, 0.0f) > 0.0f);
        assertEquals(0.75f, dev.workutadlc.module.impl.EmotesModule.computeInitialMusicVolume(0.75f, 1.0f), 1e-5f);
        assertEquals(0.0f, dev.workutadlc.module.impl.EmotesModule.computeInitialMusicVolume(0.0f, 1.0f), 1e-5f);

        // 2. Ambience: only Theme & Custom modes; color pickers visible only when Custom is active
        AmbienceModule amb = mm.getAmbience();
        assertEquals(List.of("Theme", "Custom"), amb.getModeSetting().getModes());
        String prevAmbMode = amb.getModeSetting().get();
        try {
            amb.getModeSetting().setValueQuiet("Theme");
            var c1 = amb.getSettings().stream().filter(s -> s.getName().equals("\u041f\u0435\u0440\u0432\u044b\u0439 \u0446\u0432\u0435\u0442")).findFirst().orElseThrow();
            var c2 = amb.getSettings().stream().filter(s -> s.getName().equals("\u0412\u0442\u043e\u0440\u043e\u0439 \u0446\u0432\u0435\u0442")).findFirst().orElseThrow();
            assertFalse(c1.isVisible());
            assertFalse(c2.isVisible());

            amb.getModeSetting().setValueQuiet("Custom");
            assertTrue(c1.isVisible());
            assertTrue(c2.isVisible());
            assertEquals(0xFF112233, AmbienceModule.computeLiveColor("Custom", 0xFF112233, 0xFF445566, 1.0, 1000L, 0xFFABCDEF));
        } finally {
            amb.getModeSetting().setValueQuiet(prevAmbMode);
        }

        // 3. Weather fog override: negative vanilla rainFogMultiplier shift (-160m) must be overridden by Ambience fog
        boolean prevAmbEnabled = amb.isRawEnabled();
        try {
            amb.setEnabledQuiet(true);
            net.minecraft.client.renderer.fog.FogData fog = new net.minecraft.client.renderer.fog.FogData();
            fog.environmentalStart = -160.0f;
            fog.environmentalEnd = 48.0f;
            amb.applyFog(fog, null);
            assertTrue(fog.environmentalStart >= 0.0f, "Expected non-negative fog start, got " + fog.environmentalStart);
            assertTrue(fog.environmentalEnd > fog.environmentalStart);
        } finally {
            amb.setEnabledQuiet(prevAmbEnabled);
        }

        // 4. NoRender MultiSelect lists, conditional settings, and sound volume reducer
        dev.workutadlc.module.impl.NoRenderModule nr = mm.getNoRender();
        assertNotNull(nr.getRemoveSetting());
        assertNotNull(nr.getQuietSoundsSetting());
        assertTrue(nr.hideCrystalParticles());
        var camDist = nr.getSettings().stream().filter(s -> s.getName().equals("Camera Dist")).findFirst().orElseThrow();
        var soundVol = nr.getSettings().stream().filter(s -> s.getName().equals("Sound Volume")).findFirst().orElseThrow();
        assertEquals(nr.isCameraClip(), camDist.isVisible());
        assertTrue(soundVol.isVisible());

        assertTrue(dev.workutadlc.module.impl.NoRenderModule.matchesQuietSoundCategory("entity.generic.explode", java.util.Set.of("Crystals")));
        assertTrue(dev.workutadlc.module.impl.NoRenderModule.matchesQuietSoundCategory("item.trident.throw", java.util.Set.of("Trident")));
        assertTrue(dev.workutadlc.module.impl.NoRenderModule.matchesQuietSoundCategory("entity.ender_pearl.throw", java.util.Set.of("Pearls")));
        assertTrue(dev.workutadlc.module.impl.NoRenderModule.matchesQuietSoundCategory("item.totem.use", java.util.Set.of("Totems")));
        assertTrue(dev.workutadlc.module.impl.NoRenderModule.matchesQuietSoundCategory("item.shield.block", java.util.Set.of("Shield / Mace")));
        assertTrue(dev.workutadlc.module.impl.NoRenderModule.matchesQuietSoundCategory("weather.rain.above", java.util.Set.of("Weather / Thunder")));
        assertFalse(dev.workutadlc.module.impl.NoRenderModule.matchesQuietSoundCategory("entity.generic.explode", java.util.Set.of("Pearls")));

        boolean prevNrEnabled = nr.isRawEnabled();
        try {
            nr.setEnabledQuiet(true);
            assertEquals(0.25f, nr.getSoundVolumeMultiplier(net.minecraft.resources.Identifier.withDefaultNamespace("entity.generic.explode")), 1e-4f);
            assertEquals(1.0f, nr.getSoundVolumeMultiplier(net.minecraft.resources.Identifier.fromNamespaceAndPath("workutadlc", "emote_combo")), 1e-4f);
        } finally {
            nr.setEnabledQuiet(prevNrEnabled);
        }

        // 5. Legacy NoRender & Ambience config deserialization + missing-module reset
        JsonObject legacySnap = new JsonObject();
        JsonObject mods = new JsonObject();
        JsonObject legacyNr = new JsonObject();
        legacyNr.addProperty("enabled", true);
        JsonObject legacyNrSettings = new JsonObject();
        legacyNrSettings.addProperty("No Fog", true);
        legacyNrSettings.addProperty("Camera Clip", false);
        legacyNr.add("settings", legacyNrSettings);
        mods.add("no_render", legacyNr);

        JsonObject legacyAmb = new JsonObject();
        legacyAmb.addProperty("enabled", false);
        JsonObject legacyAmbSettings = new JsonObject();
        legacyAmbSettings.addProperty("\u0420\u0435\u0436\u0438\u043c", "Gradient");
        legacyAmb.add("settings", legacyAmbSettings);
        mods.add("ambience", legacyAmb);
        legacySnap.add("modules", mods);

        JsonObject before = PulseConfig.getInstance().serialize(false);
        try {
            PulseConfig.getInstance().deserialize(legacySnap, false);
            assertTrue(nr.hideFog());
            assertFalse(nr.isCameraClip());
            assertFalse(camDist.isVisible());
            assertTrue(nr.hideCrystalParticles());
            assertEquals("Custom", amb.getModeSetting().get());
        } finally {
            PulseConfig.getInstance().deserialize(before, false);
        }

        // 6. Localization checks for new NoRender/Ambience options & settings
        dev.workutadlc.gui.PulseLocalization.Language prevLang = dev.workutadlc.gui.PulseLocalization.getLanguage();
        try {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.RU);
            assertEquals("\u0423\u0431\u0440\u0430\u0442\u044c", dev.workutadlc.gui.PulseLocalization.settingLabel("Remove"));
            assertEquals("\u0422\u0438\u0445\u0438\u0435 \u0437\u0432\u0443\u043a\u0438", dev.workutadlc.gui.PulseLocalization.settingLabel("Quiet Sounds"));
            assertEquals("\u0421\u0432\u043e\u0439 \u0446\u0432\u0435\u0442", dev.workutadlc.gui.PulseLocalization.optionLabel("Custom"));
            assertEquals("\u041f\u0430\u0440\u0442\u0438\u043a\u043b\u044b \u043a\u0440\u0438\u0441\u0442\u0430\u043b\u043b\u043e\u0432", dev.workutadlc.gui.PulseLocalization.optionLabel("Crystal Particles"));
        } finally {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(prevLang);
        }
    }

    @Test
    void rocketMaceElyHelperPrisonRealmAndAvatarWork() throws Exception {
        ModuleManager mm = ModuleManager.getInstance();

        // 1. SilentRotationManager 3D geometry & closestPointOnBox
        assertTrue(dev.workutadlc.util.SilentRotationManager.computeAngle3D(0.0f, 85.0f, 175.0f, 85.0f) < 12.0f);
        assertEquals(90.0f, dev.workutadlc.util.SilentRotationManager.computeAngle3D(0.0f, 0.0f, 90.0f, 0.0f), 0.1f);
        net.minecraft.world.phys.Vec3 clampedPt = dev.workutadlc.util.SilentRotationManager.closestPointOnBox(
                new net.minecraft.world.phys.Vec3(5.0, 2.0, -3.0),
                new net.minecraft.world.phys.AABB(0.0, 0.0, 0.0, 2.0, 1.8, 2.0)
        );
        assertEquals(2.0, clampedPt.x, 1e-4);
        assertEquals(1.8, clampedPt.y, 1e-4);
        assertEquals(0.0, clampedPt.z, 1e-4);

        // 2. MaceHelper "Ely Helper" 3-block vertical / 1.5-block X-Z rules & re-equip
        MaceHelperModule mh = mm.getMaceHelper();
        assertNotNull(mh.getSettings().stream().filter(s -> s.getName().equals("Ely Helper")).findFirst().orElse(null));
        assertTrue(MaceHelperModule.isInElyHelperZone(10.0, 66.8, 10.0, 10.0, 64.0, 10.0));
        assertTrue(MaceHelperModule.isInElyHelperZone(11.5, 67.0, 8.5, 10.0, 64.0, 10.0));
        assertFalse(MaceHelperModule.isInElyHelperZone(11.6, 66.0, 10.0, 10.0, 64.0, 10.0));
        assertFalse(MaceHelperModule.isInElyHelperZone(10.0, 67.1, 10.0, 10.0, 64.0, 10.0));
        assertFalse(MaceHelperModule.isInElyHelperZone(10.0, 63.9, 10.0, 10.0, 64.0, 10.0));
        assertTrue(MaceHelperModule.shouldReEquipElytra(true, true, 0.45, 66.0, 65.0, false, 3));
        assertFalse(MaceHelperModule.shouldReEquipElytra(true, true, 0.45, 65.0, 65.0, true, 3));

        dev.workutadlc.gui.PulseLocalization.Language prevLang = dev.workutadlc.gui.PulseLocalization.getLanguage();
        try {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.RU);
            assertEquals("Ely \u0425\u0435\u043b\u043f\u0435\u0440", dev.workutadlc.gui.PulseLocalization.settingLabel("Ely Helper"));
        } finally {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(prevLang);
        }

        // 3. Reworked PrisonRealmKillEffect timeline across all 5 phases + KillEffect routing
        var ke = mm.getKillEffect();
        assertTrue(ke.getEffectSetting().getModes().contains(KillEffectModule.MODE_PRISON_REALM));

        var fSummon = dev.workutadlc.module.impl.PrisonRealmKillEffect.evaluateTimeline(0.4);
        assertEquals(dev.workutadlc.module.impl.PrisonRealmKillEffect.Phase.SUMMON, fSummon.phase());
        assertTrue(fSummon.targetVisible());
        var fBind = dev.workutadlc.module.impl.PrisonRealmKillEffect.evaluateTimeline(1.5);
        assertEquals(dev.workutadlc.module.impl.PrisonRealmKillEffect.Phase.BIND, fBind.phase());
        assertTrue(fBind.faceExpand() > 0.8 && fBind.tendrilProgress() > 0.5);
        var fSeal = dev.workutadlc.module.impl.PrisonRealmKillEffect.evaluateTimeline(2.8);
        assertEquals(dev.workutadlc.module.impl.PrisonRealmKillEffect.Phase.SEAL, fSeal.phase());
        assertTrue(fSeal.targetScale() < 0.7);
        var fSlam = dev.workutadlc.module.impl.PrisonRealmKillEffect.evaluateTimeline(3.55);
        assertEquals(dev.workutadlc.module.impl.PrisonRealmKillEffect.Phase.SLAM, fSlam.phase());
        assertTrue(fSlam.faceExpand() < 0.1 && fSlam.slamShock() > 0.4);
        var fSettle = dev.workutadlc.module.impl.PrisonRealmKillEffect.evaluateTimeline(5.0);
        assertEquals(dev.workutadlc.module.impl.PrisonRealmKillEffect.Phase.SETTLE, fSettle.phase());
        assertTrue(fSettle.alpha() < 0.7f);
        assertEquals(
                dev.workutadlc.module.impl.PrisonRealmKillEffect.Phase.DONE,
                dev.workutadlc.module.impl.PrisonRealmKillEffect.evaluateTimeline(6.0).phase()
        );

        // 4. Client volumetric avatar resources & fabric.mod.json icon
        ClassLoader cl = BindAndModuleTest.class.getClassLoader();
        assertNotNull(cl.getResource("assets/workutadlc/icon.png"));
        assertNotNull(cl.getResource("assets/workutadlc/textures/gui/client_avatar.png"));
        assertNotNull(cl.getResource("assets/workutadlc/textures/gui/client_avatar.png.mcmeta"));
        try (var in = cl.getResourceAsStream("fabric.mod.json")) {
            assertNotNull(in);
            String modJson = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(modJson.contains("\"icon\": \"assets/workutadlc/icon.png\""));
        }

        // 5. FakePlayer singleplayer respawn logic (client death / server confirmation / KillEffect delay)
        assertTrue(FakePlayerModule.shouldRespawnServerMannequin(false, false, false, 0, false, false, false));
        assertTrue(FakePlayerModule.shouldRespawnServerMannequin(false, true, true, 0, true, false, false));
        assertTrue(FakePlayerModule.shouldRespawnServerMannequin(false, true, true, 0, false, true, false));
        assertFalse(FakePlayerModule.shouldRespawnServerMannequin(false, true, true, 0, true, false, true));
        assertFalse(FakePlayerModule.shouldRespawnServerMannequin(false, true, true, 0, false, false, false));
        assertFalse(FakePlayerModule.shouldRespawnServerMannequin(true, true, true, 0, true, true, false));
        assertFalse(FakePlayerModule.shouldRespawnServerMannequin(false, true, true, 5, true, true, false));

        // 6. Vanilla nametag suppression when NameTags is enabled (respects stealth & Avatar filter)
        assertTrue(NameTagsModule.shouldHideVanillaNameTag(true, false, true));
        assertFalse(NameTagsModule.shouldHideVanillaNameTag(false, false, true));
        assertFalse(NameTagsModule.shouldHideVanillaNameTag(true, true, true));
        assertFalse(NameTagsModule.shouldHideVanillaNameTag(true, false, false));

        // 7. Ambience "Музыка в мире" (Music in World) settings, 3D anchor math & LyricContext
        AmbienceModule amb = mm.getAmbience();
        var worldMusic = (dev.workutadlc.module.setting.BooleanSetting) amb.getSettings().stream()
                .filter(s -> s.getName().equals("\u041c\u0443\u0437\u044b\u043a\u0430 \u0432 \u043c\u0438\u0440\u0435"))
                .findFirst().orElseThrow();
        var lyricDist = amb.getSettings().stream()
                .filter(s -> s.getName().equals("\u0414\u0438\u0441\u0442\u0430\u043d\u0446\u0438\u044f \u0442\u0435\u043a\u0441\u0442\u0430"))
                .findFirst().orElseThrow();
        boolean prevWm = worldMusic.get();
        try {
            worldMusic.setValue(false);
            assertFalse(lyricDist.isVisible());
            worldMusic.setValue(true);
            assertTrue(lyricDist.isVisible());
        } finally {
            worldMusic.setValue(prevWm);
        }

        net.minecraft.world.phys.Vec3 anchor = AmbienceModule.computeTargetLyricAnchor(
                new net.minecraft.world.phys.Vec3(0.0, 65.0, 0.0),
                new org.joml.Quaternionf(),
                5.5,
                0.4
        );
        assertEquals(0.0, anchor.x, 1e-4);
        assertEquals(65.4, anchor.y, 1e-4);
        assertEquals(-5.5, anchor.z, 1e-4);

        int frontCol = AmbienceModule.computeExtrusionLayerColor(0xFFEC4899, 0xFF8B5CF6, 0, 5, 1.0f);
        int backCol = AmbienceModule.computeExtrusionLayerColor(0xFFEC4899, 0xFF8B5CF6, 5, 5, 1.0f);
        assertTrue((frontCol & 0xFF000000) == 0xFF000000);
        assertNotEquals(frontCol, backCol);

        var ctx = dev.workutadlc.media.MediaPlayerService.resolveLyricContext(
                java.util.List.of(
                        new dev.workutadlc.media.MediaPlayerService.LyricLine(1000L, "Line 1"),
                        new dev.workutadlc.media.MediaPlayerService.LyricLine(3000L, "Line 2"),
                        new dev.workutadlc.media.MediaPlayerService.LyricLine(6000L, "Line 3")
                ),
                java.util.List.of(),
                3200L, 10000L, "Song", "Artist", true, true
        );
        assertEquals("Line 1", ctx.prevLine());
        assertEquals("Line 2", ctx.currentLine());
        assertEquals("Line 3", ctx.nextLine());

        dev.workutadlc.gui.PulseLocalization.Language prevL = dev.workutadlc.gui.PulseLocalization.getLanguage();
        try {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.EN);
            assertEquals("Music in World", dev.workutadlc.gui.PulseLocalization.settingLabel("\u041c\u0443\u0437\u044b\u043a\u0430 \u0432 \u043c\u0438\u0440\u0435"));
        } finally {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(prevL);
        }

        // 8. Word-by-word timed lyrics (Enhanced LRC + LyricsPlus JSON + active word highlight colors)
        var regularLrc = dev.workutadlc.media.MediaPlayerService.parseLrc("[00:10.00]Plain line\n[00:12.00]Next line");
        assertEquals(2, regularLrc.size());
        assertFalse(regularLrc.getFirst().hasWordSync());

        var enhancedLrc = dev.workutadlc.media.MediaPlayerService.parseLrc(
                "[00:12.00]<00:12.00>Hello <00:12.50>world <00:13.20>now\n[00:15.00]<00:15.00>Done"
        );
        assertEquals(2, enhancedLrc.size());
        assertTrue(enhancedLrc.getFirst().hasWordSync());
        assertEquals("Hello world now", enhancedLrc.getFirst().text());
        assertEquals(3, enhancedLrc.getFirst().words().size());
        assertEquals(12_000L, enhancedLrc.getFirst().words().get(0).startMs());
        assertEquals(12_500L, enhancedLrc.getFirst().words().get(0).endMs());
        assertEquals("world ", enhancedLrc.getFirst().words().get(1).text());

        String samplePlusJson = """
                {
                  "type": "Word",
                  "metadata": { "title": "Blinding Lights", "artist": "The Weeknd" },
                  "lyrics": [
                    {
                      "time": 27395,
                      "duration": 1565,
                      "text": "I been tryna call",
                      "syllabus": [
                        { "time": 27395, "duration": 154, "text": "I " },
                        { "time": 27549, "duration": 191, "text": "been " },
                        { "time": 27740, "duration": 337, "text": "tryna " },
                        { "time": 28077, "duration": 883, "text": "call" }
                      ]
                    },
                    {
                      "time": 30189,
                      "duration": 1200,
                      "text": "Next line",
                      "syllabus": [
                        { "time": 30189, "duration": 1200, "text": "Next line" }
                      ]
                    }
                  ]
                }
                """;
        var plusData = dev.workutadlc.media.MediaPlayerService.parseLyricsPlusJson(samplePlusJson, "Blinding Lights", "The Weeknd");
        assertNotNull(plusData);
        assertTrue(dev.workutadlc.media.MediaPlayerService.hasAnyWordSync(plusData));
        assertEquals(4, plusData.synced().getFirst().words().size());

        var wordCtx = dev.workutadlc.media.MediaPlayerService.resolveLyricContext(
                plusData.synced(), List.of(), 27_600L, 180_000L, "Blinding Lights", "The Weeknd", true, true
        );
        assertTrue(wordCtx.hasWordSync());
        assertEquals("I been tryna call", wordCtx.currentLine());
        var words = wordCtx.currentWords();
        assertTrue(dev.workutadlc.media.MediaPlayerService.evaluateWordProgress(words.get(0), 27_800L, 0L) >= 1.0f);
        float activeProg = dev.workutadlc.media.MediaPlayerService.evaluateWordProgress(words.get(2), 27_850L, 0L);
        assertTrue(activeProg >= 0.0f && activeProg < 1.0f);
        assertTrue(dev.workutadlc.media.MediaPlayerService.evaluateWordProgress(words.get(3), 27_850L, 0L) < 0.0f);

        int activeFront = AmbienceModule.computeWordExtrusionColor(0xFFEC4899, 0xFF8B5CF6, 0, 5, activeProg, 1.0f);
        int upcomingFront = AmbienceModule.computeWordExtrusionColor(0xFFEC4899, 0xFF8B5CF6, 0, 5, -1.0f, 1.0f);
        assertTrue((activeFront >>> 24) > (upcomingFront >>> 24));

        // 9. Rockstar random 3D world lyric spawn
        var randSpawn = AmbienceModule.computeRandomLyricSpawn(
                new net.minecraft.world.phys.Vec3(0.0, 65.0, 0.0),
                new org.joml.Quaternionf(),
                7.0, 30.0, 1.0, 1.5, 5.0, 1.1f
        );
        double spawnHorizDist = Math.hypot(randSpawn.worldPos().x, randSpawn.worldPos().z);
        assertEquals(7.0, spawnHorizDist, 1e-3);
        assertEquals(66.5, randSpawn.worldPos().y, 1e-4);
        assertTrue(randSpawn.worldPos().z < 0.0);

        // 10. Frustum-fitted 3D world lyric placement (F1 viewport bounds + F5 player exclusion)
        org.joml.Matrix4f persp16x9 = new org.joml.Matrix4f().perspective((float) Math.toRadians(70.0), 16.0f / 9.0f, 0.05f, 1000.0f);
        double[] tan16x9 = AmbienceModule.extractFrustumTangents(persp16x9, 70.0f, 1920, 1080);
        assertEquals(Math.tan(Math.toRadians(35.0)) * (16.0 / 9.0), tan16x9[0], 1e-3);
        assertEquals(Math.tan(Math.toRadians(35.0)), tan16x9[1], 1e-3);

        // Vulkan negative Y-flip projection must give identical positive tangents
        org.joml.Matrix4f perspVulkan = new org.joml.Matrix4f(persp16x9).m11(-persp16x9.m11());
        double[] tanVulkan = AmbienceModule.extractFrustumTangents(perspVulkan, 70.0f, 1920, 1080);
        assertEquals(tan16x9[0], tanVulkan[0], 1e-4);
        assertEquals(tan16x9[1], tanVulkan[1], 1e-4);

        org.joml.Matrix4f persp4x3 = new org.joml.Matrix4f().perspective((float) Math.toRadians(90.0), 4.0f / 3.0f, 0.05f, 1000.0f);
        double[] tan4x3 = AmbienceModule.extractFrustumTangents(persp4x3, 90.0f, 1024, 768);
        assertEquals(4.0 / 3.0, tan4x3[0], 1e-3);
        assertEquals(1.0, tan4x3[1], 1e-3);

        double[] tanFallback = AmbienceModule.extractFrustumTangents(new org.joml.Matrix4f().identity(), 90.0f, 1920, 1080);
        assertEquals(16.0 / 9.0, tanFallback[0], 1e-3);
        assertEquals(1.0, tanFallback[1], 1e-3);

        net.minecraft.world.phys.Vec3 camOrigin = new net.minecraft.world.phys.Vec3(0.0, 65.6, 0.0);
        org.joml.Quaternionf[] camOrientations = {
                new org.joml.Quaternionf(),
                new org.joml.Quaternionf().rotateX((float) Math.toRadians(-35.0)),
                new org.joml.Quaternionf().rotateX((float) Math.toRadians(35.0))
        };
        double[][] lyricSizes = {
                {60.0, 20.0, 6.0, 0.044f, 7.0},
                {150.0, 32.0, 7.0, 0.044f * 1.4f, 6.0},
                {240.0, 44.0, 8.0, 0.044f * 2.5f, 3.5}
        };
        for (org.joml.Quaternionf q : camOrientations) {
            org.joml.Vector3f r = new org.joml.Vector3f(1.0f, 0.0f, 0.0f).rotate(q).normalize();
            org.joml.Vector3f u = new org.joml.Vector3f(0.0f, 1.0f, 0.0f).rotate(q).normalize();
            org.joml.Vector3f f = AmbienceModule.computeCameraForward(q);
            for (double[] sz : lyricSizes) {
                for (int side : new int[]{-1, 1}) {
                    for (double roll = 0.0; roll <= 1.0; roll += 0.5) {
                        var sp = AmbienceModule.computeFittedLyricSpawn(
                                camOrigin, q, tan16x9[0], tan16x9[1],
                                sz[4], (float) sz[3], sz[0], sz[1], sz[2],
                                null, side, roll, roll, roll, 1.0 - roll, roll, 1.0
                        );
                        double ps = sz[3] * sp.scaleMul();
                        var box = AmbienceModule.projectTextBoxToNdc(
                                sp.worldPos(), sp.yawDeg(),
                                0.5 * sz[0] * ps, 0.5 * sz[1] * ps + 0.08, 0.5 * sz[2] * ps,
                                camOrigin, r, u, f, tan16x9[0], tan16x9[1]
                        );
                        assertNotNull(box);
                        assertTrue(box.isInside(AmbienceModule.SAFE_VIEWPORT_NDC),
                                "FP box escaped safe viewport: " + box);
                    }
                }
            }
        }

        // Third-person back (looking forward at player 4m ahead) and front (looking back at player 4m ahead)
        org.joml.Quaternionf[] tpOrients = {
                new org.joml.Quaternionf(),
                new org.joml.Quaternionf().rotateY((float) Math.toRadians(180.0))
        };
        for (org.joml.Quaternionf q : tpOrients) {
            org.joml.Vector3f r = new org.joml.Vector3f(1.0f, 0.0f, 0.0f).rotate(q).normalize();
            org.joml.Vector3f u = new org.joml.Vector3f(0.0f, 1.0f, 0.0f).rotate(q).normalize();
            org.joml.Vector3f f = AmbienceModule.computeCameraForward(q);
            double px = camOrigin.x + f.x * 4.0;
            double py = camOrigin.y - 1.2;
            double pz = camOrigin.z + f.z * 4.0;
            AmbienceModule.ProjectedBox playerEx = AmbienceModule.projectAabbToNdc(
                    px - 0.75, py - 0.10, pz - 0.75,
                    px + 0.75, py + 2.28, pz + 0.75,
                    camOrigin, r, u, f, tan16x9[0], tan16x9[1], 0.06
            );
            assertNotNull(playerEx);

            for (double[] sz : lyricSizes) {
                for (double zRoll : new double[]{0.10, 0.55}) {
                    for (int side : new int[]{-1, 1}) {
                        var sp = AmbienceModule.computeFittedLyricSpawn(
                                camOrigin, q, tan16x9[0], tan16x9[1],
                                7.0, (float) sz[3], sz[0], sz[1], sz[2],
                                playerEx, side, zRoll, 0.5, 0.5, 0.5, 0.5, 1.0
                        );
                        double ps = sz[3] * sp.scaleMul();
                        var box = AmbienceModule.projectTextBoxToNdc(
                                sp.worldPos(), sp.yawDeg(),
                                0.5 * sz[0] * ps, 0.5 * sz[1] * ps + 0.08, 0.5 * sz[2] * ps,
                                camOrigin, r, u, f, tan16x9[0], tan16x9[1]
                        );
                        assertNotNull(box);
                        assertTrue(box.isInside(AmbienceModule.SAFE_VIEWPORT_NDC),
                                "TP box escaped safe viewport: " + box);
                        assertFalse(box.intersects(playerEx.ndc()),
                                "TP box overlapped player exclusion: box=" + box + " ex=" + playerEx.ndc());
                        double spawnVz = (sp.worldPos().x - camOrigin.x) * f.x
                                + (sp.worldPos().y - camOrigin.y) * f.y
                                + (sp.worldPos().z - camOrigin.z) * f.z;
                        assertTrue(spawnVz > playerEx.maxVz(),
                                "TP text spawned in front of player: vz=" + spawnVz + " maxVz=" + playerEx.maxVz());
                    }
                }
            }
        }

        // 11. KillAura (Spookytime/Funtime/Holyworld/Reallyworld/Shard) + ElytraTarget (Resolver + RocketMace sync) + Localization
        var ka = mm.getKillAura();
        var et = mm.getElytraTarget();
        assertNotNull(ka);
        assertNotNull(et);
        assertEquals(Category.COMBAT, ka.getCategory());
        assertEquals(Category.COMBAT, et.getCategory());
        assertEquals(List.of("Spookytime", "Funtime", "Holyworld", "Reallyworld", "Shard"), ka.getRotationSetting().getModes());

        double sVal = Math.clamp(0.5, 0.05, 2.0) * 0.6 + 0.2;
        double expectedGcd = sVal * sVal * sVal * 1.2;
        for (String rotMode : ka.getRotationSetting().getModes()) {
            float[] step = dev.workutadlc.module.impl.KillAuraModule.computeRotationStep(
                    rotMode, 10.0f, 5.0f, 60.0f, 25.0f, 0.95f, 0.5, 17L
            );
            assertTrue(Float.isFinite(step[0]) && Float.isFinite(step[1]));
            assertTrue(step[0] > 10.0f, "Expected yaw to converge right for mode " + rotMode);
            assertTrue(step[1] > 5.0f && step[1] <= 89.0f, "Expected pitch to converge down for mode " + rotMode);
            double remYaw = Math.abs((step[0] - 10.0f) % expectedGcd);
            assertTrue(remYaw < 1e-3 || Math.abs(remYaw - expectedGcd) < 1e-3, "Expected GCD-quantized step for " + rotMode);

            float convergeYaw = 10.0f;
            float convergePitch = 5.0f;
            for (int i = 0; i < 160; i++) {
                float[] next = dev.workutadlc.module.impl.KillAuraModule.computeRotationStep(
                        rotMode, convergeYaw, convergePitch, 60.0f, 25.0f, 0.95f, 0.5, 17L + i,
                        2.0f, 99, false
                );
                assertTrue(Float.isFinite(next[0]) && Float.isFinite(next[1]));
                convergeYaw = next[0];
                convergePitch = next[1];
            }
            assertTrue(Math.abs(60.0f - convergeYaw) < 3.0f, "Mode " + rotMode + " did not converge yaw: " + convergeYaw);
            assertTrue(Math.abs(25.0f - convergePitch) < 3.0f, "Mode " + rotMode + " did not converge pitch: " + convergePitch);
        }

        // Reallyworld (Grim+Matrix): default snap locks in 1 tick when attack-ready, capped tracking otherwise
        float[] rwSnap = dev.workutadlc.module.impl.KillAuraModule.computeRotationStep(
                "Reallyworld", 10.0f, 5.0f, 60.0f, 25.0f, 0.95f, 0.5, 17L
        );
        assertEquals(60.0f, rwSnap[0], 0.5f);
        assertEquals(25.0f, rwSnap[1], 0.5f);
        float[] rwTrack = dev.workutadlc.module.impl.KillAuraModule.computeRotationStep(
                "Reallyworld", 10.0f, 5.0f, 60.0f, 25.0f, 0.20f, 0.5, 17L
        );
        assertTrue(rwTrack[0] < rwSnap[0] - 1.0f);
        assertTrue(rwTrack[0] - 10.0f <= 66.5f);
        assertTrue(rwTrack[1] - 5.0f <= 42.5f);

        // Funtime (FunAC+Polar): yaw outpaces pitch and both respect distinct speed caps
        float[] funStep = dev.workutadlc.module.impl.KillAuraModule.computeRotationStep(
                "Funtime", 10.0f, 5.0f, 60.0f, 25.0f, 0.95f, 0.5, 17L, 1.8f, 99, false
        );
        assertTrue(funStep[0] - 10.0f > funStep[1] - 5.0f, "Funtime yaw should outpace pitch");
        assertTrue(funStep[0] - 10.0f <= 113.5f);
        assertTrue(funStep[1] - 5.0f <= 9.5f);

        // Holyworld (NetVision): min 1-degree step keeps tracking alive near target
        float[] holyClose = dev.workutadlc.module.impl.KillAuraModule.computeRotationStep(
                "Holyworld", 60.0f, 25.0f, 60.2f, 25.1f, 0.95f, 0.5, 17L
        );
        assertTrue(Math.abs(holyClose[0] - 60.0f) >= 0.9f);
        assertTrue(Math.abs(holyClose[1] - 25.0f) >= 0.9f);

        // Shard (ShardAC/Spacetimes): continuous non-stop aim even on exact target
        float[] shardHold = dev.workutadlc.module.impl.KillAuraModule.computeRotationStep(
                "Shard", 60.0f, 25.0f, 60.0f, 25.0f, 0.95f, 0.5, 17L, 1.0f, 99, false
        );
        assertTrue(Math.abs(shardHold[0] - 60.0f) + Math.abs(shardHold[1] - 25.0f) > 0.1f,
                "Shard rotation must not stop on target");

        // Spookytime (MX+Grim): post-hit ~180 ms micro-shake stays small, never snaps
        float[] spookyHit = dev.workutadlc.module.impl.KillAuraModule.computeRotationStep(
                "Spookytime", 60.0f, 25.0f, 60.8f, 25.5f, 0.95f, 0.5, 17L, 2.0f, 2, false
        );
        assertTrue(Math.abs(spookyHit[0] - 60.0f) <= 4.0f);
        assertTrue(Math.abs(spookyHit[1] - 25.0f) <= 4.0f);
        assertTrue(Math.abs(spookyHit[0] - 60.0f) + Math.abs(spookyHit[1] - 25.0f) > 0.1f);

        // Free MoveFix preserves world movement direction under 90° yaw offset and picks optimal 8-way octant
        float[] moveFix = dev.workutadlc.module.impl.KillAuraModule.computeFreeMoveFix(0.0f, 1.0f, 90.0f, 0.0f);
        assertEquals(-1.0f, moveFix[0], 1e-4f);
        assertEquals(0.0f, moveFix[1], 1e-4f);
        float[] moveFix45 = dev.workutadlc.module.impl.KillAuraModule.computeFreeMoveFix(0.0f, 1.0f, 45.0f, 0.0f);
        assertEquals(-1.0f, moveFix45[0], 1e-4f);
        assertEquals(1.0f, moveFix45[1], 1e-4f);
        float[] moveFix15 = dev.workutadlc.module.impl.KillAuraModule.computeFreeMoveFix(0.0f, 1.0f, 15.0f, 0.0f);
        assertEquals(0.0f, moveFix15[0], 1e-4f);
        assertEquals(1.0f, moveFix15[1], 1e-4f);

        // Raytrace & Crit readiness
        net.minecraft.world.phys.AABB targetBox = new net.minecraft.world.phys.AABB(-0.3, 0.0, 2.0, 0.3, 1.8, 2.6);
        assertTrue(dev.workutadlc.module.impl.KillAuraModule.rayIntersectsBox(
                new net.minecraft.world.phys.Vec3(0.0, 1.62, 0.0), 0.0f, 20.0f, targetBox, 3.0
        ));
        assertFalse(dev.workutadlc.module.impl.KillAuraModule.rayIntersectsBox(
                new net.minecraft.world.phys.Vec3(0.0, 1.62, 0.0), 90.0f, 0.0f, targetBox, 3.0
        ));
        assertTrue(dev.workutadlc.module.impl.KillAuraModule.shouldAttackCrit("Off", true, 0.0, false, false));
        assertFalse(dev.workutadlc.module.impl.KillAuraModule.shouldAttackCrit("Only Crits", true, 0.0, false, false));
        assertTrue(dev.workutadlc.module.impl.KillAuraModule.shouldAttackCrit("Only Crits", false, 0.4, false, false));
        assertTrue(dev.workutadlc.module.impl.KillAuraModule.shouldAttackCrit("Smart", true, 0.0, false, false));
        assertFalse(dev.workutadlc.module.impl.KillAuraModule.shouldAttackCrit("Smart", true, 0.0, true, false));

        // Elytra Resolver stationary vs moving + Ghost Box shift + Flight modes
        net.minecraft.world.phys.Vec3 stationary = dev.workutadlc.module.impl.ElytraTargetModule.resolveTargetPosition(
                new net.minecraft.world.phys.Vec3(10.0, 70.0, 10.0),
                new net.minecraft.world.phys.Vec3(0.05, 0.0, 0.0),
                net.minecraft.world.phys.Vec3.ZERO,
                2.0, 80.0, true
        );
        assertEquals(10.0, stationary.x, 1e-4);

        net.minecraft.world.phys.Vec3 resolved = dev.workutadlc.module.impl.ElytraTargetModule.resolveTargetPosition(
                new net.minecraft.world.phys.Vec3(10.0, 70.0, 10.0),
                new net.minecraft.world.phys.Vec3(1.2, 0.0, 0.0),
                new net.minecraft.world.phys.Vec3(0.1, 0.0, 0.0),
                2.0, 100.0, true
        );
        assertTrue(resolved.x > 12.5);
        net.minecraft.world.phys.AABB ghost = dev.workutadlc.module.impl.ElytraTargetModule.resolveTargetBox(
                new net.minecraft.world.phys.AABB(9.7, 70.0, 9.7, 10.3, 71.8, 10.3),
                new net.minecraft.world.phys.Vec3(10.0, 70.0, 10.0),
                resolved
        );
        assertEquals(9.7 + (resolved.x - 10.0), ghost.minX, 1e-4);

        float[] angIntercept = dev.workutadlc.module.impl.ElytraTargetModule.computeFlightAngles(
                "Intercept", new net.minecraft.world.phys.Vec3(0.0, 70.0, 0.0), net.minecraft.world.phys.Vec3.ZERO,
                new net.minecraft.world.phys.Vec3(10.0, 70.0, 0.0), 1.8, 10.0, false, 1, 0.0
        );
        float[] angEvade = dev.workutadlc.module.impl.ElytraTargetModule.computeFlightAngles(
                "Intercept", new net.minecraft.world.phys.Vec3(0.0, 70.0, 0.0), net.minecraft.world.phys.Vec3.ZERO,
                new net.minecraft.world.phys.Vec3(10.0, 70.0, 0.0), 1.8, 2.5, true, 1, 0.0
        );
        float[] angOverfly = dev.workutadlc.module.impl.ElytraTargetModule.computeFlightAngles(
                "Overfly", new net.minecraft.world.phys.Vec3(0.0, 70.0, 0.0), net.minecraft.world.phys.Vec3.ZERO,
                new net.minecraft.world.phys.Vec3(10.0, 70.0, 0.0), 1.8, 10.0, false, 1, 0.0
        );
        float[] angOrbit = dev.workutadlc.module.impl.ElytraTargetModule.computeFlightAngles(
                "Orbit", new net.minecraft.world.phys.Vec3(0.0, 70.0, 0.0), net.minecraft.world.phys.Vec3.ZERO,
                new net.minecraft.world.phys.Vec3(10.0, 70.0, 0.0), 1.8, 3.0, false, 1, Math.PI * 0.5
        );
        assertEquals(-24.0f, angEvade[1], 0.1f);
        assertTrue(angOverfly[1] < angIntercept[1]);
        assertTrue(Float.isFinite(angOrbit[0]) && Float.isFinite(angOrbit[1]));

        // Upgraded ElytraTarget settings, Smart flight mode & adaptive resolver
        assertNotNull(et.getSettings().stream().filter(s -> s.getName().equals("Elytra Recast")).findFirst().orElse(null));
        assertNull(et.getSettings().stream().filter(s -> s.getName().equals("Sync RocketMace")).findFirst().orElse(null));
        assertNull(et.getSettings().stream().filter(s -> s.getName().equals("Auto Swap Chestplate")).findFirst().orElse(null));
        assertNull(et.getSettings().stream().filter(s -> s.getName().equals("Work With KillAura")).findFirst().orElse(null));
        assertNull(et.getSettings().stream().filter(s -> s.getName().equals("Auto Takeoff")).findFirst().orElse(null));
        assertNull(et.getSettings().stream().filter(s -> s.getName().equals("Auto Firework")).findFirst().orElse(null));
        assertNull(et.getSettings().stream().filter(s -> s.getName().equals("Firework Delay")).findFirst().orElse(null));
        assertNull(et.getSettings().stream().filter(s -> s.getName().equals("Silent Rotation")).findFirst().orElse(null));

        var flightModeSetting = (dev.workutadlc.module.setting.ModeSetting) et.getSettings().stream()
                .filter(s -> s.getName().equals("Flight Mode")).findFirst().orElseThrow();
        assertEquals(List.of("Smart", "Intercept", "Overfly", "Orbit"), flightModeSetting.getModes());
        assertEquals("Smart", flightModeSetting.get());

        net.minecraft.world.phys.Vec3 closeAdaptive = dev.workutadlc.module.impl.ElytraTargetModule.resolveAdaptiveTargetPosition(
                new net.minecraft.world.phys.Vec3(0.0, 70.0, 0.0), 1.5,
                new net.minecraft.world.phys.Vec3(3.0, 70.0, 0.0),
                new net.minecraft.world.phys.Vec3(1.2, 0.0, 0.0),
                net.minecraft.world.phys.Vec3.ZERO, 2.0, 0.0, false
        );
        assertTrue(closeAdaptive.x < 3.0 + 1.2 * 2.0);
        float[] smartGroundedSwoop = dev.workutadlc.module.impl.ElytraTargetModule.computeFlightAngles(
                "Smart", new net.minecraft.world.phys.Vec3(0.0, 70.0, 0.0), net.minecraft.world.phys.Vec3.ZERO,
                new net.minecraft.world.phys.Vec3(7.0, 70.0, 0.0), 1.8, 7.0, false, 1, 0.0, false, 3.0
        );
        assertTrue(smartGroundedSwoop[1] < angIntercept[1]);

        assertEquals(7, dev.workutadlc.module.impl.ElytraTargetModule.computeSmartFireworkDelayTicks(0.7, 3.0, 12.0, 0.0, false, false));
        assertEquals(18, dev.workutadlc.module.impl.ElytraTargetModule.computeSmartFireworkDelayTicks(1.3, 12.0, 5.0, 0.0, false, false));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireSmartRocket(true, 0, false, 0.8, 12.0, 8.0, 45.0, false));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireSmartRocket(true, 0, false, 0.85, 12.0, 12.0, -15.0, false));

        // Upward inertia cancellation & downward boost rockets + Anti-Wall Safe & Mace climb caps
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireSmartRocket(
                true, 0, false, 1.6, 14.0, 12.0, 45.0, false, 0.55, -0.3, 12.0));
        assertEquals(8, dev.workutadlc.module.impl.ElytraTargetModule.computeSmartFireworkDelayTicks(
                1.6, 14.0, 12.0, 45.0, false, false, 0.55, -0.3));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireSmartRocket(
                true, 0, false, 1.4, 14.0, 12.0, 40.0, false, -0.15, 0.85, 10.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireSmartRocket(
                true, 0, false, 1.5, 14.0, 12.0, 45.0, false, -0.95, 0.95, 10.0));
        assertEquals(20, dev.workutadlc.module.impl.ElytraTargetModule.computeSmartFireworkDelayTicks(
                1.5, 14.0, 12.0, 45.0, false, false, -0.95, 0.95));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireSmartRocket(
                true, 0, false, 1.6, 14.0, 12.0, 5.0, false, 0.0, 0.1, 0.0));

        assertEquals(-6.0f, dev.workutadlc.module.impl.ElytraTargetModule.computeAntiWallSafePitch(45.0f, true, false, false, 2.0, -0.5), 0.1f);
        assertEquals(45.0f, dev.workutadlc.module.impl.ElytraTargetModule.computeAntiWallSafePitch(45.0f, true, false, false, 2.0, 0.4), 0.1f);
        assertEquals(-16.0f, dev.workutadlc.module.impl.ElytraTargetModule.computeAntiWallSafePitch(45.0f, false, true, false, 6.0, -0.2), 0.1f);

        float[] maceCloseClimb = dev.workutadlc.module.impl.ElytraTargetModule.computeFlightAngles(
                "Smart", new net.minecraft.world.phys.Vec3(0.0, 65.0, 0.0), net.minecraft.world.phys.Vec3.ZERO,
                new net.minecraft.world.phys.Vec3(5.0, 64.0, 0.0), 1.8, 5.1, false, 1, 0.0, false, 3.0, true
        );
        assertTrue(maceCloseClimb[1] >= -32.1f && maceCloseClimb[1] < -15.0f,
                "Expected capped Mace climb pitch between -32.1 and -15.0, got " + maceCloseClimb[1]);
        float[] maceRisingStop = dev.workutadlc.module.impl.ElytraTargetModule.computeFlightAngles(
                "Smart", new net.minecraft.world.phys.Vec3(0.0, 68.5, 0.0), new net.minecraft.world.phys.Vec3(0.0, 0.6, 0.0),
                new net.minecraft.world.phys.Vec3(4.0, 64.0, 0.0), 1.8, 6.0, false, 1, 0.0, false, 3.0, true
        );
        assertTrue(maceRisingStop[1] > -10.0f,
                "Expected rising Mace approach to stop pitching steeply up, got " + maceRisingStop[1]);

        // Built-in Elytra Recast rules: exact KillAura range, no exit margin, unlimited AirStuck
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldEngageRecast(true, false, 3.0, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldEngageRecast(true, true, 2.5, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldEngageRecast(true, false, 3.1, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldEngageRecast(false, false, 2.5, 3.0));

        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldMaintainRecast(true, true, false, 3.0, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldMaintainRecast(true, false, false, 2.0, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldMaintainRecast(true, true, true, 2.0, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldMaintainRecast(true, true, false, 3.05, 3.0));

        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldActivateAirStuck(false, false, false, false, 0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldActivateAirStuck(true, false, false, false, 0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldActivateAirStuck(false, true, false, false, 0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldActivateAirStuck(false, false, false, false, 5));

        // ElytraBooster (replaces SuperFirework): Dimasik modes and BravoHvH angle table
        var sf = mm.getElytraBooster();
        assertNotNull(sf);
        assertEquals(Category.MOVEMENT, sf.getCategory());
        assertEquals(List.of("ReallyWorld", "GroundedGrim", "BravoHvH", "Custom"), sf.getModeSetting().getModes());

        float[] flat5 = dev.workutadlc.module.impl.ElytraBoosterModule.computeTableBoosts("BravoHvH", 5.0f, 5.0f);
        float[] flat25 = dev.workutadlc.module.impl.ElytraBoosterModule.computeTableBoosts("BravoHvH", 25.0f, 25.0f);
        float[] flat43 = dev.workutadlc.module.impl.ElytraBoosterModule.computeTableBoosts("BravoHvH", 43.0f, 43.0f);
        assertTrue(flat5[0] < flat25[0] && flat25[0] < flat43[0]);
        assertTrue(flat5[1] < flat25[1] && flat25[1] < flat43[1]);
        assertTrue(dev.workutadlc.module.impl.ElytraBoosterModule.computeTableBoosts("Custom", 10.0f, 10.0f)[0] == 1.5f);

        // SilentRotationManager 3rd-person visual wrap interpolation
        dev.workutadlc.util.SilentRotationManager.reset();
        dev.workutadlc.util.SilentRotationManager.recordTickAngles(true, -170.0f, 20.0f, 170.0f, 0.0f);
        assertTrue(dev.workutadlc.util.SilentRotationManager.isVisualActive());
        float[] interp = dev.workutadlc.util.SilentRotationManager.interpolateVisual(0.5f);
        assertEquals(180.0f, Math.abs(interp[0]), 0.1f);
        assertEquals(10.0f, interp[1], 0.1f);
        dev.workutadlc.util.SilentRotationManager.reset();
        assertFalse(dev.workutadlc.util.SilentRotationManager.isVisualActive());

        // 12. Legit / Rage separation, Work In GUI, Recast keep-alive, Mace altitude, standalone AutoMace, MoveFix & Localization
        assertEquals(72, mm.getModules(dev.workutadlc.module.ModuleTier.LEGIT).size());
        assertEquals(30, mm.getModules(dev.workutadlc.module.ModuleTier.RAGE).size());
        assertEquals(6, mm.getModules(Category.COMBAT, dev.workutadlc.module.ModuleTier.LEGIT).size());
        assertEquals(9, mm.getModules(Category.COMBAT, dev.workutadlc.module.ModuleTier.RAGE).size());
        var am = mm.getAutoMace();
        assertNotNull(am);
        assertEquals(Category.COMBAT, am.getCategory());
        assertEquals(dev.workutadlc.module.ModuleTier.RAGE, am.getTier());
        assertEquals(dev.workutadlc.module.ModuleTier.RAGE, ka.getTier());
        assertEquals(dev.workutadlc.module.ModuleTier.RAGE, et.getTier());
        assertEquals("ElytraPvP", et.getName());
        assertEquals(dev.workutadlc.module.ModuleTier.RAGE, mm.getAutoSwap().getTier());
        assertEquals(dev.workutadlc.module.ModuleTier.RAGE, mm.getFuntimeHelper().getTier());
        assertEquals(dev.workutadlc.module.ModuleTier.LEGIT, mm.getChestStealer().getTier());
        assertEquals(dev.workutadlc.module.ModuleTier.LEGIT, mm.getNoPush().getTier());
        assertEquals(dev.workutadlc.module.ModuleTier.LEGIT, mm.getEntityEsp().getTier());
        assertEquals(dev.workutadlc.module.ModuleTier.LEGIT, mm.getFreecam().getTier());
        assertEquals(dev.workutadlc.module.ModuleTier.LEGIT, mm.getAimAssist().getTier());
        assertEquals(dev.workutadlc.module.ModuleTier.LEGIT, mm.getMaceHelper().getTier());

        assertEquals(15, mm.getModules(Category.COMBAT).size());
        List<String> names = mm.getModules().stream().map(Module::getName).toList();
        assertEquals(names.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList(), names);
        for (Category category : Category.values()) {
            assertEquals(mm.getModules().stream().filter(m -> m.getCategory() == category).toList(),
                    mm.getModules(category));
        }

        // KillAura MoveFix 3-mode + automatic Reallyworld Free + MaceHelper integration (no inline Auto Mace in KillAura)
        assertNull(ka.getSettings().stream().filter(s -> s.getName().equals("Auto Mace")).findFirst().orElse(null));
        assertEquals(List.of("Free", "Target", "Focused", "Off"), ka.getMoveFixSetting().getModes());
        assertEquals("Free", dev.workutadlc.module.impl.KillAuraModule.resolveEffectiveMoveFixMode("Reallyworld", "Off"));
        assertEquals("Off", dev.workutadlc.module.impl.KillAuraModule.resolveEffectiveMoveFixMode("Shard", "Off"));
        assertEquals("Target", dev.workutadlc.module.impl.KillAuraModule.resolveEffectiveMoveFixMode("Reallyworld", "Target"));
        assertEquals("Focused", dev.workutadlc.module.impl.KillAuraModule.resolveEffectiveMoveFixMode("Shard", "Focused"));
        assertEquals("kaEnemy", MaceHelperModule.selectFuntimeTarget(null, "kaEnemy", "lastHit", "crosshair"));

        // Work In GUI strictly on Rage modules (except GuiMove), never on Legit modules
        for (Module rageMod : List.of(ka, et, am, mm.getCrystalAura(), mm.getAutoTotem(), mm.getAirStuck(), sf, mm.getAutoPotion(), mm.getAutoSwap(), mm.getFuntimeHelper())) {
            assertNotNull(rageMod.getSettings().stream().filter(s -> s.getName().equals("Work In GUI")).findFirst().orElse(null),
                    "Expected Work In GUI on Rage module " + rageMod.getName());
        }
        for (Module legitMod : List.of(mm.getAimAssist(), mm.getTriggerBot(), mm.getMaceHelper(), mm.getNoPush(), mm.getChestStealer())) {
            assertNull(legitMod.getSettings().stream().filter(s -> s.getName().equals("Work In GUI")).findFirst().orElse(null),
                    "Did not expect Work In GUI on Legit module " + legitMod.getName());
        }
        assertNotNull(mm.getTriggerBot().getSettings().stream().filter(s -> s.getName().equals("Shield Break")).findFirst().orElse(null));

        // AirStuck Recast keep-alive pulse (Matrix anti-kick) & ElytraTarget Mace climb height
        assertTrue(dev.workutadlc.module.impl.AirStuckModule.shouldPulseRecastKeepAlive(18, 0));
        assertFalse(dev.workutadlc.module.impl.AirStuckModule.shouldPulseRecastKeepAlive(17, 0));
        assertFalse(dev.workutadlc.module.impl.AirStuckModule.shouldPulseRecastKeepAlive(18, 1));
        float[] maceClimb = dev.workutadlc.module.impl.ElytraTargetModule.computeFlightAngles(
                "Smart", new net.minecraft.world.phys.Vec3(0.0, 68.0, 0.0), net.minecraft.world.phys.Vec3.ZERO,
                new net.minecraft.world.phys.Vec3(10.0, 64.0, 0.0), 1.8, 10.7, false, 1, 0.0, false, 3.0, true
        );
        assertTrue(maceClimb[1] < -15.0f, "Expected steep climb pitch for Mace height, got " + maceClimb[1]);

        // Standalone AutoMace helpers
        assertTrue(dev.workutadlc.module.impl.AutoMaceModule.shouldTriggerAutoMaceSmash(2.7, 2.0, 2.0, -0.5));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldTriggerAutoMaceSmash(2.5, 2.0, 0.4, -0.5));
        assertTrue(dev.workutadlc.module.impl.AutoMaceModule.shouldReEquipElytraAtApex(false, 0.12, 5.0, 4, true));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldReEquipElytraAtApex(false, 0.55, 5.0, 4, true));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldReEquipElytraAtApex(true, 0.0, 0.0, 4, true));
        float[] autoMaceGlide = dev.workutadlc.module.impl.AutoMaceModule.computeAutoMaceGlideAngles(
                new net.minecraft.world.phys.Vec3(0.0, 80.0, 0.0),
                new net.minecraft.world.phys.Vec3(0.8, -0.2, 0.0),
                new net.minecraft.world.phys.Vec3(12.0, 64.0, 0.0),
                new net.minecraft.world.phys.Vec3(0.2, 0.0, 0.0),
                1.8
        );
        assertTrue(Float.isFinite(autoMaceGlide[0]) && autoMaceGlide[1] > 30.0f);

        // AutoMace SpearMace mode & dash / auto-wind helpers
        assertEquals(List.of("Auto", "SpearMace", "Elytra"), am.getModeSetting().getModes());
        assertEquals("Auto", am.getModeSetting().get());
        assertNotNull(am.getSettings().stream().filter(s -> s.getName().equals("Auto Wind")).findFirst().orElse(null));
        assertNotNull(am.getSettings().stream().filter(s -> s.getName().equals("Spear Dash")).findFirst().orElse(null));
        assertTrue(dev.workutadlc.module.impl.AutoMaceModule.shouldUseSpearMaceMode("Auto", true, true));
        assertTrue(dev.workutadlc.module.impl.AutoMaceModule.shouldUseSpearMaceMode("SpearMace", true, true));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldUseSpearMaceMode("Elytra", true, true));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldUseSpearMaceMode("Auto", false, true));

        assertTrue(dev.workutadlc.module.impl.AutoMaceModule.shouldTriggerSpearDash(
                true, false, false, false, 0, 18, false, true, 8.0, 8.2, 0.0, 5.0));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldTriggerSpearDash(
                false, false, false, false, 0, 18, false, true, 8.0, 8.2, 0.0, 5.0));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldTriggerSpearDash(
                true, true, false, false, 0, 18, false, true, 8.0, 8.2, 0.0, 5.0));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldTriggerSpearDash(
                true, false, false, false, 0, 6, false, true, 8.0, 8.2, 0.0, 5.0));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldTriggerSpearDash(
                true, false, false, false, 0, 18, false, true, 2.0, 2.2, 0.0, 5.0));

        float[] spearAngles = dev.workutadlc.module.impl.AutoMaceModule.computeSpearDashAngles(
                new net.minecraft.world.phys.Vec3(0.0, 65.62, 0.0),
                net.minecraft.world.phys.Vec3.ZERO,
                new net.minecraft.world.phys.Vec3(8.0, 64.0, 0.0),
                net.minecraft.world.phys.Vec3.ZERO,
                1.8, true
        );
        assertTrue(Float.isFinite(spearAngles[0]) && spearAngles[1] >= -32.0f && spearAngles[1] <= 35.0f);
        assertTrue(dev.workutadlc.module.impl.AutoMaceModule.shouldAutoWindLaunch(true, true, false, true, 0, 10.0, 32.0));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldAutoWindLaunch(true, false, false, true, 0, 10.0, 32.0));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldAutoWindLaunch(true, true, false, true, 5, 10.0, 32.0));

        // ElytraTarget built-in Mace Totem Pop & Spear Double-Pop Combo
        assertNotNull(et.getSettings().stream().filter(s -> s.getName().equals("Mace Totem Pop")).findFirst().orElse(null));
        assertNotNull(et.getSettings().stream().filter(s -> s.getName().equals("Spear Combo")).findFirst().orElse(null));
        assertNotNull(et.getSettings().stream().filter(s -> s.getName().equals("Max Height")).findFirst().orElse(null));
        assertNotNull(et.getSettings().stream().filter(s -> s.getName().equals("Safety Margin")).findFirst().orElse(null));
        assertNotNull(et.getSettings().stream().filter(s -> s.getName().equals("Only Totem")).findFirst().orElse(null));

        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldStartElytraSpearCharge(
                true, true, true, 0, 10.0, 1.35, 0.90));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldStartElytraSpearCharge(
                true, true, true, 0, 2.5, 1.35, 0.90));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldStartElytraSpearCharge(
                true, true, true, 0, 10.0, 0.50, 0.90));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldTriggerSpearToMaceFollowup(
                true, true, true, 12, 10, 4.5, 2.5));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldTriggerSpearToMaceFollowup(
                true, true, false, 10, 10, 2.8, 1.8));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldTriggerSpearToMaceFollowup(
                true, false, true, 12, 10, 4.0, 2.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldTriggerSpearToMaceFollowup(
                false, true, true, 12, 10, 4.0, 2.0));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireDoublePopMaceStrike(
                2.8, 3.05, 2.5, 0, 4.0, 2.0));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireDoublePopMaceStrike(
                2.8, 3.05, 5.0, 8, 6.0, 2.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireDoublePopMaceStrike(
                2.8, 3.05, 2.2, 8, 5.0, 2.5));

        double hNethCrit = dev.workutadlc.module.impl.ElytraTargetModule.computeRequiredPopFallHeight(
                20.0, 0.0, 1.0, 6.0, 5, 0, true, 20.0, 12.0, 16, 0, 48.0
        );
        assertTrue(hNethCrit >= 7.0 && hNethCrit <= 10.5, "Expected exact crit Density V height ~8.7, got " + hNethCrit);
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.computeMaceDamage(
                hNethCrit, 6.0, 5, 0, true, 20.0, 12.0, 16, 0) >= 21.0);

        double hNethNoCrit = dev.workutadlc.module.impl.ElytraTargetModule.computeRequiredPopFallHeight(
                20.0, 0.0, 1.0, 1.5, 5, 0, false, 20.0, 12.0, 16, 0, 48.0
        );
        assertTrue(hNethNoCrit > hNethCrit + 3.0);
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.computeMaceDamage(
                hNethNoCrit, 1.5, 5, 0, false, 20.0, 12.0, 16, 0) >= 21.0);

        double hElytraTarget = dev.workutadlc.module.impl.ElytraTargetModule.computeRequiredPopFallHeight(
                20.0, 0.0, 1.0, 6.0, 5, 0, true, 12.0, 9.0, 12, 0, 48.0
        );
        assertTrue(hElytraTarget < hNethCrit);

        double hGappleRes = dev.workutadlc.module.impl.ElytraTargetModule.computeRequiredPopFallHeight(
                20.0, 4.0, 1.0, 6.0, 5, 0, true, 20.0, 12.0, 16, 1, 48.0
        );
        assertTrue(hGappleRes > hNethCrit);

        double hPlain = dev.workutadlc.module.impl.ElytraTargetModule.computeRequiredPopFallHeight(
                20.0, 0.0, 1.0, 6.0, 0, 0, true, 20.0, 12.0, 16, 0, 48.0
        );
        double hBreach = dev.workutadlc.module.impl.ElytraTargetModule.computeRequiredPopFallHeight(
                20.0, 0.0, 1.0, 6.0, 0, 4, true, 20.0, 12.0, 16, 0, 48.0
        );
        assertTrue(hBreach < hPlain);

        double dropAlt = dev.workutadlc.module.impl.ElytraTargetModule.computeDropReleaseAltitude(hNethCrit);
        assertEquals(hNethCrit + 1.9, dropAlt, 1e-4);
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldReleaseForDrop(
                dropAlt, dropAlt, dropAlt, 1.8, hNethCrit, 0.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldReleaseForDrop(
                dropAlt - 3.0, dropAlt - 2.0, dropAlt, 1.8, hNethCrit, 0.2));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireClimbRocket(
                true, 0, false, 1.15, 0.25, 0.9, -20.0, dropAlt, dropAlt, 12.0));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireClimbRocket(
                true, 0, false, 1.4, 0.4, -0.2, 40.0, dropAlt + 4.0, dropAlt, 10.0));
        float[] steerFwd = dev.workutadlc.module.impl.ElytraTargetModule.computeDropSteerVector(0.0, 5.0, 0.0f);
        assertEquals(0.0f, steerFwd[0], 1e-4f);
        assertEquals(1.0f, steerFwd[1], 1e-4f);

        // Localization map loads without duplicate keys and translates Legit/Rage, Work In GUI, Auto Mace & Elytra Recast
        dev.workutadlc.gui.PulseLocalization.Language oldLang = dev.workutadlc.gui.PulseLocalization.getLanguage();
        try {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.RU);
            assertEquals("Легит", dev.workutadlc.gui.PulseLocalization.tierName(dev.workutadlc.module.ModuleTier.LEGIT));
            assertEquals("Рейдж", dev.workutadlc.gui.PulseLocalization.tierName(dev.workutadlc.module.ModuleTier.RAGE));
            assertNotEquals(ka.getDescription(), dev.workutadlc.gui.PulseLocalization.moduleDescription(ka));
            assertNotEquals(et.getDescription(), dev.workutadlc.gui.PulseLocalization.moduleDescription(et));
            assertNotEquals(sf.getDescription(), dev.workutadlc.gui.PulseLocalization.moduleDescription(sf));
            assertTrue(dev.workutadlc.gui.PulseLocalization.moduleDescription(et).contains("дабл-поп копьём"));
            assertTrue(dev.workutadlc.gui.PulseLocalization.moduleDescription(am).contains("Авто-булава"));
            assertEquals("Ротация", dev.workutadlc.gui.PulseLocalization.settingLabel("Rotation"));
            assertEquals("Элитра Рекаст", dev.workutadlc.gui.PulseLocalization.settingLabel("Elytra Recast"));
            assertEquals("Элитра Резольвер", dev.workutadlc.gui.PulseLocalization.settingLabel("Elytra Resolver"));
            assertEquals("Сила буста", dev.workutadlc.gui.PulseLocalization.settingLabel("Strength"));
            assertEquals("Работать в GUI", dev.workutadlc.gui.PulseLocalization.settingLabel("Work In GUI"));
            assertEquals("Авто-булава", dev.workutadlc.gui.PulseLocalization.settingLabel("Auto Mace"));
            assertEquals("Снос тотема булавой", dev.workutadlc.gui.PulseLocalization.settingLabel("Mace Totem Pop"));
            assertEquals("Комбо с копьём", dev.workutadlc.gui.PulseLocalization.settingLabel("Spear Combo"));
            assertEquals("Макс. высота", dev.workutadlc.gui.PulseLocalization.settingLabel("Max Height"));
            assertEquals("Запас урона", dev.workutadlc.gui.PulseLocalization.settingLabel("Safety Margin"));
            assertEquals("Только с тотемом", dev.workutadlc.gui.PulseLocalization.settingLabel("Only Totem"));
            assertEquals("По углам", dev.workutadlc.gui.PulseLocalization.optionLabel("Angles"));
            assertEquals("Универсальный", dev.workutadlc.gui.PulseLocalization.optionLabel("Universal"));
            assertEquals("Браво", dev.workutadlc.gui.PulseLocalization.optionLabel("Bravo"));
            assertEquals("Легит", dev.workutadlc.gui.PulseLocalization.optionLabel("Legit"));
            assertEquals("Плавный", dev.workutadlc.gui.PulseLocalization.optionLabel("Smooth"));
            assertEquals("Свободная", dev.workutadlc.gui.PulseLocalization.optionLabel("Free"));
            assertEquals("Таргет", dev.workutadlc.gui.PulseLocalization.optionLabel("Target"));
            assertEquals("Сфокусированная", dev.workutadlc.gui.PulseLocalization.optionLabel("Focused"));
            assertEquals("Авто-ветер", dev.workutadlc.gui.PulseLocalization.settingLabel("Auto Wind"));
            assertEquals("Деш копьём", dev.workutadlc.gui.PulseLocalization.settingLabel("Spear Dash"));
            assertEquals("Спирмейс", dev.workutadlc.gui.PulseLocalization.optionLabel("SpearMace"));
            assertEquals("Элитра", dev.workutadlc.gui.PulseLocalization.optionLabel("Elytra"));
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.EN);
            assertEquals("Legit", dev.workutadlc.gui.PulseLocalization.tierName(dev.workutadlc.module.ModuleTier.LEGIT));
            assertEquals("Rage", dev.workutadlc.gui.PulseLocalization.tierName(dev.workutadlc.module.ModuleTier.RAGE));
        } finally {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(oldLang);
        }
    }

    @Test
    void hudListsKaraokePillBoundsAndLegacyMigrationWorkCorrectly() {
        // 1. Synced lyrics active-word highlight bounds: never bleed onto adjacent words or syllables
        assertArrayEquals(new int[]{0, 7}, InterfaceModule.trimWhitespaceSpan("Waiting "));
        assertArrayEquals(new int[]{1, 6}, InterfaceModule.trimWhitespaceSpan(" world"));
        assertArrayEquals(new int[]{0, 2}, InterfaceModule.trimWhitespaceSpan("to"));
        assertArrayEquals(new int[]{0, 0}, InterfaceModule.trimWhitespaceSpan("   "));
        assertArrayEquals(new int[]{0, 0}, InterfaceModule.trimWhitespaceSpan(null));

        // Word 1 ("Waiting ") at x=0: lead=0, core=24, trail=3; next Word 2 ("in ") starts ink at 27.0
        InterfaceModule.WordPillBounds w1 = InterfaceModule.computeWordHighlightBounds(
                0.0f, 0.0f, 24.0f, 3.0f, Float.POSITIVE_INFINITY, 0.0f
        );
        assertTrue(w1.x() < 0.0f); // outer start edge gets clean padding
        assertTrue(w1.x() + w1.width() < 27.0f - 1.5f,
                "Word 1 highlight bled toward Word 2 ink at 27.0: right=" + (w1.x() + w1.width()));

        // Leading-space token (" world") after zero-trail prev word ending at x=20.0
        InterfaceModule.WordPillBounds leadWord = InterfaceModule.computeWordHighlightBounds(
                20.0f, 4.0f, 18.0f, 0.0f, 0.0f, Float.POSITIVE_INFINITY
        );
        assertTrue(leadWord.x() >= 20.0f + 1.5f,
                "Leading-space highlight bled left past previous word ink at 20.0: left=" + leadWord.x());

        // Tight adjacent syllables ("to"+"ge"+"ther") have 0 whitespace gap -> zero bleed left or right
        InterfaceModule.WordPillBounds tightSyl = InterfaceModule.computeWordHighlightBounds(
                10.0f, 0.0f, 11.0f, 0.0f, 0.0f, 0.0f
        );
        assertEquals(10.0f, tightSyl.x(), 1e-4f);
        assertEquals(11.0f, tightSyl.width(), 1e-4f);

        InterfaceModule.WordPillBounds emptyTok = InterfaceModule.computeWordHighlightBounds(
                5.0f, 3.0f, 0.0f, 0.0f, 0.0f, 0.0f
        );
        assertEquals(0.0f, emptyTok.width(), 1e-4f);

        // 2. Consolidated MultiSelectSetting dropdown lists exist across modules with clean defaults
        ModuleManager mm = ModuleManager.getInstance();
        record ExpectedMulti(Module module, String settingName, List<String> sampleSelected) {}
        List<ExpectedMulti> expectedLists = List.of(
                new ExpectedMulti(mm.getInterfaceModule(), "HUD Elements", List.of("Watermark", "Media Player")),
                new ExpectedMulti(mm.getInterfaceModule(), "HUD Options", List.of("Coordinates", "Media Lyrics")),
                new ExpectedMulti(mm.getInterfaceModule(), "Alerts", List.of("Поломка брони", "Окончание эффектов")),
                new ExpectedMulti(mm.getStorageEsp(), "Containers", List.of("Chests", "Shulkers")),
                new ExpectedMulti(mm.getStorageEsp(), "Elements", List.of("Fill", "Through Walls")),
                new ExpectedMulti(mm.getNameTags(), "Elements", List.of("Show Health", "Enchantments")),
                new ExpectedMulti(mm.getEntityEsp(), "Targets", List.of("Players")),
                new ExpectedMulti(mm.getEntityEsp(), "Elements", List.of("Fill", "Health Bar")),
                new ExpectedMulti(mm.getKillAura(), "Targets", List.of("Players", "Ignore Friends")),
                new ExpectedMulti(mm.getKillAura(), "Options", List.of("Sprint Reset", "Shield Break")),
                new ExpectedMulti(mm.getAutoMace(), "Targets", List.of("Players", "Ignore Friends")),
                new ExpectedMulti(mm.getAutoMace(), "Options", List.of("Shield Break", "Sprint Reset")),
                new ExpectedMulti(mm.getElytraTarget(), "Options", List.of("Defend Evasion", "Render")),
                new ExpectedMulti(mm.getParticles(), "Effects", List.of("Hit Burst", "Glow")),
                new ExpectedMulti(mm.getTrajectories(), "Projectiles", List.of("Pearls", "Arrows")),
                new ExpectedMulti(mm.getArrows(), "Elements", List.of("Show Distance", "Glow")),
                new ExpectedMulti(mm.getItemEsp(), "Elements", List.of("Show Icon", "Highlight Rare")),
                new ExpectedMulti(mm.getTrajectories(), "Elements", List.of("Show Landing", "Glow")),
                new ExpectedMulti(mm.getMiddleClickFunction(), "Actions", List.of("Опыт", "Друзья")),
                new ExpectedMulti(mm.getChestStealer(), "Options", List.of("Random Order", "Auto Close")),
                new ExpectedMulti(mm.getFuntimeHelper(), "HUD Options", List.of("Show Count"))
        );
        for (ExpectedMulti em : expectedLists) {
            var mss = (dev.workutadlc.module.setting.MultiSelectSetting) em.module().getSettings().stream()
                    .filter(s -> s instanceof dev.workutadlc.module.setting.MultiSelectSetting
                            && s.getName().equals(em.settingName()))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError(
                            "Missing MultiSelectSetting '" + em.settingName() + "' on " + em.module().getId()));
            for (String sel : em.sampleSelected()) {
                assertTrue(mss.isSelected(sel),
                        "Expected '" + sel + "' selected by default on " + em.module().getId() + "." + em.settingName());
            }
        }

        // 3. Generic legacy boolean -> MultiSelectSetting migration roundtrip (Interface + StorageESP)
        JsonObject legacySnap = new JsonObject();
        JsonObject mods = new JsonObject();

        JsonObject uiObj = new JsonObject();
        uiObj.addProperty("enabled", true);
        JsonObject uiSettingsObj = new JsonObject();
        uiSettingsObj.addProperty("Watermark", false);
        uiSettingsObj.addProperty("Media Player", false);
        uiSettingsObj.addProperty("Media Lyrics", false);
        uiSettingsObj.addProperty("Поломка брони", false);
        uiObj.add("settings", uiSettingsObj);
        mods.add("interface", uiObj);

        JsonObject stObj = new JsonObject();
        stObj.addProperty("enabled", true);
        JsonObject stSettingsObj = new JsonObject();
        stSettingsObj.addProperty("Chests", false);
        stSettingsObj.addProperty("Furnaces", true);
        stSettingsObj.addProperty("Tracers", true);
        stObj.add("settings", stSettingsObj);
        mods.add("storage_esp", stObj);
        legacySnap.add("modules", mods);

        JsonObject before = PulseConfig.getInstance().serialize(false);
        try {
            PulseConfig.getInstance().deserialize(legacySnap, false);
            InterfaceModule ui = mm.getInterfaceModule();
            assertFalse(ui.isHudEnabled("Watermark"));
            assertFalse(ui.isHudEnabled("Media Player"));
            assertTrue(ui.isHudEnabled("Target HUD"));
            assertFalse(ui.isHudOption("Media Lyrics"));
            assertFalse(ui.isAlertEnabled("Поломка брони"));
            assertTrue(ui.isAlertEnabled("Окончание эффектов"));

            var containers = (dev.workutadlc.module.setting.MultiSelectSetting) mm.getStorageEsp().getSettings().stream()
                    .filter(s -> s.getName().equals("Containers")).findFirst().orElseThrow();
            var stElems = (dev.workutadlc.module.setting.MultiSelectSetting) mm.getStorageEsp().getSettings().stream()
                    .filter(s -> s.getName().equals("Elements")).findFirst().orElseThrow();
            assertFalse(containers.isSelected("Chests"));
            assertTrue(containers.isSelected("Furnaces"));
            assertTrue(stElems.isSelected("Tracers"));
        } finally {
            PulseConfig.getInstance().deserialize(before, false);
        }

        // 4. Localization checks for consolidated lists and optionLabel fallback
        dev.workutadlc.gui.PulseLocalization.Language prevLang = dev.workutadlc.gui.PulseLocalization.getLanguage();
        try {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.RU);
            assertEquals("Элементы HUD", dev.workutadlc.gui.PulseLocalization.settingLabel("HUD Elements"));
            assertEquals("Контейнеры", dev.workutadlc.gui.PulseLocalization.settingLabel("Containers"));
            assertEquals("Цвет темы", dev.workutadlc.gui.PulseLocalization.settingLabel("Theme Sync"));
            assertEquals("Ватермарка", dev.workutadlc.gui.PulseLocalization.optionLabel("Watermark"));

            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.EN);
            assertEquals("Toggle Alerts", dev.workutadlc.gui.PulseLocalization.optionLabel("Вкл/Выкл функций"));
            assertEquals("Armor Warning", dev.workutadlc.gui.PulseLocalization.optionLabel("Поломка брони"));
        } finally {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(prevLang);
        }
    }

    @Test
    void mcfFastClickWorksCorrectly() {
        // 1. MCF fast-click preservation and hold tracking
        assertTrue(MiddleClickFunctionModule.resolveQueuedPressAfterHoldCheck(true, true, false, false));
        assertFalse(MiddleClickFunctionModule.resolveQueuedPressAfterHoldCheck(true, false, false, true));
        assertFalse(MiddleClickFunctionModule.resolveQueuedPressAfterHoldCheck(true, true, true, true));
        assertTrue(MiddleClickFunctionModule.resolveHoldingAfterHoldCheck(true, true, false, true));
        assertFalse(MiddleClickFunctionModule.resolveHoldingAfterHoldCheck(true, true, false, false));

        // 2. MCF fallback to Pearl on ground when XP unavailable/disabled, while hostile player still blocks Pearl
        assertEquals(MiddleClickFunctionModule.Action.PEARL, MiddleClickFunctionModule.resolveAction(
                false, false, false, false, true, false,
                true, true, true, true, false, false, true));
        assertEquals(MiddleClickFunctionModule.Action.PEARL, MiddleClickFunctionModule.resolveAction(
                false, false, false, false, true, false,
                true, false, true, true, true, false, true));
        assertEquals(MiddleClickFunctionModule.Action.NONE, MiddleClickFunctionModule.resolveAction(
                false, false, true, true, false, false,
                true, true, true, true, true, true, true));
    }

    @Test
    void elytraTargetVelocityPursuitConvergesOntoTarget() {
        net.minecraft.world.phys.Vec3 target = new net.minecraft.world.phys.Vec3(8.0, 71.17, 0.0);
        net.minecraft.world.phys.Vec3 origin = new net.minecraft.world.phys.Vec3(1.0, 72.0, 0.0);
        float[] direct = dev.workutadlc.module.impl.CrystalAuraModule.computeLookAngles(origin, target);

        // 1. Zero lateral velocity matches direct look angle
        float[] zeroLat = dev.workutadlc.module.impl.ElytraTargetModule.computeVelocityPursuitAngles(
                origin, net.minecraft.world.phys.Vec3.ZERO, target, origin.distanceTo(target));
        assertEquals(0.0f, Math.abs(net.minecraft.util.Mth.wrapDegrees(zeroLat[0] - direct[0])), 0.1f);
        assertEquals(direct[1], zeroLat[1], 0.1f);

        // 2. Strong sideways +Z drift at 7m counter-steers strongly inward (> 25 deg, capped <= 55 deg)
        float[] counter = dev.workutadlc.module.impl.ElytraTargetModule.computeVelocityPursuitAngles(
                origin, new net.minecraft.world.phys.Vec3(0.3, 0.0, 1.3), target, origin.distanceTo(target));
        float inwardDelta = net.minecraft.util.Mth.wrapDegrees(counter[0] - direct[0]);
        net.minecraft.world.phys.Vec3 steerLook = net.minecraft.world.phys.Vec3.directionFromRotation(counter[1], counter[0]);
        assertTrue(steerLook.z < -0.35, "Expected counter-steer into -Z, look.z=" + steerLook.z);
        assertTrue(Math.abs(inwardDelta) >= 25.0f && Math.abs(inwardDelta) <= 55.0f,
                "Expected counter-steer magnitude in [25, 55] deg, got " + inwardDelta);

        // 3. Close strike range (1.8m) tapers lead to 0 deg (locks onto hitbox center)
        net.minecraft.world.phys.Vec3 closePos = new net.minecraft.world.phys.Vec3(6.2, 71.17, 0.0);
        float[] closeDirect = dev.workutadlc.module.impl.CrystalAuraModule.computeLookAngles(closePos, target);
        float[] closePursuit = dev.workutadlc.module.impl.ElytraTargetModule.computeVelocityPursuitAngles(
                closePos, new net.minecraft.world.phys.Vec3(0.2, 0.0, 1.1), target, closePos.distanceTo(target));
        assertEquals(0.0f, Math.abs(net.minecraft.util.Mth.wrapDegrees(closePursuit[0] - closeDirect[0])), 0.1f);

        // 4. Tighter smart rocket & drop release thresholds
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireSmartRocket(
                true, 0, false, 1.4, 10.0, 6.0, 10.0, false, 0.0, 0.57, 1.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldReleaseForDrop(
                10.0, 10.0, 9.5, 4.0, 7.0, 0.0));

        // 5. 25-tick closed-loop 3D Elytra physics convergence test from strong perpendicular orbit velocity
        net.minecraft.world.phys.Vec3 pPos = new net.minecraft.world.phys.Vec3(0.0, 72.0, 0.0);
        net.minecraft.world.phys.Vec3 pVel = new net.minecraft.world.phys.Vec3(0.1, 0.0, 1.4);
        net.minecraft.world.phys.Vec3 tGround = new net.minecraft.world.phys.Vec3(8.0, 70.0, 0.0);
        double minDist = Double.MAX_VALUE;
        int fwCd = 0;
        float curYaw = 0.0f;
        float curPitch = 0.0f;
        for (int tick = 0; tick < 25; tick++) {
            double dist3D = pPos.distanceTo(tGround);
            minDist = Math.min(minDist, dist3D);
            float[] ang = dev.workutadlc.module.impl.ElytraTargetModule.computeFlightAngles(
                    "Smart", pPos, pVel, tGround, 1.8, dist3D, false, 1, 0.0, false, 3.0, false);
            float[] stepped = dev.workutadlc.module.impl.CrystalAuraModule.stepSmoothRotation(
                    curYaw, curPitch, ang[0], ang[1], 95.0f, 0.25f, 0.5);
            curYaw = stepped[0];
            curPitch = stepped[1];

            net.minecraft.world.phys.Vec3 look = net.minecraft.world.phys.Vec3.directionFromRotation(curPitch, curYaw);
            double speed = pVel.length();
            double velAlign = speed > 0.15 ? pVel.normalize().dot(look) : 1.0;
            if (fwCd > 0) fwCd--;
            if (dev.workutadlc.module.impl.ElytraTargetModule.shouldFireSmartRocket(
                    true, fwCd, false, speed, 8.0, dist3D, curPitch, false, pVel.y, velAlign, pPos.y - tGround.y)) {
                pVel = pVel.add(
                        look.x * 0.1 + (look.x * 1.5 - pVel.x) * 0.5,
                        look.y * 0.1 + (look.y * 1.5 - pVel.y) * 0.5,
                        look.z * 0.1 + (look.z * 1.5 - pVel.z) * 0.5
                );
                fwCd = Math.max(6, dev.workutadlc.module.impl.ElytraTargetModule.computeSmartFireworkDelayTicks(
                        speed, 8.0, dist3D, curPitch, false, false, pVel.y, velAlign));
            }

            // Vanilla LivingEntity.updateFallFlyingMovement physics
            double horizLook = Math.hypot(look.x, look.z);
            double horizVel = Math.hypot(pVel.x, pVel.z);
            double pitchRad = Math.toRadians(curPitch);
            double cosSq = Math.cos(pitchRad) * Math.cos(pitchRad);
            pVel = pVel.add(0.0, 0.08 * (-1.0 + cosSq * 0.75), 0.0);
            if (pVel.y < 0.0 && horizLook > 0.0) {
                double d = pVel.y * -0.1 * cosSq;
                pVel = pVel.add(look.x * d / horizLook, d, look.z * d / horizLook);
            }
            if (pitchRad < 0.0 && horizLook > 0.0) {
                double lift = horizVel * (-Math.sin(pitchRad)) * 0.04;
                pVel = pVel.add(-look.x * lift / horizLook, lift * 3.2, -look.z * lift / horizLook);
            }
            if (horizLook > 0.0) {
                pVel = pVel.add(
                        (look.x / horizLook * horizVel - pVel.x) * 0.1,
                        0.0,
                        (look.z / horizLook * horizVel - pVel.z) * 0.1
                );
            }
            pVel = new net.minecraft.world.phys.Vec3(pVel.x * 0.99, pVel.y * 0.98, pVel.z * 0.99);
            pPos = pPos.add(pVel);
            minDist = Math.min(minDist, pPos.distanceTo(tGround));
        }
        assertTrue(minDist < 1.8, "Expected closed-loop Elytra pursuit to converge within 1.8m, minDist=" + minDist);

        // 6. Steep Elytra Dive-Smash & Spear zero-lead guarantees
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldExecuteInstantElytraSmash(2.8, 3.05, 4.2, 1.5));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldExecuteInstantElytraSmash(8.0, 3.05, 4.2, 7.5));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireDiveRocket(
                true, 0, false, -0.25, 0.95, 1.4, 8.0, 3.05));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireDiveRocket(
                true, 0, false, -1.1, 0.60, 1.4, 8.0, 3.05));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireDiveRocket(
                true, 0, false, -1.2, 0.95, 1.45, 8.0, 3.05));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldStartDiveFromClimb(9.5, 9.5, 10.0, 3.5, 7.0, 0.0));

        net.minecraft.world.phys.Vec3 spearPos = new net.minecraft.world.phys.Vec3(4.0, 72.5, 0.0);
        float[] spearDirect = dev.workutadlc.module.impl.CrystalAuraModule.computeLookAngles(spearPos, target);
        float[] spearPursuit = dev.workutadlc.module.impl.ElytraTargetModule.computeVelocityPursuitAngles(
                spearPos, new net.minecraft.world.phys.Vec3(0.3, -0.8, 1.1), target, spearPos.distanceTo(target), 4.5);
        assertEquals(0.0f, Math.abs(net.minecraft.util.Mth.wrapDegrees(spearPursuit[0] - spearDirect[0])), 0.1f);

        // 7. Reliable Spear hit window + Spear-first climb altitude guarantees
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldHoldForChargedSpearHit(
                true, true, 10, 8, false, 2.8, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldHoldForChargedSpearHit(
                true, true, 10, 8, true, 2.8, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldHoldForChargedSpearHit(
                true, true, 10, 8, false, 1.9, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldHoldForChargedSpearHit(
                true, true, 5, 8, false, 2.8, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldHoldForChargedSpearHit(
                true, true, 10, 8, false, 2.8, 1.5));

        double spearClimb = dev.workutadlc.module.impl.ElytraTargetModule.computeSpearDoublePopClimbAltitude(
                10.6, true, true, 8, 48.0, 60.0);
        assertEquals(14.7, spearClimb, 0.1);
        assertEquals(10.6, dev.workutadlc.module.impl.ElytraTargetModule.computeSpearDoublePopClimbAltitude(
                10.6, false, true, 8, 48.0, 60.0), 1e-4);
        assertEquals(10.6, dev.workutadlc.module.impl.ElytraTargetModule.computeSpearDoublePopClimbAltitude(
                10.6, true, false, 8, 48.0, 60.0), 1e-4);
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldStartElytraSpearCharge(
                true, true, true, 0, 20.0, 1.35, 0.90));

        // 8. Chase Sword protection & AC-safe Dive-Smash / MaceHelper guards
        assertTrue(MaceHelperModule.shouldResetFuntimeForState(false, false, false, true));
        assertFalse(MaceHelperModule.shouldResetFuntimeForState(false, false, false, false));
        assertFalse(MaceHelperModule.hasRequiredMaceHeight(false, false, false, true, 5.0, 5.0));
        assertTrue(MaceHelperModule.hasRequiredMaceHeight(false, false, false, false, 5.0, 5.0));

        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldExecuteInstantElytraSmash(2.5, 3.05, 0.4, 1.0));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldPrepareChestplateForSmash(4.0, 3.05, 4.5, 1.4, false));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldPrepareChestplateForSmash(4.0, 3.05, 1.2, 1.4, false));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldPrepareChestplateForSmash(4.0, 3.05, 4.5, 1.4, true));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldPrepareChestplateForSmash(7.0, 3.05, 4.5, 1.4, false));

        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldAllowSpearMaceFollowup(true, false, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldAllowSpearMaceFollowup(true, true, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldAllowSpearMaceFollowup(false, false, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldAllowSpearMaceFollowup(true, false, 1.2));

        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldSelectSwordForChase(false, false, true, 4.0, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldSelectSwordForChase(true, false, true, 4.0, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldSelectSwordForChase(false, true, true, 4.0, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldSelectSwordForChase(false, false, false, 4.0, 3.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldSelectSwordForChase(false, false, true, 7.0, 3.0));

        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldDropFreefallToBuildFall(4.5, 2.2, 1.0, -0.3, false));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldDropFreefallToBuildFall(4.5, 2.2, 3.0, -0.3, false));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldDropFreefallToBuildFall(1.5, 2.2, 1.0, -0.3, false));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldDropFreefallToBuildFall(4.5, 5.0, 1.0, -0.3, false));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldDropFreefallToBuildFall(4.5, 2.2, 1.0, -0.3, true));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldHoldForChargedSpearHit(
                true, true, 10, 8, false, 2.3, 3.0));
    }

    @Test
    void autoPotionBuffSelectionScoringAndLocalizationWorkCorrectly() {
        ModuleManager mm = ModuleManager.getInstance();
        var ap = mm.getAutoPotion();
        assertNotNull(ap);
        assertEquals("auto_potion", ap.getId());
        assertEquals("AutoPotion", ap.getName());
        assertEquals(Category.PLAYER, ap.getCategory());
        assertEquals(dev.workutadlc.module.ModuleTier.RAGE, ap.getTier());

        assertEquals(List.of("Силка", "Скорка", "Огнестойка"), ap.getPotionsSetting().getOptions());
        assertTrue(ap.getPotionsSetting().isSelected("Силка"));
        assertTrue(ap.getPotionsSetting().isSelected("Скорка"));
        assertTrue(ap.getPotionsSetting().isSelected("Огнестойка"));
        assertTrue(ap.getDisableAfterUseSetting().get());
        assertEquals(2, ap.getDelaySetting().getInt());
        assertEquals(List.of("Silent", "Use Inventory", "Return Slot", "Only On Ground"),
                ap.getOptionsSetting().getOptions());
        assertTrue(ap.getOptionsSetting().isSelected("Silent"));
        assertTrue(ap.getOptionsSetting().isSelected("Use Inventory"));
        assertTrue(ap.getOptionsSetting().isSelected("Return Slot"));
        assertFalse(ap.getOptionsSetting().isSelected("Only On Ground"));
        assertNotNull(ap.getSettings().stream().filter(s -> s.getName().equals("Work In GUI")).findFirst().orElse(null));

        assertTrue(dev.workutadlc.module.impl.AutoPotionModule.isBuffEffectMissing(false, 0, false, 0));
        assertFalse(dev.workutadlc.module.impl.AutoPotionModule.isBuffEffectMissing(true, 100, false, 0));
        assertTrue(dev.workutadlc.module.impl.AutoPotionModule.isBuffEffectMissing(true, 15, false, 0));
        assertFalse(dev.workutadlc.module.impl.AutoPotionModule.isBuffEffectMissing(true, -1, true, 0));
        assertFalse(dev.workutadlc.module.impl.AutoPotionModule.isBuffEffectMissing(false, 0, false, 5));

        int singleInv = dev.workutadlc.module.impl.AutoPotionModule.scorePotionCandidate(1, 1, 3600, 0, false);
        int singleHotbar = dev.workutadlc.module.impl.AutoPotionModule.scorePotionCandidate(1, 1, 3600, 0, true);
        int higherAmp = dev.workutadlc.module.impl.AutoPotionModule.scorePotionCandidate(1, 2, 3600, 0, false);
        int comboInv = dev.workutadlc.module.impl.AutoPotionModule.scorePotionCandidate(2, 0, 1200, 0, false);
        int harmful = dev.workutadlc.module.impl.AutoPotionModule.scorePotionCandidate(1, 1, 3600, 1, true);
        assertEquals(Integer.MIN_VALUE, dev.workutadlc.module.impl.AutoPotionModule.scorePotionCandidate(0, 1, 3600, 0, true));
        assertTrue(singleHotbar > singleInv);
        assertTrue(higherAmp > singleHotbar);
        assertTrue(comboInv > higherAmp);
        assertTrue(harmful < singleInv);

        assertTrue(dev.workutadlc.module.impl.AutoPotionModule.shouldAutoDisableAfterCycle(true, true, false));
        assertFalse(dev.workutadlc.module.impl.AutoPotionModule.shouldAutoDisableAfterCycle(true, true, true));
        assertFalse(dev.workutadlc.module.impl.AutoPotionModule.shouldAutoDisableAfterCycle(false, true, false));

        assertFalse(dev.workutadlc.module.impl.AutoPotionModule.shouldPauseForPlayerState(false, false, false, false, false));
        assertTrue(dev.workutadlc.module.impl.AutoPotionModule.shouldPauseForPlayerState(true, false, false, false, true));
        assertTrue(dev.workutadlc.module.impl.AutoPotionModule.shouldPauseForPlayerState(false, true, false, false, true));
        assertTrue(dev.workutadlc.module.impl.AutoPotionModule.shouldPauseForPlayerState(false, false, true, false, true));
        assertTrue(dev.workutadlc.module.impl.AutoPotionModule.shouldPauseForPlayerState(false, false, false, true, false));

        dev.workutadlc.gui.PulseLocalization.Language prevLang = dev.workutadlc.gui.PulseLocalization.getLanguage();
        try {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.RU);
            assertEquals("Зелья", dev.workutadlc.gui.PulseLocalization.settingLabel("Potions"));
            assertEquals("Выключать после", dev.workutadlc.gui.PulseLocalization.settingLabel("Disable After Use"));
            assertEquals("Только на земле", dev.workutadlc.gui.PulseLocalization.settingLabel("Only On Ground"));
            assertEquals("Силка", dev.workutadlc.gui.PulseLocalization.optionLabel("Силка"));
            assertTrue(dev.workutadlc.gui.PulseLocalization.moduleDescription(ap).contains("силка"));

            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.EN);
            assertEquals("Strength", dev.workutadlc.gui.PulseLocalization.optionLabel("Силка"));
            assertEquals("Speed", dev.workutadlc.gui.PulseLocalization.optionLabel("Скорка"));
            assertEquals("Fire Resistance", dev.workutadlc.gui.PulseLocalization.optionLabel("Огнестойка"));
        } finally {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(prevLang);
        }
    }

    @Test
    void continuousYawCrystalAcSafetyElytraWeaponGateAndAutoMaceEatWorkCorrectly() {
        ModuleManager mm = ModuleManager.getInstance();

        // 1. Continuous yaw unwrapping prevents AimModulo360 jumps across +-180 deg
        assertEquals(190.0f, dev.workutadlc.util.SilentRotationManager.unwrapContinuousYaw(-170.0f, 175.0f), 1e-4f);
        assertEquals(-185.0f, dev.workutadlc.util.SilentRotationManager.unwrapContinuousYaw(175.0f, -170.0f), 1e-4f);

        // 2. CrystalAura 1-tick rotation sync & visible block face guards
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.isRotationSyncedForAction(
                12.0f, 45.0f, 10.0f, 46.0f, 10.0f, 46.0f, 8.0f));
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.isRotationSyncedForAction(
                -40.0f, 10.0f, 10.0f, 46.0f, 10.0f, 46.0f, 8.0f));
        net.minecraft.core.BlockPos block = new net.minecraft.core.BlockPos(10, 64, 10);
        assertTrue(dev.workutadlc.module.impl.CrystalAuraModule.isFaceVisibleFromEye(
                new Vec3(10.5, 66.6, 10.5), block, net.minecraft.core.Direction.UP));
        assertFalse(dev.workutadlc.module.impl.CrystalAuraModule.isFaceVisibleFromEye(
                new Vec3(10.5, 62.0, 10.5), block, net.minecraft.core.Direction.UP));

        // 3. ElytraPvP + KillAura allowed weapon whitelist
        assertTrue(dev.workutadlc.module.impl.KillAuraModule.isAllowedElytraAttackItem(true, false, false, false));
        assertTrue(dev.workutadlc.module.impl.KillAuraModule.isAllowedElytraAttackItem(false, true, false, false));
        assertTrue(dev.workutadlc.module.impl.KillAuraModule.isAllowedElytraAttackItem(false, false, true, false));
        assertTrue(dev.workutadlc.module.impl.KillAuraModule.isAllowedElytraAttackItem(false, false, false, true));
        assertFalse(dev.workutadlc.module.impl.KillAuraModule.isAllowedElytraAttackItem(false, false, false, false));

        // 4. AutoMace Auto Eat settings, thresholds, food scoring & localization
        var am = mm.getAutoMace();
        assertTrue(am.getAutoEatSetting().get());
        assertEquals(10, am.getEatHungerSetting().getInt());

        assertTrue(dev.workutadlc.module.impl.AutoMaceModule.shouldStartAutoEat(true, false, 10, 10, false, true));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldStartAutoEat(false, false, 10, 10, false, true));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldStartAutoEat(true, true, 10, 10, false, true));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldStartAutoEat(true, false, 14, 10, false, true));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldStartAutoEat(true, false, 8, 10, true, true));
        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldStartAutoEat(true, false, 8, 10, false, false));

        assertFalse(dev.workutadlc.module.impl.AutoMaceModule.shouldStopAutoEat(false, 12, 10, true));
        assertTrue(dev.workutadlc.module.impl.AutoMaceModule.shouldStopAutoEat(false, 16, 10, true));
        assertTrue(dev.workutadlc.module.impl.AutoMaceModule.shouldStopAutoEat(true, 10, 10, true));
        assertTrue(dev.workutadlc.module.impl.AutoMaceModule.shouldStopAutoEat(false, 10, 10, false));

        int unsafeScore = dev.workutadlc.module.impl.AutoMaceModule.scoreFoodItem(4, 0.8f, false, true, true);
        int appleInv = dev.workutadlc.module.impl.AutoMaceModule.scoreFoodItem(4, 2.4f, false, false, false);
        int steakHotbar = dev.workutadlc.module.impl.AutoMaceModule.scoreFoodItem(8, 12.8f, false, false, true);
        int goldenCarrot = dev.workutadlc.module.impl.AutoMaceModule.scoreFoodItem(6, 14.4f, false, false, false);
        assertEquals(Integer.MIN_VALUE, unsafeScore);
        assertTrue(steakHotbar > appleInv);
        assertTrue(goldenCarrot > appleInv);

        dev.workutadlc.gui.PulseLocalization.Language prevLang = dev.workutadlc.gui.PulseLocalization.getLanguage();
        try {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.RU);
            assertEquals("Авто-еда", dev.workutadlc.gui.PulseLocalization.settingLabel("Auto Eat"));
            assertEquals("Порог сытости", dev.workutadlc.gui.PulseLocalization.settingLabel("Eat Hunger"));
        } finally {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(prevLang);
        }

        // 5. 3D obstacle avoidance & under-canopy detection in ElytraTarget
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.isTargetUnderCanopy(3.5, 1, 8.0));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.isTargetUnderCanopy(12.0, 5, 8.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.isTargetUnderCanopy(12.0, 1, 8.0));

        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.isObstacleBetweenPlayerAndTarget(2.0, 2.8));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.isObstacleBetweenPlayerAndTarget(3.5, 2.8));

        double blockedFwd = dev.workutadlc.module.impl.ElytraTargetModule.scoreAvoidanceCandidate(
                1.5, 6.0, 0.0f, 0.0f, false, 1.0, 6.0, 10.0);
        double clearSide = dev.workutadlc.module.impl.ElytraTargetModule.scoreAvoidanceCandidate(
                6.0, 6.0, 25.0f, 0.0f, false, 0.9, 6.0, 10.0);
        double clearSameSide = dev.workutadlc.module.impl.ElytraTargetModule.scoreAvoidanceCandidate(
                6.0, 6.0, 25.0f, 0.0f, true, 0.9, 6.0, 10.0);
        double upUnderCeiling = dev.workutadlc.module.impl.ElytraTargetModule.scoreAvoidanceCandidate(
                6.0, 6.0, 0.0f, -22.0f, false, 0.8, 6.0, 1.8);
        double downNearGround = dev.workutadlc.module.impl.ElytraTargetModule.scoreAvoidanceCandidate(
                6.0, 6.0, 0.0f, 18.0f, false, 0.8, 1.5, 10.0);
        assertTrue(clearSide > blockedFwd);
        assertTrue(clearSameSide > clearSide);
        assertTrue(clearSide > upUnderCeiling);
        assertTrue(clearSide > downNearGround);

        // 6. Offhand Spear + Mainhand Mace Double-Pop & AutoTotem coordination
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldUseOffhandSpearDoublePop(
                true, true, true, true, false));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldUseOffhandSpearDoublePop(
                false, true, true, true, false));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldUseOffhandSpearDoublePop(
                true, false, true, true, false));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldUseOffhandSpearDoublePop(
                true, true, false, true, false));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldUseOffhandSpearDoublePop(
                true, true, true, false, false));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldUseOffhandSpearDoublePop(
                true, true, true, true, true));

        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldStrikeMaceImmediatelyAfterSpearHit(
                true, 2.7, 3.05, 4.2));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldStrikeMaceImmediatelyAfterSpearHit(
                false, 2.7, 3.05, 4.2));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldStrikeMaceImmediatelyAfterSpearHit(
                true, 3.6, 3.05, 4.2));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldStrikeMaceImmediatelyAfterSpearHit(
                true, 2.7, 3.05, 1.4));

        assertTrue(AutoTotemModule.shouldSuppressNonFatalTotemForOffhandSpear(true, false, false, false));
        assertFalse(AutoTotemModule.shouldSuppressNonFatalTotemForOffhandSpear(false, false, false, false));
        assertFalse(AutoTotemModule.shouldSuppressNonFatalTotemForOffhandSpear(true, true, false, false));
        assertFalse(AutoTotemModule.shouldSuppressNonFatalTotemForOffhandSpear(true, false, true, false));
        assertFalse(AutoTotemModule.shouldSuppressNonFatalTotemForOffhandSpear(true, false, false, true));

        // 7. Spear dive window [2.15, 4.5 + speed + 0.85] & server-tick intercept look angles
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldHoldForSpearDiveWindow(
                true, true, 10, 8, false, 5.4, 1.6, 3.5));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldHoldForSpearDiveWindow(
                true, true, 6, 8, false, 4.8, 1.5, 3.5));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldHoldForSpearDiveWindow(
                true, true, 10, 8, false, 2.0, 1.6, 3.5));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldHoldForSpearDiveWindow(
                true, true, 10, 8, true, 5.4, 1.6, 3.5));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldHoldForSpearDiveWindow(
                true, true, 10, 8, false, 5.4, 1.6, 1.5));

        Vec3 eyeSpear = new Vec3(0.0, 70.0, 0.0);
        Vec3 tgtCenter = new Vec3(0.0, 65.0, 4.0);
        Vec3 pVelLat = new Vec3(1.2, -0.8, 0.4);
        Vec3 tVelLat = new Vec3(0.25, 0.0, 0.0);
        float[] staticLook = dev.workutadlc.module.impl.CrystalAuraModule.computeLookAngles(eyeSpear, tgtCenter);
        float[] interceptLook = dev.workutadlc.module.impl.ElytraTargetModule.computeSpearInterceptLookAngles(
                eyeSpear, pVelLat, tgtCenter, tVelLat, 100.0, true);
        float[] expectedNextEyeLook = dev.workutadlc.module.impl.CrystalAuraModule.computeLookAngles(
                eyeSpear.add(pVelLat), tgtCenter.add(tVelLat.scale(2.0)));
        assertNotEquals(staticLook[0], interceptLook[0], 1.0f);
        assertEquals(expectedNextEyeLook[0], interceptLook[0], 0.05f);
        assertEquals(expectedNextEyeLook[1], interceptLook[1], 0.05f);

        // 8. Flat-ground obstacle filtering & straight-line pursuit
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.isObstacleBlockHit(true, 64.0, 64.0, 68.0));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.isObstacleBlockHit(false, 64.5, 64.0, 68.0));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.isObstacleBlockHit(true, 67.5, 64.0, 72.0));

        Vec3 straightOrigin = new Vec3(0.0, 72.0, 0.0);
        Vec3 straightTarget = new Vec3(10.0, 72.0, 0.0);
        float[] straightDirect = dev.workutadlc.module.impl.CrystalAuraModule.computeLookAngles(straightOrigin, straightTarget);
        float[] straightPursuit = dev.workutadlc.module.impl.ElytraTargetModule.computeVelocityPursuitAngles(
                straightOrigin, new Vec3(0.95, 0.0, 0.15), straightTarget, 10.0);
        assertEquals(0.0f, Math.abs(net.minecraft.util.Mth.wrapDegrees(straightPursuit[0] - straightDirect[0])), 0.1f);
        assertEquals(straightDirect[1], straightPursuit[1], 0.1f);
    }

    @Test
    void scaffoldPresetsLogicAndLocalizationWorkCorrectly() {
        ModuleManager mm = ModuleManager.getInstance();
        var sc = mm.getScaffold();
        assertNotNull(sc);
        assertEquals("scaffold", sc.getId());
        assertEquals("Scaffold", sc.getName());
        assertEquals(Category.MOVEMENT, sc.getCategory());
        assertEquals(dev.workutadlc.module.ModuleTier.RAGE, sc.getTier());

        assertEquals(List.of("Legit", "Rage"), sc.getPresetSetting().getModes());
        assertEquals("Legit", sc.getPresetSetting().get());
        assertEquals("Smooth", sc.getRotationSetting().get());
        assertEquals(50.0, sc.getRotationSpeedSetting().get(), 0.01);
        assertEquals(0.45, sc.getSmoothnessSetting().get(), 0.01);
        assertTrue(sc.getMoveFixSetting().get());
        assertEquals("Off", sc.getSprintSetting().get());
        assertEquals(1, sc.getPlaceDelaySetting().getInt());
        assertTrue(sc.getEdgeSneakSetting().get());
        assertEquals(0.0, sc.getExpandSetting().get(), 0.01);
        assertEquals("Off", sc.getTowerSetting().get());
        assertFalse(sc.getOptionsSetting().isSelected("Keep Y"));
        assertFalse(sc.getOptionsSetting().isSelected("Use Inventory"));

        // Switch to Rage preset
        sc.getPresetSetting().setValue("Rage");
        assertEquals("Rage", sc.getPresetSetting().get());
        assertEquals("Snap", sc.getRotationSetting().get());
        assertEquals(135.0, sc.getRotationSpeedSetting().get(), 0.01);
        assertEquals(0.10, sc.getSmoothnessSetting().get(), 0.01);
        assertTrue(sc.getMoveFixSetting().get());
        assertEquals("Always", sc.getSprintSetting().get());
        assertEquals(0, sc.getPlaceDelaySetting().getInt());
        assertFalse(sc.getEdgeSneakSetting().get());
        assertEquals(1.0, sc.getExpandSetting().get(), 0.01);
        assertEquals("Fast", sc.getTowerSetting().get());
        assertTrue(sc.getOptionsSetting().isSelected("Keep Y"));
        assertTrue(sc.getOptionsSetting().isSelected("Use Inventory"));

        // Switch back to Legit preset
        sc.getPresetSetting().setValue("Legit");
        assertEquals("Smooth", sc.getRotationSetting().get());
        assertEquals(50.0, sc.getRotationSpeedSetting().get(), 0.01);
        assertEquals("Off", sc.getSprintSetting().get());
        assertEquals(1, sc.getPlaceDelaySetting().getInt());
        assertTrue(sc.getEdgeSneakSetting().get());
        assertEquals(0.0, sc.getExpandSetting().get(), 0.01);
        assertEquals("Off", sc.getTowerSetting().get());
        assertFalse(sc.getOptionsSetting().isSelected("Keep Y"));

        // Pure Scaffold helpers
        assertTrue(dev.workutadlc.module.impl.ScaffoldModule.shouldSneakAtBlockEdge(true, true, true, true, false, 0.0, 0.22));
        assertTrue(dev.workutadlc.module.impl.ScaffoldModule.shouldSneakAtBlockEdge(true, false, true, false, true, 0.25, 0.22));
        assertFalse(dev.workutadlc.module.impl.ScaffoldModule.shouldSneakAtBlockEdge(true, true, false, true, true, 0.35, 0.22));
        assertFalse(dev.workutadlc.module.impl.ScaffoldModule.shouldSneakAtBlockEdge(false, false, true, true, true, 0.35, 0.22));

        assertEquals(63, dev.workutadlc.module.impl.ScaffoldModule.computeTargetBlockY(64.5, true, 64, false, false, 0.25));
        assertEquals(64, dev.workutadlc.module.impl.ScaffoldModule.computeTargetBlockY(65.2, false, 64, false, false, 0.25));
        assertEquals(64, dev.workutadlc.module.impl.ScaffoldModule.computeTargetBlockY(65.2, true, 64, false, true, 0.25));

        assertTrue(dev.workutadlc.module.impl.ScaffoldModule.isRotationReadyForPlace("Off", 0f, 0f, 0f, 0f, 120f, 45f));
        assertTrue(dev.workutadlc.module.impl.ScaffoldModule.isRotationReadyForPlace("Snap", 0f, 0f, 100f, 75f, 105f, 78f));
        assertFalse(dev.workutadlc.module.impl.ScaffoldModule.isRotationReadyForPlace("Snap", 0f, 0f, 10f, 10f, 90f, 78f));
        assertTrue(dev.workutadlc.module.impl.ScaffoldModule.isRotationReadyForPlace("Smooth", 100f, 75f, 102f, 76f, 102f, 76f));

        int invScore = dev.workutadlc.module.impl.ScaffoldModule.scoreBlockCandidate(32, false, false);
        int hotbarScore = dev.workutadlc.module.impl.ScaffoldModule.scoreBlockCandidate(32, false, true);
        int heldScore = dev.workutadlc.module.impl.ScaffoldModule.scoreBlockCandidate(32, true, true);
        assertEquals(Integer.MIN_VALUE, dev.workutadlc.module.impl.ScaffoldModule.scoreBlockCandidate(0, true, true));
        assertTrue(heldScore > hotbarScore && hotbarScore > invScore);

        dev.workutadlc.gui.PulseLocalization.Language prevLang = dev.workutadlc.gui.PulseLocalization.getLanguage();
        try {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.RU);
            assertEquals("Пресет", dev.workutadlc.gui.PulseLocalization.settingLabel("Preset"));
            assertEquals("Легит", dev.workutadlc.gui.PulseLocalization.optionLabel("Legit"));
            assertEquals("Рейдж", dev.workutadlc.gui.PulseLocalization.optionLabel("Rage"));
            assertEquals("Присед на краю", dev.workutadlc.gui.PulseLocalization.settingLabel("Edge Sneak"));
            assertEquals("Башня", dev.workutadlc.gui.PulseLocalization.settingLabel("Tower"));
            assertTrue(dev.workutadlc.gui.PulseLocalization.moduleDescription(sc).contains("Легит"));

            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.EN);
            assertEquals("Preset", dev.workutadlc.gui.PulseLocalization.settingLabel("Preset"));
            assertEquals("Legit", dev.workutadlc.gui.PulseLocalization.optionLabel("Legit"));
            assertEquals("Rage", dev.workutadlc.gui.PulseLocalization.optionLabel("Rage"));
        } finally {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(prevLang);
        }
    }

    @Test
    void elytraPvpFlightSafetyAndHitAccuracyHelpersWorkCorrectly() {
        // 1. Open-sky velocity path must not falsely trigger 3D obstacle avoidance
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.isVelocityPathBlocked(6.5, 6.5, 1.4, 30.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.isVelocityPathBlocked(6.4, 6.5, 1.4, 30.0));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.isVelocityPathBlocked(3.0, 6.5, 1.4, 30.0));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.isVelocityPathBlocked(4.5, 6.5, 1.4, 8.0));

        // 2. Kinetic ground/ceiling safety flare prevents slamming into ground without pulling up on target swoop
        assertEquals(-26.0f, dev.workutadlc.module.impl.ElytraTargetModule.computeKineticSafePitch(
                42.0f, 1.8, -0.8, 1.3, false), 0.01f);
        assertEquals(-8.0f, dev.workutadlc.module.impl.ElytraTargetModule.computeKineticSafePitch(
                20.0f, 1.6, -0.35, 1.1, false), 0.01f);
        assertEquals(22.0f, dev.workutadlc.module.impl.ElytraTargetModule.computeKineticSafePitch(
                22.0f, 2.0, -0.35, 1.2, false), 0.01f);
        assertEquals(35.0f, dev.workutadlc.module.impl.ElytraTargetModule.computeKineticSafePitch(
                35.0f, 9.0, -0.8, 1.4, false), 0.01f);
        assertEquals(6.0f, dev.workutadlc.module.impl.ElytraTargetModule.computeKineticSafePitch(
                -25.0f, 5.0, -0.1, 1.1, true), 0.01f);

        // 2b. Clean climb approach keeps steady heading when close below staging altitude (no 180-deg looping)
        float[] climbClose = dev.workutadlc.module.impl.ElytraTargetModule.computeClimbApproachAngles(
                new Vec3(1.0, 66.0, 0.0), Vec3.ZERO, new Vec3(0.0, 64.0, 0.0), 14.0, 45.0f);
        assertEquals(45.0f, climbClose[0], 0.01f);
        assertEquals(-34.0f, climbClose[1], 0.01f);

        float[] climbFar = dev.workutadlc.module.impl.ElytraTargetModule.computeClimbApproachAngles(
                new Vec3(12.0, 66.0, 0.0), Vec3.ZERO, new Vec3(0.0, 64.0, 0.0), 14.0, 45.0f);
        assertTrue(climbFar[1] >= -36.0f && climbFar[1] <= 5.0f);

        float[] climbHigh = dev.workutadlc.module.impl.ElytraTargetModule.computeClimbApproachAngles(
                new Vec3(10.0, 78.0, 0.0), Vec3.ZERO, new Vec3(0.0, 64.0, 0.0), 14.0, 45.0f);
        assertTrue(climbHigh[1] >= -12.0f && climbHigh[1] <= 14.0f);

        // 3. Rocket firing guard blocks diving rockets into ground or walls
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.isRocketFlightPathSafe(3.2, 1.5, 10.0, 0.0f));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.isRocketFlightPathSafe(8.0, 1.5, 3.5, 25.0f));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.isRocketFlightPathSafe(8.0, 1.5, 10.0, 10.0f));

        // 4. Mace drop-fall ground emergency abort prevents fatal fall damage when smash isn't ready
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldAbortDropForGroundSafety(
                2.8, -1.1, 6.5, 5.0, 3.05, false));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldAbortDropForGroundSafety(
                2.0, -0.95, 5.0, 2.8, 3.05, false));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldAbortDropForGroundSafety(
                2.0, -0.95, 5.0, 2.8, 3.05, true));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldAbortDropForGroundSafety(
                6.0, -0.8, 2.0, 5.0, 3.05, false));

        // 5. KillAura aims at real hitbox inside melee range instead of empty-air ghost box
        net.minecraft.world.phys.AABB realBox = new net.minecraft.world.phys.AABB(0, 64, 0, 0.6, 65.8, 0.6);
        net.minecraft.world.phys.AABB ghostBox = realBox.move(2.5, 0.0, 0.0);
        assertSame(realBox, dev.workutadlc.module.impl.KillAuraModule.resolveElytraAttackBox(
                realBox, ghostBox, 3.2, 3.0));
        assertSame(ghostBox, dev.workutadlc.module.impl.KillAuraModule.resolveElytraAttackBox(
                realBox, ghostBox, 5.2, 3.0));
    }

    @Test
    void elytraDoublePopStraightClimbAndDiveConvergesCleanly() {
        // 1. Climb altitude accounts for both required Mace fall + 4m margin and Spear charge time
        double altNoSpear = dev.workutadlc.module.impl.ElytraTargetModule.computeDoublePopClimbAltitude(
                10.0, false, true, 8, 48.0, 60.0);
        double altWithSpear = dev.workutadlc.module.impl.ElytraTargetModule.computeDoublePopClimbAltitude(
                10.0, true, true, 8, 48.0, 60.0);
        assertEquals(14.0, altNoSpear, 0.01);
        assertEquals(17.8, altWithSpear, 0.01);

        // 2. Straight climb angles & dive cone trigger
        float[] straightUp = dev.workutadlc.module.impl.ElytraTargetModule.computeStraightClimbAngles(
                new Vec3(1.0, 65.0, 0.0), new Vec3(0.0, 64.0, 0.0), 17.8, 30.0f);
        assertEquals(30.0f, straightUp[0], 0.01f);
        assertEquals(-72.0f, straightUp[1], 0.01f);

        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldStartStraightDive(10.0, 17.8, 2.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldStartStraightDive(17.5, 17.8, 12.0));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldStartStraightDive(17.5, 17.8, 4.0));

        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireStraightClimbRocket(
                true, 0, false, 5.0, 17.8, 0.2, 0.6, -72.0f));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldFireStraightClimbRocket(
                true, 0, false, 5.0, 17.8, 0.2, 0.6, 10.0f));

        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.isSpearDoublePopHitDetected(true, true, false, 4.0));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.isSpearDoublePopHitDetected(true, false, true, 5.0));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.isSpearDoublePopHitDetected(false, true, true, 3.0));

        // 3. Closed-loop physics simulation: straight climb -> downward firework dive -> Spear armed -> Mace smash reach
        Vec3 target = new Vec3(0.0, 64.0, 0.0);
        Vec3 targetCenter = new Vec3(0.0, 64.9, 0.0);
        net.minecraft.world.phys.AABB targetBox = new net.minecraft.world.phys.AABB(-0.3, 64.0, -0.3, 0.3, 65.8, 0.3);
        double requiredFall = 10.0;
        int spearDelay = 8;
        double climbAlt = dev.workutadlc.module.impl.ElytraTargetModule.computeDoublePopClimbAltitude(
                requiredFall, true, true, spearDelay, 48.0, 60.0);

        Vec3 pPos = new Vec3(0.0, 66.0, 0.0);
        Vec3 pVel = new Vec3(0.15, 0.35, 0.0);
        float curYaw = 90.0f;
        float curPitch = -62.0f;
        int fwCd = 0;
        boolean diving = false;
        boolean diveRocketFired = false;
        int spearTicks = 0;
        boolean reachedSmash = false;
        double fallDist = 0.0;
        double maxZDeviation = 0.0;

        for (int tick = 0; tick < 80; tick++) {
            maxZDeviation = Math.max(maxZDeviation, Math.abs(pPos.z));
            if (fwCd > 0) fwCd--;

            if (!diving) {
                double curH = pPos.y - target.y;
                double horiz = Math.hypot(target.x - pPos.x, target.z - pPos.z);
                if (dev.workutadlc.module.impl.ElytraTargetModule.shouldStartStraightDive(curH, climbAlt, horiz)) {
                    diving = true;
                    float[] downLook = dev.workutadlc.module.impl.CrystalAuraModule.computeLookAngles(
                            pPos.add(0.0, 1.62, 0.0), targetCenter);
                    curYaw = downLook[0];
                    curPitch = downLook[1];
                    Vec3 look = Vec3.directionFromRotation(curPitch, curYaw);
                    pVel = pVel.add(
                            look.x * 0.1 + (look.x * 1.5 - pVel.x) * 0.5,
                            look.y * 0.1 + (look.y * 1.5 - pVel.y) * 0.5,
                            look.z * 0.1 + (look.z * 1.5 - pVel.z) * 0.5
                    );
                    diveRocketFired = true;
                    fwCd = 12;
                } else {
                    float[] upLook = dev.workutadlc.module.impl.ElytraTargetModule.computeStraightClimbAngles(
                            pPos.add(0.0, 1.62, 0.0), target, climbAlt, curYaw);
                    float[] stepped = dev.workutadlc.module.impl.CrystalAuraModule.stepSmoothRotation(
                            curYaw, curPitch, upLook[0], upLook[1], 150.0f, 0.05f, 0.5);
                    curYaw = stepped[0];
                    curPitch = stepped[1];
                    if (dev.workutadlc.module.impl.ElytraTargetModule.shouldFireStraightClimbRocket(
                            true, fwCd, false, curH, climbAlt, pVel.y, pVel.length(), curPitch)) {
                        Vec3 look = Vec3.directionFromRotation(curPitch, curYaw);
                        pVel = pVel.add(
                                look.x * 0.1 + (look.x * 1.5 - pVel.x) * 0.5,
                                look.y * 0.1 + (look.y * 1.5 - pVel.y) * 0.5,
                                look.z * 0.1 + (look.z * 1.5 - pVel.z) * 0.5
                        );
                        fwCd = 10;
                    }
                }
            } else {
                spearTicks++;
                Vec3 eye = pPos.add(0.0, 1.62, 0.0);
                double boxDist = dev.workutadlc.module.impl.TriggerBotModule.distanceToBox(eye, targetBox);
                if (boxDist <= 3.05 && fallDist >= requiredFall && spearTicks >= spearDelay) {
                    reachedSmash = true;
                    break;
                }
                float[] downLook = dev.workutadlc.module.impl.CrystalAuraModule.computeLookAngles(eye, targetCenter);
                float[] stepped = dev.workutadlc.module.impl.CrystalAuraModule.stepSmoothRotation(
                        curYaw, curPitch, downLook[0], downLook[1], 165.0f, 0.03f, 0.5);
                curYaw = stepped[0];
                curPitch = stepped[1];
            }

            // Vanilla LivingEntity.updateFallFlyingMovement physics + fallDistance tracking
            Vec3 look = Vec3.directionFromRotation(curPitch, curYaw);
            double horizLook = Math.hypot(look.x, look.z);
            double horizVel = Math.hypot(pVel.x, pVel.z);
            double pitchRad = Math.toRadians(curPitch);
            double cosSq = Math.cos(pitchRad) * Math.cos(pitchRad);
            pVel = pVel.add(0.0, 0.08 * (-1.0 + cosSq * 0.75), 0.0);
            if (pVel.y < 0.0 && horizLook > 0.0) {
                double d = pVel.y * -0.1 * cosSq;
                pVel = pVel.add(look.x * d / horizLook, d, look.z * d / horizLook);
            }
            if (pitchRad < 0.0 && horizLook > 0.0) {
                double lift = horizVel * (-Math.sin(pitchRad)) * 0.04;
                pVel = pVel.add(-look.x * lift / horizLook, lift * 3.2, -look.z * lift / horizLook);
            }
            if (horizLook > 0.0) {
                pVel = pVel.add(
                        (look.x / horizLook * horizVel - pVel.x) * 0.1,
                        0.0,
                        (look.z / horizLook * horizVel - pVel.z) * 0.1
                );
            }
            pVel = new Vec3(pVel.x * 0.99, pVel.y * 0.98, pVel.z * 0.99);
            pPos = pPos.add(pVel);
            if (pVel.y < 0.0) {
                fallDist += -pVel.y;
            } else {
                fallDist = 0.0;
            }
            assertTrue(pPos.y >= 64.0, "Player hit ground before smash at y=" + pPos.y);
        }

        assertTrue(diving && diveRocketFired, "Expected climb to enter downward rocket dive");
        assertTrue(reachedSmash, "Expected straight dive to reach smash window with Spear armed & lethal fallDist");
        assertTrue(maxZDeviation < 0.5, "Expected straight climb/dive trajectory with minimal lateral drift, z=" + maxZDeviation);
    }

    @Test
    void elytraTargetMaceDelayTimingAndDiveSafety() {
        assertEquals(1, dev.workutadlc.module.impl.ElytraTargetModule.computeMaceDelayTicks(0.0));
        assertEquals(1, dev.workutadlc.module.impl.ElytraTargetModule.computeMaceDelayTicks(50.0));
        assertEquals(2, dev.workutadlc.module.impl.ElytraTargetModule.computeMaceDelayTicks(60.0));
        assertEquals(2, dev.workutadlc.module.impl.ElytraTargetModule.computeMaceDelayTicks(100.0));
        assertEquals(3, dev.workutadlc.module.impl.ElytraTargetModule.computeMaceDelayTicks(150.0));

        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.isMaceDelayElapsed(0, 1, 1.0, -1.5));
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.isMaceDelayElapsed(1, 2, 3.2, -1.3));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.isMaceDelayElapsed(2, 2, 3.2, -1.3));
        assertTrue(dev.workutadlc.module.impl.ElytraTargetModule.isMaceDelayElapsed(1, 3, 1.4, -1.5));

        assertTrue(
                dev.workutadlc.module.impl.ElytraTargetModule.computeChestSwapPrepDistance(3.05, 1.5, 2)
                        > dev.workutadlc.module.impl.ElytraTargetModule.computeChestSwapPrepDistance(3.05, 1.5, 1)
        );
        assertFalse(dev.workutadlc.module.impl.ElytraTargetModule.shouldAbortDropForGroundSafety(
                4.5, -1.5, 12.0, 4.3, 3.20, false));

        dev.workutadlc.gui.PulseLocalization.Language prevLang = dev.workutadlc.gui.PulseLocalization.getLanguage();
        try {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(dev.workutadlc.gui.PulseLocalization.Language.RU);
            assertEquals("Задержка булавы", dev.workutadlc.gui.PulseLocalization.settingLabel("Mace Delay"));
        } finally {
            dev.workutadlc.gui.PulseLocalization.setLanguageQuiet(prevLang);
        }
    }
}
