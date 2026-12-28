package dev.workutadlc.gui;

import com.viaversion.viafabricplus.ViaFabricPlus;
import com.viaversion.viafabricplus.api.protocoltranslator.ProtocolTranslation;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;

/** Keep the original picker, keyboard navigation, button position and per-server overrides. */
public final class MultiplayerVersion {
    private MultiplayerVersion() {}

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof JoinMultiplayerScreen)) return;
            for (var child : screen.children()) {
                if (!(child instanceof Button button)) continue;
                String text = button.getMessage().getString();
                // The same button is retained when returning from the selector.
                if (!text.equals("ViaFabricPlus") && !text.startsWith("Версия · ") && !text.startsWith("Version · ")) continue;
                var target = ViaFabricPlus.api().targetVersion();
                String name = target == ProtocolTranslation.AUTO_DETECT_VERSION
                        ? PulseLocalization.ui("Авто", "Auto") : target.getName();
                String prefix = PulseLocalization.ui("Версия · ", "Version · ");
                button.setMessage(Component.literal(prefix + name));
                button.setTooltip(Tooltip.create(Component.literal(PulseLocalization.ui(
                        "Выбрать версию сервера", "Choose server version") + " · " + name + " (ViaFabricPlus)")));
                break;
            }
        });
    }
}
