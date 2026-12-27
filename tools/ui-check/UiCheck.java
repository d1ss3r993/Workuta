package dev.workutadlc.check;

import static com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
import static com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT;
import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.config.ConfigManager;
import dev.workutadlc.cosmetic.CosmeticCatalog;
import dev.workutadlc.gui.HudDragManager;
import dev.workutadlc.gui.PulseClickGuiScreen;
import dev.workutadlc.gui.WorkutaDLCMainMenuScreen;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.theme.M3ThemeManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.TitleScreen;

public final class UiCheck implements FabricClientGameTest {
    private static void shot(ClientGameTestContext ctx, String name) {
        ctx.waitTicks(20);
        System.out.println("UI CHECK " + name + " " + ctx.takeScreenshot(name));
    }

    private static void click(ClientGameTestContext ctx, double x, double y, int button) {
        ctx.getInput().setCursorPos(x, y);
        ctx.waitTicks(5);
        ctx.getInput().holdMouseFor(button, 2);
        ctx.waitTicks(8);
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

    @Override
    public void runTest(ClientGameTestContext ctx) {
        var input = ctx.getInput();
        input.resizeWindow(1440, 900);
        ctx.runOnClient(mc -> {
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
        ctx.setScreen(WorkutaDLCMainMenuScreen::new);
        shot(ctx, "main-menu");
        try (var socks = new java.net.ServerSocket(0,1,java.net.InetAddress.getByName("127.0.0.1"))) {
            socks.setSoTimeout(5000);
            String original = ctx.computeOnClient(mc -> mc.getUser().getName());
            click(ctx,720,680,MOUSE_BUTTON_LEFT);
            click(ctx,910,370,MOUSE_BUTTON_LEFT);
            click(ctx,580,470,MOUSE_BUTTON_LEFT);
            input.typeChars("127.0.0.1:"+socks.getLocalPort()+":test:demo");
            shot(ctx,"alt-manager");
            input.pressKey(InputConstants.KEY_RETURN);
            ctx.waitTicks(10);
            String nick = ctx.computeOnClient(mc -> mc.getUser().getName());
            if (nick.equals(original) || !ctx.computeOnClient(mc -> mc.getGameProfile().name().equals(nick)))
                throw new AssertionError("Session nickname");
            checkProxy(socks);
            click(ctx,720,680,MOUSE_BUTTON_LEFT);
            click(ctx,960,470,MOUSE_BUTTON_LEFT);
            click(ctx,540,610,MOUSE_BUTTON_LEFT);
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
                shot(ctx, layout.name().toLowerCase(java.util.Locale.ROOT));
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
            click(ctx,left+398*scale,top+54*scale,MOUSE_BUTTON_LEFT);
            ctx.waitTicks(7);
            click(ctx,left+764*scale,top+134*scale,MOUSE_BUTTON_LEFT);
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
        }
    }
}
