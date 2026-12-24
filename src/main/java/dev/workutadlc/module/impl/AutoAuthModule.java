package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Misc module: automatically enters /register or /login when prompted on server join.
 */
public final class AutoAuthModule extends Module {
    private final NumberSetting delay = addSetting(new NumberSetting(
            "Delay", "Delay before sending authentication command", 0.3, 3.0, 0.1, 0.8, "s"
    ));
    private final BooleanSetting registerRepeat = addSetting(new BooleanSetting(
            "Register Repeat", "Send password twice during /register confirmation", true
    ));
    private final BooleanSetting autoDetect = addSetting(new BooleanSetting(
            "Auto Detect", "Automatically detect /register and /login server prompts", true
    ));
    private final BooleanSetting notify = addSetting(new BooleanSetting(
            "Notify", "Show HUD notification when auto-auth dispatches", true
    ));

    private String password = "";
    private String pendingCommand;
    private long dispatchAtMs;
    private long lastSentAtMs;

    public AutoAuthModule() {
        super("auto_auth", "AutoAuth", "Automatically runs /login or /register (.auth <pass>) on servers",
                Category.MISC, Bind.NONE, false);
    }

    public static boolean isAuthChatCommand(String raw) {
        if (raw == null) {
            return false;
        }
        String t = raw.trim().toLowerCase(Locale.ROOT);
        return ".auth".equals(t) || t.startsWith(".auth ");
    }

    public static String detectAuthAction(String rawMessage) {
        if (rawMessage == null || rawMessage.isBlank()) {
            return null;
        }
        String lower = rawMessage.toLowerCase(Locale.ROOT);
        if (lower.contains("/register") || lower.contains("/reg ")
                || lower.contains("зарегистрир") || lower.contains("create an account")) {
            return "register";
        }
        if (lower.contains("/login") || lower.contains("/l ")
                || lower.contains("авторизуй") || lower.contains("войдите") || lower.contains("please login")) {
            return "login";
        }
        return null;
    }

    public static String buildAuthCommand(String action, String password, boolean repeatRegister) {
        if (action == null || password == null || password.isBlank()) {
            return "";
        }
        String pw = password.trim();
        if ("register".equals(action)) {
            return repeatRegister ? ("register " + pw + " " + pw) : ("register " + pw);
        }
        if ("login".equals(action)) {
            return "login " + pw;
        }
        return "";
    }

    public boolean handleChatCommand(String content) {
        if (!isAuthChatCommand(content)) {
            return false;
        }
        String rest = content.trim().length() > 5 ? content.trim().substring(5).trim() : "";
        Minecraft mc = Minecraft.getInstance();
        if (rest.isEmpty() || "clear".equalsIgnoreCase(rest)) {
            password = "";
            if (mc != null && mc.player != null) {
                mc.player.sendSystemMessage(Component.literal("§e[WorkutaDLC] §fAutoAuth password cleared."));
            }
            return true;
        }
        password = rest;
        if (mc != null && mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("§a[WorkutaDLC] §fAutoAuth password updated (hidden)."));
        }
        return true;
    }

    public void onServerMessage(Component component, boolean isPlayerChat) {
        if (!isEnabled() || !autoDetect.get() || isPlayerChat || component == null || password.isBlank()) {
            return;
        }
        String text = component.getString();
        String action = detectAuthAction(text);
        if (action == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (pendingCommand != null || (now - lastSentAtMs) < 5_000L) {
            return;
        }
        String cmd = buildAuthCommand(action, password, registerRepeat.get());
        if (!cmd.isEmpty()) {
            pendingCommand = cmd;
            dispatchAtMs = now + Math.round(delay.get() * 1000.0);
        }
    }

    @Override
    protected void onDisable() {
        pendingCommand = null;
        dispatchAtMs = 0L;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (pendingCommand == null || mc == null || mc.getConnection() == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now >= dispatchAtMs) {
            String cmd = pendingCommand;
            pendingCommand = null;
            lastSentAtMs = now;
            mc.getConnection().sendCommand(cmd);
            if (notify.get()) {
                InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
                if (ui != null) {
                    ui.pushInfoNotice("AutoAuth", cmd.startsWith("register") ? "REG" : "LOGIN", true);
                }
            }
        }
    }
}
