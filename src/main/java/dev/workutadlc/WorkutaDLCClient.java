package dev.workutadlc;

import dev.workutadlc.bind.BindManager;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.gui.ChatHudEditor;
import dev.workutadlc.gui.PulseClickGuiScreen;
import dev.workutadlc.media.EmoteAudioPlayer;
import dev.workutadlc.media.MediaPlayerService;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.render.HardwareProfile;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.VisualStealth;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.render.font.PulseFontManager;
import dev.workutadlc.theme.M3ThemeManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class WorkutaDLCClient implements ClientModInitializer {
    public static final String MOD_ID = "workutadlc";
    public static final Logger LOGGER = LoggerFactory.getLogger("WorkutaDLC");

    static {
        if (System.getProperty("java.awt.headless") == null) {
            System.setProperty("java.awt.headless", "true");
        }
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (os.contains("mac") && System.getProperty("apple.awt.UIElement") == null) {
            System.setProperty("apple.awt.UIElement", "true");
        }
    }

    private static long lastFrameUpdateNanos;
    private long lastHudFrameNanos;
    private final PulseDrawContext.Buffers drawBuffers = new PulseDrawContext.Buffers();
    private boolean backendLogged;

    public static void tickFrame() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) {
            lastFrameUpdateNanos = 0L;
            return;
        }
        long now = System.nanoTime();
        float dt = lastFrameUpdateNanos == 0L
                ? 0.016f
                : Math.max(0.0005f, Math.min(0.05f, (now - lastFrameUpdateNanos) / 1_000_000_000.0f));
        lastFrameUpdateNanos = now;
        ModuleManager.getInstance().frameUpdate(mc, dt);
    }

    @Override
    public void onInitializeClient() {
        ModuleManager.getInstance().init();
        var training = ModuleManager.getInstance().getKillAura().neuroSettings().training;
        training.open();
        BindManager.getInstance().init();
        local.killeffect.WorkutaDLCKillEffectBridge.init();
        dev.workutadlc.module.impl.TccBusKillEffect.init();
        dev.workutadlc.module.impl.PrisonRealmKillEffect.init();
        WorldRender3D.init();
        PulseConfig.getInstance().load();
        ChatHudEditor.getInstance().register();

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            dev.workutadlc.config.ConfigManager.getInstance().tickPendingActions();
            PulseFontManager.getInstance().tickDeferredDisposals();
            training.poll();
            if (PanicManager.isPanicked() && training.teaching()) {
                training.interrupt(dev.workutadlc.module.impl.killaura.DuelTraining.Status.ARMED);
            }
            KeyMapping guiKey = BindManager.getInstance().getClickGuiKeyMapping();
            if (PanicManager.isPanicked()) {
                if (guiKey != null) {
                    while (guiKey.consumeClick()) {
                        // Consume queued RightShift presses silently while hidden in Panic mode
                    }
                }
                return;
            }
            if (guiKey != null) {
                boolean clicked = false;
                while (guiKey.consumeClick()) {
                    clicked = true;
                }
                if (clicked) {
                    if (client.gui.screen() instanceof PulseClickGuiScreen gui) {
                        if (!gui.isTypingOrBinding()) {
                            gui.requestClose();
                        }
                    } else if (client.gui.screen() == null) {
                        client.gui.setScreen(new PulseClickGuiScreen());
                    }
                }
            }
            BindManager.getInstance().tick(client);
            ModuleManager.getInstance().tick(client);
            PulseConfig.getInstance().tickFlush();
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), (extractor, deltaTracker) -> {
            if (VisualStealth.isHudSuppressed()) {
                return;
            }
            if (!backendLogged) {
                backendLogged = true;
                LOGGER.info("Active RenderPearl backend: {}", PulseDrawContext.getActiveGraphicsBackend());
                LOGGER.info("Hardware profile: {}", HardwareProfile.getInstance().getHardwareSummary());
            }
            long now = System.nanoTime();
            float dt = lastHudFrameNanos == 0L ? 0.016f : Math.min(0.05f, (now - lastHudFrameNanos) / 1_000_000_000.0f);
            lastHudFrameNanos = now;

            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.gui == null || mc.gui.overlay() != null
                    || mc.player == null || mc.level == null) {
                return;
            }
            M3ThemeManager theme = M3ThemeManager.getInstance();
            // A screen drawn above the HUD owns its own theme transition.
            if (!(mc.gui.screen() instanceof PulseClickGuiScreen) && !ChatHudEditor.isActive()) {
                theme.update(theme.animationDelta(dt));
            }
            PulseDrawContext ctx = new PulseDrawContext(extractor, theme.getEffectiveDpiScale(), drawBuffers);
            ModuleManager.getInstance().renderHud(ctx, deltaTracker, dt);
        });

        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            ModuleManager.getInstance().getAmbience().installFoliage(client);
            if (org.lwjgl.system.Platform.get() == org.lwjgl.system.Platform.MACOSX) return;
            try (var stream = WorkutaDLCClient.class.getResourceAsStream("/assets/workutadlc/icon.png")) {
                if (stream == null) return;
                try (var image = com.mojang.blaze3d.platform.NativeImage.read(stream)) {
                    var icon = org.lwjgl.sdl.SDLSurface.SDL_CreateSurfaceFrom(image.getWidth(), image.getHeight(),
                            org.lwjgl.sdl.SDLPixels.SDL_PIXELFORMAT_RGBA32, image.getPixelBytes(), image.getWidth()*4);
                    if (icon == null) return;
                    try {
                        if (!org.lwjgl.sdl.SDLVideo.SDL_SetWindowIcon(client.getWindow().handle(), icon))
                            LOGGER.warn("Cannot apply window icon: {}", org.lwjgl.sdl.SDLError.SDL_GetError());
                    } finally {
                        org.lwjgl.sdl.SDLSurface.SDL_DestroySurface(icon);
                    }
                }
            } catch (Exception e) {
                LOGGER.warn("Cannot load WorkutaDLC window icon",e);
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            if (training.teaching()) ModuleManager.getInstance().getKillAura().finishTeaching();
            training.close();
            var performance = ModuleManager.getInstance().getOptimization();
            if (performance != null && performance.isRawEnabled()) {
                performance.releaseGraphics();
                client.options.save();
            }
            try {
                PulseConfig.getInstance().save();
            } catch (Throwable t) {
                LOGGER.warn("Failed to save config during shutdown", t);
            }
            try {
                var rpc = ModuleManager.getInstance().getDiscordRpc();
                if (rpc != null) {
                    rpc.shutdown();
                }
            } catch (Throwable ignored) {
            }
            try {
                MediaPlayerService.getInstance().shutdown();
            } catch (Throwable ignored) {
            }
            try {
                EmoteAudioPlayer.getInstance().shutdown();
            } catch (Throwable ignored) {
            }
            try {
                PulseFontManager.getInstance().close();
            } catch (Throwable ignored) {
            }
        });

        LOGGER.info("WorkutaDLC initialized for Fabric 26.3 (os={})", System.getProperty("os.name", "unknown"));
    }
}
