package dev.workutadlc.bind;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.EmotesModule;
import dev.workutadlc.module.setting.KeybindSetting;
import dev.workutadlc.module.setting.Setting;
import dev.workutadlc.util.Win32WindowUtil;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.JNI;
import org.lwjgl.system.SharedLibrary;
import org.lwjgl.system.windows.User32;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central bind dispatcher handling the ClickGUI key mapping, per-module TOGGLE / HOLD binds,
 * and SDL3/Win32 Alt-Tab focus-loss protection (tick-confirmed deferred firing for standalone Alt).
 */
public final class BindManager {
    private static final BindManager INSTANCE = new BindManager();

    public static final long FOCUS_REGAIN_GRACE_MS = 400L;
    public static final long ALT_TAP_MAX_MS = 450L;
    public static final long ALT_RELEASE_CONFIRM_MS = 55L;
    private static final int VK_TAB = 0x09;

    private KeyMapping clickGuiKeyMapping;
    private boolean initialized;
    private int heldModifiers = 0;
    private final Set<Integer> heldMouseButtons = ConcurrentHashMap.newKeySet();

    private volatile boolean windowFocused = true;
    private volatile long focusRegainSuppressUntilMs = 0L;
    private volatile boolean pendingReleaseHoldBinds = false;
    private volatile int pendingAltKeyCode = -1;
    private volatile long pendingAltPressMs = 0L;
    private volatile int pendingAltModifiers = 0;
    private volatile boolean pendingAltCancelled = false;
    private volatile int readyAltTapKeyCode = -1;
    private volatile int readyAltTapModifiers = 0;
    private volatile long readyAltTapAtMs = 0L;

    private volatile boolean win32Probed = false;
    private long fnGetForegroundWindow = 0L;
    private long fnGetAsyncKeyState = 0L;

    private BindManager() {
    }

    public int getHeldModifiers() {
        return heldModifiers;
    }

    public void resetModifierState() {
        heldModifiers = 0;
        heldMouseButtons.clear();
        windowFocused = true;
        focusRegainSuppressUntilMs = 0L;
        pendingReleaseHoldBinds = false;
        pendingAltKeyCode = -1;
        pendingAltPressMs = 0L;
        pendingAltModifiers = 0;
        pendingAltCancelled = false;
        readyAltTapKeyCode = -1;
        readyAltTapModifiers = 0;
        readyAltTapAtMs = 0L;
    }

    public static BindManager getInstance() {
        return INSTANCE;
    }

    public static boolean isAltKey(int keyCode) {
        return keyCode == InputConstants.KEY_LALT || keyCode == InputConstants.KEY_RALT;
    }

    public static boolean shouldFireDeferredAltTap(
            boolean focused, boolean cancelled, long heldMs, long nowMs, long graceUntilMs
    ) {
        return focused && !cancelled && heldMs >= 0L && heldMs <= ALT_TAP_MAX_MS && nowMs >= graceUntilMs;
    }

