package dev.workutadlc.module.impl;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.setting.BooleanSetting;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;

import java.io.File;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

/**
 * Intercepts Minecraft's built-in screenshots (F2 / Screenshot.grab), renders one completely clean
 * frame with WorkutaDLC suppressed, saves that clean frame, and resumes normal rendering afterwards.
 */
public final class ScreenshotProtectorModule extends Module {
    public record PendingScreenshot(
            File gameDirectory,
            String screenshotName,
            RenderTarget customTarget,
            int downscaleFactor,
            Consumer<Component> messageConsumer
    ) {
        public PendingScreenshot(File gameDirectory, String screenshotName, int downscaleFactor, Consumer<Component> messageConsumer) {
            this(gameDirectory, screenshotName, null, downscaleFactor, messageConsumer);
        }
    }

    private static final long CLEAN_FRAME_TIMEOUT_MS = 250L;
    private static final Queue<PendingScreenshot> PENDING_QUEUE = new ConcurrentLinkedQueue<>();
    private static volatile PendingScreenshot capturingScreenshot;
    private static volatile boolean cleanFrameActive;
    private static volatile long cleanFrameStartedMs;
    private static volatile boolean bypassingIntercept;
    private static volatile RenderTarget lastMainRenderTarget;

    private final BooleanSetting hideHud = addSetting(new BooleanSetting(
            "Hide HUD & ESP",
            "Скрывать HUD, ESP и 3D-визуалы на скриншоте F2",
            true
    ));
    private final BooleanSetting hideClickGui = addSetting(new BooleanSetting(
            "Hide ClickGUI",
            "Скрывать ClickGUI и меню на скриншоте F2",
            true
    ));
    private final BooleanSetting hideWorldVisuals = addSetting(new BooleanSetting(
            "Hide World Visuals",
            "Скрывать Fullbright, Glow, Ambience и ViewModel на скриншоте",
            true
    ));

    public ScreenshotProtectorModule() {
        super("screenshot_protector", "ScreenshotProtector", "Hide all WorkutaDLC visuals on in-game Minecraft screenshots (F2)",
                Category.MISC, Bind.NONE, false);
    }

    public boolean hideHud() {
        return hideHud.get();
    }

    public boolean hideClickGui() {
        return hideClickGui.get();
    }

    public boolean hideWorldVisuals() {
        return hideWorldVisuals.get();
    }

    @Override
    protected void onDisable() {
        flushPendingScreenshots();
        resetCaptureState();
    }

    private static void flushPendingScreenshots() {
        while (!PENDING_QUEUE.isEmpty()) {
            PendingScreenshot shot = PENDING_QUEUE.poll();
            if (shot == null) {
                continue;
            }
            RenderTarget target = shot.customTarget();
            if (target == null) {
                target = lastMainRenderTarget;
            }
            if (target != null) {
                try {
                    bypassingIntercept = true;
                    Screenshot.grab(shot.gameDirectory(), shot.screenshotName(), target,
                            shot.downscaleFactor(), shot.messageConsumer());
                } finally {
                    bypassingIntercept = false;
                }
            }
        }
    }

    public static boolean interceptGrab(
            File gameDir,
            String fileName,
            int downscaleFactor,
            Consumer<Component> callback
    ) {
        return interceptGrab(gameDir, fileName, null, downscaleFactor, callback);
    }

    public static boolean interceptGrab(
            File gameDir,
            String fileName,
            RenderTarget buffer,
            int downscaleFactor,
            Consumer<Component> callback
    ) {
        if (bypassingIntercept || PanicManager.isPanicked()) {
            return false;
        }
        ScreenshotProtectorModule mod = ModuleManager.getInstance().getScreenshotProtector();
        if (mod == null || !mod.isEnabled()) {
            return false;
        }
        PENDING_QUEUE.add(new PendingScreenshot(gameDir, fileName, buffer, downscaleFactor, callback));
        return true;
    }

    public static boolean beginCleanFrameIfPending() {
        if (cleanFrameActive && (System.currentTimeMillis() - cleanFrameStartedMs) > CLEAN_FRAME_TIMEOUT_MS) {
            cleanFrameActive = false;
            capturingScreenshot = null;
        }
        if (!cleanFrameActive && !PENDING_QUEUE.isEmpty()) {
            PendingScreenshot next = PENDING_QUEUE.poll();
            if (next != null) {
                capturingScreenshot = next;
                cleanFrameStartedMs = System.currentTimeMillis();
                cleanFrameActive = true;
                return true;
            }
        }
        return false;
    }

    public static boolean isCleanFrameActiveStatic() {
        if (cleanFrameActive && (System.currentTimeMillis() - cleanFrameStartedMs) > CLEAN_FRAME_TIMEOUT_MS) {
            cleanFrameActive = false;
            capturingScreenshot = null;
            return false;
        }
        return cleanFrameActive;
    }

    public static void finishCleanFrameAndGrab(RenderTarget mainRenderTarget) {
        if (mainRenderTarget != null) {
            lastMainRenderTarget = mainRenderTarget;
        }
        if (!cleanFrameActive) {
            return;
        }
        PendingScreenshot shot = capturingScreenshot;
        capturingScreenshot = null;
        cleanFrameActive = false;
        RenderTarget target = (shot != null && shot.customTarget() != null) ? shot.customTarget() : mainRenderTarget;
        if (shot != null && target != null) {
            try {
                bypassingIntercept = true;
                Screenshot.grab(
                        shot.gameDirectory(),
                        shot.screenshotName(),
                        target,
                        shot.downscaleFactor(),
                        shot.messageConsumer()
                );
            } finally {
                bypassingIntercept = false;
            }
        }
    }

    public static void resetCaptureState() {
        PENDING_QUEUE.clear();
        capturingScreenshot = null;
        cleanFrameActive = false;
        cleanFrameStartedMs = 0L;
        bypassingIntercept = false;
    }
}
