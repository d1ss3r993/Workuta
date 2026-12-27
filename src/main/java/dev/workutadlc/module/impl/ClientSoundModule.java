package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Misc module: authentic client UI sound packs (.ogg from ThunderHack & LiquidBounce) played
 * cleanly through Minecraft's native OpenAL SoundManager.
 */
public final class ClientSoundModule extends Module {
    public enum SoundEvent {
        TOGGLE_ON,
        TOGGLE_OFF,
        UI_CLICK,
        MENU_OPEN,
        MENU_CLOSE
    }

    public record SoundSpec(String soundId, float pitch, float gain) {
    }

    private static final Map<String, net.minecraft.sounds.SoundEvent> SOUND_EVENTS = new ConcurrentHashMap<>();

    private final ModeSetting soundPack = addSetting(new ModeSetting(
            "Sound Pack", "Menu and switch sounds",
            List.of("Silk", "ThunderHack", "LiquidSoft", "Pop", "Glass", "ApplePay"),
            "Silk"
    ));
    private final BooleanSetting moduleToggle = addSetting(new BooleanSetting(
            "Module Toggle", "Play tactile sound when toggling modules", true
    ));
    private final BooleanSetting guiClicks = addSetting(new BooleanSetting(
            "GUI Clicks", "Play subtle click sound on tabs, drawers & theme buttons", true
    ));
    private final BooleanSetting menuOpenClose = addSetting(new BooleanSetting(
            "Menu Open/Close", "Play soft swipe/tone when opening/closing ClickGUI", true
    ));
    private final NumberSetting volume = addSetting(new NumberSetting(
            "Volume", "Master UI audio level", 5.0, 100.0, 5.0, 65.0, "%"
    ));

    public ClientSoundModule() {
        super("client_sound", "ClientSound", "Choose sounds for menus, switches and sliders",
                Category.MISC, Bind.NONE, true);
    }

    public void playToggle(boolean enabled) {
        if (!isEnabled() || !moduleToggle.get()) {
            return;
        }
        dispatch(enabled ? SoundEvent.TOGGLE_ON : SoundEvent.TOGGLE_OFF);
    }

    public void playUiClick() {
        if (!isEnabled() || !guiClicks.get()) {
            return;
        }
        dispatch(SoundEvent.UI_CLICK);
    }

    public void playMenuOpen(boolean opening) {
        if (!isEnabled() || !menuOpenClose.get()) {
            return;
        }
        dispatch(opening ? SoundEvent.MENU_OPEN : SoundEvent.MENU_CLOSE);
    }

    public static SoundSpec resolveSound(String pack, SoundEvent event) {
        if (event == null) {
            event = SoundEvent.UI_CLICK;
        }
        String profile = pack == null ? "ThunderHack" : pack;
        return switch (profile) {
            case "Silk" -> switch (event) {
                case TOGGLE_ON -> new SoundSpec("silk", 1.06f, .59f);
                case TOGGLE_OFF -> new SoundSpec("silk", .82f, .51f);
                case UI_CLICK -> new SoundSpec("silk", 1.27f, .32f);
                case MENU_OPEN -> new SoundSpec("silk", .92f, .45f);
                case MENU_CLOSE -> new SoundSpec("silk", .70f, .38f);
            };
            case "LiquidSoft" -> switch (event) {
                case TOGGLE_ON -> new SoundSpec("lb_soft", 1.12f, 0.80f);
                case TOGGLE_OFF -> new SoundSpec("lb_soft", 0.86f, 0.76f);
                case UI_CLICK -> new SoundSpec("lb_splash_tick", 1.05f, 0.50f);
                case MENU_OPEN -> new SoundSpec("lb_splash_tone", 1.00f, 0.68f);
                case MENU_CLOSE -> new SoundSpec("lb_splash_out", 1.00f, 0.68f);
            };
            case "Pop" -> switch (event) {
                case TOGGLE_ON -> new SoundSpec("lb_pop", 1.14f, 0.82f);
                case TOGGLE_OFF -> new SoundSpec("lb_pop", 0.84f, 0.78f);
                case UI_CLICK -> new SoundSpec("lb_click1", 1.05f, 0.55f);
                case MENU_OPEN -> new SoundSpec("th_swipein", 1.08f, 0.70f);
                case MENU_CLOSE -> new SoundSpec("th_swipeout", 0.96f, 0.70f);
            };
            case "Glass" -> switch (event) {
                case TOGGLE_ON -> new SoundSpec("lb_glass1", 1.10f, 0.78f);
                case TOGGLE_OFF -> new SoundSpec("lb_glass2", 0.90f, 0.74f);
                case UI_CLICK -> new SoundSpec("lb_glass3", 1.12f, 0.52f);
                case MENU_OPEN -> new SoundSpec("lb_splash_tone", 1.08f, 0.65f);
                case MENU_CLOSE -> new SoundSpec("lb_splash_out", 0.95f, 0.65f);
            };
            case "ApplePay" -> switch (event) {
                case TOGGLE_ON -> new SoundSpec("lb_applepay", 1.00f, 0.75f);
                case TOGGLE_OFF -> new SoundSpec("lb_bump", 0.92f, 0.80f);
                case UI_CLICK -> new SoundSpec("th_keypress", 1.00f, 0.52f);
                case MENU_OPEN -> new SoundSpec("th_swipein", 1.00f, 0.70f);
                case MENU_CLOSE -> new SoundSpec("th_swipeout", 1.00f, 0.70f);
            };
            default -> switch (event) { // ThunderHack
                case TOGGLE_ON -> new SoundSpec("th_enable", 1.00f, 0.85f);
                case TOGGLE_OFF -> new SoundSpec("th_disable", 1.00f, 0.85f);
                case UI_CLICK -> new SoundSpec("th_boolean", 1.00f, 0.55f);
                case MENU_OPEN -> new SoundSpec("th_swipein", 1.00f, 0.72f);
                case MENU_CLOSE -> new SoundSpec("th_swipeout", 1.00f, 0.72f);
            };
        };
    }

    private long nextTick;
    public void playSliderTick(float position) {
        if (!isEnabled() || !guiClicks.get()) return;
        long now=System.nanoTime();
        if (now < nextTick) return;
        nextTick=now+48_000_000L;
        dispatch(SoundEvent.UI_CLICK, .96f + .40f * position, .38f);
    }

    private void dispatch(SoundEvent event) {
        dispatch(event, 1f, 1f);
    }

    private void dispatch(SoundEvent event, float pitchScale, float gainScale) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        SoundSpec spec = resolveSound(soundPack.get(), event);
        float vol = Math.max(0.01f, Math.min(1.5f, (volume.getInt() / 100.0f) * spec.gain()));
        net.minecraft.sounds.SoundEvent mcSound = SOUND_EVENTS.computeIfAbsent(
                spec.soundId(),
                id -> net.minecraft.sounds.SoundEvent.createVariableRangeEvent(
                        Identifier.fromNamespaceAndPath("workutadlc", id)
                )
        );
        Runnable playTask = () -> {
            if (isEnabled() && mc.getSoundManager() != null) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(mcSound, spec.pitch() * pitchScale, vol * gainScale));
            }
        };
        if (mc.isSameThread()) {
            playTask.run();
        } else {
            mc.execute(playTask);
        }
    }
}
