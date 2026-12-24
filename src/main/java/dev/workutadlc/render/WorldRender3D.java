package dev.workutadlc.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Central depth-tested 3D world render dispatcher hooked into Fabric's
 * {@link LevelRenderEvents#COLLECT_SUBMITS} stage for MC 26.3 RenderPearl + OIT.
 */
public final class WorldRender3D {
    private static volatile boolean initialized;
    private static long lastFrameNanos;

    public record Context(
            Minecraft mc,
            ClientLevel level,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState,
            Vec3 cameraPos,
            float partialTicks,
            float dt,
            long nowMs
    ) {
        public double camX() {
            return cameraPos.x;
        }

        public double camY() {
            return cameraPos.y;
        }

        public double camZ() {
            return cameraPos.z;
        }

        public void fillCameraBasis(Vector3f rightOut, Vector3f upOut) {
            if (cameraState != null && cameraState.orientation != null) {
                rightOut.set(1.0f, 0.0f, 0.0f).rotate(cameraState.orientation);
                upOut.set(0.0f, 1.0f, 0.0f).rotate(cameraState.orientation);
            } else if (mc != null && mc.gameRenderer != null && mc.gameRenderer.mainCamera() != null) {
                var cam = mc.gameRenderer.mainCamera();
                var l = cam.leftVector();
                var u = cam.upVector();
                rightOut.set(-l.x(), -l.y(), -l.z());
                upOut.set(u.x(), u.y(), u.z());
            } else {
                rightOut.set(1.0f, 0.0f, 0.0f);
                upOut.set(0.0f, 1.0f, 0.0f);
            }
        }
    }

    private WorldRender3D() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        try {
            LevelRenderEvents.COLLECT_SUBMITS.register(WorldRender3D::onCollectSubmits);
            initialized = true;
        } catch (Throwable ignored) {
            // Safe no-op in headless unit tests without Fabric client runtime
        }
    }

    private static void onCollectSubmits(LevelRenderContext lrc) {
        if (lrc == null || PanicManager.isPanicked()
               
                || VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) {
            return;
        }
        SubmitNodeCollector collector = lrc.submitNodeCollector();
        PoseStack poseStack = lrc.poseStack();
        if (collector == null || poseStack == null || lrc.levelState() == null) {
            return;
        }
        CameraRenderState camState = lrc.levelState().cameraRenderState;
        Vec3 camPos = camState != null ? camState.pos : mc.gameRenderer.mainCamera().position();
        if (camPos == null) {
            return;
        }
        long nowNanos = System.nanoTime();
        float dt = lastFrameNanos == 0L
                ? 0.016f
                : Math.max(0.0005f, Math.min(0.05f, (nowNanos - lastFrameNanos) / 1_000_000_000.0f));
        lastFrameNanos = nowNanos;

        float pt = mc.getDeltaTracker() != null ? mc.getDeltaTracker().getGameTimeDeltaPartialTick(true) : 1.0f;
        Context ctx = new Context(mc, mc.level, poseStack, collector, camState, camPos, pt, dt, System.currentTimeMillis());
        ModuleManager.getInstance().renderWorld(ctx);
    }
}
