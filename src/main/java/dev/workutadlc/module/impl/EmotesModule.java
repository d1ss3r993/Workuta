package dev.workutadlc.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.bind.BindManager;
import dev.workutadlc.bind.BindMode;
import dev.workutadlc.media.EmoteAudioPlayer;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.KeybindSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.HardwareProfile;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.VisualStealth;
import dev.workutadlc.render.WorldProjection;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Render module: purely client-side 3rd-person visual emotes with AutoSwap-style radial wheel selector,
 * separate per-emote keybinds, duration timer, blocky 3D voxel props, and OpenAL OGG soundtrack for combo.
 */
public final class EmotesModule extends Module {
    public static final String EMOTE_COLA = "Газява";
    public static final String EMOTE_KIRIKI = "Кирики";
    public static final String EMOTE_PITBIKE = "Питбайк пердит";
    public static final String EMOTE_GRIDDY = "Get Griddy";
    public static final String EMOTE_PEE = "Поссать";
    public static final String EMOTE_COMBO = "Всё сразу";
    public static final List<String> ALL_EMOTES = List.of(
            EMOTE_COLA, EMOTE_KIRIKI, EMOTE_PITBIKE, EMOTE_GRIDDY, EMOTE_PEE, EMOTE_COMBO
    );
    public static final double GRIDDY_DURATION_SEC = 11.35;
    public static final double COMBO_DURATION_SEC = 30.0;
    public static final double DEFAULT_EMOTE_DURATION_SEC = 15.0;
    private static final float HUB_FRACTION = .38f;

    public record LimbPose(
            float headX, float headY,
            float bodyX, float bodyY, float bodyZ,
            float rightArmX, float rightArmY, float rightArmZ,
            float leftArmX, float leftArmY, float leftArmZ,
            float rightLegX, float rightLegY, float rightLegZ,
            float leftLegX, float leftLegY, float leftLegZ,
            float seatOffsetY,
            boolean overrideLegs
    ) {
        public LimbPose(
                float headX, float headY,
                float bodyX,
                float rightArmX, float rightArmY, float rightArmZ,
                float leftArmX, float leftArmY, float leftArmZ,
                float rightLegX, float rightLegY, float rightLegZ,
                float leftLegX, float leftLegY, float leftLegZ,
                float seatOffsetY,
                boolean overrideLegs
        ) {
            this(headX, headY, bodyX, 0.0f, 0.0f,
                    rightArmX, rightArmY, rightArmZ,
                    leftArmX, leftArmY, leftArmZ,
                    rightLegX, rightLegY, rightLegZ,
                    leftLegX, leftLegY, leftLegZ,
                    seatOffsetY, overrideLegs);
        }
    }

    private enum ParticleKind {
        FIZZ,
        CRUMB,
        EXHAUST,
        SPARK,
        POP_TEXT,
        GRIDDY_NOTE,
        PEE_DROP
    }

    private static final class EmoteParticle {
        double x, y, z;
        double vx, vy, vz;
        float age;
        float maxAge;
        float size;
        int color;
        ParticleKind kind;
        String text;
    }

    private final ModeSetting emote = addSetting(new ModeSetting(
            "Emote",
            "Анимация по умолчанию при включении модуля",
            ALL_EMOTES,
            EMOTE_COLA
    ));
    private final KeybindSetting wheelBind = addSetting(new KeybindSetting(
            "Wheel Bind", "Hold to open radial emote selector wheel", Bind.ofKey(InputConstants.KEY_B, BindMode.HOLD)
    ));
    private final NumberSetting wheelRadius = addSetting(new NumberSetting(
            "Wheel Radius", "Outer radius of the emote radial wheel", 52.0, 112.0, 4.0, 82.0, "dp"
    ));
    private final ModeSetting cameraView = addSetting(new ModeSetting(
            "Camera",
            "Ракурс 3-го лица (Auto: спереди для еды/комбо, сзади для питбайка)",
            List.of("Auto", "Front", "Back"),
            "Auto"
    ));
    private final NumberSetting musicVolume = addSetting(new NumberSetting(
            "Music Volume",
            "Громкость музыки в эмоциях (Get Griddy / Всё сразу)",
            0.0, 100.0, 5.0, 75.0, "%"
    ));
    private final BooleanSetting particles = addSetting(new BooleanSetting(
            "Particles",
            "Пузырьки газявы, крошки кириков и дым из выхлопа питбайка",
            true
    ));
    private final NumberSetting speed = addSetting(new NumberSetting(
            "Speed",
            "Скорость анимации",
            0.5, 2.5, 0.1, 1.0, "x"
    ));

    private final List<EmoteParticle> particlePool = new ArrayList<>(96);

    private String activeEmote = null;
    private float animTimeSec = 0.0f;
    private float elapsedRealSec = 0.0f;
    private float pitbikeWheelAngle = 0.0f;
    private float pitbikeLeanRad = 0.0f;
    private float pitbikeVibY = 0.0f;
    private float lastYawDeg = 0.0f;
    private boolean hasLastYaw = false;
    private float spawnAccumFizz = 0.0f;
    private float spawnAccumCrumb = 0.0f;
    private float spawnAccumExhaust = 0.0f;
    private float spawnAccumGriddy = 0.0f;
    private float spawnAccumPee = 0.0f;
    private int popCounter = 0;

    private CameraType savedCameraType = null;
    private boolean cameraForced = false;
    private boolean autoActivatedByBind = false;

    private boolean wheelOpen = false;
    private float cursorX = 0.0f;
    private float cursorY = 0.0f;
    private int selectedSector = -1;
    private final SpringAnimation wheelAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final List<SpringAnimation> sectorHoverAnims = new ArrayList<>();

