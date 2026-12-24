package dev.workutadlc.util;

import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDLVideo;

import java.util.Locale;

/**
 * Lightweight Windows OS detection and SDL-to-Win32 HWND resolution helpers.
 */
public final class Win32WindowUtil {
    private static final boolean IS_WINDOWS =
            System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    private static volatile long cachedSdlHandle = 0L;
    private static volatile long cachedHwnd = 0L;

    private Win32WindowUtil() {
    }

    public static boolean isWindowsOs() {
        return IS_WINDOWS;
    }

    public static long resolveMinecraftHwnd(long sdlWindowHandle) {
        if (!IS_WINDOWS || sdlWindowHandle == 0L) {
            return 0L;
        }
        if (cachedSdlHandle == sdlWindowHandle && cachedHwnd != 0L) {
            return cachedHwnd;
        }
        try {
            int props = SDLVideo.SDL_GetWindowProperties(sdlWindowHandle);
            if (props == 0) {
                return 0L;
            }
            long hwnd = SDLProperties.SDL_GetPointerProperty(props, SDLVideo.SDL_PROP_WINDOW_WIN32_HWND_POINTER, 0L);
            if (hwnd != 0L) {
                cachedSdlHandle = sdlWindowHandle;
                cachedHwnd = hwnd;
            }
            return hwnd;
        } catch (Throwable ignored) {
            return 0L;
        }
    }
}
