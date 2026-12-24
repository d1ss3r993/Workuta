package dev.workutadlc.media;

import dev.workutadlc.theme.SeasonalTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/**
 * Streams seasonal background music (e.g. Winter MainGUI jazz cover) through Minecraft's OpenAL SoundManager.
 */
public final class MenuMusicPlayer {
    public static final String WINTER_BGM_SOUND_ID = "winter_menu_bgm";
    public static final String WINTER_BGM_RESOURCE_PATH = "/assets/workutadlc/sounds/winter_menu_bgm.ogg";

    private static final MenuMusicPlayer INSTANCE = new MenuMusicPlayer();

    private final Object lock = new Object();
    private volatile MenuBgmSoundInstance activeInstance;
    private volatile String activeSoundId;

    private MenuMusicPlayer() {
    }

    public static MenuMusicPlayer getInstance() {
        return INSTANCE;
    }

    public static boolean shouldPlayWinterMenuMusic(
            boolean onMainMenu,
            SeasonalTheme.Season activeSeason,
            boolean musicEnabled,
            boolean panicked
    ) {
        return onMainMenu
                && activeSeason == SeasonalTheme.Season.WINTER
                && musicEnabled
                && !panicked;
    }

    public boolean isPlaying() {
        MenuBgmSoundInstance inst = activeInstance;
        return inst != null && !inst.stopRequested;
    }

    public void syncWinterMenuMusic(Minecraft mc, boolean shouldPlay, float volume01) {
        if (!shouldPlay) {
            stop();
            return;
        }
        float vol = Float.isFinite(volume01) ? Mth.clamp(volume01, 0.05f, 1.0f) : 0.45f;
        synchronized (lock) {
            MenuBgmSoundInstance cur = activeInstance;
            if (cur != null && !cur.stopRequested && WINTER_BGM_SOUND_ID.equals(activeSoundId)) {
                cur.liveVolume = vol;
                if (mc != null && mc.getMusicManager() != null) {
                    mc.getMusicManager().stopPlaying();
                }
                return;
            }
            stopLocked(mc);
            if (mc == null) {
                return;
            }
            MenuBgmSoundInstance next = new MenuBgmSoundInstance(WINTER_BGM_SOUND_ID, vol);
            activeInstance = next;
            activeSoundId = WINTER_BGM_SOUND_ID;
            Runnable startTask = () -> {
                synchronized (lock) {
                    if (activeInstance == next && !next.stopRequested && mc.getSoundManager() != null) {
                        if (mc.getMusicManager() != null) {
                            mc.getMusicManager().stopPlaying();
                        }
                        mc.getSoundManager().play(next);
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

    public void stop() {
        synchronized (lock) {
            stopLocked(Minecraft.getInstance());
        }
    }

    private void stopLocked(Minecraft mc) {
        MenuBgmSoundInstance prev = activeInstance;
        activeInstance = null;
        activeSoundId = null;
        if (prev == null) {
            return;
        }
        prev.stopRequested = true;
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

    private static final class MenuBgmSoundInstance extends AbstractTickableSoundInstance {
        private volatile float liveVolume;
        private volatile boolean stopRequested;

        private MenuBgmSoundInstance(String soundId, float initialVol) {
            super(
                    SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("workutadlc", soundId)),
                    SoundSource.MASTER,
                    SoundInstance.createUnseededRandom()
            );
            this.looping = true;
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
            } else {
                this.volume = Math.max(0.001f, liveVolume);
            }
        }
    }
}
