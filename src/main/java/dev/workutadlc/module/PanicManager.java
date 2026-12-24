package dev.workutadlc.module;

import dev.workutadlc.bind.BindManager;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.gui.ChatHudEditor;
import dev.workutadlc.gui.PulseClickGuiScreen;
import dev.workutadlc.media.EmoteAudioPlayer;
import dev.workutadlc.media.MediaPlayerService;
import dev.workutadlc.module.impl.AutoSwapModule;
import dev.workutadlc.module.impl.DiscordRpcModule;
import dev.workutadlc.module.impl.EmotesModule;
import dev.workutadlc.module.impl.PanicModule;
import dev.workutadlc.module.impl.PrisonRealmKillEffect;
import dev.workutadlc.module.impl.ScreenshotProtectorModule;
import dev.workutadlc.module.impl.TccBusKillEffect;
import local.killeffect.WorkutaDLCKillEffectBridge;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Coordinates Panic mode: completely hides WorkutaDLC (modules, HUD, ClickGUI, binds, RPC, media,
 * and command traces) until the user types {@code .retern} in chat.
 */
public final class PanicManager {
    private static final PanicManager INSTANCE = new PanicManager();

    private volatile boolean panicked;
    private final List<String> savedEnabledModuleIds = new ArrayList<>();

    private PanicManager() {
    }

    public static PanicManager getInstance() {
        return INSTANCE;
    }

    public static boolean isPanicked() {
        return INSTANCE.panicked;
    }

    public static boolean isReturnCommand(String content) {
        if (content == null) {
            return false;
        }
        String trimmed = content.trim().toLowerCase(Locale.ROOT);
        return ".retern".equals(trimmed) || ".return".equals(trimmed);
    }

    public static boolean isPanicChatCommand(String content) {
        if (content == null) {
            return false;
        }
        String trimmed = content.trim().toLowerCase(Locale.ROOT);
        return isReturnCommand(trimmed) || ".panic".equals(trimmed);
    }

    public static boolean isModHistoryLine(String line) {
        if (line == null) {
            return false;
        }
        String lower = line.trim().toLowerCase(Locale.ROOT);
        return lower.equals(".panic")
                || lower.equals(".retern")
                || lower.equals(".return")
                || lower.equals(".friend") || lower.startsWith(".friend ")
                || lower.equals(".f") || lower.startsWith(".f ")
                || lower.equals(".cfg") || lower.startsWith(".cfg ")
                || lower.equals(".config") || lower.startsWith(".config ")
                || lower.equals(".rpc") || lower.startsWith(".rpc ")
                || lower.equals(".gps") || lower.startsWith(".gps ");
    }

    public synchronized void activatePanic() {
        if (panicked) {
            return;
        }
        ModuleManager mm = ModuleManager.getInstance();
        try {
            PulseConfig.getInstance().save();
        } catch (Throwable ignored) {
        }
        savedEnabledModuleIds.clear();
        for (Module m : mm.getModules()) {
            if (!(m instanceof PanicModule) && m.isEnabled()) {
                savedEnabledModuleIds.add(m.getId());
            }
        }

        for (Module m : mm.getModules()) {
            try {
                m.setEnabledQuiet(false);
                m.getToggleAnim().snapTo(0.0f);
            } catch (Throwable ignored) {
            }
        }
        try {
            EmotesModule emotes = mm.getEmotes();
            if (emotes != null) {
                emotes.closeWheel();
            }
            AutoSwapModule autoSwap = mm.getAutoSwap();
            if (autoSwap != null) {
                autoSwap.closeWheel();
            }
        } catch (Throwable ignored) {
        }

        panicked = true;

        try {
            WorkutaDLCKillEffectBridge.disableAndClear();
            TccBusKillEffect.clear();
            PrisonRealmKillEffect.clear();
        } catch (Throwable ignored) {
        }
        try {
            BindManager.getInstance().resetModifierState();
            ScreenshotProtectorModule.resetCaptureState();
            ChatHudEditor.getInstance().resetOnPanic();
        } catch (Throwable ignored) {
        }
        try {
            MediaPlayerService.getInstance().shutdown();
            EmoteAudioPlayer.getInstance().stop();
        } catch (Throwable ignored) {
        }
        try {
            DiscordRpcModule rpc = mm.getDiscordRpc();
            if (rpc != null && !savedEnabledModuleIds.contains(rpc.getId())) {
                rpc.shutdown();
            }
        } catch (Throwable ignored) {
        }

        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.gui != null) {
                if (mc.gui.screen() instanceof PulseClickGuiScreen) {
                    mc.gui.setScreen(null);
                }
                if (mc.gui.hud != null && mc.gui.hud.getChat() != null && mc.gui.hud.getChat().getRecentChat() != null) {
                    mc.gui.hud.getChat().getRecentChat().removeIf(PanicManager::isModHistoryLine);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public synchronized boolean restoreFromPanic() {
        if (!panicked) {
            return false;
        }
        panicked = false;
        ModuleManager mm = ModuleManager.getInstance();
        for (String id : savedEnabledModuleIds) {
            Module m = mm.getById(id);
            if (m != null && !(m instanceof PanicModule)) {
                m.setEnabledQuiet(true);
            }
        }
        savedEnabledModuleIds.clear();
        return true;
    }

    public boolean handleChatCommand(String content) {
        if (isReturnCommand(content)) {
            if (panicked) {
                restoreFromPanic();
            }
            return true;
        }
        if (!panicked && content != null && ".panic".equalsIgnoreCase(content.trim())) {
            activatePanic();
            return true;
        }
        return false;
    }

    public synchronized void resetForTest() {
        panicked = false;
        savedEnabledModuleIds.clear();
    }
}
