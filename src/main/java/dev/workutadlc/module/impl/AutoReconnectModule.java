package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/**
 * Misc module: automatically reconnects to the last multiplayer server after disconnecting.
 */
public final class AutoReconnectModule extends Module {
    private final NumberSetting delay = addSetting(new NumberSetting(
            "Delay", "Seconds to wait on the Disconnected screen before reconnecting", 1.0, 30.0, 1.0, 5.0, "s"
    ));
    private final NumberSetting maxRetries = addSetting(new NumberSetting(
            "Max Retries", "Maximum reconnect attempts (0 = unlimited)", 0.0, 20.0, 1.0, 5.0, ""
    ));

    private ServerData lastServer;
    private long disconnectStartedMs;
    private int retriesUsed;

    public AutoReconnectModule() {
        super("auto_reconnect", "AutoReconnect", "Automatically reconnects to the last server after disconnection",
                Category.MISC, Bind.NONE, false);
    }

    public static boolean shouldAttemptReconnect(
            boolean hasServer,
            int retriesUsed,
            int maxRetries,
            long elapsedMs,
            long delayMs
    ) {
        if (!hasServer || elapsedMs < delayMs) {
            return false;
        }
        return maxRetries <= 0 || retriesUsed < maxRetries;
    }

    public String getStatusText() {
        if (!isEnabled() || lastServer == null || disconnectStartedMs == 0L) {
            return "";
        }
        long delayMs = Math.round(delay.get() * 1000.0);
        long rem = Math.max(0L, delayMs - (System.currentTimeMillis() - disconnectStartedMs));
        return String.format(java.util.Locale.ROOT, "%.1fs", rem / 1000.0);
    }

    @Override
    protected void onDisable() {
        disconnectStartedMs = 0L;
        retriesUsed = 0;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null) {
            return;
        }
        if (mc.level != null && mc.player != null) {
            ServerData cur = mc.getCurrentServer();
            if (cur != null) {
                lastServer = cur;
            }
            disconnectStartedMs = 0L;
            retriesUsed = 0;
            return;
        }

        if (mc.gui == null || !(mc.gui.screen() instanceof DisconnectedScreen)) {
            disconnectStartedMs = 0L;
            return;
        }

        long now = System.currentTimeMillis();
        if (disconnectStartedMs == 0L) {
            disconnectStartedMs = now;
        }
        long delayMs = Math.round(delay.get() * 1000.0);
        if (shouldAttemptReconnect(lastServer != null && lastServer.ip != null && !lastServer.ip.isBlank(),
                retriesUsed, maxRetries.getInt(), now - disconnectStartedMs, delayMs)) {
            retriesUsed++;
            disconnectStartedMs = 0L;
            ServerAddress addr = ServerAddress.parseString(lastServer.ip);
            ConnectScreen.startConnecting(new TitleScreen(), mc, addr, lastServer, false, null);
        }
    }
}
