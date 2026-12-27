package dev.workutadlc.bind;

import com.mojang.blaze3d.platform.InputConstants;

import java.util.Locale;

/**
 * Immutable input binding supporting keyboard keys, mouse buttons, optional modifier chords
 * (Ctrl / Shift / Alt), and Toggle/Hold activation modes.
 */
public record Bind(InputType type, int code, BindMode mode, int modifiers) {
    public enum InputType {
        NONE,
        KEY,
        MOUSE
    }

    public static final int MOD_SHIFT = 1;
    public static final int MOD_CTRL = 2;
    public static final int MOD_ALT = 4;
    public static final int MOD_MASK = MOD_SHIFT | MOD_CTRL | MOD_ALT;

    public static final Bind NONE = new Bind(InputType.NONE, -1, BindMode.TOGGLE, 0);

    public Bind {
        type = type == null ? InputType.NONE : type;
        mode = mode == null ? BindMode.TOGGLE : mode;
        modifiers = sanitizeModifiers(modifiers, type, code);
    }

    public Bind(InputType type, int code, BindMode mode) {
        this(type, code, mode, 0);
    }

    public static boolean isModifierKey(int keyCode) {
        return keyCode == InputConstants.KEY_LSHIFT
                || keyCode == InputConstants.KEY_RSHIFT
                || keyCode == InputConstants.KEY_LCONTROL
                || keyCode == InputConstants.KEY_RCONTROL
                || keyCode == InputConstants.KEY_LALT
                || keyCode == InputConstants.KEY_RALT;
    }

    public static int modifierBitForKey(int keyCode) {
        if (keyCode == InputConstants.KEY_LSHIFT || keyCode == InputConstants.KEY_RSHIFT) {
            return MOD_SHIFT;
        }
        if (keyCode == InputConstants.KEY_LCONTROL || keyCode == InputConstants.KEY_RCONTROL) {
            return MOD_CTRL;
        }
        if (keyCode == InputConstants.KEY_LALT || keyCode == InputConstants.KEY_RALT) {
            return MOD_ALT;
        }
        return 0;
    }

    // SDL reports left/right keys in separate bits. Config files keep our stable 1/2/4 mask.
    public static int fromInputModifiers(int mask) {
        int result = 0;
        if ((mask & InputConstants.MOD_SHIFT) != 0) result |= MOD_SHIFT;
        if ((mask & InputConstants.MOD_CONTROL) != 0) result |= MOD_CTRL;
        if ((mask & InputConstants.MOD_ALT) != 0) result |= MOD_ALT;
        return result;
    }

    public static int sanitizeModifiers(int rawModifiers, InputType type, int code) {
        if (type == null || type == InputType.NONE || code < 0) {
            return 0;
        }
        int masked = rawModifiers & MOD_MASK;
        if (type == InputType.KEY) {
            masked &= ~modifierBitForKey(code);
        }
        return masked;
    }

