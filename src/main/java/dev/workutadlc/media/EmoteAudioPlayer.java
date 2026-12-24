package dev.workutadlc.media;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/**
 * Streams bundled Ogg Vorbis emote soundtracks (Всё сразу, Get Griddy) cleanly through
 * Minecraft's native OpenAL SoundManager with live volume updates and clean stop/loop support.
 */
public final class EmoteAudioPlayer {
    private static final EmoteAudioPlayer INSTANCE = new EmoteAudioPlayer();
    public static final String COMBO_RESOURCE_PATH = "/assets/workutadlc/sounds/emote_combo.ogg";
    public static final String COMBO_SOUND_ID = "emote_combo";
    public static final String GRIDDY_RESOURCE_PATH = "/assets/workutadlc/sounds/emote_griddy.ogg";
    public static final String GRIDDY_SOUND_ID = "emote_griddy";

    private final Object lock = new Object();
    private volatile EmoteMusicSoundInstance activeInstance;

    private EmoteAudioPlayer() {
    }

    public static EmoteAudioPlayer getInstance() {
        return INSTANCE;
    }

    public static int toMciVolume(float volume01) {
        if (!Float.isFinite(volume01)) {
            return 750;
        }
        return Math.max(0, Math.min(1000, Math.round(volume01 * 1000.0f)));
    }

    public void playComboMusic(float volume01) {
        playEmoteMusic(COMBO_SOUND_ID, volume01);
    }

    public void playGriddyMusic(float volume01) {
        playEmoteMusic(GRIDDY_SOUND_ID, volume01);
    }

    public void playEmoteMusic(String soundId, float volume01) {
        if (soundId == null || soundId.isBlank()) {
            return;
        }
        float vol = Float.isFinite(volume01) ? Mth.clamp(volume01, 0.0f, 1.0f) : 0.75f;
        synchronized (lock) {
            stop();
            if (vol <= 0.0f) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) {
                return;
            }
            EmoteMusicSoundInstance instance = new EmoteMusicSoundInstance(soundId, vol);
            activeInstance = instance;
            Runnable startTask = () -> {
                synchronized (lock) {
                    if (activeInstance == instance && !instance.stopRequested && mc.getSoundManager() != null) {
                        mc.getSoundManager().play(instance);
                    }
                }
            };
            if (mc.isSameThread()) {
                startTask.run();
            } else {
                mc.execute(startTask);
            }
        }
    }

    public void setVolume(float volume01) {
        EmoteMusicSoundInstance inst = activeInstance;
        if (inst != null && Float.isFinite(volume01)) {
            inst.liveVolume = Mth.clamp(volume01, 0.0f, 1.0f);
        }
    }

    public void stop() {
        EmoteMusicSoundInstance prev;
        synchronized (lock) {
            prev = activeInstance;
            activeInstance = null;
        }
        if (prev == null) {
            return;
        }
        prev.stopRequested = true;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        Runnable stopTask = () -> {
            if (mc.getSoundManager() != null) {
                mc.getSoundManager().stop(prev);
            }
        };
        if (mc.isSameThread()) {
            stopTask.run();
        } else {
            mc.execute(stopTask);
        }
    }

    public void shutdown() {
        stop();
    }

    private static final class EmoteMusicSoundInstance extends AbstractTickableSoundInstance {
        private volatile float liveVolume;
        private volatile boolean stopRequested;

        private EmoteMusicSoundInstance(String soundId, float initialVol) {
            super(
                    SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("workutadlc", soundId)),
                    SoundSource.MASTER,
                    SoundInstance.createUnseededRandom()
            );
            this.looping = false;
            this.delay = 0;
            this.attenuation = SoundInstance.Attenuation.NONE;
            this.relative = true;
            this.pitch = 1.0f;
            this.liveVolume = initialVol;
            this.volume = Math.max(0.001f, initialVol);
        }

        @Override
        public void tick() {
            if (stopRequested) {
                this.volume = 0.0f;
                this.stop();
            } else if (liveVolume <= 0.0f) {
                this.volume = 0.0f;
            } else {
                this.volume = Math.max(0.001f, liveVolume);
            }
        }
    }
}
