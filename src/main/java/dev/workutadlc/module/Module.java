package dev.workutadlc.module;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.bind.BindMode;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.event.MovementInput;
import dev.workutadlc.event.PlayerSync;
import dev.workutadlc.gui.PulseClickGuiScreen;
import dev.workutadlc.module.setting.Setting;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.render.anim.SpringAnimation;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.InBedChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractCommandBlockEditScreen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

public abstract class Module {
    private final String id;
    private final String name;
    private final String description;
    private final Category category;
    private final ModuleTier tier;
    private final List<Setting<?>> settings = new ArrayList<>();
    private final List<Setting<?>> settingsView = Collections.unmodifiableList(settings);
    private final SpringAnimation toggleAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);

    private volatile boolean enabled;
    private Bind bind;
    private final boolean defaultEnabled;
    private final Bind defaultBind;

    protected Module(String id, String name, String description, Category category, Bind defaultBind, boolean defaultEnabled) {
        this(id, name, description, category, defaultBind, defaultEnabled, ModuleTier.LEGIT);
    }

    protected Module(
            String id,
            String name,
            String description,
            Category category,
            Bind defaultBind,
            boolean defaultEnabled,
            ModuleTier tier
    ) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.category = category;
        this.tier = tier == null ? ModuleTier.LEGIT : tier;
        this.defaultBind = defaultBind == null ? Bind.NONE : defaultBind;
        this.defaultEnabled = defaultEnabled;
        this.bind = this.defaultBind;
        this.enabled = defaultEnabled;
        this.toggleAnim.snapTo(defaultEnabled ? 1.0f : 0.0f);
    }

    protected <S extends Setting<?>> S addSetting(S setting) {
        setting.setOnChanged(_ -> PulseConfig.getInstance().markDirty());
        settings.add(setting);
        return setting;
    }

    protected <S extends Setting<?>> S addSetting(S setting, BooleanSupplier visibility) {
        setting.setVisibility(visibility);
        return addSetting(setting);
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public Category getCategory() {
        return category;
    }

    public ModuleTier getTier() {
        return tier;
    }

    public boolean isRage() {
        return tier == ModuleTier.RAGE;
    }

    /**
     * Checks whether an open GUI screen should block module actions.
     * When {@code workInGui} is enabled, only text-entry / keybind-entry screens block execution.
     */
    public static boolean isScreenBlocking(Minecraft mc, boolean workInGui) {
        if (mc == null || mc.gui == null || mc.gui.screen() == null) {
            return false;
        }
        if (!workInGui) {
            return true;
        }
        Screen screen = mc.gui.screen();
        if (screen instanceof ChatScreen
                || screen instanceof InBedChatScreen
                || screen instanceof AnvilScreen
                || screen instanceof AbstractSignEditScreen
                || screen instanceof BookEditScreen
                || screen instanceof AbstractCommandBlockEditScreen) {
            return true;
        }
        if (screen instanceof PulseClickGuiScreen gui && gui.isTypingOrBinding()) {
            return true;
        }
        return screen.getFocused() instanceof EditBox;
    }

    public List<Setting<?>> getSettings() {
        return settingsView;
    }

    public boolean isEnabled() {
        return enabled && !PanicManager.isPanicked();
    }

    /**
     * Returns the underlying persisted enabled state without panic gating.
     */
    public boolean isRawEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        setEnabled(enabled, true);
    }

    public void setEnabledQuiet(boolean enabled) {
        setEnabled(enabled, false);
    }

    private void setEnabled(boolean next, boolean notifyAndSave) {
        if (this.enabled == next) {
            return;
        }
        this.enabled = next;
        this.toggleAnim.setTarget(next ? 1.0f : 0.0f);
        if (next) {
            onEnable();
        } else {
            onDisable();
        }
        if (notifyAndSave) {
            ModuleManager.getInstance().notifyToggled(this);
            if (bind == null || bind.mode() != BindMode.HOLD) {
                PulseConfig.getInstance().markDirty();
            }
        }
    }

    public void toggle() {
        setEnabled(!enabled);
    }

    public Bind getBind() {
        return bind;
    }

    public void setBind(Bind bind) {
        setBind(bind, true);
    }

    public void setBindQuiet(Bind bind) {
        setBind(bind, false);
    }

    private void setBind(Bind bind, boolean save) {
        this.bind = bind == null ? Bind.NONE : bind;
        if (save) {
            PulseConfig.getInstance().markDirty();
        }
    }

    public void resetToDefaults() {
        for (Setting<?> s : settings) {
            s.resetQuiet();
        }
        setBindQuiet(defaultBind);
        setEnabledQuiet(defaultEnabled);
    }

    public SpringAnimation getToggleAnim() {
        return toggleAnim;
    }

    public float updateToggleAnim(float dt) {
        return toggleAnim.update(dt);
    }

    protected void onEnable() {
    }

    protected void onDisable() {
    }

    public void onTick(Minecraft mc) {
    }

    public void onFrameUpdate(Minecraft mc, float dt) {
    }

    public void onInputEvent(Bind.InputType type, int code, int action) {
    }

    public void onInputEvent(Bind.InputType type, int code, int action, int modifiers) {
        onInputEvent(type, code, action);
    }

    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
    }

    public void onWorldRender(WorldRender3D.Context ctx) {
    }

    /**
     * Outgoing packet hook (netty thread). Return {@code true} to cancel the packet.
     */
    public boolean onPacketSend(Packet<?> packet) {
        return false;
    }

    /**
     * Incoming packet hook (netty thread). Return {@code true} to cancel the packet.
     */
    public boolean onPacketReceive(Packet<?> packet) {
        return false;
    }

    /**
     * Keyboard movement input hook, called from {@code KeyboardInput#tick}.
     */
    public void onMovementInput(MovementInput input) {
    }

    /**
     * Outgoing movement packet hook, called at the head of {@code LocalPlayer#sendPosition}.
     */
    public void onSyncPosition(LocalPlayer player, PlayerSync sync) {
    }

    /**
     * Called after {@code LocalPlayer#sendPosition} returns.
     */
    public void onSyncPositionPost(LocalPlayer player, PlayerSync sync, boolean positionMatched) {
    }
}
