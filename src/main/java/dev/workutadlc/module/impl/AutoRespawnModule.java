package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * Misc module: automatically respawns on death and prints death coordinates to local chat.
 */
public final class AutoRespawnModule extends Module {
    private final BooleanSetting autoRespawn = addSetting(new BooleanSetting(
            "Auto Respawn", "Automatically respawn when the death screen opens", true
    ));
    private final NumberSetting delay = addSetting(new NumberSetting(
            "Delay", "Delay before respawning", 0.0, 3.0, 0.1, 0.0, "s"
    ));
    private final BooleanSetting deathCoords = addSetting(new BooleanSetting(
            "Death Coords", "Print death coordinates & dimension to local chat", true
    ));

    private boolean handledDeath;
    private int waitTicks;
    private boolean respawnSent;
    private int retryCooldownTicks;

    public AutoRespawnModule() {
        super("auto_respawn", "AutoRespawn", "Automatically respawns and logs death coordinates",
                Category.MISC, Bind.NONE, false);
    }

    public static int computeDelayTicks(double seconds) {
        if (!Double.isFinite(seconds) || seconds <= 0.0) {
            return 0;
        }
        return Math.max(0, (int) Math.round(Mth.clamp(seconds, 0.0, 3.0) * 20.0));
    }

    public static String formatDeathCoords(int x, int y, int z, String dimension) {
        String dim = (dimension == null || dimension.isBlank()) ? "world" : dimension.trim();
        return "§6[WorkutaDLC] §fСмерть: §b" + x + ", " + y + ", " + z + " §7(" + dim + ")";
    }

    @Override
    protected void onDisable() {
        handledDeath = false;
        waitTicks = 0;
        respawnSent = false;
        retryCooldownTicks = 0;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null) {
            handledDeath = false;
            waitTicks = 0;
            respawnSent = false;
            retryCooldownTicks = 0;
            return;
        }
        if (!isEnabled()) {
            return;
        }
        boolean dead = mc.gui != null && mc.gui.screen() instanceof DeathScreen || mc.player.isDeadOrDying();
        if (!dead) {
            handledDeath = false;
            waitTicks = 0;
            respawnSent = false;
            retryCooldownTicks = 0;
            return;
        }

        if (!handledDeath) {
            handledDeath = true;
            waitTicks = computeDelayTicks(delay.get());
            respawnSent = false;
            retryCooldownTicks = 0;
            if (deathCoords.get() && mc.gui != null && mc.gui.hud != null && mc.gui.hud.getChat() != null) {
                String dim = mc.level != null ? mc.level.dimension().identifier().getPath() : "world";
                String msg = formatDeathCoords(
                        mc.player.blockPosition().getX(),
                        mc.player.blockPosition().getY(),
                        mc.player.blockPosition().getZ(),
                        dim
                );
                mc.gui.hud.getChat().addClientSystemMessage(Component.literal(msg));
            }
        }

        if (!autoRespawn.get() || (mc.level != null && mc.level.getLevelData().isHardcore())) {
            return;
        }
        if (waitTicks > 0) {
            waitTicks--;
            return;
        }
        if (respawnSent) {
            if (retryCooldownTicks > 0) {
                retryCooldownTicks--;
                return;
            }
        }
        respawnSent = true;
        retryCooldownTicks = 20;
        mc.player.respawn();
        if (mc.gui != null && mc.gui.screen() instanceof DeathScreen) {
            mc.gui.setScreen(null);
        }
    }
}
