package dev.workutadlc.check;

import static com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
import static com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import dev.workutadlc.config.ConfigManager;
import dev.workutadlc.cosmetic.CosmeticCatalog;
import dev.workutadlc.gui.HudDragManager;
import dev.workutadlc.gui.PulseClickGuiScreen;
import dev.workutadlc.gui.PulseLocalization;
import dev.workutadlc.gui.WorkutaDLCMainMenuScreen;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.theme.M3ThemeManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

public final class UiCheck implements FabricClientGameTest {
    // Measure screen extraction only. Allocation and timings are diagnostics, never
    // FPS assertions: background load, JVM warm-up and the graphics backend vary.
    private static final class FrameProbe {
        private final com.sun.management.ThreadMXBean bean =
                java.lang.management.ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        private final long[] elapsed = new long[1024], bytes = new long[1024];
        private boolean recording;
        private long start, allocated;
        private int count;

        void install() {
            ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
                if (!(screen instanceof PulseClickGuiScreen || screen instanceof WorkutaDLCMainMenuScreen)) return;
                ScreenEvents.beforeExtract(screen).register((s, g, x, y, partialTick) -> {
                    if (!recording || count == elapsed.length) return;
                    allocated = allocation();
                    start = System.nanoTime();
                });
                ScreenEvents.afterExtract(screen).register((s, g, x, y, partialTick) -> {
                    if (!recording || count == elapsed.length) return;
                    elapsed[count] = System.nanoTime() - start;
                    bytes[count++] = allocation() - allocated;
                });
            });
        }

        long allocation() {
            return bean != null && bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled()
                    ? bean.getCurrentThreadAllocatedBytes() : 0;
        }

        void start() {
            count = 0;
            recording = true;
        }

        void stop(String name) {
            recording = false;
            if (count == 0) return;
            java.util.Arrays.sort(elapsed, 0, count);
            java.util.Arrays.sort(bytes, 0, count);
            System.out.printf(java.util.Locale.ROOT,
                    "UI PROBE %s samples=%d median=%.1f us p95=%.1f us medianBytes=%d%n",
                    name, count, elapsed[count/2] / 1000.0, elapsed[count*95/100] / 1000.0, bytes[count/2]);
        }
    }

    private static final FrameProbe PROBE = new FrameProbe();

    private static void shot(ClientGameTestContext ctx, String name) {
        ctx.waitTicks(12);
        ctx.runOnClient(mc -> PROBE.start());
        ctx.waitTicks(8);
        ctx.runOnClient(mc -> PROBE.stop(name));
        System.out.println("UI CHECK " + name + " " + ctx.takeScreenshot(name));
    }

    private static void click(ClientGameTestContext ctx, double x, double y, int button) {
        ctx.getInput().setCursorPos(x, y);
        ctx.waitTicks(5);
        ctx.getInput().holdMouseFor(button, 2);
        ctx.waitTicks(8);
    }

    private static void checkMultiplayer(ClientGameTestContext ctx) {
        var parent = ctx.computeOnClient(mc -> new JoinMultiplayerScreen(new TitleScreen()));
        ctx.runOnClient(mc -> mc.gui.setScreen(parent));
        shot(ctx, "multiplayer");
        ctx.runOnClient(mc -> {
            if (parent.children().stream().anyMatch(child -> child instanceof Button b
                    && b.getMessage().getString().matches("(Версия · .*|Version · .*)")))
                throw new AssertionError("Unexpected version picker");
        });
        ctx.setScreen(TitleScreen::new);
    }

    private static void checkProxy(java.net.ServerSocket socks) throws java.io.IOException {
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.CLIENTBOUND);
        var future = net.minecraft.network.Connection.connect(new java.net.InetSocketAddress("127.0.0.1",25561),
                net.minecraft.server.network.EventLoopGroupHolder.remote(false),connection);
        try (var peer = socks.accept()) {
            peer.setSoTimeout(4000);
            var in = new java.io.DataInputStream(peer.getInputStream());
            var out = peer.getOutputStream();
            if (in.readUnsignedByte()!=5) throw new AssertionError("SOCKS version");
            in.skipNBytes(in.readUnsignedByte());
            out.write(new byte[]{5,2});
            if (in.readUnsignedByte()!=1 || !new String(in.readNBytes(in.readUnsignedByte())).equals("test")
                    || !new String(in.readNBytes(in.readUnsignedByte())).equals("demo"))
                throw new AssertionError("SOCKS authentication");
            out.write(new byte[]{1,0});
            if (in.readInt()!=0x05010001 || in.readInt()!=0x7f000001 || in.readUnsignedShort()!=25561)
                throw new AssertionError("SOCKS target");
            out.write(new byte[]{5,0,0,1,127,0,0,1,0,1});
            System.out.println("UI CHECK SOCKS5 handshake passed");
        } finally {
            future.channel().close().awaitUninterruptibly();
        }
    }

    private static void placeCover(ClientGameTestContext ctx, BlockPos base, BlockState bottom, BlockState top) {
        ctx.runOnClient(mc -> {
            var server = mc.getSingleplayerServer();
            if (server == null) throw new AssertionError("Expected local server");
            server.execute(() -> {
                server.overworld().setBlockAndUpdate(base, bottom);
                server.overworld().setBlockAndUpdate(base.above(), top);
            });
        });
        ctx.waitFor(mc -> mc.level.getBlockState(base).equals(bottom)
                && mc.level.getBlockState(base.above()).equals(top), 100);
    }

    private static void editorShortcut(ClientGameTestContext ctx, int key) {
        // TestInput.pressKey builds KeyEvents with zero modifiers. Pass the real Ctrl bit to the screen.
        ctx.runOnClient(mc -> {
            var event = new net.minecraft.client.input.KeyEvent(key,0,InputConstants.MOD_CONTROL);
            if (!mc.gui.screen().keyPressed(event)) throw new AssertionError("Editor shortcut " + key);
            mc.gui.screen().keyReleased(event);
        });
        ctx.waitTicks(4);
    }

    private static void checkRotationEditor(ClientGameTestContext ctx) {
        var aura = ModuleManager.getInstance().getKillAura();
        var custom = dev.workutadlc.module.impl.killaura.CustomRotationProfile.get();
        var saved = ctx.computeOnClient(mc -> custom.toJson());
        var savedPresets = ctx.computeOnClient(mc -> aura.rotationPresets().toJson());
        var originalLanguage = ctx.computeOnClient(mc -> PulseLocalization.getLanguage());
        try {
            ctx.runOnClient(mc -> {
                aura.resetToDefaults();
                aura.getRotationSetting().setValueQuiet("Neuro");
                custom.resetAll();
                aura.rotationPresets().fromJson(null);
                M3ThemeManager.getInstance().setClickLayout(M3ThemeManager.ClickLayout.CLASSIC);
            });
            ctx.setScreen(PulseClickGuiScreen::new);
            ctx.waitTicks(14);
            click(ctx,245,241,MOUSE_BUTTON_LEFT);
            var parent = ctx.computeOnClient(mc -> mc.gui.screen());
            click(ctx,530,477,MOUSE_BUTTON_RIGHT);
            shot(ctx,"rotation-entry");
            click(ctx,1038,416,MOUSE_BUTTON_LEFT);
            shot(ctx,"neuro-editor");
            if (!ctx.computeOnClient(mc -> mc.gui.screen() != parent && mc.gui.screen() instanceof PulseClickGuiScreen))
                throw new AssertionError("Open rotation editor from KillAura");
            click(ctx,760,100,MOUSE_BUTTON_LEFT);
            shot(ctx,"duel-training");
            click(ctx,804,783,MOUSE_BUTTON_LEFT);
            ctx.waitTicks(20);
            shot(ctx,"personal-preview");
            click(ctx,711,787,MOUSE_BUTTON_LEFT);
            click(ctx,760,100,MOUSE_BUTTON_LEFT);
            var training=aura.neuroSettings().training;
            click(ctx,1100,782,MOUSE_BUTTON_LEFT);
            if (!ctx.computeOnClient(mc -> training.track(false).active()!=null && !aura.isEnabled()))
                throw new AssertionError("Enable trained model without activating KillAura");
            click(ctx,1100,782,MOUSE_BUTTON_LEFT);
            if (ctx.computeOnClient(mc -> training.track(false).active()!=null))
                throw new AssertionError("Disable personal model");
            click(ctx,525,390,MOUSE_BUTTON_LEFT);
            shot(ctx,"duel-mace");
            click(ctx,315,285,MOUSE_BUTTON_LEFT);
            if (!ctx.computeOnClient(mc -> training.teaching())) throw new AssertionError("Start manual teaching");
            click(ctx,534,285,MOUSE_BUTTON_LEFT);
            if (ctx.computeOnClient(mc -> training.teaching())) throw new AssertionError("Finish manual teaching");
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitTicks(8);
            ctx.runOnClient(mc -> training.track(false).clear());
            click(ctx,710,787,MOUSE_BUTTON_LEFT); // Save a reference before selecting a preset.
            click(ctx,375,226,MOUSE_BUTTON_LEFT);
            if (!ctx.computeOnClient(mc -> aura.neuroSettings().style.is("Sharp")))
                throw new AssertionError("Switch to Sharp");
            click(ctx,349,422,MOUSE_BUTTON_LEFT);
            click(ctx,901,226,MOUSE_BUTTON_LEFT);
            shot(ctx,"neuro-jump");
            if (!ctx.computeOnClient(mc -> aura.neuroSettings().style.is("Manual")
                    && aura.neuroSettings().profile().pitch()==8 && aura.neuroSettings().profile().yaw()<40))
                throw new AssertionError("Edit a copy of Sharp");
            click(ctx,1088,314,MOUSE_BUTTON_LEFT);
            click(ctx,267,787,MOUSE_BUTTON_LEFT);
            click(ctx,370,787,MOUSE_BUTTON_LEFT);
            shot(ctx,"neuro-paused");
            click(ctx,267,787,MOUSE_BUTTON_LEFT);
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitFor(mc -> mc.gui.screen()==parent,40);
            ctx.runOnClient(mc -> aura.getRotationSetting().setValueQuiet("Custom"));
            ctx.waitTicks(14);
            click(ctx,1038,416,MOUSE_BUTTON_LEFT);
            ctx.waitFor(mc -> mc.gui.screen()!=parent,40);
            click(ctx,490,149,MOUSE_BUTTON_LEFT);
            click(ctx,1108,348,MOUSE_BUTTON_LEFT);
            shot(ctx,"custom-controls");
            if (!ctx.computeOnClient(mc -> custom.pointPath().equals("Glide")))
                throw new AssertionError("Select smooth multi-point path");
            click(ctx,842,701,MOUSE_BUTTON_LEFT);
            if (!ctx.computeOnClient(mc -> custom.matches(dev.workutadlc.module.impl.killaura.CustomRotationProfile.Template.STEADY)))
                throw new AssertionError("Apply curve template");
            click(ctx,950,100,MOUSE_BUTTON_LEFT);
            if (!ctx.computeOnClient(mc -> custom.matches(dev.workutadlc.module.impl.killaura.CustomRotationProfile.Template.BALANCED)
                    && custom.pointPath().equals("Glide")))
                throw new AssertionError("Undo curve edit without changing the point path");
            click(ctx,1111,100,MOUSE_BUTTON_LEFT);
            if (!ctx.computeOnClient(mc -> custom.matches(dev.workutadlc.module.impl.killaura.CustomRotationProfile.Template.STEADY)))
                throw new AssertionError("Redo curve edit");
            click(ctx,295,149,MOUSE_BUTTON_LEFT);
            shot(ctx,"custom-curves");
            click(ctx,674,148,MOUSE_BUTTON_LEFT);
            click(ctx,897,226,MOUSE_BUTTON_LEFT);
            ctx.waitTicks(42);
            shot(ctx,"compare-modes");
            if (!ctx.computeOnClient(mc -> aura.getRotationSetting().is("Custom") && !aura.isEnabled()))
                throw new AssertionError("Comparison changed the active mode");
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitFor(mc -> mc.gui.screen()==parent,40);
            ctx.runOnClient(mc -> aura.getRotationSetting().setValueQuiet("Neuro"));
            ctx.waitTicks(14);
            click(ctx,1038,416,MOUSE_BUTTON_LEFT);
            ctx.waitFor(mc -> mc.gui.screen()!=parent,40);
            click(ctx,555,100,MOUSE_BUTTON_LEFT);
            click(ctx,1130,328,MOUSE_BUTTON_LEFT);
            click(ctx,386,305,MOUSE_BUTTON_LEFT);
            ctx.getInput().typeChars("Air Rush");
            ctx.getInput().pressKey(InputConstants.KEY_RETURN);
            if (!ctx.computeOnClient(mc -> aura.rotationPresets().name(0).equals("Air Rush")))
                throw new AssertionError("Rename a preset");
            click(ctx,386,305,MOUSE_BUTTON_LEFT);
            ctx.getInput().typeChars("Cancelled");
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            if (!ctx.computeOnClient(mc -> aura.rotationPresets().name(0).equals("Air Rush")))
                throw new AssertionError("Cancel editing without leaving the preset list");
            shot(ctx,"rotation-presets");
            if (!ctx.computeOnClient(mc -> aura.rotationPresets().slot(0)!=null
                    && aura.rotationPresets().slot(0).neuroStyle().equals("Manual")))
                throw new AssertionError("Save an independent local rotation preset");
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitTicks(6);
            click(ctx,277,226,MOUSE_BUTTON_LEFT);
            if (!ctx.computeOnClient(mc -> aura.neuroSettings().style.is("Balanced")))
                throw new AssertionError("Return from presets without leaving the editor");
            click(ctx,555,100,MOUSE_BUTTON_LEFT);
            click(ctx,853,328,MOUSE_BUTTON_LEFT);
            if (!ctx.computeOnClient(mc -> aura.neuroSettings().style.is("Manual") && !aura.isEnabled()))
                throw new AssertionError("Reload rotations without enabling a module");
            click(ctx,950,100,MOUSE_BUTTON_LEFT);
            if (!ctx.computeOnClient(mc -> aura.neuroSettings().style.is("Balanced")))
                throw new AssertionError("A preset load should undo as one edit");
            editorShortcut(ctx,InputConstants.KEY_1);
            if (!ctx.computeOnClient(mc -> aura.neuroSettings().style.is("Manual")))
                throw new AssertionError("Load preset using Ctrl+1");
            editorShortcut(ctx,InputConstants.KEY_Z);
            if (!ctx.computeOnClient(mc -> aura.neuroSettings().style.is("Balanced")))
                throw new AssertionError("Undo preset using Ctrl+Z");
            editorShortcut(ctx,InputConstants.KEY_Y);
            if (!ctx.computeOnClient(mc -> aura.neuroSettings().style.is("Manual")))
                throw new AssertionError("Redo preset using Ctrl+Y");
            editorShortcut(ctx,InputConstants.KEY_S);
            click(ctx,1147,328,MOUSE_BUTTON_LEFT);
            if (!ctx.computeOnClient(mc -> aura.rotationPresets().slot(0)!=null))
                throw new AssertionError("Clear requires confirmation");
            click(ctx,1147,328,MOUSE_BUTTON_LEFT);
            if (!ctx.computeOnClient(mc -> aura.rotationPresets().slot(0)==null))
                throw new AssertionError("Clear the selected preset only");
            click(ctx,555,100,MOUSE_BUTTON_LEFT);
            ctx.runOnClient(mc -> PulseLocalization.setLanguageQuiet(PulseLocalization.Language.EN));
            ctx.getInput().resizeWindow(1024,648);
            ctx.waitTicks(12);
            ctx.getInput().pressKey(InputConstants.KEY_SPACE);
            ctx.getInput().pressKey(InputConstants.KEY_R);
            ctx.getInput().pressKey(InputConstants.KEY_RIGHT);
            shot(ctx,"editor-compact");
            ctx.getInput().resizeWindow(1440,900);
            ctx.waitTicks(8);
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitFor(mc -> mc.gui.screen()==parent,40);
            System.out.println("UI CHECK rotation editor: open, edit, simulate, compare, apply, curves, presets, shortcuts, return");
        } finally {
            ctx.runOnClient(mc -> {
                PulseLocalization.setLanguageQuiet(originalLanguage);
                custom.fromJson(saved);
                aura.rotationPresets().fromJson(savedPresets);
                aura.resetToDefaults();
                mc.gui.setScreen(null);
            });
        }
    }

    private static void checkWindJump(ClientGameTestContext ctx, int slot, float pitch) {
        var helper = ModuleManager.getInstance().getFuntimeHelper();
        var item = net.minecraft.world.item.Items.WIND_CHARGE;
        var key = dev.workutadlc.bind.Bind.ofKey(InputConstants.KEY_G, dev.workutadlc.bind.BindMode.TOGGLE);
        var original = ctx.computeOnClient(mc -> mc.player.getInventory().getItem(slot).copy());
        var originalPitch = ctx.computeOnClient(mc -> mc.player.getXRot());
        var selected = ctx.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
        ctx.runOnClient(mc -> {
            var id = mc.player.getUUID();
            var server = mc.getSingleplayerServer();
            server.execute(() -> server.getPlayerList().getPlayer(id).getInventory()
                    .setItem(slot, new net.minecraft.world.item.ItemStack(item, 3)));
        });
        try {
            ctx.waitFor(mc -> mc.player.onGround() && mc.player.getInventory().getItem(slot).is(item)
                    && !mc.player.getCooldowns().isOnCooldown(mc.player.getInventory().getItem(slot)), 100);
            double start = ctx.computeOnClient(mc -> mc.player.getY());
            int tick = ctx.computeOnClient(mc -> {
                helper.resetToDefaults();
                var bind = (dev.workutadlc.module.setting.KeybindSetting) helper.getSettings().stream()
                        .filter(s -> s.getName().equals("Порыв ветра")).findFirst().orElseThrow();
                bind.setValueQuiet(key);
                helper.setEnabledQuiet(true);
                mc.player.setXRot(pitch);
                helper.onInputEvent(key.type(), key.code(), InputConstants.PRESS, 0);
                if (!helper.isWindChargeBusy()) throw new AssertionError("Wind bind ignored");
                return mc.player.tickCount;
            });
            double[] peak = {0};
            int[] jump = {-1};
            ctx.waitFor(mc -> {
                double height = mc.player.getY() - start;
                if (height > 0 && jump[0] < 0) jump[0] = mc.player.tickCount - tick;
                peak[0] = Math.max(peak[0], height);
                return mc.player.tickCount - tick > 12 && mc.player.onGround() && !helper.isWindChargeBusy();
            }, 100);
            System.out.printf(java.util.Locale.ROOT, "UI CHECK wind slot=%d pitch=%.1f jumpTick=%d peak=%.2f%n",
                    slot, pitch, jump[0], peak[0]);
            if (jump[0] != 1 || peak[0] < 4.0)
                throw new AssertionError("Expected a first-tick wind boost, got tick " + jump[0] + " height " + peak[0]);
            if (ctx.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot() != selected
                    || !mc.player.getInventory().getItem(slot).is(item)))
                throw new AssertionError("Wind jump did not restore the inventory");
        } finally {
            ctx.runOnClient(mc -> {
                helper.resetToDefaults();
                mc.player.setXRot(originalPitch);
                var id = mc.player.getUUID();
                var server = mc.getSingleplayerServer();
                server.execute(() -> server.getPlayerList().getPlayer(id).getInventory().setItem(slot, original));
            });
        }
    }

    private static void checkMaceHelper(ClientGameTestContext ctx) {
        ctx.runOnClient(mc -> {
            var helper = ModuleManager.getInstance().getMaceHelper();
            var mode = (dev.workutadlc.module.setting.ModeSetting) helper.getSettings().stream()
                    .filter(s -> s.getName().equals("Mode")).findFirst().orElseThrow();
            var player = mc.player;
            var inv = player.getInventory();
            int selected = inv.getSelectedSlot(), slot = (selected + 1) % 9;
            var original = inv.getItem(slot);
            double originalY = player.getY();
            double fall = player.fallDistance;
            boolean grounded = player.onGround();
            try {
                helper.resetToDefaults();
                helper.setEnabledQuiet(true);
                inv.setItem(slot, net.minecraft.world.item.Items.MACE.getDefaultInstance());
                player.setOnGround(false);
                for (var entity : mc.level.entitiesForRendering()) {
                    if (!(entity instanceof net.minecraft.world.entity.LivingEntity target)
                            || !dev.workutadlc.module.impl.FakePlayerModule.isFakePlayer(target)) continue;
                    player.setPos(player.getX(), target.getY() + 1.0, player.getZ());
                    player.fallDistance = 2.0;
                    if (helper.isReadyForKillAuraSmash(player, target))
                        throw new AssertionError("Funtime lost its height requirement");
                    mode.setValueQuiet("Other");
                    player.fallDistance = 2.99;
                    helper.onPreAttack(player, target);
                    if (helper.isReadyForKillAuraSmash(player, target) || inv.getSelectedSlot() != selected)
                        throw new AssertionError("Other swapped before the classic threshold");
                    player.fallDistance = 3.0;
                    if (!helper.isReadyForKillAuraSmash(player, target))
                        throw new AssertionError("Other ignored the three-block threshold");
                    helper.onPreAttack(player, target);
                    if (inv.getSelectedSlot() != slot || !helper.isOtherRestorePending())
                        throw new AssertionError("Other failed to equip mace on attack");
                    helper.setEnabledQuiet(false);
                    if (inv.getSelectedSlot() != selected) throw new AssertionError("Mace slot not restored");
                    System.out.println("UI CHECK MaceHelper Other classic threshold, swap and restore passed");
                    return;
                }
                throw new AssertionError("Missing local dummy");
            } finally {
                helper.resetToDefaults();
                player.setPos(player.getX(), originalY, player.getZ());
                player.setOnGround(grounded);
                player.fallDistance = fall;
                inv.setSelectedSlot(selected);
                inv.setItem(slot, original);
            }
        });
    }

    private static void checkCrystalInteractions(ClientGameTestContext ctx) {
        BlockPos wall = ctx.computeOnClient(mc -> mc.player.blockPosition().south());
        BlockPos base = wall.south(2);
        var air = Blocks.AIR.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var oldBase = ctx.computeOnClient(mc -> mc.level.getBlockState(base));
        var oldTop = ctx.computeOnClient(mc -> mc.level.getBlockState(base.above()));
        var oldWall = ctx.computeOnClient(mc -> mc.level.getBlockState(wall));
        var oldWallTop = ctx.computeOnClient(mc -> mc.level.getBlockState(wall.above()));
        try {
            placeCover(ctx, base, Blocks.OBSIDIAN.defaultBlockState(), air);
            placeCover(ctx, wall, air, air);
            ctx.runOnClient(mc -> dev.workutadlc.module.impl.CrystalCheck.verify(mc.player, base, false));
            placeCover(ctx, wall, stone, stone);
            ctx.runOnClient(mc -> dev.workutadlc.module.impl.CrystalCheck.verify(mc.player, base, true));
            placeCover(ctx, base, Blocks.RESPAWN_ANCHOR.defaultBlockState(), air);
            ctx.runOnClient(mc -> dev.workutadlc.module.impl.CrystalCheck.verify(mc.player, base, true));
            placeCover(ctx, wall, air, air);
            ctx.runOnClient(mc -> dev.workutadlc.module.impl.CrystalCheck.verify(mc.player, base, false));
            System.out.println("UI CHECK CrystalAura: obsidian, anchor, support, crystal, wall and reach");
        } finally {
            placeCover(ctx, wall, oldWall, oldWallTop);
            placeCover(ctx, base, oldBase, oldTop);
        }
    }

    private static void checkNeuro(ClientGameTestContext ctx) {
        var mm = ModuleManager.getInstance();
        var aura = mm.getKillAura();
        var dummy = mm.getFakePlayer();
        var assists = java.util.List.of(mm.getAimAssist(), mm.getTriggerBot(), mm.getAutoMace(),
                mm.getMaceHelper(), mm.getElytraTarget());
        float originalYaw = ctx.computeOnClient(mc -> mc.player.getYRot());
        float yaw = 0;
        BlockPos base = ctx.computeOnClient(mc -> mc.player.blockPosition().south());
        var air = Blocks.AIR.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var slab = Blocks.STONE_SLAB.defaultBlockState();
        try {
            ctx.runOnClient(mc -> {
                if (mc.getSingleplayerServer() == null) throw new AssertionError("Expected local test world");
                aura.resetToDefaults();
                dummy.resetToDefaults();
                aura.getRotationSetting().setValueQuiet("Neuro");
                aura.getReturnModeSetting().setValueQuiet("Instant");
                mc.player.setYRot(yaw);
                dummy.setEnabledQuiet(true);
            });
            ctx.waitFor(mc -> {
                for (var e : mc.level.entitiesForRendering()) {
                    if (dev.workutadlc.module.impl.FakePlayerModule.isFakePlayer(e)) return true;
                }
                return false;
            },100);
            checkMaceHelper(ctx);
            var training=aura.neuroSettings().training;
            ctx.waitFor(mc -> !training.track(false).busy(),200);
            ctx.runOnClient(mc -> {
                training.track(false).clear();
                training.track(true).clear();
                for (var assist : assists) assist.setEnabledQuiet(true);
                aura.startTeaching();
                aura.setEnabledQuiet(true);
                mm.getFreecam().setEnabledQuiet(true);
            });
            ctx.waitFor(mc -> training.status() == dev.workutadlc.module.impl.killaura.DuelTraining.Status.FREECAM, 20);
            ctx.runOnClient(mc -> mm.getFreecam().setEnabledQuiet(false));
            ctx.waitTicks(38);
            if (!ctx.computeOnClient(mc -> training.status() == dev.workutadlc.module.impl.killaura.DuelTraining.Status.WAIT))
                throw new AssertionError("Recording did not resume after Freecam: " + training.status());
            if (ctx.computeOnClient(mc -> training.track(false).size()!=0 || aura.isSilentRotationActive()))
                throw new AssertionError("Idle recording or automatic turn during teaching");
            for (int i=0;i<5;i++) {
                ctx.runOnClient(mc -> {
                    for (var e:mc.level.entitiesForRendering()) {
                        if (dev.workutadlc.module.impl.FakePlayerModule.isFakePlayer(e)) {
                            mc.player.setYRot(yaw);
                            mc.gameMode.attack(mc.player,e);
                            return;
                        }
                    }
                    throw new AssertionError("Missing local dummy");
                });
                ctx.waitTicks(7);
                ctx.runOnClient(mc -> mc.player.setYRot(yaw+18));
                ctx.waitTicks(8);
                ctx.runOnClient(mc -> mc.player.setYRot(yaw+4));
                ctx.waitTicks(10);
            }
            ctx.runOnClient(mc -> {
                if (training.track(false).size()<120 || training.track(false).flicks()<4)
                    throw new AssertionError("Training failed "+training.status()+" samples="+training.track(false).size());
                int recorded=training.track(false).size();
                var hand=net.minecraft.world.InteractionHand.MAIN_HAND;
                var held=mc.player.getItemInHand(hand);
                try {
                    mc.player.setItemInHand(hand,net.minecraft.world.item.Items.MACE.getDefaultInstance());
                    aura.onTick(mc);
                    mc.player.setXRot(32);
                    aura.onTick(mc);
                    if (training.track(true).size()!=1 || training.track(false).size()!=recorded)
                        throw new AssertionError("Holding mace should write only to its own track");
                    for(var item:java.util.List.of(net.minecraft.world.item.Items.APPLE,net.minecraft.world.item.Items.POTION)) {
                        mc.player.setItemInHand(hand,item.getDefaultInstance());
                        mc.player.startUsingItem(hand);
                        aura.onTick(mc);
                        mc.player.setXRot(20);
                        aura.onTick(mc);
                        if (training.status()!=dev.workutadlc.module.impl.killaura.DuelTraining.Status.FOOD
                                || training.track(false).size()!=recorded || training.track(true).size()!=1)
                            throw new AssertionError("Recorded while using "+item+" status="+training.status());
                        mc.player.stopUsingItem();
                    }
                } finally {
                    mc.player.stopUsingItem();
                    mc.player.setItemInHand(hand,held);
                    mc.player.setXRot(0);
                }
                training.track(true).clear();
                aura.finishTeaching();
                if (mm.isManualDuel()) throw new AssertionError("Assist suspension did not end");
                for (var assist : assists) {
                    if (!assist.isEnabled()) throw new AssertionError("Changed assist setting " + assist.getName());
                    assist.setEnabledQuiet(false);
                }
                System.out.println("UI CHECK training: Freecam cleared, five enabled assists allowed manual recording");
                training.track(false).train();
                System.out.println("UI CHECK training: mace routed separately, food and drink paused");
            });
            ctx.waitFor(mc -> !training.track(false).busy(),200);
            System.out.println("UI CHECK training: idle gate, manual swings, flicks and fit");
            ctx.runOnClient(mc -> {
                training.track(false).enable(true);
                mc.player.setYRot(yaw+55);
                aura.setEnabledQuiet(true);
            });
            ctx.waitFor(mc -> aura.getActiveTarget()!=null && aura.isSilentRotationActive()
                    && Math.abs(aura.getSilentYaw()-yaw-55)>.5f,60);
            ctx.runOnClient(mc -> {
                aura.setEnabledQuiet(false);
                training.track(false).enable(false);
                System.out.println("UI CHECK training: applied learned turns on dummy");
            });
            ctx.waitTicks(15);
            ctx.runOnClient(mc -> {
                mc.player.setYRot(yaw + 85);
                aura.setEnabledQuiet(true);
            });
            ctx.waitFor(mc -> aura.getActiveTarget() != null,60);
            ctx.runOnClient(mc -> {
                if (!dev.workutadlc.module.impl.FakePlayerModule.isFakePlayer(aura.getActiveTarget()))
                    throw new AssertionError("Unexpected target");
                if (Math.abs(net.minecraft.util.Mth.wrapDegrees(aura.getSilentYaw()-yaw-85)) > .5f
                        || aura.getActiveTarget().hurtTime > 0)
                    throw new AssertionError("Turn or hit before reaction delay");
            });
            ctx.waitFor(mc -> aura.getActiveTarget()!=null && aura.getActiveTarget().hurtTime>0,100);
            ctx.runOnClient(mc -> {
                if (Math.abs(net.minecraft.util.Mth.wrapDegrees(aura.getSilentYaw()-yaw)) > 12)
                    throw new AssertionError("Hit away from the dummy");
                System.out.println("UI CHECK Neuro: delayed turn and hit on local dummy");
            });
            placeCover(ctx,base,stone,stone);
            ctx.waitTicks(15);
            ctx.runOnClient(mc -> {
                if (aura.getActiveTarget()!=null) throw new AssertionError("Target behind solid cover");
            });
            placeCover(ctx,base,slab,slab.setValue(SlabBlock.TYPE,SlabType.TOP));
            ctx.waitFor(mc -> aura.getActiveTarget()!=null && aura.getActiveTarget().hurtTime>0,100);
            System.out.println("UI CHECK Neuro: regained contact through slab gap");
            for (String mode : java.util.List.of("Matrix","Custom")) {
                ctx.runOnClient(mc -> {
                    aura.setEnabledQuiet(false);
                    aura.getRotationSetting().setValueQuiet(mode);
                    aura.matrixSettings().yaw.setValueQuiet(9d);
                    aura.matrixSettings().pitch.setValueQuiet(3d);
                    mc.player.setYRot(yaw+85);
                });
                placeCover(ctx,base,stone,stone);
                ctx.runOnClient(mc -> aura.setEnabledQuiet(true));
                ctx.waitTicks(14);
                if (ctx.computeOnClient(mc -> aura.getActiveTarget()!=null))
                    throw new AssertionError(mode+" tracked the dummy behind solid cover");
                placeCover(ctx,base,slab,slab.setValue(SlabBlock.TYPE,SlabType.TOP));
                ctx.waitFor(mc -> aura.getActiveTarget()!=null,40);
                if (mode.equals("Matrix") && ctx.computeOnClient(mc -> Math.abs(aura.getSilentYaw()-(yaw+85))>20))
                    throw new AssertionError("Unbounded Matrix turn at a slab gap");
                ctx.waitFor(mc -> aura.getActiveTarget()!=null && aura.getActiveTarget().hurtTime>0,100);
                System.out.println("UI CHECK "+mode+": ignored solid cover and reacquired dummy through slab gap");
            }
            placeCover(ctx,base,air,air);
            for (String mode : java.util.List.of("Grim","Matrix")) {
                ctx.runOnClient(mc -> {
                    aura.setEnabledQuiet(false);
                    aura.resetRotationTuningQuiet();
                    aura.getRotationSetting().setValueQuiet(mode);
                    mc.player.setYRot(yaw+40);
                });
                ctx.waitTicks(14);
                ctx.runOnClient(mc -> aura.setEnabledQuiet(true));
                ctx.waitFor(mc -> aura.getActiveTarget()!=null && aura.getActiveTarget().hurtTime>0,100);
                System.out.println("UI CHECK classic attack " + mode);
            }
        } finally {
            ctx.runOnClient(mc -> {
                mm.getFreecam().setEnabledQuiet(false);
                for (var assist : assists) assist.setEnabledQuiet(false);
                aura.resetToDefaults();
                dummy.resetToDefaults();
                mc.player.setYRot(originalYaw);
            });
        }
    }

    private static void checkAtmosphere(ClientGameTestContext ctx) {
        ctx.runOnClient(mc -> {
            mc.options.renderDistance().set(4);
            M3ThemeManager.getInstance().setSnow(85);
        });
        ctx.setScreen(WorkutaDLCMainMenuScreen::new);
        shot(ctx,"garlands-menu");
        ctx.setScreen(TitleScreen::new);
        try (var world = ctx.worldBuilder().create()) {
            ctx.waitFor(mc -> mc.player != null && mc.level != null && mc.gui.screen()==null, 900);
            ctx.runOnClient(mc -> {
                var theme = M3ThemeManager.getInstance();
                theme.setClickLayout(M3ThemeManager.ClickLayout.CLASSIC);
                theme.setSideAtmosphere(false);
                theme.setMenuCategory(dev.workutadlc.module.Category.COMBAT);
                CosmeticCatalog.apply(CosmeticCatalog.Audience.SELF,java.util.List.of(206));
            });
            ctx.waitTicks(35);
            ctx.getInput().holdKey(InputConstants.KEY_H);
            try {
                ctx.waitTicks(15);
                shot(ctx,"apple-inspect");
            } finally {
                ctx.getInput().releaseKey(InputConstants.KEY_H);
            }
            shot(ctx,"apple-wrist");
            ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT));
            shot(ctx,"apple-avatar");
            ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
            ctx.setScreen(PulseClickGuiScreen::new);
            ctx.waitTicks(22);
            editorShortcut(ctx,InputConstants.KEY_F);
            ctx.getInput().typeChars("Atmosphere");
            ctx.waitTicks(12);
            ctx.getInput().pressKey(InputConstants.KEY_RETURN);
            shot(ctx,"atmosphere-inline");
            ctx.runOnClient(mc -> {
                if (M3ThemeManager.getInstance().menuCategory()!=dev.workutadlc.module.Category.RENDER)
                    throw new AssertionError("Search did not select Visuals");
            });
            click(ctx,1076,270,MOUSE_BUTTON_LEFT);
            shot(ctx,"atmosphere-japan");
            click(ctx,765,270,MOUSE_BUTTON_LEFT);
            shot(ctx,"atmosphere-winter");
            click(ctx,1085,129,MOUSE_BUTTON_LEFT);
            shot(ctx,"atmosphere-side");
            ctx.runOnClient(mc -> {
                if (!M3ThemeManager.getInstance().sideAtmosphere()) throw new AssertionError("Side mode");
            });
            ctx.getInput().setCursorPos(1016,105);
            ctx.waitTicks(4);
            ctx.getInput().holdMouseFor(MOUSE_BUTTON_LEFT,1);
            ctx.waitTicks(2);
            System.out.println("UI CHECK docking " + ctx.takeScreenshot("docking"));
            ctx.waitTicks(12);
            click(ctx,520,296,MOUSE_BUTTON_LEFT);
            shot(ctx,"atmosphere-light");
            ctx.runOnClient(mc -> {
                if (M3ThemeManager.getInstance().sideAtmosphere()) throw new AssertionError("Embedded mode");
            });
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitFor(mc->mc.gui.screen()==null,100);
            ctx.setScreen(PulseClickGuiScreen::new);
            shot(ctx,"visuals-reopened");
            click(ctx,556,309,InputConstants.MOUSE_BUTTON_RIGHT);
            click(ctx,281,613,MOUSE_BUTTON_LEFT);
            ctx.runOnClient(mc -> {
                if (M3ThemeManager.getInstance().sideAtmosphere())
                    throw new AssertionError("Removed preview still intercepts clicks");
            });
            click(ctx,1085,129,MOUSE_BUTTON_LEFT);
            ctx.runOnClient(mc -> {
                if (!M3ThemeManager.getInstance().sideAtmosphere())
                    throw new AssertionError("Reopened editor has no side switch");
            });
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitFor(mc -> mc.gui.screen()==null,100);
            ctx.runOnClient(mc -> {
                var theme = M3ThemeManager.getInstance();
                theme.setClickLayout(M3ThemeManager.ClickLayout.FROST);
                theme.setBlurEnabled(false);
            });
            ctx.setScreen(PulseClickGuiScreen::new);
            ctx.waitTicks(22);
            editorShortcut(ctx,InputConstants.KEY_F);
            ctx.getInput().typeChars("Atmosphere");
            ctx.waitTicks(12);
            ctx.getInput().pressKey(InputConstants.KEY_RETURN);
            ctx.waitTicks(15);
            click(ctx,1016,105,MOUSE_BUTTON_LEFT);
            shot(ctx,"atmosphere-frost");
            ctx.runOnClient(mc -> {
                if (M3ThemeManager.getInstance().sideAtmosphere()) throw new AssertionError("Frost editor");
            });
            ctx.setScreen(() -> null);
            ctx.runOnClient(mc -> M3ThemeManager.getInstance().setClickLayout(M3ThemeManager.ClickLayout.PANELS));
            ctx.setScreen(PulseClickGuiScreen::new);
            shot(ctx,"garlands-panels");
            checkPanelAtmosphere(ctx);
            ctx.setScreen(() -> null);
            checkWardrobePreview(ctx);
        }
    }

    private static void checkPanelAtmosphere(ClientGameTestContext ctx) {
        // Panels at 1440x900, 2x GUI scale, 90% user scale.
        click(ctx,811,284,MOUSE_BUTTON_LEFT);
        shot(ctx,"panels-atmosphere");
        click(ctx,865,162,MOUSE_BUTTON_LEFT);
        shot(ctx,"panels-preview");
        if (!ctx.computeOnClient(mc -> M3ThemeManager.getInstance().sideAtmosphere()))
            throw new AssertionError("Panels did not open the preview from their own header");
        click(ctx,1016,105,MOUSE_BUTTON_LEFT);
        shot(ctx,"panels-redocked");
        click(ctx,1040,162,MOUSE_BUTTON_LEFT);
        shot(ctx,"panels-return");
        if (!ctx.computeOnClient(mc -> mc.gui.screen() instanceof PulseClickGuiScreen
                && M3ThemeManager.getInstance().clickLayout()==M3ThemeManager.ClickLayout.PANELS
                && !M3ThemeManager.getInstance().sideAtmosphere()))
            throw new AssertionError("Returning from the preview changed the layout");
        editorShortcut(ctx,InputConstants.KEY_F);
        ctx.getInput().typeChars("Atmosphere");
        ctx.waitTicks(12);
        ctx.getInput().pressKey(InputConstants.KEY_RETURN);
        ctx.waitTicks(18);
        click(ctx,413,655,MOUSE_BUTTON_LEFT);
        shot(ctx,"panels-return-search");
        // The filtered row is still at the top after returning to the list.
        click(ctx,811,198,MOUSE_BUTTON_LEFT);
        ctx.waitTicks(14);
        click(ctx,865,162,MOUSE_BUTTON_LEFT);
        if (!ctx.computeOnClient(mc -> M3ThemeManager.getInstance().sideAtmosphere()))
            throw new AssertionError("The panel search or the editor was lost on return");
        ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
        ctx.waitFor(mc -> mc.gui.screen()==null,100);
    }

    private static void checkWardrobePreview(ClientGameTestContext ctx) {
        var self = CosmeticCatalog.Audience.SELF;
        ctx.runOnClient(mc -> {
            var theme = M3ThemeManager.getInstance();
            theme.setClickLayout(M3ThemeManager.ClickLayout.CLASSIC);
            theme.setBlurEnabled(true);
            CosmeticCatalog.load(new com.google.gson.JsonObject());
        });
        ctx.setScreen(PulseClickGuiScreen::new);
        ctx.waitTicks(22);
        click(ctx,265,500,MOUSE_BUTTON_LEFT);
        shot(ctx,"wardrobe-overview");
        click(ctx,794,265,MOUSE_BUTTON_LEFT);
        click(ctx,805,350,MOUSE_BUTTON_LEFT);
        shot(ctx,"wardrobe-mask");
        if (!CosmeticCatalog.equipped(self,CosmeticCatalog.get(63))) throw new AssertionError("Equip mask");
        click(ctx,805,350,MOUSE_BUTTON_LEFT);
        // Keep the cursor on the card. The preview should now show a bare face.
        shot(ctx,"wardrobe-removed");
        if (!CosmeticCatalog.selection(self,null).isEmpty()) throw new AssertionError("Remove mask");
        click(ctx,805,350,MOUSE_BUTTON_LEFT);
        click(ctx,477,739,MOUSE_BUTTON_LEFT);
        click(ctx,505,782,MOUSE_BUTTON_LEFT);
        if (!CosmeticCatalog.selection(self,null).isEmpty()) throw new AssertionError("Clear outfit");
        click(ctx,477,739,MOUSE_BUTTON_LEFT);
        if (!CosmeticCatalog.equipped(self,CosmeticCatalog.get(63))) throw new AssertionError("Restore mask");
        click(ctx,795,230,MOUSE_BUTTON_LEFT);
        click(ctx,1085,127,MOUSE_BUTTON_LEFT);
        ctx.getInput().typeChars("28");
        ctx.waitTicks(14);
        click(ctx,805,350,MOUSE_BUTTON_LEFT);
        shot(ctx,"wardrobe-backpack");
        if (!CosmeticCatalog.equipped(self,CosmeticCatalog.get(28))) throw new AssertionError("Equip backpack");
        ctx.setScreen(() -> null);
        ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK));
        shot(ctx,"backpack-world");
        ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
    }

    private static void checkHudLayout(ClientGameTestContext ctx) {
        var hud = ModuleManager.getInstance().getInterfaceModule();
        var layout = (dev.workutadlc.module.setting.ModeSetting) hud.getSettings().stream()
                .filter(s -> s.getName().equals("Armor Layout")).findFirst().orElseThrow();
        var bar = (dev.workutadlc.module.setting.BooleanSetting) hud.getSettings().stream()
                .filter(s -> s.getName().equals("Custom Hotbar")).findFirst().orElseThrow();
        ctx.runOnClient(mc -> {
            hud.setEnabledQuiet(true);
            layout.setValue("Vertical");
            bar.setValue(true);
            var inv = mc.player.getInventory();
            inv.setItem(0, net.minecraft.world.item.Items.DIAMOND_SWORD.getDefaultInstance());
            inv.setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE, 48));
            inv.setItem(4, net.minecraft.world.item.Items.MACE.getDefaultInstance());
            inv.setItem(net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND,
                    net.minecraft.world.item.Items.SHIELD.getDefaultInstance());
            inv.setSelectedSlot(4);
        });
        ctx.setScreen(() -> new ChatScreen("",false));
        shot(ctx,"hud-vertical");
        ctx.runOnClient(mc -> {
            var bounds = HudDragManager.getInstance().getRenderedBounds();
            if (bounds.stream().noneMatch(b -> b.id().equals("armor_vertical") && b.h()>b.w())
                    || bounds.stream().noneMatch(b -> b.id().equals("target_hud")))
                throw new AssertionError("Missing target or vertical armor " + bounds);
            layout.setValue("Horizontal");
            mc.player.getInventory().setSelectedSlot(1);
        });
        shot(ctx,"hud-horizontal");
        ctx.runOnClient(mc -> {
            if (HudDragManager.getInstance().getRenderedBounds().stream().noneMatch(b -> b.id().equals("armor_hud") && b.w()>b.h()))
                throw new AssertionError("Horizontal armor");
            bar.setValue(false);
            if (hud.usesCustomHotbar()) throw new AssertionError("Vanilla fallback");
        });
        ctx.setScreen(() -> null);
        shot(ctx,"hud-vanilla");
        ctx.runOnClient(mc -> bar.setValue(true));
    }

    private static void checkWinter(ClientGameTestContext ctx) {
        ctx.runOnClient(mc -> {
            M3ThemeManager.getInstance().setSnow(85);
            mc.options.renderDistance().set(3);
        });
        ctx.setScreen(WorkutaDLCMainMenuScreen::new);
        shot(ctx,"winter-menu");
        ctx.setScreen(TitleScreen::new);
        try (var world = ctx.worldBuilder().create()) {
            ctx.waitFor(mc -> mc.player != null && mc.level != null && mc.gui.screen()==null, 900);
            ctx.waitTicks(35);
            ctx.runOnClient(mc -> {
                var hud = ModuleManager.getInstance().getInterfaceModule();
                hud.setEnabledQuiet(true);
                HudDragManager.getInstance().setPositionFromPixels("coordinates",6,397,105,19,720,450);
                mc.gui.hud.getChat().addClientSystemMessage(net.minecraft.network.chat.Component.literal("WorkutaDLC  |  XYZ + BPS"));
                mc.gui.hud.getChat().addClientSystemMessage(net.minecraft.network.chat.Component.literal("Проверка видимости чата"));
                hud.pushInfoNotice("Cosmetics","Включено",true);
                hud.pushInfoNotice("Atmosphere","Включено",true);
            });
            ctx.waitTicks(11);
            System.out.println("UI CHECK stack " + ctx.takeScreenshot("winter-stack"));
            ctx.setScreen(() -> new ChatScreen("",false));
            shot(ctx,"winter-chat");
            ctx.setScreen(() -> null);
            ctx.waitTicks(10);
            for (int id=206; id<=208; id++) {
                int watch = id;
                ctx.runOnClient(mc -> CosmeticCatalog.apply(CosmeticCatalog.Audience.SELF,java.util.List.of(watch)));
                ctx.waitTicks(4);
                ctx.getInput().holdKey(InputConstants.KEY_H);
                try {
                    ctx.waitTicks(15);
                    shot(ctx,"wrist-"+watch);
                } finally {
                    ctx.getInput().releaseKey(InputConstants.KEY_H);
                }
                ctx.waitTicks(8);
            }
            shot(ctx,"winter-hand");
            ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT));
            shot(ctx,"winter-avatar");
            ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
            ctx.runOnClient(mc -> M3ThemeManager.getInstance().setClickLayout(M3ThemeManager.ClickLayout.CLASSIC));
            ctx.setScreen(PulseClickGuiScreen::new);
            shot(ctx,"winter-clickgui");
            double scale = .9 * 720 / 798;
            double left = 720 - 691.2 * scale;
            double top = 450 - 452 * scale;
            click(ctx, left+130*scale, top+516*scale, MOUSE_BUTTON_LEFT);
            ctx.waitTicks(18);
            click(ctx, left+1140*scale, top+54*scale, MOUSE_BUTTON_LEFT);
            ctx.getInput().typeChars("watch");
            shot(ctx,"winter-catalog");
            ctx.setScreen(() -> null);
        }
    }

    @Override
    public void runTest(ClientGameTestContext ctx) {
        var input = ctx.getInput();
        input.resizeWindow(1440, 900);
        ctx.runOnClient(mc -> {
            PROBE.install();
            var expected = java.nio.file.Path.of("build", "ui-test", "game");
            if (!mc.gameDirectory.toPath().toAbsolutePath().normalize().endsWith(expected)
                    || !net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize().endsWith(expected)) {
                throw new AssertionError("Unexpected UI test directory");
            }
            var theme = M3ThemeManager.getInstance();
            theme.setCustomMainMenuEnabled(false);
            theme.setMenuMusicEnabled(false);
            theme.setClickGuiScale(90);
            theme.setBlurEnabled(true);
            theme.setStyle(M3ThemeManager.Style.LIQUID_GLASS);
            mc.options.guiScale().set(2);
            mc.resizeGui();
            HudDragManager.getInstance().resetAll();
            var ui = ModuleManager.getInstance().getInterfaceModule();
            if (ui.isHudLocked()) ui.toggleHudLock();
            var cm = ConfigManager.getInstance();
            if (cm.configExists("WorkutaUiCheck")) cm.deleteConfig("WorkutaUiCheck");
            for (var setting : ui.getSettings()) {
                if (setting instanceof MultiSelectSetting multi && multi.getOptions().contains("Media Player"))
                    multi.setSelected("Media Player", false);
            }
        });
        if (Boolean.getBoolean("workuta.test.atmosphereOnly")) {
            checkAtmosphere(ctx);
            return;
        }
        if (Boolean.getBoolean("workuta.test.winterOnly")) {
            checkWinter(ctx);
            return;
        }
        if (Boolean.getBoolean("workuta.test.rotationOnly")) {
            var aura = ModuleManager.getInstance().getKillAura();
            ctx.runOnClient(mc -> {
                aura.resetToDefaults();
                M3ThemeManager.getInstance().setClickLayout(M3ThemeManager.ClickLayout.CLASSIC);
                M3ThemeManager.getInstance().setMenuCategory(dev.workutadlc.module.Category.COMBAT);
            });
            ctx.setScreen(PulseClickGuiScreen::new);
            ctx.waitTicks(20);
            click(ctx,530,477,MOUSE_BUTTON_RIGHT);
            var parent = ctx.computeOnClient(mc -> mc.gui.screen());
            for (String mode : new String[]{"Grim","Matrix","Neuro","Custom"}) {
                ctx.runOnClient(mc -> aura.getRotationSetting().setValueQuiet(mode));
                shot(ctx,"drawer-"+mode);
                if (mode.equals("Grim") || mode.equals("Matrix")) continue;
                click(ctx,1038,416,MOUSE_BUTTON_LEFT);
                ctx.waitFor(mc -> mc.gui.screen()!=parent,40);
                shot(ctx,"editor-"+mode);
                ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
                ctx.waitFor(mc -> mc.gui.screen()==parent,40);
            }
            ctx.setScreen(TitleScreen::new);
            return;
        }
        checkMultiplayer(ctx);
        ctx.setScreen(WorkutaDLCMainMenuScreen::new);
        shot(ctx, "main-menu");
        try (var socks = new java.net.ServerSocket(0,1,java.net.InetAddress.getByName("127.0.0.1"))) {
            socks.setSoTimeout(5000);
            String original = ctx.computeOnClient(mc -> mc.getUser().getName());
            click(ctx,720,680,MOUSE_BUTTON_LEFT);
            ctx.runOnClient(mc -> {
                var screen = mc.gui.screen();
                if (screen instanceof net.minecraft.client.gui.screens.AlertScreen
                        && screen.getTitle().getString().equals(net.minecraft.network.chat.Component.translatable("ias.disclaimer.title").getString())) {
                    screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                            .filter(b -> b.getMessage().equals(net.minecraft.network.chat.CommonComponents.GUI_CONTINUE))
                            .findFirst().orElseThrow().onPress(new net.minecraft.client.input.KeyEvent(InputConstants.KEY_RETURN,0,0));
                }
            });
            ctx.waitFor(mc -> mc.gui.screen() instanceof ru.vidtu.ias.screen.AccountScreen, 80);
            shot(ctx,"ias-accounts");
            ctx.runOnClient(mc -> mc.gui.screen().children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(b -> b.getMessage().getString().equals(net.minecraft.network.chat.Component.translatable("ias.accounts.add").getString()))
                    .findFirst().orElseThrow().onPress(new net.minecraft.client.input.KeyEvent(InputConstants.KEY_RETURN,0,0)));
            ctx.waitFor(mc -> mc.gui.screen().children().stream().anyMatch(child -> child instanceof Button button
                    && button.active && button.visible && button.getMessage().getString().equals("Microsoft")),80);
            shot(ctx,"ias-add");
            input.pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitFor(mc -> mc.gui.screen() instanceof ru.vidtu.ias.screen.AccountScreen, 80);
            input.pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitFor(mc -> mc.gui.screen() instanceof WorkutaDLCMainMenuScreen, 80);
            if (!ctx.computeOnClient(mc -> mc.getUser().getName().equals(original)))
                throw new AssertionError("Cancelled account selection changed the user");
            ctx.waitTicks(12);
            click(ctx,720,680,MOUSE_BUTTON_RIGHT);
            click(ctx,743,370,MOUSE_BUTTON_LEFT);
            click(ctx,980,324,MOUSE_BUTTON_LEFT); // save the generated nickname
            click(ctx,413,470,MOUSE_BUTTON_LEFT);
            input.typeChars("127.0.0.1:"+socks.getLocalPort()+":test:demo");
            shot(ctx,"alt-manager");
            input.pressKey(InputConstants.KEY_RETURN);
            ctx.waitTicks(10);
            String nick = ctx.computeOnClient(mc -> mc.getUser().getName());
            if (nick.equals(original) || !ctx.computeOnClient(mc -> mc.getGameProfile().name().equals(nick)))
                throw new AssertionError("Session nickname");
            checkProxy(socks);
            click(ctx,720,680,MOUSE_BUTTON_RIGHT);
            click(ctx,793,470,MOUSE_BUTTON_LEFT);
            click(ctx,743,370,MOUSE_BUTTON_LEFT);
            click(ctx,990,382,MOUSE_BUTTON_LEFT); // reload it from the list
            click(ctx,1150,381,MOUSE_BUTTON_LEFT); // remove the test entry
            input.pressKey(InputConstants.KEY_RETURN);
            ctx.waitTicks(7);
            if (!ctx.computeOnClient(mc -> mc.getUser().getName().equals(nick)))
                throw new AssertionError("Saved nickname");
            click(ctx,720,680,MOUSE_BUTTON_RIGHT);
            click(ctx,373,610,MOUSE_BUTTON_LEFT);
            input.pressKey(InputConstants.KEY_RETURN);
            ctx.waitTicks(6);
            if (!ctx.computeOnClient(mc -> mc.getUser().getName().equals(original)))
                throw new AssertionError("Original nickname");
        } catch (java.io.IOException e) {
            throw new AssertionError("Local SOCKS5 test failed",e);
        }
        ctx.setScreen(TitleScreen::new);
        try (var world = ctx.worldBuilder().create()) {
            ctx.waitFor(mc -> mc.player != null && mc.level != null && mc.gui.screen() == null, 600);
            ctx.waitTicks(40);
            if (Boolean.getBoolean("workuta.test.hudOnly")) {
                checkHudLayout(ctx);
                return;
            }
            checkWindJump(ctx, 3, -55);
            checkWindJump(ctx, 12, 0);
            checkCrystalInteractions(ctx);
            checkNeuro(ctx);
            checkRotationEditor(ctx);
            int oldDistance = ctx.computeOnClient(mc -> mc.options.renderDistance().get());
            boolean oldBob = ctx.computeOnClient(mc -> mc.options.bobView().get());
            ctx.runOnClient(mc -> {
                mc.options.bobView().set(true);
                mc.options.renderDistance().set(8);
                ModuleManager.getInstance().getOptimization().setEnabledQuiet(true);
            });
            ctx.waitTicks(60);
            ctx.runOnClient(mc -> {
                if (mc.options.bobView().get() || mc.options.damageTiltStrength().get()!=0.0)
                    throw new AssertionError("Camera preset not applied");
                mc.options.renderDistance().set(3);
            });
            ctx.waitTicks(25);
            ctx.waitFor(mc -> ModuleManager.getInstance().getOptimization().distantChunks() > 0, 120);
            shot(ctx,"terrain-lod");
            ctx.runOnClient(mc -> {
                ModuleManager.getInstance().getOptimization().setEnabledQuiet(false);
                if (!mc.options.bobView().get()) throw new AssertionError("Camera preset not restored");
                mc.options.bobView().set(oldBob);
                mc.options.renderDistance().set(oldDistance);
            });
            for (var layout : M3ThemeManager.ClickLayout.values()) {
                ctx.runOnClient(mc -> M3ThemeManager.getInstance().setClickLayout(layout));
                ctx.setScreen(PulseClickGuiScreen::new);
                String label = layout.name().toLowerCase(java.util.Locale.ROOT);
                shot(ctx, label);
                boolean panels = layout == M3ThemeManager.ClickLayout.PANELS;
                boolean frost = layout == M3ThemeManager.ClickLayout.FROST;
                if (!panels) click(ctx, frost ? 190 : 247, 346, MOUSE_BUTTON_LEFT);
                input.setCursorPos(panels ? 740 : frost ? 434 : 525, panels ? 199 : 250);
                ctx.waitTicks(3);
                input.holdMouseFor(MOUSE_BUTTON_RIGHT, 1);
                ctx.waitTicks(1);
                System.out.println("UI CHECK opening " + ctx.takeScreenshot(label + "-opening"));
                shot(ctx, label + "-settings");
                input.pressKey(InputConstants.KEY_ESCAPE);
                ctx.waitTicks(9);
                if (!ctx.computeOnClient(mc -> mc.gui.screen() instanceof PulseClickGuiScreen))
                    throw new AssertionError("Esc should close only the settings panel in " + label);
                if (!panels) click(ctx, frost ? 190 : 247, 241, MOUSE_BUTTON_LEFT);
            }
            ctx.runOnClient(mc -> {
                M3ThemeManager.getInstance().setClickLayout(M3ThemeManager.ClickLayout.CLASSIC);
                CosmeticCatalog.load(new com.google.gson.JsonObject());
            });
            ctx.setScreen(PulseClickGuiScreen::new);
            ctx.waitTicks(20);
            // Classic at 1440x900, 2x GUI scale, 90% user scale.
            double scale = .9 * 720 / 798;
            double left = 720 - 691.2 * scale;
            double top = 450 - 452 * scale;
            ctx.waitTicks(20);
            click(ctx, left+130*scale, top+516*scale, MOUSE_BUTTON_LEFT);
            shot(ctx, "wardrobe");
            click(ctx, left+1140*scale, top+54*scale, MOUSE_BUTTON_LEFT);
            input.typeChars("168");
            ctx.waitTicks(14);
            shot(ctx, "filtered");
            click(ctx, left+796*scale, top+334*scale, MOUSE_BUTTON_LEFT);
            click(ctx, left+796*scale, top+334*scale, MOUSE_BUTTON_RIGHT);
            click(ctx, left+394*scale, top+808*scale, MOUSE_BUTTON_LEFT);
            input.setCursorPos(left+516*scale, top+455*scale);
            input.scroll(2);
            shot(ctx, "outfit");
            if (!CosmeticCatalog.equipped(CosmeticCatalog.Audience.SELF, CosmeticCatalog.get(168))
                    || !CosmeticCatalog.favorite(CosmeticCatalog.get(168))
                    || CosmeticCatalog.preset(CosmeticCatalog.Audience.SELF, 0).isEmpty())
                throw new AssertionError("Equip, favorite, save outfit");
            click(ctx,left+140*scale,top+392*scale,MOUSE_BUTTON_LEFT);
            ctx.waitTicks(10);
            click(ctx,left+140*scale,top+841*scale,MOUSE_BUTTON_LEFT);
            ctx.waitTicks(12);
            click(ctx,720,273,MOUSE_BUTTON_LEFT);
            shot(ctx,"panels-dialog");
            if (ctx.computeOnClient(mc -> M3ThemeManager.getInstance().clickLayout()) != M3ThemeManager.ClickLayout.PANELS)
                throw new AssertionError("Switch to panels from the interface dialog");
            click(ctx,500,273,MOUSE_BUTTON_LEFT);
            shot(ctx,"classic-dialog");
            if (ctx.computeOnClient(mc -> M3ThemeManager.getInstance().clickLayout()) != M3ThemeManager.ClickLayout.CLASSIC)
                throw new AssertionError("Switch back to classic");
            input.pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitTicks(17);
            var configParent = ctx.computeOnClient(mc -> mc.gui.screen());
            click(ctx,left+398*scale,top+54*scale,MOUSE_BUTTON_LEFT);
            ctx.waitTicks(7);
            click(ctx,left+764*scale,top+134*scale,MOUSE_BUTTON_LEFT);
            if (!ctx.computeOnClient(mc -> mc.gui.screen()==configParent))
                throw new AssertionError("Config creation must stay inside the dropdown");
            ctx.waitTicks(15);
            input.typeChars("WorkutaUiCheck");
            input.pressKey(InputConstants.KEY_RETURN);
            ctx.waitTicks(10);
            shot(ctx,"profiles");
            if (!ctx.computeOnClient(mc -> ConfigManager.getInstance().configExists("WorkutaUiCheck")))
                throw new AssertionError("Create new profile");
            input.typeChars("WorkutaUiCheck");
            input.pressKey(InputConstants.KEY_RETURN);
            ctx.waitTicks(9);
            System.out.println("UI CHECK confirm " + ctx.takeScreenshot("confirm"));
            input.pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitTicks(6);
            input.pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitTicks(6);
            if (!ctx.computeOnClient(mc -> ConfigManager.getInstance().deleteConfig("WorkutaUiCheck")))
                throw new AssertionError("Remove test profile");
            ctx.setScreen(() -> new ChatScreen("", false));
            ctx.runOnClient(mc -> {
                var ui = ModuleManager.getInstance().getInterfaceModule();
                ui.pushInfoNotice("Workuta", "HUD", true);
                ui.pushInfoNotice("Примерочная", "3 / 5", true);
            });
            shot(ctx, "chat");
            input.setCursorPos(720, 24);
            input.pressMouse(MOUSE_BUTTON_LEFT);
            shot(ctx, "journal");
            input.pressMouse(MOUSE_BUTTON_LEFT);
            ctx.waitTicks(10);
            input.setCursorPos(805,28);
            shot(ctx,"network");
            var manager = HudDragManager.getInstance();
            var start = ctx.computeOnClient(mc -> manager.getAnchor("coordinates"));
            input.setCursorPos(95,88);
            ctx.waitTicks(4);
            input.holdMouse(MOUSE_BUTTON_LEFT);
            ctx.waitTicks(3);
            input.setCursorPos(375,270);
            ctx.waitTicks(5);
            input.releaseMouse(MOUSE_BUTTON_LEFT);
            ctx.waitTicks(5);
            var end = ctx.computeOnClient(mc -> manager.getAnchor("coordinates"));
            click(ctx,1383,830,MOUSE_BUTTON_LEFT);
            shot(ctx,"hud-tools");
            if (start.equals(end)) throw new AssertionError("Move coordinates widget");
            click(ctx,1073,736,MOUSE_BUTTON_LEFT);
            if (!start.equals(ctx.computeOnClient(mc -> manager.getAnchor("coordinates"))))
                throw new AssertionError("Undo move");
            click(ctx,1212,736,MOUSE_BUTTON_LEFT);
            if (!end.equals(ctx.computeOnClient(mc -> manager.getAnchor("coordinates"))))
                throw new AssertionError("Redo move");
            click(ctx,1073,736,MOUSE_BUTTON_LEFT);
            click(ctx,1073,690,MOUSE_BUTTON_LEFT);
            if (!ctx.computeOnClient(mc -> ModuleManager.getInstance().getInterfaceModule().isHudLocked()))
                throw new AssertionError("Lock HUD");
            click(ctx,1073,690,MOUSE_BUTTON_LEFT);
            if (ctx.computeOnClient(mc -> ModuleManager.getInstance().getInterfaceModule().isHudLocked()))
                throw new AssertionError("Unlock HUD");
            ctx.setScreen(() -> null);
            shot(ctx, "island");
            ctx.runOnClient(mc -> ModuleManager.getInstance().getInterfaceModule().pushInfoNotice("Workuta", "HUD", true));
            ctx.waitTicks(7);
            System.out.println("UI CHECK single " + ctx.takeScreenshot("island-single"));
            ctx.runOnClient(mc -> ModuleManager.getInstance().getInterfaceModule().pushInfoNotice("Профиль", "Сохранён", true));
            ctx.waitTicks(2);
            System.out.println("UI CHECK transition " + ctx.takeScreenshot("island-transition"));
            ctx.waitTicks(7);
            System.out.println("UI CHECK double " + ctx.takeScreenshot("island-double"));
            ctx.runOnClient(mc -> {
                var server = mc.getSingleplayerServer();
                var id = mc.player.getUUID();
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(id);
                    player.addEffect(new MobEffectInstance(MobEffects.SPEED, 1200, 1));
                    player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 800));
                    player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600));
                });
            });
            ctx.waitFor(mc -> mc.player.hasEffect(MobEffects.SPEED)
                    && mc.player.hasEffect(MobEffects.STRENGTH) && mc.player.hasEffect(MobEffects.WEAKNESS), 80);
            ctx.waitTicks(24);
            shot(ctx,"effects");
            ctx.runOnClient(mc -> {
                var server = mc.getSingleplayerServer();
                var id = mc.player.getUUID();
                server.execute(() -> server.getPlayerList().getPlayer(id).removeEffect(MobEffects.STRENGTH));
            });
            ctx.waitFor(mc -> !mc.player.hasEffect(MobEffects.STRENGTH), 80);
            ctx.waitTicks(1);
            System.out.println("UI CHECK effect exit " + ctx.takeScreenshot("effect-exit"));
            shot(ctx,"effects-after");
        }
    }
}
