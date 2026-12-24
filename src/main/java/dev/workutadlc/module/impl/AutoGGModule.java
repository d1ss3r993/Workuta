package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.util.KillFeedParser;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * Misc module: automatically sends a configurable "gg" message after kills or duel wins.
 */
public final class AutoGGModule extends Module {
    private final ModeSetting message = addSetting(new ModeSetting(
            "Message", "Message sent automatically to chat",
            List.of("gg", "GG!", "Good fight!", "ГГ", "Хороший бой!"), "gg"
    ));
    private final NumberSetting delay = addSetting(new NumberSetting(
            "Delay", "Delay before sending message", 0.2, 3.0, 0.1, 0.8, "s"
    ));
    private final NumberSetting cooldown = addSetting(new NumberSetting(
            "Cooldown", "Minimum cooldown between AutoGG messages", 3.0, 30.0, 1.0, 8.0, "s"
    ));
    private final BooleanSetting onlyWins = addSetting(new BooleanSetting(
            "Only Wins", "Only send on win/victory banners instead of every kill", false
    ));

    private long pendingSendAtMs;
    private long lastSentAtMs;

    public AutoGGModule() {
        super("auto_gg", "AutoGG", "Automatically says gg after kills and duel victories",
                Category.MISC, Bind.NONE, false);
    }

    public static boolean shouldScheduleGg(
            KillFeedParser.KillEvent event,
            boolean onlyWinsSetting,
            long nowMs,
            long lastSentMs,
            long cooldownMs
    ) {
        if (event == null || !event.selfIsKiller()) {
            return false;
        }
        if (onlyWinsSetting && event.victim() != null) {
            return false;
        }
        return (nowMs - lastSentMs) >= cooldownMs;
    }

    @Override
    protected void onDisable() {
        pendingSendAtMs = 0L;
    }

    public void onServerMessage(Component component, boolean isPlayerChat) {
        if (!isEnabled() || component == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        String selfName = mc != null && mc.player != null ? mc.player.getName().getString() : "";
        KillFeedParser.KillEvent event = KillFeedParser.parse(component.getString(), selfName, isPlayerChat);
        long now = System.currentTimeMillis();
        long cdMs = Math.round(Mth.clamp(cooldown.get(), 1.0, 60.0) * 1000.0);
        if (pendingSendAtMs == 0L && shouldScheduleGg(event, onlyWins.get(), now, lastSentAtMs, cdMs)) {
            long delayMs = Math.round(Mth.clamp(delay.get(), 0.1, 5.0) * 1000.0);
            pendingSendAtMs = now + delayMs;
        }
    }

    @Override
    public void onTick(Minecraft mc) {
        if (pendingSendAtMs == 0L || mc == null || mc.player == null || mc.getConnection() == null) {
            if (mc == null || mc.player == null) {
                pendingSendAtMs = 0L;
            }
            return;
        }
        long now = System.currentTimeMillis();
        if (now >= pendingSendAtMs) {
            pendingSendAtMs = 0L;
            lastSentAtMs = now;
            String msg = message.get();
            if (msg != null && !msg.isBlank()) {
                mc.getConnection().sendChat(msg);
            }
        }
    }
}