    public void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("workutadlc", "main"));
        this.clickGuiKeyMapping = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.workutadlc.clickgui",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_RSHIFT,
                category
        ));
    }

    public KeyMapping getClickGuiKeyMapping() {
        return clickGuiKeyMapping;
    }

    public InputConstants.Key getClickGuiBoundKey() {
        if (clickGuiKeyMapping == null) {
            return InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_RSHIFT);
        }
        return KeyMappingHelper.getBoundKeyOf(clickGuiKeyMapping);
    }

    public void setClickGuiKey(InputConstants.Type type, int code) {
        if (clickGuiKeyMapping == null) {
            return;
        }
        clickGuiKeyMapping.setKey(type.getOrCreate(code));
        KeyMapping.resetMapping();
    }

    public String getClickGuiKeyDisplayName() {
        InputConstants.Key key = getClickGuiBoundKey();
        Bind.InputType bindType = key.getType() == InputConstants.Type.MOUSE
                ? Bind.InputType.MOUSE
                : Bind.InputType.KEY;
        return new Bind(bindType, key.getValue(), BindMode.TOGGLE).getKeyDisplayName();
    }

    /**
     * Pure volatile flag update invoked from SDL Window.onFocus — zero module/audio/lock side effects.
     */
    public void onWindowFocusChanged(boolean focused) {
        onWindowFocusChanged(focused, System.currentTimeMillis());
    }

    public void onWindowFocusChanged(boolean focused, long nowMs) {
        if (!focused) {
            windowFocused = false;
            pendingAltKeyCode = -1;
            pendingAltCancelled = true;
            readyAltTapKeyCode = -1;
            heldModifiers = 0;
            heldMouseButtons.clear();
            pendingReleaseHoldBinds = true;
        } else if (!windowFocused) {
            windowFocused = true;
            focusRegainSuppressUntilMs = nowMs + FOCUS_REGAIN_GRACE_MS;
            pendingAltKeyCode = -1;
            pendingAltCancelled = true;
            readyAltTapKeyCode = -1;
            heldModifiers = 0;
            heldMouseButtons.clear();
        }
    }

    private void syncWindowFocus(Minecraft mc, long nowMs) {
        if (mc == null) {
            return;
        }
        try {
            boolean active = mc.isWindowActive();
            if (active != windowFocused) {
                onWindowFocusChanged(active, nowMs);
            }
        } catch (Throwable ignored) {
        }
    }

    private void ensureWin32Probed() {
        if (win32Probed) {
            return;
        }
        win32Probed = true;
        if (!Win32WindowUtil.isWindowsOs()) {
            return;
        }
        try {
            SharedLibrary u32 = User32.getLibrary();
            fnGetForegroundWindow = u32.getFunctionAddress("GetForegroundWindow");
            fnGetAsyncKeyState = u32.getFunctionAddress("GetAsyncKeyState");
        } catch (Throwable ignored) {
            fnGetForegroundWindow = 0L;
            fnGetAsyncKeyState = 0L;
        }
    }

    private boolean isMinecraftForegroundWindow(Minecraft mc) {
        if (mc == null || mc.getWindow() == null || !Win32WindowUtil.isWindowsOs()) {
            return true;
        }
        ensureWin32Probed();
        if (fnGetForegroundWindow == 0L) {
            return mc.isWindowActive();
        }
        try {
            long mcHwnd = Win32WindowUtil.resolveMinecraftHwnd(mc.getWindow().handle());
            if (mcHwnd == 0L) {
                return mc.isWindowActive();
            }
            return JNI.callP(fnGetForegroundWindow) == mcHwnd;
        } catch (Throwable ignored) {
            return mc.isWindowActive();
        }
    }

    private boolean isWin32TabDown() {
        if (!Win32WindowUtil.isWindowsOs()) {
            return false;
        }
        ensureWin32Probed();
        if (fnGetAsyncKeyState == 0L) {
            return false;
        }
        try {
            return (JNI.callI(VK_TAB, fnGetAsyncKeyState) & 0x8000) != 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public void onKeyEvent(int keyCode, int action) {
        onKeyEvent(keyCode, action, -1);
    }

    public void onKeyEvent(int keyCode, int action, int modifiers) {
        if (keyCode < 0 || PanicManager.isPanicked()) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        syncWindowFocus(mc, nowMs);

        int activeMods;
        if (Bind.isModifierKey(keyCode)) {
            int bit = Bind.modifierBitForKey(keyCode);
            if (action == InputConstants.PRESS || action == InputConstants.REPEAT) {
                heldModifiers |= bit;
            } else if (action == InputConstants.RELEASE) {
                heldModifiers &= ~bit;
            }
            activeMods = modifiers >= 0 ? (modifiers & Bind.MOD_MASK) : heldModifiers;
        } else {
            if (modifiers >= 0) {
                activeMods = modifiers & Bind.MOD_MASK;
                heldModifiers = activeMods;
            } else {
                activeMods = heldModifiers;
            }
        }

        if (!windowFocused) {
            return;
        }
        if (mc != null && mc.gui != null && mc.gui.screen() != null) {
            if (action == InputConstants.RELEASE) {
                releaseHoldBinds(Bind.InputType.KEY, keyCode, activeMods);
            }
            pendingAltKeyCode = -1;
            pendingAltCancelled = true;
            readyAltTapKeyCode = -1;
            return;
        }
        if (action == InputConstants.PRESS && nowMs < focusRegainSuppressUntilMs) {
            return;
        }

        if (isAltKey(keyCode)) {
            if (action == InputConstants.PRESS) {
                readyAltTapKeyCode = -1;
                pendingAltKeyCode = keyCode;
                pendingAltPressMs = nowMs;
                pendingAltModifiers = activeMods;
                pendingAltCancelled = false;
                dispatchHoldPressOnly(Bind.InputType.KEY, keyCode, activeMods);
            } else if (action == InputConstants.RELEASE) {
                releaseHoldOnly(Bind.InputType.KEY, keyCode);
                boolean eligible = (pendingAltKeyCode == keyCode)
                        && shouldFireDeferredAltTap(
                        windowFocused, pendingAltCancelled, nowMs - pendingAltPressMs, nowMs, focusRegainSuppressUntilMs
                );
                if (eligible && mc != null) {
                    eligible = mc.isWindowActive() && isMinecraftForegroundWindow(mc) && !isWin32TabDown();
                }
                int pressMods = pendingAltModifiers;
                pendingAltKeyCode = -1;
                pendingAltCancelled = false;
                if (eligible) {
                    readyAltTapKeyCode = keyCode;
                    readyAltTapModifiers = pressMods;
                    readyAltTapAtMs = nowMs + ALT_RELEASE_CONFIRM_MS;
                }
                dispatchReleaseToModules(Bind.InputType.KEY, keyCode, activeMods);
            }
            return;
        }

        if (action == InputConstants.PRESS) {
            pendingAltCancelled = true;
            pendingAltKeyCode = -1;
            readyAltTapKeyCode = -1;
        }

        dispatch(Bind.InputType.KEY, keyCode, action, activeMods);
    }

    public void onMouseButton(int button, int action) {
        onMouseButton(button, action, -1);
    }

    public void onMouseButton(int button, int action, int modifiers) {
        if (button < 0 || PanicManager.isPanicked()) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        syncWindowFocus(mc, nowMs);

        int activeMods;
        if (action == InputConstants.PRESS) {
            heldMouseButtons.add(button);
        } else if (action == InputConstants.RELEASE) {
            heldMouseButtons.remove(button);
        }
        if (modifiers >= 0) {
            activeMods = modifiers & Bind.MOD_MASK;
            heldModifiers = activeMods;
        } else {
            activeMods = heldModifiers;
        }
        if (!windowFocused) {
            return;
        }
        if (mc != null && mc.gui != null && mc.gui.screen() != null) {
            if (action == InputConstants.RELEASE) {
                releaseHoldBinds(Bind.InputType.MOUSE, button, activeMods);
            }
            return;
        }
        if (action == InputConstants.PRESS && nowMs < focusRegainSuppressUntilMs) {
            return;
        }
        if (action == InputConstants.PRESS) {
            pendingAltCancelled = true;
            pendingAltKeyCode = -1;
            readyAltTapKeyCode = -1;
        }
        dispatch(Bind.InputType.MOUSE, button, action, activeMods);
    }

    public boolean hasMatchingChord(Bind.InputType type, int code, int activeModifiers) {
        int masked = activeModifiers & Bind.MOD_MASK;
        if (masked == 0) {
            return false;
        }
        for (Module module : ModuleManager.getInstance().getModules()) {
            Bind mb = module.getBind();
            if (mb.hasModifiers() && mb.matchesExact(type, code, masked)) {
                return true;
            }
            if (module.isEnabled() || module instanceof EmotesModule) {
                for (Setting<?> s : module.getSettings()) {
                    if (s instanceof KeybindSetting ks) {
                        Bind kb = ks.get();
                        if (kb.hasModifiers() && kb.matchesExact(type, code, masked)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    public void tick(Minecraft mc) {
        if (PanicManager.isPanicked()) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        processDeferredAltTap(mc, nowMs);
        if (mc != null && mc.gui != null && mc.gui.screen() != null) {
            heldModifiers = 0;
            for (Module module : ModuleManager.getInstance().getModules()) {
                Bind bind = module.getBind();
                if (bind.isBound() && bind.mode() == BindMode.HOLD && module.isEnabled()) {
                    module.setEnabledQuiet(false);
                }
            }
        }
    }

    public void processDeferredAltTap(Minecraft mc, long nowMs) {
        if (pendingReleaseHoldBinds) {
            pendingReleaseHoldBinds = false;
            heldMouseButtons.clear();
            for (Module module : ModuleManager.getInstance().getModules()) {
                Bind bind = module.getBind();
                if (bind.isBound() && bind.mode() == BindMode.HOLD && module.isEnabled()) {
                    module.setEnabledQuiet(false);
                }
                if (module.isEnabled() || module instanceof EmotesModule) {
                    for (Setting<?> s : module.getSettings()) {
                        if (s instanceof KeybindSetting ks && ks.get().isBound()) {
                            module.onInputEvent(ks.get().type(), ks.get().code(), InputConstants.RELEASE, 0);
                        }
                    }
                }
            }
        }

        if (pendingAltKeyCode == -1 && readyAltTapKeyCode == -1) {
            return;
        }
        syncWindowFocus(mc, nowMs);
        boolean blockedByFocus = !windowFocused || (mc != null && (
                !mc.isWindowActive()
                        || !isMinecraftForegroundWindow(mc)
                        || (mc.gui != null && mc.gui.screen() != null)
                        || isWin32TabDown()
        ));
        if (blockedByFocus) {
            pendingAltKeyCode = -1;
            pendingAltCancelled = true;
            readyAltTapKeyCode = -1;
            return;
        }

        if (readyAltTapKeyCode != -1 && nowMs >= readyAltTapAtMs) {
            int code = readyAltTapKeyCode;
            int mods = readyAltTapModifiers;
            readyAltTapKeyCode = -1;
            if (nowMs >= focusRegainSuppressUntilMs) {
                dispatchNonHoldPress(Bind.InputType.KEY, code, mods);
                dispatchReleaseToModules(Bind.InputType.KEY, code, mods);
            }
        }
    }

    public boolean isBindHeld(Minecraft mc, Bind bind) {
        if (bind == null || !bind.isBound() || !windowFocused || mc == null || !mc.isWindowActive()) {
            return false;
        }
        if (bind.type() == Bind.InputType.MOUSE) {
            return heldMouseButtons.contains(bind.code());
        }
        if (bind.type() == Bind.InputType.KEY && bind.code() >= 0) {
            return InputConstants.isKeyDown(bind.code());
        }
        return false;
    }

    private void releaseHoldBinds(Bind.InputType type, int code, int activeModifiers) {
        for (Module module : ModuleManager.getInstance().getModules()) {
            Bind bind = module.getBind();
            if (bind.mode() == BindMode.HOLD && bind.matchesRelease(type, code) && module.isEnabled()) {
                module.setEnabled(false);
            }
            if (module.isEnabled() || module instanceof EmotesModule) {
                module.onInputEvent(type, code, InputConstants.RELEASE, activeModifiers);
            }
        }
    }

    private void dispatchHoldPressOnly(Bind.InputType type, int code, int activeModifiers) {
        boolean chordMatched = hasMatchingChord(type, code, activeModifiers);
        for (Module module : ModuleManager.getInstance().getModules()) {
            Bind bind = module.getBind();
            if (bind.mode() == BindMode.HOLD && bind.matchesPress(type, code, activeModifiers, chordMatched)) {
                module.setEnabled(true);
            }
        }
    }

    private void releaseHoldOnly(Bind.InputType type, int code) {
        for (Module module : ModuleManager.getInstance().getModules()) {
            Bind bind = module.getBind();
            if (bind.mode() == BindMode.HOLD && bind.matchesRelease(type, code) && module.isEnabled()) {
                module.setEnabled(false);
            }
        }
    }

    private void dispatchNonHoldPress(Bind.InputType type, int code, int activeModifiers) {
        boolean chordMatched = hasMatchingChord(type, code, activeModifiers);
        for (Module module : ModuleManager.getInstance().getComponents()) {
            Bind bind = module.getBind();
            if (bind.mode() == BindMode.TOGGLE && bind.matchesPress(type, code, activeModifiers, chordMatched)) {
                module.toggle();
            }
            if (module.isEnabled() || module instanceof EmotesModule) {
                module.onInputEvent(type, code, InputConstants.PRESS, activeModsSafe(activeModifiers));
            }
        }
    }

    private void dispatchReleaseToModules(Bind.InputType type, int code, int activeModifiers) {
        for (Module module : ModuleManager.getInstance().getModules()) {
            if (module.isEnabled() || module instanceof EmotesModule) {
                module.onInputEvent(type, code, InputConstants.RELEASE, activeModsSafe(activeModifiers));
            }
        }
    }

    private static int activeModsSafe(int activeModifiers) {
        return activeModifiers & Bind.MOD_MASK;
    }

    private void dispatch(Bind.InputType type, int code, int action, int activeModifiers) {
        boolean chordMatched = action == InputConstants.PRESS && hasMatchingChord(type, code, activeModifiers);
        for (Module module : ModuleManager.getInstance().getComponents()) {
            Bind bind = module.getBind();
            if (action == InputConstants.PRESS && bind.matchesPress(type, code, activeModifiers, chordMatched)) {
                if (bind.mode() == BindMode.TOGGLE) {
                    module.toggle();
                } else if (bind.mode() == BindMode.HOLD) {
                    module.setEnabled(true);
                }
            } else if (action == InputConstants.RELEASE
                    && bind.mode() == BindMode.HOLD
                    && bind.matchesRelease(type, code)
                    && module.isEnabled()) {
                module.setEnabled(false);
            }
            if (module.isEnabled() || module instanceof EmotesModule) {
                module.onInputEvent(type, code, action, activeModifiers);
            }
        }
    }
}