    public EmotesModule() {
        super("emotes", "Emotes",
                "Wheel-selected 3D emotes: FizzCola, Croutons, Pitbike, Get Griddy, Pee & Combo",
                Category.RENDER, Bind.NONE, false);
        for (int i = 0; i < ALL_EMOTES.size(); i++) {
            sectorHoverAnims.add(new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST));
        }
    }

    public static boolean allowsFirstPerson(String emoteName) {
        return EMOTE_PEE.equals(emoteName);
    }

    public boolean isWheelOpen() {
        return wheelOpen && !PanicManager.isPanicked();
    }

    public static boolean isWheelActive() {
        dev.workutadlc.module.ModuleManager mm = dev.workutadlc.module.ModuleManager.getInstance();
        EmotesModule mod = mm != null ? mm.getEmotes() : null;
        return mod != null && mod.isWheelOpen();
    }

    public boolean shouldRenderWheel() {
        if (PanicManager.isPanicked()) {
            return false;
        }
        return wheelOpen || wheelAnim.getValue() > 0.01f;
    }

    public void closeWheel() {
        wheelOpen = false;
        selectedSector = -1;
        wheelAnim.snapTo(0.0f);
    }

    public static boolean isPeeStreamActive(float timeSec) {
        return timeSec >= 0.45f;
    }

    public boolean isPeeStreamActiveNow() {
        return EMOTE_PEE.equals(getActiveEmote()) && isPeeStreamActive(animTimeSec);
    }

    public float getPeeProgress() {
        return Mth.clamp((animTimeSec - 0.45f) / 3.5f, 0.0f, 1.0f);
    }

    public float getAnimTimeSec() {
        return animTimeSec;
    }

    public ModeSetting getEmoteSetting() {
        return emote;
    }

    public String getActiveEmote() {
        return activeEmote != null ? activeEmote : emote.get();
    }

    public float getPitbikeWheelAngle() {
        return pitbikeWheelAngle;
    }

    public float getPitbikeLeanRad() {
        return pitbikeLeanRad;
    }

    public float getPitbikeVibrationY() {
        return pitbikeVibY;
    }

    public boolean isPitbikeBackfiring() {
        String cur = getActiveEmote();
        if (!EMOTE_PITBIKE.equals(cur) && !EMOTE_COMBO.equals(cur)) {
            return false;
        }
        return Math.sin(animTimeSec * 28.0f) > 0.72;
    }

    public float getColaBottleTiltRad() {
        String cur = getActiveEmote();
        if (EMOTE_COMBO.equals(cur)) {
            float c = (animTimeSec % 4.0f) / 4.0f;
            if (c < 0.45f) {
                float u = smoothstep(0.06f, 0.20f, c) * (1.0f - smoothstep(0.36f, 0.45f, c));
                return 0.72f * u;
            }
            return 0.0f;
        }
        float c = (animTimeSec % 3.4f) / 3.4f;
        float u = smoothstep(0.18f, 0.30f, c) * (1.0f - smoothstep(0.70f, 0.84f, c));
        return 0.82f * u;
    }

    public boolean isHoldingColaNow() {
        String cur = getActiveEmote();
        if (EMOTE_COLA.equals(cur)) {
            return true;
        }
        if (EMOTE_COMBO.equals(cur)) {
            float c = (animTimeSec % 4.0f) / 4.0f;
            return c < 0.48f;
        }
        return false;
    }

    public boolean isHoldingCroutonNow() {
        String cur = getActiveEmote();
        if (EMOTE_KIRIKI.equals(cur)) {
            float c = (animTimeSec % 2.2f) / 2.2f;
            return c >= 0.22f && c <= 0.74f;
        }
        if (EMOTE_COMBO.equals(cur)) {
            float c = (animTimeSec % 4.0f) / 4.0f;
            return c >= 0.56f && c <= 0.90f;
        }
        return false;
    }

    public static boolean hasEmoteExpired(float elapsedSec, double durationSec) {
        return durationSec > 0.01 && elapsedSec >= durationSec;
    }

    public static double durationForEmote(String emoteName) {
        if (EMOTE_GRIDDY.equals(emoteName)) {
            return GRIDDY_DURATION_SEC;
        }
        if (EMOTE_COMBO.equals(emoteName)) {
            return COMBO_DURATION_SEC;
        }
        return DEFAULT_EMOTE_DURATION_SEC;
    }

    public static float computeMusicFadeMultiplier(
            float elapsedSec, double totalDurationSec, float fadeInSec, float fadeOutSec
    ) {
        if (totalDurationSec <= 0.01) {
            return 1.0f;
        }
        float t = Math.max(0.0f, elapsedSec);
        float inMul = fadeInSec > 0.0f ? Mth.clamp(t / fadeInSec, 0.0f, 1.0f) : 1.0f;
        float rem = (float) Math.max(0.0, totalDurationSec - t);
        float outMul = fadeOutSec > 0.0f ? Mth.clamp(rem / fadeOutSec, 0.0f, 1.0f) : 1.0f;
        return Math.min(inMul, outMul);
    }

    public boolean hasMatchingChordBind(Bind.InputType type, int code, int activeModifiers) {
        Bind wb = wheelBind.get();
        return wb.hasModifiers() && wb.matchesExact(type, code, activeModifiers);
    }

    @Override
    protected void onEnable() {
        if (!autoActivatedByBind) {
            startEmote(Minecraft.getInstance(), emote.get());
        }
    }

    @Override
    protected void onDisable() {
        wheelOpen = false;
        selectedSector = -1;
        wheelAnim.snapTo(0.0f);
        stopActiveEmoteInternal(Minecraft.getInstance(), false);
        autoActivatedByBind = false;
    }

    @Override
    public void onInputEvent(Bind.InputType type, int code, int action, int modifiers) {
        if (PanicManager.isPanicked()) {
            wheelOpen = false;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Bind wb = wheelBind.get();
        if (!wb.isBound()) {
            return;
        }
        boolean chordConsumed = BindManager.getInstance().hasMatchingChord(type, code, modifiers);
        if (action == InputConstants.PRESS && wb.matchesPress(type, code, modifiers, chordConsumed)) {
            if (canChoose(mc) && !wheelOpen) {
                wheelOpen = true;
                cursorX = 0.0f;
                cursorY = 0.0f;
                selectedSector = -1;
                wheelAnim.setTarget(1.0f);
            }
        } else if (action == InputConstants.RELEASE && wheelOpen && wb.matchesRelease(type, code)) {
            finishWheel(mc, false);
        }
    }

    private static boolean canChoose(Minecraft mc) {
        return mc != null && mc.player != null && mc.player.isAlive() && mc.level != null
                && mc.isWindowActive() && (mc.gui == null || mc.gui.screen() == null);
    }

    public boolean cancelEmote() {
        if (!wheelOpen && activeEmote == null) return false;
        closeWheel();
        cursorX = cursorY = 0;
        if (isEnabled()) setEnabledQuiet(false);
        else if (activeEmote != null || cameraForced) stopActiveEmoteInternal(Minecraft.getInstance(), true);
        return true;
    }

    private void finishWheel(Minecraft mc, boolean cancel) {
        int chosen = selectedSector;
        if (cancel || !canChoose(mc) || chosen < 0 || chosen >= ALL_EMOTES.size()) {
            cancelEmote();
            return;
        }
        wheelOpen = false;
        selectedSector = -1;
        wheelAnim.setTarget(0);
        activateEmoteByUser(mc, ALL_EMOTES.get(chosen));
    }

    private void activateEmoteByUser(Minecraft mc, String chosenName) {
        if (!isEnabled()) {
            autoActivatedByBind = true;
            setEnabledQuiet(true);
        }
        emote.setValue(chosenName);
        startEmote(mc, chosenName);
    }

    public boolean handleWheelMouseButton(int button, int action) {
        if (!isWheelOpen()) {
            return false;
        }
        Bind wb = wheelBind.get();
        if (wb.isBound() && wb.type() == Bind.InputType.MOUSE && wb.code() == button) {
            return false;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT && button != InputConstants.MOUSE_BUTTON_RIGHT) {
            return false;
        }
        if (action != InputConstants.PRESS) {
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientSoundModule snd = ModuleManager.getInstance().getClientSound();
        finishWheel(mc, button == InputConstants.MOUSE_BUTTON_RIGHT);
        if (snd != null) snd.playUiClick();
        return true;
    }

    public void onMouseDelta(double dx, double dy) {
        if (!isWheelOpen()) {
            return;
        }
        float maxR = wheelRadius.getFloat() * 0.72f;
        cursorX += (float) (dx * 0.22);
        cursorY += (float) (dy * 0.22);
        float len = (float) Math.hypot(cursorX, cursorY);
        if (len > maxR) {
            cursorX = (cursorX / len) * maxR;
            cursorY = (cursorY / len) * maxR;
        }
        selectedSector = AutoSwapModule.selectSector(cursorX, cursorY, wheelRadius.getFloat() * HUB_FRACTION, ALL_EMOTES.size());
    }

    @Override
    public void onTick(Minecraft mc) {
        if (!canChoose(mc)) {
            cancelEmote();
        } else if (wheelOpen && !BindManager.getInstance().isBindHeld(mc, wheelBind.get())) {
            // Lost release event. Never replay a stale selection after a focus change.
            cancelEmote();
        }
    }

    public static float computeInitialMusicVolume(float baseVol, float fade) {
        if (!Float.isFinite(baseVol) || baseVol <= 0.001f) {
            return 0.0f;
        }
        float f = Float.isFinite(fade) ? Mth.clamp(fade, 0.0f, 1.0f) : 1.0f;
        return Math.max(0.04f, Math.min(1.0f, baseVol * f));
    }

    private void startEmote(Minecraft mc, String emoteName) {
        activeEmote = emoteName;
        animTimeSec = 0.0f;
        elapsedRealSec = 0.0f;
        pitbikeWheelAngle = 0.0f;
        pitbikeLeanRad = 0.0f;
        pitbikeVibY = 0.0f;
        hasLastYaw = false;
        spawnAccumFizz = 0.0f;
        spawnAccumCrumb = 0.0f;
        spawnAccumExhaust = 0.0f;
        spawnAccumGriddy = 0.0f;
        spawnAccumPee = 0.0f;
        particlePool.clear();

        if (mc != null) {
            applyThirdPersonCamera(mc, emoteName);
        }
        float baseVol = computeEffectiveVolume(mc);
        if (EMOTE_COMBO.equals(emoteName)) {
            float fade = computeMusicFadeMultiplier(0.0f, COMBO_DURATION_SEC, 0.35f, 0.80f);
            float vol = computeInitialMusicVolume(baseVol, fade);
            if (vol > 0.0f) {
                EmoteAudioPlayer.getInstance().playComboMusic(vol);
            } else {
                EmoteAudioPlayer.getInstance().stop();
            }
        } else if (EMOTE_GRIDDY.equals(emoteName)) {
            float fade = computeMusicFadeMultiplier(0.0f, GRIDDY_DURATION_SEC, 0.45f, 0.65f);
            float vol = computeInitialMusicVolume(baseVol, fade);
            if (vol > 0.0f) {
                EmoteAudioPlayer.getInstance().playGriddyMusic(vol);
            } else {
                EmoteAudioPlayer.getInstance().stop();
            }
        } else {
            EmoteAudioPlayer.getInstance().stop();
        }
    }

    private void stopActiveEmoteInternal(Minecraft mc, boolean keepModuleEnabled) {
        activeEmote = null;
        elapsedRealSec = 0.0f;
        pitbikeLeanRad = 0.0f;
        pitbikeVibY = 0.0f;
        hasLastYaw = false;
        particlePool.clear();
        EmoteAudioPlayer.getInstance().stop();
        restoreCamera(mc);
        if (!keepModuleEnabled && isEnabled()) {
            autoActivatedByBind = false;
            setEnabledQuiet(false);
        }
    }

    private void applyThirdPersonCamera(Minecraft mc, String emoteName) {
        if (mc == null || mc.options == null) {
            return;
        }
        if (allowsFirstPerson(emoteName)) {
            if (cameraForced) {
                restoreCamera(mc);
            }
            return;
        }
        if (!cameraForced) {
            savedCameraType = mc.options.getCameraType();
            cameraForced = true;
        }
        String camMode = cameraView.get();
        CameraType desired;
        if ("Front".equals(camMode)) {
            desired = CameraType.THIRD_PERSON_FRONT;
        } else if ("Back".equals(camMode)) {
            desired = CameraType.THIRD_PERSON_BACK;
        } else {
            desired = EMOTE_PITBIKE.equals(emoteName)
                    ? CameraType.THIRD_PERSON_BACK
                    : CameraType.THIRD_PERSON_FRONT;
        }
        mc.options.setCameraType(desired);
    }

    private void restoreCamera(Minecraft mc) {
        if (cameraForced && savedCameraType != null && mc != null && mc.options != null) {
            mc.options.setCameraType(savedCameraType);
        }
        cameraForced = false;
        savedCameraType = null;
    }

    private float computeEffectiveVolume(Minecraft mc) {
        return Mth.clamp((float) (musicVolume.get() / 100.0), 0.0f, 1.0f);
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * Mth.clamp(t, 0.0f, 1.0f);
    }

    /**
     * Pure deterministic limb & seat pose calculation for all 4 emotes (unit-testable).
     */
    public static LimbPose computeLimbPose(String emoteName, float timeSec, float moveSpeed, float turnDelta) {
        float t = Math.max(0.0f, timeSec);
        if (EMOTE_COMBO.equals(emoteName)) {
            float vibFreq = 46.0f + Math.min(28.0f, moveSpeed * 90.0f);
            float vib = (float) Math.sin(t * vibFreq);
            float vibAmp = 0.014f + Math.min(0.022f, moveSpeed * 0.06f);
            float steer = Mth.clamp(turnDelta * 0.035f, -0.28f, 0.28f);
            float bodyLean = 0.14f + vib * vibAmp;

            float leftArmX = -1.06f + (float) Math.sin(t * 3.0f) * 0.03f;
            float leftArmY = 0.46f;
            float leftArmZ = -0.14f;

            // 4.0s combo loop: 0.0..0.48 drink Coca-Cola; 0.48..1.0 reach into Kirieshki pack & crunch crouton
            float c = (t % 4.0f) / 4.0f;
            float rArmX;
            float rArmY;
            float rArmZ;
            float headX;
            if (c < 0.48f) {
                float u = c / 0.48f;
                if (u < 0.22f) {
                    float e = smoothstep(0.0f, 0.22f, u);
                    rArmX = lerp(-0.68f, -1.96f, e);
                    rArmY = lerp(-0.14f, -0.36f, e);
                    rArmZ = lerp(0.06f, 0.18f, e);
                    headX = lerp(0.0f, -0.44f, e);
                } else if (u < 0.78f) {
                    float g = (u - 0.22f) / 0.56f;
                    float gulp = (float) Math.sin(g * Math.PI * 5.0f);
                    rArmX = -1.98f - Math.max(0.0f, gulp) * 0.10f;
                    rArmY = -0.36f;
                    rArmZ = 0.18f;
                    headX = -0.46f + gulp * 0.07f;
                } else {
                    float e = smoothstep(0.78f, 1.0f, u);
                    rArmX = lerp(-1.98f, -0.85f, e);
                    rArmY = lerp(-0.36f, -0.42f, e);
                    rArmZ = lerp(0.18f, 0.10f, e);
                    headX = lerp(-0.44f, 0.08f, e);
                }
            } else {
                float u = (c - 0.48f) / 0.52f;
                if (u < 0.28f) {
                    float e = smoothstep(0.0f, 0.28f, u);
                    rArmX = -0.96f + (float) Math.sin(e * Math.PI * 2.0f) * 0.08f;
                    rArmY = -0.48f;
                    rArmZ = 0.12f;
                    headX = lerp(0.06f, 0.16f, e);
                } else if (u < 0.54f) {
                    float e = smoothstep(0.28f, 0.54f, u);
                    rArmX = lerp(-0.96f, -1.86f, e);
                    rArmY = lerp(-0.48f, -0.34f, e);
                    rArmZ = lerp(0.12f, 0.22f, e);
                    headX = lerp(0.16f, -0.18f, e);
                } else if (u < 0.86f) {
                    float m = (u - 0.54f) / 0.32f;
                    float munch = (float) Math.sin(m * Math.PI * 5.0f);
                    rArmX = lerp(-1.86f, -1.25f, smoothstep(0.0f, 1.0f, m));
                    rArmY = lerp(-0.34f, -0.42f, smoothstep(0.0f, 1.0f, m));
                    rArmZ = lerp(0.22f, 0.10f, smoothstep(0.0f, 1.0f, m));
                    headX = -0.04f + munch * 0.11f;
                } else {
                    float e = smoothstep(0.86f, 1.0f, u);
                    rArmX = lerp(-1.25f, -0.68f, e);
                    rArmY = lerp(-0.42f, -0.14f, e);
                    rArmZ = lerp(0.10f, 0.06f, e);
                    headX = lerp(0.04f, 0.0f, e);
                }
            }

            return new LimbPose(
                    headX + vib * 0.012f, -steer * 0.35f,
                    bodyLean,
                    rArmX, rArmY, rArmZ,
                    leftArmX, leftArmY, leftArmZ,
                    -1.18f + vib * 0.02f, 0.34f, 0.14f,
                    -1.18f - vib * 0.02f, -0.34f, -0.14f,
                    0.18f + vib * 0.015f,
                    true
            );
        }

        if (EMOTE_KIRIKI.equals(emoteName)) {
            float cycle = (t % 2.2f) / 2.2f;
            float leftArmX = -1.04f + (float) Math.sin(t * 2.8f) * 0.03f;
            float leftArmY = 0.44f;
            float leftArmZ = -0.14f;

            float reachX = -0.96f;
            float reachY = -0.48f;
            float reachZ = 0.12f;

            float mouthX = -1.86f;
            float mouthY = -0.34f;
            float mouthZ = 0.22f;

            float rArmX;
            float rArmY;
            float rArmZ;
            float headX;
            if (cycle < 0.28f) {
                float u = smoothstep(0.0f, 0.28f, cycle);
                float dig = (float) Math.sin(u * Math.PI * 2.0f) * 0.07f;
                rArmX = reachX + dig;
                rArmY = reachY;
                rArmZ = reachZ;
                headX = lerp(0.04f, 0.16f, u);
            } else if (cycle < 0.52f) {
                float u = smoothstep(0.28f, 0.52f, cycle);
                rArmX = lerp(reachX, mouthX, u);
                rArmY = lerp(reachY, mouthY, u);
                rArmZ = lerp(reachZ, mouthZ, u);
                headX = lerp(0.16f, -0.18f, u);
            } else if (cycle < 0.85f) {
                float u = smoothstep(0.52f, 0.85f, cycle);
                float munch = (float) Math.sin(u * Math.PI * 5.0f);
                float ret = smoothstep(0.58f, 0.85f, cycle);
                rArmX = lerp(mouthX, -1.35f, ret);
                rArmY = lerp(mouthY, reachY, ret);
                rArmZ = lerp(mouthZ, reachZ, ret);
                headX = -0.06f + munch * 0.10f;
            } else {
                float u = smoothstep(0.85f, 1.0f, cycle);
                rArmX = lerp(-1.35f, reachX, u);
                rArmY = reachY;
                rArmZ = reachZ;
                headX = lerp(-0.04f, 0.04f, u);
            }
            return new LimbPose(
                    headX, 0.06f, 0.05f,
                    rArmX, rArmY, rArmZ,
                    leftArmX, leftArmY, leftArmZ,
                    0.0f, 0.0f, 0.0f,
                    0.0f, 0.0f, 0.0f,
                    0.0f,
                    false
            );
        }

        if (EMOTE_PITBIKE.equals(emoteName)) {
            float vibFreq = 44.0f + Math.min(28.0f, moveSpeed * 90.0f);
            float vib = (float) Math.sin(t * vibFreq);
            float vibAmp = 0.014f + Math.min(0.022f, moveSpeed * 0.06f);
            float throttleTwist = 0.08f + Math.min(0.22f, moveSpeed * 0.55f) + vib * 0.04f;
            float steer = Mth.clamp(turnDelta * 0.035f, -0.32f, 0.32f);
            float bodyLean = 0.22f + vib * vibAmp;

            return new LimbPose(
                    -0.12f + vib * 0.012f, -steer * 0.45f,
                    bodyLean,
                    -1.08f - throttleTwist, -0.14f + steer * 0.3f, 0.08f,
                    -1.06f, 0.14f + steer * 0.3f, -0.08f,
                    -1.18f + vib * 0.02f, 0.34f, 0.14f,
                    -1.18f - vib * 0.02f, -0.34f, -0.14f,
                    0.18f + vib * 0.015f,
                    true
            );
        }

        if (EMOTE_GRIDDY.equals(emoteName)) {
            float cycleSec = 5.675f;
            float localT = t % cycleSec;
            float beatLen = cycleSec / 8.0f; // 0.709375s per beat (matches 11.35s video audio)
            float beatPhase = localT / beatLen;
            float stepWave = (float) Math.sin(beatPhase * Math.PI);
            float bounce = (float) Math.pow(Math.abs(Math.sin(beatPhase * Math.PI)), 1.35);

            float rightLegX = stepWave * 0.42f - 0.08f;
            float rightLegY = 0.05f;
            float rightLegZ = 0.06f + Math.max(0.0f, stepWave) * 0.08f;
            float leftLegX = -stepWave * 0.42f - 0.08f;
            float leftLegY = -0.05f;
            float leftLegZ = -0.06f - Math.max(0.0f, -stepWave) * 0.08f;
            float seatOffsetY = bounce * 0.065f;

            // Symmetrical Griddy base groove: Wings Out-Back <-> Scoop In-Front
            float wing = 0.5f + 0.5f * (float) Math.cos(beatPhase * Math.PI * 2.0f);
            float baseRX = lerp(-0.74f, 0.38f, wing);
            float baseRY = lerp(-0.32f, 0.16f, wing);
            float baseRZ = lerp(-0.06f, 0.86f, wing);
            float baseLX = lerp(-0.74f, 0.38f, wing);
            float baseLY = lerp(0.32f, -0.16f, wing);
            float baseLZ = lerp(0.06f, -0.86f, wing);
            float baseBodyX = lerp(0.22f, 0.05f, wing);
            float baseBodyY = stepWave * 0.14f;
            float baseBodyZ = stepWave * 0.05f;
            float baseHeadX = lerp(0.15f, -0.03f, wing);
            float baseHeadY = stepWave * 0.16f;

            // Beat 0.0..0.80: opening wide left-wing accent + right hand near chest
            float accentW = smoothstep(0.0f, 0.12f, beatPhase) * (1.0f - smoothstep(0.45f, 0.80f, beatPhase));
            // Beat 3.15..4.25: "Stay low" forward lean + shoulder wind-up
            float lowW = smoothstep(3.15f, 3.45f, beatPhase) * (1.0f - smoothstep(3.95f, 4.25f, beatPhase));
            // Beat 4.20..5.80: iconic "B-goggles" hands framing the eyes
            float gogW = smoothstep(4.20f, 4.55f, beatPhase) * (1.0f - smoothstep(5.40f, 5.80f, beatPhase));

            float rArmX = baseRX;
            float rArmY = baseRY;
            float rArmZ = baseRZ;
            float lArmX = baseLX;
            float lArmY = baseLY;
            float lArmZ = baseLZ;
            float bodyX = baseBodyX;
            float bodyY = baseBodyY;
            float bodyZ = baseBodyZ;
            float headX = baseHeadX;
            float headY = baseHeadY;

            if (accentW > 0.0f) {
                rArmX = lerp(rArmX, -0.82f, accentW);
                rArmY = lerp(rArmY, -0.42f, accentW);
                rArmZ = lerp(rArmZ, 0.20f, accentW);
                lArmX = lerp(lArmX, 0.18f, accentW);
                lArmY = lerp(lArmY, -0.12f, accentW);
                lArmZ = lerp(lArmZ, -1.26f, accentW);
                bodyY = lerp(bodyY, -0.22f, accentW);
                bodyZ = lerp(bodyZ, -0.08f, accentW);
            }
            if (lowW > 0.0f) {
                rArmX = lerp(rArmX, -0.92f, lowW);
                rArmY = lerp(rArmY, -0.14f, lowW);
                rArmZ = lerp(rArmZ, 0.36f, lowW);
                lArmX = lerp(lArmX, 0.44f, lowW);
                lArmY = lerp(lArmY, -0.10f, lowW);
                lArmZ = lerp(lArmZ, -0.48f, lowW);
                bodyX = lerp(bodyX, 0.36f, lowW);
                bodyY = lerp(bodyY, 0.16f, lowW);
                headX = lerp(headX, -0.14f, lowW);
            }
            if (gogW > 0.0f) {
                rArmX = lerp(rArmX, -2.30f - bounce * 0.08f, gogW);
                rArmY = lerp(rArmY, -0.36f, gogW);
                rArmZ = lerp(rArmZ, 0.42f, gogW);
                lArmX = lerp(lArmX, -2.30f - bounce * 0.08f, gogW);
                lArmY = lerp(lArmY, 0.36f, gogW);
                lArmZ = lerp(lArmZ, -0.42f, gogW);
                bodyX = lerp(bodyX, -0.05f, gogW);
                bodyZ = lerp(bodyZ, stepWave * 0.06f, gogW);
                headX = lerp(headX, -0.10f, gogW);
                headY = lerp(headY, stepWave * 0.22f, gogW);
            }

            return new LimbPose(
                    headX, headY,
                    bodyX, bodyY, bodyZ,
                    rArmX, rArmY, rArmZ,
                    lArmX, lArmY, lArmZ,
                    rightLegX, rightLegY, rightLegZ,
                    leftLegX, leftLegY, leftLegZ,
                    seatOffsetY,
                    true
            );
        }

        if (EMOTE_PEE.equals(emoteName)) {
            float e = smoothstep(0.0f, 0.45f, t);
            float sway = (float) Math.sin(t * 2.4f) * e;
            float shiverPhase = t > 2.5f ? (t % 3.4f) : 0.0f;
            float shiver = (shiverPhase > 2.8f) ? (float) Math.sin(t * 42.0f) * 0.06f * e : 0.0f;

            float headX = lerp(0.0f, 0.30f, e) + (float) Math.sin(t * 2.0f) * 0.04f * e;
            float headY = (float) Math.sin(t * 1.4f) * 0.14f * e + shiver * 1.4f;
            float bodyX = lerp(0.0f, -0.11f, e) + (float) Math.sin(t * 2.8f) * 0.02f * e;

            float rArmX = lerp(0.0f, -0.58f, e) + shiver;
            float rArmY = lerp(0.0f, -0.34f, e) + sway * 0.04f;
            float rArmZ = lerp(0.0f, -0.10f, e);

            float lArmX = lerp(0.0f, -0.58f, e) - shiver;
            float lArmY = lerp(0.0f, 0.34f, e) + sway * 0.04f;
            float lArmZ = lerp(0.0f, 0.10f, e);

            float rLegX = lerp(0.0f, 0.06f, e);
            float rLegY = lerp(0.0f, 0.12f, e);
            float rLegZ = lerp(0.0f, 0.22f, e);

            float lLegX = lerp(0.0f, 0.06f, e);
            float lLegY = lerp(0.0f, -0.12f, e);
            float lLegZ = lerp(0.0f, -0.22f, e);

            return new LimbPose(
                    headX, headY,
                    bodyX,
                    rArmX, rArmY, rArmZ,
                    lArmX, lArmY, lArmZ,
                    rLegX, rLegY, rLegZ,
                    lLegX, lLegY, lLegZ,
                    0.0f,
                    true
            );
        }

        // Default: Газява (3.4s bottle drinking cycle)
        float cycle = (t % 3.4f) / 3.4f;
        float readyX = -0.62f;
        float readyY = -0.15f;
        float readyZ = 0.06f;

        float drinkX = -1.96f;
        float drinkY = -0.36f;
        float drinkZ = 0.18f;

        float rArmX;
        float rArmY;
        float rArmZ;
        float headX;
        if (cycle < 0.22f) {
            float u = smoothstep(0.0f, 0.22f, cycle);
            rArmX = lerp(readyX, drinkX, u);
            rArmY = lerp(readyY, drinkY, u);
            rArmZ = lerp(readyZ, drinkZ, u);
            headX = lerp(0.0f, -0.44f, u);
        } else if (cycle < 0.72f) {
            float u = smoothstep(0.22f, 0.72f, cycle);
            float gulp = (float) Math.sin(u * Math.PI * 6.0f);
            rArmX = drinkX - 0.14f * u - Math.max(0.0f, gulp) * 0.09f;
            rArmY = drinkY;
            rArmZ = drinkZ;
            headX = -0.44f - 0.10f * u + gulp * 0.07f;
        } else if (cycle < 0.88f) {
            float u = smoothstep(0.72f, 0.88f, cycle);
            rArmX = lerp(drinkX - 0.14f, readyX, u);
            rArmY = lerp(drinkY, readyY, u);
            rArmZ = lerp(drinkZ, readyZ, u);
            headX = lerp(-0.54f, 0.08f, u);
        } else {
            float u = smoothstep(0.88f, 1.0f, cycle);
            rArmX = readyX + (float) Math.sin(u * Math.PI) * 0.04f;
            rArmY = readyY;
            rArmZ = readyZ;
            headX = lerp(0.08f, 0.0f, u);
        }
        return new LimbPose(
                headX, 0.04f, 0.02f,
                rArmX, rArmY, rArmZ,
                -0.08f, 0.0f, -0.06f,
                0.0f, 0.0f, 0.0f,
                0.0f, 0.0f, 0.0f,
                0.0f,
                false
        );
    }

    public boolean isRenderableForLocalPlayer(AvatarRenderState state) {
        if (!isEnabled() || activeEmote == null || VisualStealth.isWorldVisualSuppressed() || state == null) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gameRenderer == null || mc.gameRenderer.mainCamera() == null) {
            return false;
        }
        return mc.gameRenderer.mainCamera().isDetached() && state.id == mc.player.getId();
    }

    public void applyPlayerModelPose(PlayerModel model, AvatarRenderState state) {
        if (model == null || !isRenderableForLocalPlayer(state)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        float horizSpeed = (float) Math.hypot(player.getX() - player.xo, player.getZ() - player.zo);
        LimbPose pose = computeLimbPose(activeEmote, animTimeSec, horizSpeed, 0.0f);

        model.head.xRot = pose.headX();
        model.head.yRot += pose.headY();
        model.body.xRot = pose.bodyX();
        model.body.yRot = pose.bodyY();
        model.body.zRot = pose.bodyZ();

        model.rightArm.xRot = pose.rightArmX();
        model.rightArm.yRot = pose.rightArmY();
        model.rightArm.zRot = pose.rightArmZ();

        model.leftArm.xRot = pose.leftArmX();
        model.leftArm.yRot = pose.leftArmY();
        model.leftArm.zRot = pose.leftArmZ();

        if (pose.overrideLegs()) {
            model.rightLeg.xRot = pose.rightLegX();
            model.rightLeg.yRot = pose.rightLegY();
            model.rightLeg.zRot = pose.rightLegZ();
            model.leftLeg.xRot = pose.leftLegX();
            model.leftLeg.yRot = pose.leftLegY();
            model.leftLeg.zRot = pose.leftLegZ();
        }
    }

    public double getSeatRenderOffsetY(AvatarRenderState state) {
        if (!isRenderableForLocalPlayer(state)) {
            return 0.0;
        }
        String cur = activeEmote;
        if (!EMOTE_PITBIKE.equals(cur) && !EMOTE_COMBO.equals(cur) && !EMOTE_GRIDDY.equals(cur)) {
            return 0.0;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        float horizSpeed = (float) Math.hypot(player.getX() - player.xo, player.getZ() - player.zo);
        return computeLimbPose(cur, animTimeSec, horizSpeed, 0.0f).seatOffsetY();
    }

    @Override
    public void onFrameUpdate(Minecraft mc, float dt) {
        if (!isEnabled() || activeEmote == null) {
            return;
        }
        if (mc == null || mc.player == null || mc.level == null || !mc.player.isAlive()) {
            cancelEmote();
            return;
        }
        float clampedDt = Math.min(0.05f, Math.max(0.0005f, dt));
        elapsedRealSec += clampedDt;
        if (hasEmoteExpired(elapsedRealSec, durationForEmote(activeEmote))) {
            stopActiveEmoteInternal(mc, !autoActivatedByBind);
            return;
        }

        animTimeSec += clampedDt * speed.getFloat();

        LocalPlayer player = mc.player;
        float bodyYaw = player.yBodyRot;
        float turnDelta = hasLastYaw ? Mth.wrapDegrees(bodyYaw - lastYawDeg) : 0.0f;
        lastYawDeg = bodyYaw;
        hasLastYaw = true;

        float horizVel = (float) Math.hypot(player.getX() - player.xo, player.getZ() - player.zo);
        String cur = activeEmote;
        boolean hasPitbike = EMOTE_PITBIKE.equals(cur) || EMOTE_COMBO.equals(cur);
        if (hasPitbike) {
            pitbikeWheelAngle += (horizVel * 2.9f) + clampedDt * 1.8f;
            float targetLean = Mth.clamp(turnDelta * 0.06f, -0.26f, 0.26f);
            pitbikeLeanRad += (targetLean - pitbikeLeanRad) * Math.min(1.0f, clampedDt * 10.0f);
            float vib = computeLimbPose(cur, animTimeSec, horizVel, turnDelta).seatOffsetY() - 0.18f;
            pitbikeVibY = -vib;
        } else {
            pitbikeLeanRad = 0.0f;
            pitbikeVibY = 0.0f;
        }

        if (EMOTE_COMBO.equals(cur)) {
            float baseVol = computeEffectiveVolume(mc);
            float fade = computeMusicFadeMultiplier(elapsedRealSec, COMBO_DURATION_SEC, 0.35f, 0.80f);
            EmoteAudioPlayer.getInstance().setVolume(baseVol > 0.001f ? Math.max(0.01f, baseVol * fade) : 0.0f);
        } else if (EMOTE_GRIDDY.equals(cur)) {
            float baseVol = computeEffectiveVolume(mc);
            float fade = computeMusicFadeMultiplier(elapsedRealSec, GRIDDY_DURATION_SEC, 0.45f, 0.65f);
            EmoteAudioPlayer.getInstance().setVolume(baseVol > 0.001f ? Math.max(0.01f, baseVol * fade) : 0.0f);
        }

        updateParticles(mc, player, cur, horizVel, clampedDt);
    }

    private void updateParticles(Minecraft mc, LocalPlayer player, String curEmote, float horizVel, float dt) {
        Iterator<EmoteParticle> it = particlePool.iterator();
        while (it.hasNext()) {
            EmoteParticle p = it.next();
            p.age += dt;
            if (p.age >= p.maxAge) {
                it.remove();
                continue;
            }
            p.x += p.vx * dt;
            p.y += p.vy * dt;
            p.z += p.vz * dt;
            if (p.kind == ParticleKind.CRUMB || p.kind == ParticleKind.PEE_DROP) {
                p.vy -= 5.8 * dt;
            } else if (p.kind == ParticleKind.GRIDDY_NOTE) {
                p.vy += 0.45 * dt;
            } else if (p.kind == ParticleKind.FIZZ) {
                p.vy += 0.9 * dt;
            } else if (p.kind == ParticleKind.EXHAUST) {
                p.vx *= Math.exp(-2.8 * dt);
                p.vz *= Math.exp(-2.8 * dt);
                p.vy += 0.55 * dt;
                p.size += 2.2f * dt;
            }
        }

        if (!particles.get() || VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        Camera cam = mc.gameRenderer != null ? mc.gameRenderer.mainCamera() : null;
        if (cam == null || (!cam.isDetached() && !allowsFirstPerson(curEmote))) {
            return;
        }
        int cap = HardwareProfile.getInstance().scaleSegments(64, 24);
        if (particlePool.size() >= cap) {
            return;
        }

        boolean isCombo = EMOTE_COMBO.equals(curEmote);
        boolean doCola = EMOTE_COLA.equals(curEmote) || (isCombo && ((animTimeSec % 4.0f) / 4.0f) < 0.45f);
        boolean doKiriki = EMOTE_KIRIKI.equals(curEmote) || (isCombo && ((animTimeSec % 4.0f) / 4.0f) >= 0.65f);
        boolean doPitbike = EMOTE_PITBIKE.equals(curEmote) || isCombo;

        float yawForDir = (EMOTE_PEE.equals(curEmote) && !cam.isDetached()) ? player.getYRot() : player.yBodyRot;
        double rad = Math.toRadians(yawForDir);
        double fwdX = -Math.sin(rad);
        double fwdZ = Math.cos(rad);
        double rightX = -Math.cos(rad);
        double rightZ = -Math.sin(rad);
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        if (doCola) {
            float cycle = isCombo ? ((animTimeSec % 4.0f) / 4.0f) / 0.48f : (animTimeSec % 3.4f) / 3.4f;
            if (cycle >= 0.22f && cycle <= 0.78f) {
                spawnAccumFizz += dt * 16.0f;
                while (spawnAccumFizz >= 1.0f && particlePool.size() < cap) {
                    spawnAccumFizz -= 1.0f;
                    EmoteParticle p = new EmoteParticle();
                    p.kind = ParticleKind.FIZZ;
                    p.x = player.getX() + fwdX * 0.28 + rightX * rng.nextDouble(-0.07, 0.07);
                    p.y = player.getY() + 1.48 + rng.nextDouble(-0.04, 0.06);
                    p.z = player.getZ() + fwdZ * 0.28 + rightZ * rng.nextDouble(-0.07, 0.07);
                    p.vx = fwdX * rng.nextDouble(0.15, 0.45) + rng.nextDouble(-0.18, 0.18);
                    p.vy = rng.nextDouble(0.25, 0.65);
                    p.vz = fwdZ * rng.nextDouble(0.15, 0.45) + rng.nextDouble(-0.18, 0.18);
                    p.maxAge = (float) rng.nextDouble(0.35, 0.70);
                    p.size = (float) rng.nextDouble(1.8, 3.2);
                    p.color = rng.nextBoolean() ? 0xFFFDF2E9 : 0xFFFFB74D;
                    particlePool.add(p);
                }
            }
        }
        if (doKiriki) {
            float cycle = isCombo ? 0.65f : (animTimeSec % 2.2f) / 2.2f;
            if (cycle >= 0.50f && cycle <= 0.84f) {
                spawnAccumCrumb += dt * 20.0f;
                while (spawnAccumCrumb >= 1.0f && particlePool.size() < cap) {
                    spawnAccumCrumb -= 1.0f;
                    EmoteParticle p = new EmoteParticle();
                    p.kind = ParticleKind.CRUMB;
                    p.x = player.getX() + fwdX * 0.30 + rightX * rng.nextDouble(-0.08, 0.08);
                    p.y = player.getY() + 1.44;
                    p.z = player.getZ() + fwdZ * 0.30 + rightZ * rng.nextDouble(-0.08, 0.08);
                    p.vx = fwdX * rng.nextDouble(0.35, 0.90) + rng.nextDouble(-0.35, 0.35);
                    p.vy = rng.nextDouble(0.45, 1.05);
                    p.vz = fwdZ * rng.nextDouble(0.35, 0.90) + rng.nextDouble(-0.35, 0.35);
                    p.maxAge = (float) rng.nextDouble(0.35, 0.60);
                    p.size = (float) rng.nextDouble(1.8, 3.0);
                    p.color = rng.nextBoolean() ? 0xFFF59E0B : 0xFFD97706;
                    particlePool.add(p);
                }
            }
        }
        if (doPitbike) {
            float rate = 12.0f + Math.min(24.0f, horizVel * 75.0f);
            spawnAccumExhaust += dt * rate;
            double pipeX = player.getX() - fwdX * 0.72 + rightX * 0.17;
            double pipeY = player.getY() + 0.54;
            double pipeZ = player.getZ() - fwdZ * 0.72 + rightZ * 0.17;
            while (spawnAccumExhaust >= 1.0f && particlePool.size() < cap) {
                spawnAccumExhaust -= 1.0f;
                EmoteParticle puff = new EmoteParticle();
                puff.kind = ParticleKind.EXHAUST;
                puff.x = pipeX + rng.nextDouble(-0.04, 0.04);
                puff.y = pipeY + rng.nextDouble(-0.03, 0.04);
                puff.z = pipeZ + rng.nextDouble(-0.04, 0.04);
                double shoot = 1.4 + Math.min(2.2, horizVel * 6.0);
                puff.vx = -fwdX * shoot + rng.nextDouble(-0.32, 0.32);
                puff.vy = rng.nextDouble(0.18, 0.55);
                puff.vz = -fwdZ * shoot + rng.nextDouble(-0.32, 0.32);
                puff.maxAge = (float) rng.nextDouble(0.45, 0.85);
                puff.size = (float) rng.nextDouble(4.5, 7.2);
                puff.color = rng.nextDouble() < 0.25 ? 0xFFB0BEC5 : 0xFF6B7280;
                particlePool.add(puff);

                popCounter++;
                if (popCounter % 6 == 0 && particlePool.size() < cap) {
                    EmoteParticle pop = new EmoteParticle();
                    pop.kind = ParticleKind.POP_TEXT;
                    pop.x = pipeX;
                    pop.y = pipeY + 0.08;
                    pop.z = pipeZ;
                    pop.vx = -fwdX * 0.9;
                    pop.vy = 0.65;
                    pop.vz = -fwdZ * 0.9;
                    pop.maxAge = 0.50f;
                    pop.size = 7.4f;
                    pop.color = (popCounter % 12 == 0) ? 0xFFFDE047 : 0xFFFF7043;
                    pop.text = (popCounter % 12 == 0) ? "ПУФ!" : "ПРР!";
                    particlePool.add(pop);
                } else if (rng.nextDouble() < 0.22 && particlePool.size() < cap) {
                    EmoteParticle spark = new EmoteParticle();
                    spark.kind = ParticleKind.SPARK;
                    spark.x = pipeX;
                    spark.y = pipeY;
                    spark.z = pipeZ;
                    spark.vx = -fwdX * 2.2 + rng.nextDouble(-0.5, 0.5);
                    spark.vy = rng.nextDouble(-0.2, 0.6);
                    spark.vz = -fwdZ * 2.2 + rng.nextDouble(-0.5, 0.5);
                    spark.maxAge = 0.22f;
                    spark.size = 2.0f;
                    spark.color = 0xFFFF6D00;
                    particlePool.add(spark);
                }
            }
        }
        if (EMOTE_GRIDDY.equals(curEmote)) {
            spawnAccumGriddy += dt * 11.0f;
            while (spawnAccumGriddy >= 1.0f && particlePool.size() < cap) {
                spawnAccumGriddy -= 1.0f;
                popCounter++;
                boolean noteText = (popCounter % 4 == 0);
                EmoteParticle g = new EmoteParticle();
                g.kind = noteText ? ParticleKind.POP_TEXT : ParticleKind.GRIDDY_NOTE;
                double side = rng.nextDouble(-0.55, 0.55);
                g.x = player.getX() + rightX * side + fwdX * rng.nextDouble(-0.25, 0.35);
                g.y = player.getY() + rng.nextDouble(0.25, 1.75);
                g.z = player.getZ() + rightZ * side + fwdZ * rng.nextDouble(-0.25, 0.35);
                g.vx = rng.nextDouble(-0.28, 0.28);
                g.vy = rng.nextDouble(0.45, 0.95);
                g.vz = rng.nextDouble(-0.28, 0.28);
                g.maxAge = noteText ? 0.65f : 0.45f;
                g.size = noteText ? 7.6f : (float) rng.nextDouble(2.2, 3.6);
                g.color = (popCounter % 2 == 0) ? 0xFF22D3EE : 0xFFA855F7;
                g.text = noteText ? "♪" : null;
                particlePool.add(g);
            }
        }
        if (EMOTE_PEE.equals(curEmote) && isPeeStreamActive(animTimeSec)) {
            spawnAccumPee += dt * 24.0f;
            double swayX = Math.sin(animTimeSec * 2.4) * 0.04;
            double splashX = player.getX() + fwdX * 1.10 + rightX * swayX;
            double splashY = player.getY() + 0.04;
            double splashZ = player.getZ() + fwdZ * 1.10 + rightZ * swayX;
            while (spawnAccumPee >= 1.0f && particlePool.size() < cap) {
                spawnAccumPee -= 1.0f;
                EmoteParticle drop = new EmoteParticle();
                drop.kind = ParticleKind.PEE_DROP;
                drop.x = splashX + rng.nextDouble(-0.07, 0.07);
                drop.y = splashY;
                drop.z = splashZ + rng.nextDouble(-0.07, 0.07);
                drop.vx = fwdX * rng.nextDouble(0.15, 0.55) + rng.nextDouble(-0.42, 0.42);
                drop.vy = rng.nextDouble(0.45, 1.05);
                drop.vz = fwdZ * rng.nextDouble(0.15, 0.55) + rng.nextDouble(-0.42, 0.42);
                drop.maxAge = (float) rng.nextDouble(0.24, 0.42);
                drop.size = (float) rng.nextDouble(1.8, 3.0);
                drop.color = rng.nextBoolean() ? 0xFFFACC15 : 0xFFEAB308;
                particlePool.add(drop);
            }
        }
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!VisualStealth.isHudSuppressed()) {
            renderEmoteWheel(ctx, dt);
        }
        if (!isEnabled() || activeEmote == null || VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gameRenderer == null || mc.gui.screen() != null) {
            return;
        }
        Camera camera = mc.gameRenderer.mainCamera();
        if (camera == null || (!camera.isDetached() && !allowsFirstPerson(activeEmote))) {
            return;
        }
        float alpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        boolean drawFpStream = EMOTE_PEE.equals(activeEmote) && !camera.isDetached() && isPeeStreamActiveNow();
        if (alpha <= 0.02f || (!drawFpStream && particlePool.isEmpty())) {
            return;
        }

        if (drawFpStream) {
            renderFirstPersonPeeStream(ctx, mc.player, alpha);
        }

        if (particlePool.isEmpty()) {
            return;
        }

        Vec3 camPos = ctx.getCameraPos();
        Matrix4f viewProj = ctx.getViewProjMatrix();
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();

        ctx.beginMeshBatch();
        for (EmoteParticle p : particlePool) {
            if (p.kind == ParticleKind.POP_TEXT) {
                continue;
            }
            WorldProjection.Projected proj = WorldProjection.project(p.x, p.y, p.z, camPos, viewProj, lw, lh);
            if (!WorldProjection.isOnScreen(proj, lw, lh, 40f)) {
                continue;
            }
            float life = 1.0f - (p.age / Math.max(0.01f, p.maxAge));
            float fade = life * life * alpha;
            if (fade <= 0.02f) {
                continue;
            }
            float r = (float) Math.max(1.2, (p.size * 5.0) / Math.max(1.0, proj.distance()));
            int col = ColorUtil.scaleAlpha(p.color, fade * (p.kind == ParticleKind.EXHAUST ? 0.65f : 0.92f));
            ctx.fillQuad(
                    proj.x() - r, proj.y() - r, col,
                    proj.x() + r, proj.y() - r, col,
                    proj.x() + r, proj.y() + r, col,
                    proj.x() - r, proj.y() + r, col
            );
        }
        ctx.endMeshBatch();

        for (EmoteParticle p : particlePool) {
            if (p.kind != ParticleKind.POP_TEXT || p.text == null) {
                continue;
            }
            WorldProjection.Projected proj = WorldProjection.project(p.x, p.y, p.z, camPos, viewProj, lw, lh);
            if (!WorldProjection.isOnScreen(proj, lw, lh, 40f)) {
                continue;
            }
            float fade = (1.0f - p.age / Math.max(0.01f, p.maxAge)) * alpha;
            if (fade > 0.04f) {
                float sz = (float) Mth.clamp(p.size * (3.5 / Math.max(1.4, proj.distance())), 6.0f, 11.0f);
                ctx.drawCenteredText(p.text, proj.x(), proj.y(), sz, ColorUtil.scaleAlpha(p.color, fade), true);
            }
        }
    }

    private void renderFirstPersonPeeStream(PulseDrawContext ctx, LocalPlayer player, float alpha) {
        Vec3 camPos = ctx.getCameraPos();
        Matrix4f viewProj = ctx.getViewProjMatrix();
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();

        double rad = Math.toRadians(player.getYRot());
        double fwdX = -Math.sin(rad);
        double fwdZ = Math.cos(rad);
        double rightX = -Math.cos(rad);
        double rightZ = -Math.sin(rad);

        double px = player.getX();
        double py = player.getY();
        double pz = player.getZ();

        int segs = 18;
        float flowPhase = animTimeSec * 7.5f;
        double endSway = Math.sin(animTimeSec * 2.4f) * 0.04;

        ctx.beginMeshBatch();

        // Puddle polygon projected on ground in front of player
        double puddleCx = px + fwdX * 1.12 + rightX * endSway;
        double puddleCy = py + 0.025;
        double puddleCz = pz + fwdZ * 1.12 + rightZ * endSway;
        double puddleR = 0.14 + 0.30 * getPeeProgress();
        WorldProjection.Projected cProj = WorldProjection.project(puddleCx, puddleCy, puddleCz, camPos, viewProj, lw, lh);
        if (cProj != null) {
            drawProjectedPuddle(ctx, cProj, puddleCx, puddleCy, puddleCz, puddleR, camPos, viewProj, lw, lh,
                    ColorUtil.scaleAlpha(0xFFEAB308, alpha * 0.78f));
            drawProjectedPuddle(ctx, cProj, puddleCx, puddleCy + 0.004, puddleCz, puddleR * 0.58, camPos, viewProj, lw, lh,
                    ColorUtil.scaleAlpha(0xFFFDE047, alpha * 0.88f));
        }

        // Volumetric parabolic ribbon from front hip down to ground puddle
        WorldProjection.Projected prev = null;
        for (int i = 0; i <= segs; i++) {
            float u = (float) i / segs;
            double fwdDist = 0.16 + 0.96 * u;
            double y = py + 0.74 - 0.71 * (u * u);
            double sway = Math.sin(animTimeSec * 2.4f) * 0.04 * u;
            double x = px + fwdX * fwdDist + rightX * sway;
            double z = pz + fwdZ * fwdDist + rightZ * sway;

            WorldProjection.Projected cur = WorldProjection.project(x, y, z, camPos, viewProj, lw, lh);
            if (prev != null && cur != null) {
                float dx = cur.x() - prev.x();
                float dy = cur.y() - prev.y();
                float len = Math.max(0.001f, (float) Math.hypot(dx, dy));
                float nx = -dy / len;
                float ny = dx / len;
                float pulse = 0.85f + 0.25f * (float) Math.sin(flowPhase - i * 0.8f);
                float halfW = (float) Mth.clamp((6.5 / Math.max(0.35, cur.distance())) * pulse, 1.5, 11.0);
                int col = ColorUtil.scaleAlpha((i % 2 == 0) ? 0xFFFDE047 : 0xFFFACC15, alpha * 0.92f);
                ctx.fillQuad(
                        prev.x() + nx * halfW, prev.y() + ny * halfW, col,
                        prev.x() - nx * halfW, prev.y() - ny * halfW, col,
                        cur.x() - nx * halfW, cur.y() - ny * halfW, col,
                        cur.x() + nx * halfW, cur.y() + ny * halfW, col
                );
            }
            prev = cur;
        }
        ctx.endMeshBatch();
    }

    private static void drawProjectedPuddle(
            PulseDrawContext ctx,
            WorldProjection.Projected centerProj,
            double cx, double cy, double cz, double radius,
            Vec3 camPos, Matrix4f viewProj, float lw, float lh,
            int col
    ) {
        int sides = 8;
        WorldProjection.Projected[] pts = new WorldProjection.Projected[sides];
        for (int i = 0; i < sides; i++) {
            double ang = (Math.PI * 2.0 * i) / sides;
            pts[i] = WorldProjection.project(
                    cx + Math.cos(ang) * radius, cy, cz + Math.sin(ang) * radius, camPos, viewProj, lw, lh
            );
        }
        for (int i = 0; i < sides; i++) {
            WorldProjection.Projected p0 = pts[i];
            WorldProjection.Projected p1 = pts[(i + 1) % sides];
            if (p0 != null && p1 != null) {
                ctx.fillQuad(
                        centerProj.x(), centerProj.y(), col,
                        p0.x(), p0.y(), col,
                        p1.x(), p1.y(), col,
                        centerProj.x(), centerProj.y(), col
                );
            }
        }
    }

    private void renderEmoteWheel(PulseDrawContext ctx, float dt) {
        wheelAnim.setTarget(wheelOpen ? 1.0f : 0.0f);
        float open = Math.max(0.0f, Math.min(1.06f, wheelAnim.update(dt)));
        if (open <= 0.01f) {
            return;
        }
        float alpha = Math.max(0.0f, Math.min(1.0f, open));
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();

        float cx = ctx.getLogicalWidth() * 0.5f;
        float cy = ctx.getLogicalHeight() * 0.5f;
        float outerR = wheelRadius.getFloat();
        float innerR = outerR * HUB_FRACTION;
        int count = ALL_EMOTES.size();

        ctx.pushTransform();
        ctx.scaleAround(cx, cy, 0.84f + 0.16f * open, 0.84f + 0.16f * open);

        float sectorSpan = 360.0f / count;
        float gapDeg = Math.min(6.0f, sectorSpan * 0.08f);
        float halfSweep = (sectorSpan - gapDeg) * 0.5f;

        while (sectorHoverAnims.size() < count) {
            sectorHoverAnims.add(new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST));
        }

        for (int i = 0; i < count; i++) {
            String emoteName = ALL_EMOTES.get(i);
            boolean hovered = wheelOpen && selectedSector == i;
            boolean currentlyPlaying = isEnabled() && emoteName.equals(activeEmote);
            SpringAnimation hoverAnim = sectorHoverAnims.get(i);
            hoverAnim.setTarget(hovered ? 1.0f : 0.0f);
            float h = Math.max(0.0f, Math.min(1.0f, hoverAnim.update(dt)));

            float midAngle = -90.0f + i * sectorSpan;
            float rIn = innerR + h * 1.5f;
            float rOut = outerR + h * 6.0f;

            int fill = ColorUtil.lerp(
                    ColorUtil.scaleAlpha(scheme.surfaceContainer(), 0.90f),
                    ColorUtil.scaleAlpha(scheme.primaryContainer(), 0.96f),
                    h
            );
            ctx.fillRingSector(cx, cy, rIn, rOut, midAngle, halfSweep, 6.0f,
                    ColorUtil.scaleAlpha(fill, alpha));

            if (currentlyPlaying && !hovered) {
                ctx.strokeRingArc(cx, cy, rOut, midAngle, halfSweep, 1.3f,
                        ColorUtil.scaleAlpha(emoteAccentColor(emoteName), alpha * 0.85f));
            }
            if (h > 0.05f) {
                ctx.strokeRingArc(cx, cy, rOut, midAngle, halfSweep, 1.8f,
                        ColorUtil.scaleAlpha(scheme.primary(), alpha * h));
            }

            double rad = Math.toRadians(midAngle);
            float iconDist = (rIn + rOut) * 0.5f;
            float ix = cx + (float) Math.cos(rad) * iconDist;
            float iy = cy + (float) Math.sin(rad) * iconDist;

            int badgeCol = emoteAccentColor(emoteName);
            ctx.fillCircle(ix, iy - 6.5f, hovered ? 5.6f : 4.8f, ColorUtil.scaleAlpha(badgeCol, alpha));
            ctx.strokeCircle(ix, iy - 6.5f, hovered ? 5.6f : 4.8f, 1.0f,
                    ColorUtil.scaleAlpha(0xFFFFFFFF, alpha * 0.65f));

            String rawLabel = emoteWheelLabel(emoteName);
            float maxTextW = Math.max(38.0f, (rOut - rIn) * 1.25f);
            String label = ctx.truncateText(rawLabel, maxTextW, 7.0f, hovered || currentlyPlaying);
            int labelCol = hovered ? scheme.onPrimaryContainer()
                    : (currentlyPlaying ? scheme.primary() : scheme.onSurface());
            ctx.drawCenteredText(label, ix, iy + 6.5f, 7.0f, ColorUtil.scaleAlpha(labelCol, alpha), hovered || currentlyPlaying);
        }

        // Center Material You hub
        float hubR = innerR - 4.0f;
        ctx.drawElevationShadow(cx - hubR, cy - hubR, hubR * 2.0f, hubR * 2.0f, hubR, 2,
                ColorUtil.scaleAlpha(scheme.shadow(), alpha));
        ctx.fillCircle(cx, cy, hubR, ColorUtil.scaleAlpha(scheme.surfaceContainerHigh(), 0.96f * alpha));
        boolean hasSelection = selectedSector >= 0 && selectedSector < count;
        ctx.strokeCircle(cx, cy, hubR, 1.0f,
                ColorUtil.scaleAlpha(hasSelection ? scheme.primary() : scheme.outlineVariant(), alpha));

        String hubRaw = hasSelection ? emoteWheelLabel(ALL_EMOTES.get(selectedSector)) : "Отмена";
        String hubText = ctx.truncateText(hubRaw, Math.max(24.0f, hubR * 1.7f), 7.5f, true);
        int hubCol = hasSelection ? scheme.primary() : scheme.onSurfaceVariant();
        ctx.drawCenteredText(hubText, cx, cy, 7.5f, ColorUtil.scaleAlpha(hubCol, alpha), true);

        // Direction indicator dot
        float dotX = cx + Mth.clamp(cursorX, -outerR * 0.72f, outerR * 0.72f);
        float dotY = cy + Mth.clamp(cursorY, -outerR * 0.72f, outerR * 0.72f);
        if (hasSelection) ctx.fillCircle(dotX, dotY, 3.2f, ColorUtil.scaleAlpha(scheme.primary(), alpha));

        // Bottom Material You hint pill
        String hint = "Отпусти или нажми ЛКМ для выбора   ·   Центр / ПКМ / Esc для отмены";
        float hintW = ctx.measureText(hint, 7.2f) + 16.0f;
        float hintH = 16.0f;
        float hintX = cx - hintW * 0.5f;
        float hintY = cy + outerR + 12.0f;
        ctx.fillPill(hintX, hintY, hintW, hintH, ColorUtil.scaleAlpha(scheme.surfaceContainerHigh(), 0.90f * alpha));
        ctx.strokePill(hintX, hintY, hintW, hintH, 0.7f, ColorUtil.scaleAlpha(scheme.outlineVariant(), 0.55f * alpha));
        ctx.drawCenteredText(hint, cx, hintY + hintH * 0.5f, 7.2f,
                ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), alpha), false);

        ctx.popTransform();
    }

    private static String emoteWheelLabel(String emoteName) {
        return switch (emoteName) {
            case EMOTE_PITBIKE -> "Питбайк";
            case EMOTE_GRIDDY -> "Get Griddy";
            case EMOTE_COMBO -> "Всё сразу";
            default -> emoteName;
        };
    }

    private static int emoteAccentColor(String emoteName) {
        return switch (emoteName) {
            case EMOTE_COLA -> 0xFFE51923;
            case EMOTE_KIRIKI -> 0xFFEA580C;
            case EMOTE_PITBIKE -> 0xFFDC2626;
            case EMOTE_GRIDDY -> 0xFF06B6D4;
            case EMOTE_PEE -> 0xFFFACC15;
            case EMOTE_COMBO -> 0xFFA855F7;
            default -> 0xFF94A3B8;
        };
    }
}
