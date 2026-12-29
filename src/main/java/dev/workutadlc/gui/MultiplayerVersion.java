package dev.workutadlc.gui;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;
import static dev.workutadlc.gui.PulseLocalization.ui;

/** Launch a real, separately installed game. The running client keeps its native protocol. */
public final class MultiplayerVersion extends Screen {
    private final Screen parent;
    private final String profile;
    private final PrismInstances launcher = PrismInstances.installed();
    private List<PrismInstances.Instance> instances = List.of();
    private int page;
    private String status = "";

    MultiplayerVersion(Screen parent, String profile) {
        super(Component.literal(ui("Сборки Prism Launcher", "Prism Launcher instances")));
        this.parent = parent;
        this.profile = profile;
    }

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof JoinMultiplayerScreen)) return;
            String label = ui("Версия · ", "Version · ") + SharedConstants.getCurrentVersion().name();
            if (screen.children().stream().anyMatch(child -> child instanceof Button b && b.getMessage().getString().equals(label))) return;
            Screens.getWidgets(screen).add(Button.builder(Component.literal(label),
                    b -> client.gui.setScreen(new MultiplayerVersion(screen, null)))
                    .bounds(5, 5, client.font.width(label)+14, 20).build());
        });
    }

    @Override protected void init() {
        status = "";
        instances = launcher.scan();
        boolean available = Files.isRegularFile(launcher.executable());
        int rows = Math.max(1, (height-126)/24);
        int lastPage = Math.max(0, (instances.size()-1)/rows);
        page = Math.min(lastPage, page);
        int center = width/2, w = Math.min(width-32, 310);
        for (int i=0; i<rows && page*rows+i<instances.size(); i++) {
            var instance = instances.get(page*rows+i);
            String label = instance.version() + "   ·   " + instance.id();
            var button = addRenderableWidget(Button.builder(Component.literal(font.plainSubstrByWidth(label, w-18)),
                    b -> launch(instance,b)).bounds(center-w/2, 62+i*24, w, 20).build());
            if (font.width(label) > w-18) button.setTooltip(Tooltip.create(Component.literal(label)));
            button.active = available;
        }
        if (!available) status = ui("Prism Launcher не найден", "Prism Launcher not found");
        else if (instances.isEmpty()) status = ui("Создайте сборку в Prism Launcher", "Create an instance in Prism Launcher");
        if (lastPage > 0) {
            addRenderableWidget(Button.builder(Component.literal("<"), b -> { page--; rebuildWidgets(); })
                    .bounds(center-110,height-31,30,20).build()).active = page>0;
            addRenderableWidget(Button.builder(Component.literal(">"), b -> { page++; rebuildWidgets(); })
                    .bounds(center+80,height-31,30,20).build()).active = page<lastPage;
        }
        addRenderableWidget(Button.builder(Component.literal(ui("Назад","Back")), b -> onClose())
                .bounds(center-72,height-31,144,20).build());
    }

    private void launch(PrismInstances.Instance instance, Button button) {
        try {
            launcher.start(instance, profile);
            status = ui("Запрос отправлен в Prism", "Request sent to Prism") + " · " + instance.version();
            button.active = false;
        } catch (IOException | SecurityException error) {
            status = ui("Ошибка запуска. Проверьте Prism Launcher.", "Launch failed. Check Prism Launcher.");
        }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float dt) {
        super.extractRenderState(g,mx,my,dt);
        g.centeredText(font,title,width/2,12,0xffffffff);
        g.centeredText(font,ui("Игра откроется в отдельном окне", "The game opens in a separate window"),width/2,28,0xffccd5ee);
        String detail = profile == null ? ui("Активный аккаунт Prism", "Active Prism account")
                : ui("Профиль Prism", "Prism profile") + " · " + profile;
        g.centeredText(font,detail,width/2,42,0xffa4d6ff);
        g.centeredText(font,status,width/2,height-50,0xffffdb94);
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }
}