    public static String formatModifiersPrefix(int modifiers) {
        int masked = modifiers & MOD_MASK;
        if (masked == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if ((masked & MOD_CTRL) != 0) {
            sb.append("CTRL+");
        }
        if ((masked & MOD_SHIFT) != 0) {
            sb.append("SHIFT+");
        }
        if ((masked & MOD_ALT) != 0) {
            sb.append("ALT+");
        }
        return sb.toString();
    }

    public static Bind ofKey(int keyCode, BindMode mode) {
        return ofKey(keyCode, mode, 0);
    }

    public static Bind ofKey(int keyCode, BindMode mode, int modifiers) {
        if (keyCode < 0) {
            return NONE;
        }
        return new Bind(InputType.KEY, keyCode, mode, modifiers);
    }

    public static Bind ofMouse(int button, BindMode mode) {
        return ofMouse(button, mode, 0);
    }

    public static Bind ofMouse(int button, BindMode mode, int modifiers) {
        if (button < 0) {
            return NONE;
        }
        return new Bind(InputType.MOUSE, button, mode, modifiers);
    }

    public boolean isBound() {
        return type != InputType.NONE && code >= 0;
    }

    public boolean hasModifiers() {
        return (modifiers & MOD_MASK) != 0;
    }

    public Bind withMode(BindMode newMode) {
        return new Bind(type, code, newMode, modifiers);
    }

    public Bind withModifiers(int newModifiers) {
        return new Bind(type, code, mode, newModifiers);
    }

    public boolean matchesExact(InputType inputType, int inputCode, int activeModifiers) {
        int effMods = sanitizeModifiers(activeModifiers, inputType, inputCode);
        return isBound()
                && type == inputType
                && code == inputCode
                && effMods == modifiers;
    }

    public boolean matchesPress(InputType inputType, int inputCode, int activeModifiers, boolean chordConsumed) {
        if (!isBound() || type != inputType || code != inputCode) {
            return false;
        }
        if (modifiers != 0) {
            int effMods = sanitizeModifiers(activeModifiers, inputType, inputCode);
            return effMods == modifiers;
        }
        return !chordConsumed;
    }

    public boolean matchesRelease(InputType inputType, int inputCode) {
        if (!isBound()) {
            return false;
        }
        if (type == inputType && code == inputCode) {
            return true;
        }
        if (modifiers != 0 && inputType == InputType.KEY) {
            return (modifiers & modifierBitForKey(inputCode)) != 0;
        }
        return false;
    }

    public String getKeyDisplayName() {
        if (!isBound()) {
            return "NONE";
        }
        return formatModifiersPrefix(modifiers) + getBaseKeyDisplayName();
    }

    private String getBaseKeyDisplayName() {
        if (type == InputType.MOUSE) {
            if (code == InputConstants.MOUSE_BUTTON_LEFT) {
                return "LMB";
            }
            if (code == InputConstants.MOUSE_BUTTON_RIGHT) {
                return "RMB";
            }
            if (code == InputConstants.MOUSE_BUTTON_MIDDLE) {
                return "MMB";
            }
            return "MB" + code;
        }
        if (code == InputConstants.KEY_LSHIFT) return "LSHIFT";
        if (code == InputConstants.KEY_RSHIFT) return "RSHIFT";
        if (code == InputConstants.KEY_LCONTROL) return "LCTRL";
        if (code == InputConstants.KEY_RCONTROL) return "RCTRL";
        if (code == InputConstants.KEY_LALT) return "LALT";
        if (code == InputConstants.KEY_RALT) return "RALT";
        if (code == InputConstants.KEY_SPACE) return "SPACE";
        if (code == InputConstants.KEY_TAB) return "TAB";
        if (code == InputConstants.KEY_CAPSLOCK) return "CAPS";
        if (code == InputConstants.KEY_RETURN) return "ENTER";
        if (code == InputConstants.KEY_BACKSPACE) return "BKSP";
        if (code == InputConstants.KEY_ESCAPE) return "ESC";
        if (code == InputConstants.KEY_INSERT) return "INS";
        if (code == InputConstants.KEY_DELETE) return "DEL";
        if (code == InputConstants.KEY_HOME) return "HOME";
        if (code == InputConstants.KEY_END) return "END";
        if (code == InputConstants.KEY_PAGEUP) return "PGUP";
        if (code == InputConstants.KEY_PAGEDOWN) return "PGDN";
        if (code == InputConstants.KEY_UP) return "UP";
        if (code == InputConstants.KEY_DOWN) return "DOWN";
        if (code == InputConstants.KEY_LEFT) return "LEFT";
        if (code == InputConstants.KEY_RIGHT) return "RIGHT";
        if (code >= InputConstants.KEY_A && code <= InputConstants.KEY_Z) {
            return String.valueOf((char) ('A' + (code - InputConstants.KEY_A)));
        }
        if (code == InputConstants.KEY_0) {
            return "0";
        }
        if (code >= InputConstants.KEY_1 && code <= InputConstants.KEY_9) {
            return String.valueOf((char) ('1' + (code - InputConstants.KEY_1)));
        }
        if (code >= InputConstants.KEY_F1 && code <= InputConstants.KEY_F12) {
            return "F" + (code - InputConstants.KEY_F1 + 1);
        }
        if (code >= InputConstants.KEY_F13 && code <= InputConstants.KEY_F24) {
            return "F" + (code - InputConstants.KEY_F13 + 13);
        }
        if (code == InputConstants.KEY_NUMPAD0) {
            return "NUM0";
        }
        if (code >= InputConstants.KEY_NUMPAD1 && code <= InputConstants.KEY_NUMPAD9) {
            return "NUM" + (code - InputConstants.KEY_NUMPAD1 + 1);
        }
        try {
            String name = InputConstants.Type.KEYBOARD.getOrCreate(code).getDisplayName().getString();
            if (name != null && !name.isBlank()) {
                return name.toUpperCase(Locale.ROOT);
            }
        } catch (Throwable ignored) {
        }
        return "KEY_" + code;
    }

    public String getCompactLabel() {
        if (!isBound()) {
            return "Bind";
        }
        return mode == BindMode.HOLD ? getKeyDisplayName() + " • H" : getKeyDisplayName();
    }
}
