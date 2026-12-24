package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * Misc module: logs exact death coordinates and Nether/Overworld portal conversions on death.
 */
public final class DeathCoordsModule extends Module {
    private final BooleanSetting chatLog = addSetting(new BooleanSetting(
            "Chat Log", "Print death coordinates in client chat", true
    ));
    private final BooleanSetting copyClipboard = addSetting(new BooleanSetting(
            "Copy Clipboard", "Copy death coordinates automatically to clipboard", false
    ));
    private final BooleanSetting portalCoords = addSetting(new BooleanSetting(
            "Portal Coords", "Include Nether/Overworld converted coordinates", true
    ));
    private final BooleanSetting toast = addSetting(new BooleanSetting(
            "Toast", "Show a HUD notification toast with death coordinates", true
    ));

    private boolean wasDead;

    public DeathCoordsModule() {
        super("death_coords", "DeathCoords", "Logs exact death coordinates, portal conversions and clipboard copy",
                Category.MISC, Bind.NONE, false);
    }

    public static String formatDeathMessage(int x, int y, int z, String dimPath, boolean includePortalCoords) {
        String dimLabel;
        String portalPart = "";
        if ("the_nether".equals(dimPath)) {
            dimLabel = "Nether";
            if (includePortalCoords) {
                portalPart = " | OW: " + (x * 8) + ", " + (z * 8);
            }
        } else if ("the_end".equals(dimPath)) {
            dimLabel = "End";
        } else {
            dimLabel = "Overworld";
            if (includePortalCoords) {
                portalPart = " | Nether: " + Math.floorDiv(x, 8) + ", " + Math.floorDiv(z, 8);
            }
        }
        return "Death: " + x + ", " + y + ", " + z + " (" + dimLabel + portalPart + ")";
    }

    @Override
    protected void onDisable() {
        wasDead = false;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            wasDead = false;
            return;
        }
        boolean dead = mc.player.isDeadOrDying();
        if (!dead) {
            wasDead = false;
            return;
        }
        if (wasDead) {
            return;
        }
        wasDead = true;

        BlockPos pos = mc.player.blockPosition();
        String dimPath = mc.level.dimension().identifier().getPath();
        String msg = formatDeathMessage(pos.getX(), pos.getY(), pos.getZ(), dimPath, portalCoords.get());

        if (chatLog.get() && mc.gui != null && mc.gui.hud != null && mc.gui.hud.getChat() != null) {
            mc.gui.hud.getChat().addClientSystemMessage(Component.literal("§c[WorkutaDLC] §f" + msg));
        }
        if (copyClipboard.get() && mc.keyboardHandler != null) {
            mc.keyboardHandler.setClipboard(pos.getX() + " " + pos.getY() + " " + pos.getZ());
        }
        if (toast.get()) {
            InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
            if (ui != null) {
                ui.pushInfoNotice("Death", pos.getX() + ", " + pos.getY() + ", " + pos.getZ(), false);
            }
        }
    }
}
