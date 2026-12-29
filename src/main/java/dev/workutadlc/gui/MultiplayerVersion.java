package dev.workutadlc.gui;

import com.viaversion.viafabricplus.ViaFabricPlus;
import com.viaversion.viafabricplus.api.protocoltranslator.ProtocolTranslation;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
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
            Button nativeButton = null;
            Button previous = null;
            for (var child : screen.children()) {
                if (!(child instanceof Button b) || !b.visible) continue;
                String text = b.getMessage().getString();
                if (text.equals("ViaFabricPlus")) nativeButton = b;
                if (text.startsWith("Версия · ") || text.startsWith("Version · ")) previous = b;
            }
            // Via can add its own button on returning from settings. Retire our fallback then.
            if (nativeButton != null && previous != null) Screens.getWidgets(screen).remove(previous);
            Button button = nativeButton != null ? nativeButton : previous;
            if (button == null) {
                button = Button.builder(Component.empty(), b -> ViaFabricPlus.api().screens().openViaFabricPlusScreen(screen))
                        .bounds(5, 5, 98, 20).build();
                Screens.getWidgets(screen).add(button);
            }
            var target = ViaFabricPlus.api().targetVersion();
            String name = target == ProtocolTranslation.AUTO_DETECT_VERSION
                    ? PulseLocalization.ui("Авто", "Auto") : target.getName();
            String prefix = PulseLocalization.ui("Версия · ", "Version · ");
            button.setMessage(Component.literal(prefix + name));
            // Some protocols cover a range (e.g. 1.16.4–1.16.5). Keep the selected corner.
            int middleWidth = button.getY() < height / 2 ? client.font.width(screen.getTitle()) : 308;
            int room = (width - middleWidth) / 2 - 12;
            int desired = client.font.width(button.getMessage()) + 12;
            int size = Math.max(98, Math.min(room, desired));
            if (button.getX() > width / 2) button.setX(width - size - 5);
            button.setWidth(size);
            button.setTooltip(Tooltip.create(Component.literal(PulseLocalization.ui(
                    "Выбрать версию сервера", "Choose server version") + " · " + name + " (ViaFabricPlus)")));
        });
    }
}
