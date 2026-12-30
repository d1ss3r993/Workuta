package dev.workutadlc.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.bind.BindMode;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.gui.ChatHudEditor;
import dev.workutadlc.gui.HudDragManager;
import dev.workutadlc.media.MediaPlayerService;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.ModuleIcons;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.PulseIcon;
import dev.workutadlc.gui.Frost;
import dev.workutadlc.render.ThemeEmblemRenderer;
import dev.workutadlc.gui.PulseLocalization;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.util.HealthResolver;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.ClientAvatarEntity;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Unified Material You Expressive Render module controlling all sleek, draggable WorkutaDLC HUD elements and the Snap Grid.
 */
public final class InterfaceModule extends Module {
    public record WordPillBounds(float x, float width) {
    }

    private static final int GOLD_HEART_LIGHT = 0xFFFDE047;
    private static final int GOLD_HEART_OUTLINE = 0xFF78350F;
    private static final EquipmentSlot[] TARGET_GEAR = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
    };

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET
    };

    private final BooleanSetting dynamicIsland = addSetting(new BooleanSetting(
            "Dynamic Island","Clock, module status, connection, music and health",true
    ));
    private final BooleanSetting islandToggles = addSetting(new BooleanSetting(
            "Island toggles", "Show module switches in Dynamic Island", true), dynamicIsland::get);
    private final BooleanSetting islandNetwork = addSetting(new BooleanSetting(
            "Island network", "Show server latency and signal bars", true), dynamicIsland::get);
    private final BooleanSetting islandLevels = addSetting(new BooleanSetting(
            "Island levels", "Show experience level changes", true), dynamicIsland::get);
    private final BooleanSetting islandAir = addSetting(new BooleanSetting(
            "Island air", "Show remaining air while diving", true), dynamicIsland::get);
    private final BooleanSetting islandUse = addSetting(new BooleanSetting(
            "Island use", "Show progress for short item uses", true), dynamicIsland::get);
    private final BooleanSetting islandWear = addSetting(new BooleanSetting(
            "Island durability", "Warn when the held item reaches 10% durability", true), dynamicIsland::get);
    private IslandStatus islandStatus;
    private final IslandEvents islandEvents = new IslandEvents();
    private final IslandJournal journal = new IslandJournal();
    private final SpringAnimation pingReveal = new SpringAnimation(0, SpringAnimation.EFFECTS_FAST);
    private final SpringAnimation meter = new SpringAnimation(0, SpringAnimation.EFFECTS_FAST);
    private final IslandTransition islandTransition = new IslandTransition();
    private final SpringAnimation clockReveal = new SpringAnimation(1, SpringAnimation.EFFECTS_DEFAULT);
    private final SpringAnimation equalizerReveal = new SpringAnimation(0, SpringAnimation.EFFECTS_DEFAULT);
    private String lastClockLabel = "";
    private final SpringAnimation islandFocus = new SpringAnimation(0, SpringAnimation.EFFECTS_DEFAULT);
    private Item wornItem;
    private int wearLevel;
    private long wornUntil;
    private String islandArtist = "";
    private final SpringAnimation islandSignal = new SpringAnimation(0, SpringAnimation.EFFECTS_DEFAULT);
    private int previousLevel = -1;
    private Object lastIslandWorld;
    private String signalLabel = "—";
    private int signalLatency = -1;
    private long signalNext;
    private static final float ISLAND_SIDE = 39f;
    private boolean islandHovered;
    private final SpringAnimation islandWidth=new SpringAnimation(68,SpringAnimation.SPATIAL_DEFAULT);
    private final SpringAnimation islandHeight=new SpringAnimation(21,SpringAnimation.SPATIAL_DEFAULT);
    private final SpringAnimation islandDetail=new SpringAnimation(0,SpringAnimation.EFFECTS_DEFAULT);
    private static final java.time.format.DateTimeFormatter CLOCK=java.time.format.DateTimeFormatter.ofPattern("HH:mm");
    private long clockMinute=-1, islandTrackUntil, islandHurtUntil;
    private String clockLabel="", islandTrack="";

    private final NumberSetting hudScale = addSetting(new NumberSetting(
            "HUD Scale", "Overall HUD widget size multiplier", 0.65, 1.35, 0.05, 1.0, "x"
    ));
    private final MultiSelectSetting hudElements = addSetting(new MultiSelectSetting(
            "HUD Elements",
            "Select which HUD widgets appear on screen",
            List.of("Watermark", "ArrayList", "Target HUD", "Potion HUD", "Keybinds HUD", "Armor HUD", "Keystrokes", "Media Player"),
            Set.of("Watermark", "ArrayList", "Target HUD", "Potion HUD", "Armor HUD", "Media Player")
    ));
    private final ModeSetting armorLayout = addSetting(new ModeSetting(
            "Armor Layout", "Arrange armor and totems in a row or column",
            List.of("Horizontal", "Vertical"), "Horizontal"
    ), () -> hudElements.isSelected("Armor HUD"));
    private final BooleanSetting customHotbar = addSetting(new BooleanSetting(
            "Custom Hotbar", "Use themed slots and a sliding selection", true
    ));
    public boolean usesCustomHotbar() { return isEnabled() && customHotbar.get(); }

    private final MultiSelectSetting hudOptions = addSetting(new MultiSelectSetting(
            "HUD Options",
            "Select extra widget details and behaviors",
            List.of("Coordinates", "Hide Vanilla Effects", "Show Totems", "Mouse & CPS", "Media Lyrics"),
            Set.of("Coordinates", "Hide Vanilla Effects", "Show Totems", "Mouse & CPS", "Media Lyrics")
    ));
    private final MultiSelectSetting arrayListCategories = addSetting(new MultiSelectSetting(
            "ArrayList Categories",
            "Select which module categories appear in ArrayList",
            List.of("Combat", "Movement", "Render", "Player", "Misc"),
            Set.of("Combat")
    ), () -> hudElements.isSelected("ArrayList"));
    private final MultiSelectSetting alerts = addSetting(new MultiSelectSetting(
            "Alerts",
            "Select warnings shown in Dynamic Island",
            List.of("Поломка брони", "Окончание эффектов"),
            Set.of("Поломка брони", "Окончание эффектов")
    ), dynamicIsland::get);
    private final NumberSetting armorThreshold = addSetting(new NumberSetting(
            "Armor %", "Armor durability alert threshold", 5.0, 40.0, 1.0, 15.0, "%"
    ), () -> dynamicIsland.get() && alerts.isSelected("Поломка брони"));
    private final NumberSetting effectSeconds = addSetting(new NumberSetting(
            "Effect Time", "Seconds before effect expiry warning", 3.0, 15.0, 1.0, 5.0, "s"
    ), () -> dynamicIsland.get() && alerts.isSelected("Окончание эффектов"));
    private final ModeSetting hudStyle = new ModeSetting(
            "HUD Style", "Always compact spacing",
            List.of("Compact"), "Compact"
    );
    private final BooleanSetting lockHud = addSetting(new BooleanSetting(
            "Lock HUD", "Keep HUD positions fixed when opening chat", false
    ));
    private final BooleanSetting snapGrid = addSetting(new BooleanSetting(
            "Snap Grid", "Snap HUD elements to grid lines when dragging in chat", true
    ));
    private final NumberSetting gridSize = addSetting(new NumberSetting(
            "Grid Size", "Grid snap step in logical dp", 4.0, 24.0, 2.0, 8.0, "dp"
    ), snapGrid::get);

    // Target HUD state
    private record ArrayRow(Module module, String name, String keyTag, float nameW, float keyTagW, float pillW, float anim) {
    }

    private record PotionRow(Holder<MobEffect> effect, String name, String duration, float durW, MobEffectCategory cat, boolean expiring, int effectColor) {
    }

    private record BindRow(String name, String key, float keyW, BindMode mode) {
    }

    private final List<Module> arrayListBuf = new ArrayList<>(32);
    private final List<ArrayRow> arrayRowBuf = new ArrayList<>(32);
    private final Set<String> activeArrayIdsScratch = new HashSet<>(32);
    private float[] arrayYOffsetsScratch = new float[32];
    private final float[] eqVals = new float[3];
    private final Map<String, SpringAnimation> arrayRowYAnims = new HashMap<>(32);
    private final SpringAnimation arrayListVisAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation targetVisAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_DEFAULT);
    private final SpringAnimation targetHpAnim = new SpringAnimation(1.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation targetDamageTrailAnim = new SpringAnimation(1.0f, SpringAnimation.SPATIAL_SLOW);
    private final SpringAnimation targetAbsVisAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation targetHurtAnim = new SpringAnimation(0.0f, SpringAnimation.EFFECTS_DEFAULT);
    private final SpringAnimation targetSwitchAnim = new SpringAnimation(1.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation targetDisplayHpAnim = new SpringAnimation(16.5f, SpringAnimation.EFFECTS_FAST);
    private final SpringAnimation targetDisplayAbsAnim = new SpringAnimation(0.0f, SpringAnimation.EFFECTS_FAST);
    private final SpringAnimation watermarkVisAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation watermarkWidthAnim = new SpringAnimation(120.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation watermarkFpsAnim = new SpringAnimation(144.0f, SpringAnimation.EFFECTS_DEFAULT);
    private final SpringAnimation coordsVisAnim = new SpringAnimation(1.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation potionVisAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation potionHeightAnim = new SpringAnimation(48.0f, SpringAnimation.SPATIAL_DEFAULT);
    private final SpringAnimation potionWidthAnim = new SpringAnimation(96.0f, SpringAnimation.SPATIAL_DEFAULT);
    private final HudRows<PotionRow,Holder<MobEffect>> posRows = new HudRows<>(PotionRow::effect);
    private final HudRows<PotionRow,Holder<MobEffect>> negRows = new HudRows<>(PotionRow::effect);
    private boolean effectsDirty = true, effectsPreview;
    private float effectsDpi;
    private int effectCount;
    private final SpringAnimation keybindsVisAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation keybindsHeightAnim = new SpringAnimation(40.0f, SpringAnimation.SPATIAL_DEFAULT);
    private final SpringAnimation keybindsWidthAnim = new SpringAnimation(96.0f, SpringAnimation.SPATIAL_DEFAULT);
    private final HudRows<BindRow,String> bindRows = new HudRows<>(BindRow::name);
    private record BindLabel(Bind bind, float dpi, BindRow row) {}
    private final Map<Module,BindLabel> bindLabels = new java.util.IdentityHashMap<>();
    private final SpringAnimation armorVisAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation armorSlotsAnim = new SpringAnimation(1, SpringAnimation.EFFECTS_DEFAULT);
    private final SpringAnimation[] armorDurAnims = {
            new SpringAnimation(1.0f, SpringAnimation.SPATIAL_FAST),
            new SpringAnimation(1.0f, SpringAnimation.SPATIAL_FAST),
            new SpringAnimation(1.0f, SpringAnimation.SPATIAL_FAST),
            new SpringAnimation(1.0f, SpringAnimation.SPATIAL_FAST)
    };
    private final SpringAnimation totemPopAnim = new SpringAnimation(1.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation keystrokesVisAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation keystrokesHeightAnim = new SpringAnimation(68.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation mediaVisAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation mediaHeightAnim = new SpringAnimation(42.0f, SpringAnimation.SPATIAL_DEFAULT);
    private final SpringAnimation mediaProgressAnim = new SpringAnimation(0.0f, SpringAnimation.EFFECTS_DEFAULT);
    private final SpringAnimation mediaPlayAnim = new SpringAnimation(0.0f, SpringAnimation.EFFECTS_DEFAULT);
    private final SpringAnimation mediaTrackSwapAnim = new SpringAnimation(1.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation[] mediaEqAnims = {
            new SpringAnimation(0.25f, SpringAnimation.EFFECTS_FAST),
            new SpringAnimation(0.25f, SpringAnimation.EFFECTS_FAST),
            new SpringAnimation(0.25f, SpringAnimation.EFFECTS_FAST)
    };
    private final SpringAnimation mediaPillRelXAnim = new SpringAnimation(0.0f, SpringAnimation.EFFECTS_FAST);
    private final SpringAnimation mediaPillWAnim = new SpringAnimation(0.0f, SpringAnimation.EFFECTS_FAST);
    private final SpringAnimation mediaPillAlphaAnim = new SpringAnimation(0.0f, SpringAnimation.EFFECTS_FAST);
    private final SpringAnimation mediaLyricScrollAnim = new SpringAnimation(0.0f, SpringAnimation.EFFECTS_DEFAULT);
    private final SpringAnimation mediaLyricEnterAnim = new SpringAnimation(1.0f, SpringAnimation.SPATIAL_FAST);
    private final List<PotionRow> livePosScratch = new ArrayList<>(8);
    private final List<PotionRow> liveNegScratch = new ArrayList<>(4);
    private final List<MobEffectInstance> liveEffectsScratch = new ArrayList<>(12);
    private final List<BindRow> liveBindRowsScratch = new ArrayList<>(12);
    private final List<ItemStack> cachedArmorItems = new ArrayList<>(4);
    private final List<ItemStack> liveArmorScratch = new ArrayList<>(4);
    private ItemStack lazyTotemIcon = ItemStack.EMPTY;
    private int cachedTotemCount;
    private int lastArmorTotemCount = -1;
    private boolean cachedMediaPlaying;
    private long cachedMediaPosMs;
    private long cachedMediaDurMs;
    private Identifier cachedMediaCover;
    private LivingEntity trackedTarget;
    private long lastTargetSeenMs;
    private int cachedTargetId = Integer.MIN_VALUE;
    private int cachedMobIconEntityId = Integer.MIN_VALUE;
    private String cachedTargetName = "";
    private float cachedTargetDist = 3.2f;
    private float cachedTargetHp = 16.5f;
    private float cachedTargetMaxHp = 20.0f;
    private float cachedTargetAbs = 0.0f;
    private boolean cachedTargetFriend;
    private PlayerSkin cachedTargetSkin;
    private ItemStack cachedTargetMobIcon = ItemStack.EMPTY;
    private float lastTargetHp = -1.0f;
    private long lastTargetDmgMs;

    private final Set<EquipmentSlot> warnedArmorSlots = EnumSet.noneOf(EquipmentSlot.class);
    private final Set<Holder<MobEffect>> warnedEffects = new HashSet<>();
    private final Set<Holder<MobEffect>> activeTickEffectsScratch = new HashSet<>();

    // Keystrokes state
    private final Deque<Long> leftClicks = new ArrayDeque<>();
    private final Deque<Long> rightClicks = new ArrayDeque<>();
    private final SpringAnimation wAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation aAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation sAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation dAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation spaceAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation lmbAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation rmbAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation lmbClickPulse = new SpringAnimation(0.0f, SpringAnimation.EFFECTS_FAST);
    private final SpringAnimation rmbClickPulse = new SpringAnimation(0.0f, SpringAnimation.EFFECTS_FAST);
    private final SpringAnimation lmbCpsAnim = new SpringAnimation(0.0f, SpringAnimation.EFFECTS_FAST);
    private final SpringAnimation rmbCpsAnim = new SpringAnimation(0.0f, SpringAnimation.EFFECTS_FAST);

    // Media Player marquee & word-sync state & cached word measurements
    private String lastMediaTitle = "";
    private long mediaTitleScrollStartMs;
    private String lastMediaArtist = "";
    private long mediaArtistScrollStartMs;
    private String lastMediaLyric = "";
    private long mediaLyricScrollStartMs;
    private String lastWordSyncLine = "";
    private boolean snapWordPillPending = true;
    private String cachedWordLineKey = "";
    private float cachedWordLineSize = -1.0f;
    private float cachedWordLineDpi = -1.0f;
    private float[] cachedLeadW = new float[16];
    private float[] cachedCoreW = new float[16];
    private float[] cachedTrailW = new float[16];
    private float[] cachedWordW = new float[16];
    private float[] cachedWordStartX = new float[16];
    private float[] cachedWordProg = new float[16];
    private float cachedWordTotalW = 0.0f;

    public InterfaceModule() {
        super("interface", "Interface", "WorkutaDLC draggable compact HUD widgets (drag in chat)",
                Category.RENDER, Bind.NONE, true);
    }

    public boolean isHudEnabled(String element) {
        return hudElements.isSelected(element);
    }

    public boolean isHudOption(String option) {
        return hudOptions.isSelected(option);
    }

    public boolean isAlertEnabled(String alert) {
        return alerts.isSelected(alert);
    }

    public float getHudScale() {
        return hudScale.getFloat();
    }

    public boolean shouldHideVanillaEffects() {
        return isEnabled() && isHudEnabled("Potion HUD") && isHudOption("Hide Vanilla Effects");
    }

    public boolean isMediaPlayerActive() {
        return isEnabled() && isHudEnabled("Media Player");
    }

    public boolean isHudLocked() { return lockHud.get(); }
    public void toggleHudLock() { lockHud.toggle(); }

    public boolean isSnapGrid() {
        return snapGrid.get();
    }

    public void toggleSnapGrid() {
        snapGrid.toggle();
    }

    public float getGridSize() {
        return gridSize.getFloat();
    }

    public void cycleGridSize() {
        int[] steps = {4, 6, 8, 10, 12, 14, 16, 18, 20, 22, 24};
        int cur = gridSize.getInt();
        int next = steps[0];
        for (int s : steps) {
            if (s > cur) {
                next = s;
                break;
            }
        }
        gridSize.setValue((double) next);
    }

    // Pure helpers (also verified in unit tests)
    public static boolean isArmorLow(int damage, int maxDamage, float thresholdPercent) {
        if (maxDamage <= 0) {
            return false;
        }
        double remainingPct = ((double) (maxDamage - damage) * 100.0) / maxDamage;
        return remainingPct <= thresholdPercent + 1e-4;
    }

    public static boolean shouldWarnEffect(MobEffectCategory category, int durationTicks, boolean infinite, int warnTicks) {
        if (category == MobEffectCategory.HARMFUL || infinite) {
            return false;
        }
        return durationTicks > 0 && durationTicks <= warnTicks;
    }

    public static String formatDuration(int ticks, boolean infinite) {
        if (infinite || ticks < 0) {
            return "∞";
        }
        return minutesAndSeconds((ticks + 19L) / 20);
    }

    public static String romanAmplifier(int amplifier) {
        return switch (amplifier) {
            case 0 -> "";
            case 1 -> "II";
            case 2 -> "III";
            case 3 -> "IV";
            case 4 -> "V";
            default -> String.valueOf(amplifier + 1);
        };
    }

    public record GoldenHeartsLayout(int fullHearts, boolean halfHeart, int visibleSlots, int overflowHearts) {
    }

    public static String formatAbsorptionHp(float abs) {
        if (!Float.isFinite(abs) || abs <= 0.0f) {
            return "0";
        }
        float rounded = Math.round(abs * 10.0f) / 10.0f;
        int whole = Math.round(rounded);
        if (Math.abs(rounded - whole) < 0.01f) {
            return String.valueOf(whole);
        }
        return Float.toString(rounded);
    }

    public static GoldenHeartsLayout computeGoldenHearts(float absorptionHp, int maxVisibleHearts) {
        if (!Float.isFinite(absorptionHp) || absorptionHp <= 0.05f || maxVisibleHearts <= 0) {
            return new GoldenHeartsLayout(0, false, 0, 0);
        }
        int halfUnits = Math.max(1, Math.round(absorptionHp));
        int totalFull = halfUnits / 2;
        boolean hasHalf = (halfUnits % 2) == 1;
        int totalSlots = totalFull + (hasHalf ? 1 : 0);
        if (totalSlots <= maxVisibleHearts) {
            return new GoldenHeartsLayout(totalFull, hasHalf, totalSlots, 0);
        }
        int shownFull = maxVisibleHearts;
        int overflow = (totalFull - shownFull) + (hasHalf ? 1 : 0);
        return new GoldenHeartsLayout(shownFull, false, shownFull, overflow);
    }

    public static boolean shouldShowInArrayList(
            Category category, boolean showCombat, boolean showMovement,
            boolean showRender, boolean showPlayer, boolean showMisc
    ) {
        if (category == null) {
            return true;
        }
        return switch (category) {
            case COMBAT -> showCombat;
            case MOVEMENT -> showMovement;
            case RENDER -> showRender;
            case PLAYER -> showPlayer;
            case MISC -> showMisc;
        };
    }

    private boolean isCategoryVisibleInArrayList(Category category) {
        if (category == null) {
            return false;
        }
        String key = switch (category) {
            case COMBAT -> "Combat";
            case MOVEMENT -> "Movement";
            case RENDER -> "Render";
            case PLAYER -> "Player";
            case MISC -> "Misc";
        };
        return arrayListCategories.isSelected(key);
    }

    public static int countRecentClicks(Deque<Long> timestamps, long nowMs) {
        while (!timestamps.isEmpty() && nowMs - timestamps.peekFirst() > 1000L) {
            timestamps.pollFirst();
        }
        return timestamps.size();
    }

    public void pushModuleToggle(Module module) {
        if (!isEnabled() || module == null || module == this) return;
        boolean enabled = module.isEnabled();
        if (dynamicIsland.get() && islandToggles.get()) {
            islandEvents.push(module.getId(), module.getName(),
                    enabled ? PulseLocalization.ui("Включено", "Enabled") : PulseLocalization.ui("Выключено", "Disabled"),
                    enabled, System.currentTimeMillis());
        }
    }

    public void pushInfoNotice(String title, String badge, boolean positive) {
        if (!isEnabled() || !dynamicIsland.get() || title == null || title.isBlank()) return;
        islandEvents.alert("info:" + title, "notifier", title, badge == null ? "" : badge,
                positive, 1900, System.currentTimeMillis());
    }

    @Override
    protected void onDisable() {
        resetIsland();
        AmbienceModule ambience = ModuleManager.getInstance().getAmbience();
        if (ambience == null || !ambience.isWorldMusicActive()) {
            MediaPlayerService.getInstance().shutdown();
        }
        trackedTarget = null;
        cachedTargetId = Integer.MIN_VALUE;
        cachedTargetName = "";
        cachedTargetSkin = null;
        cachedTargetMobIcon = ItemStack.EMPTY;
        lastTargetHp = -1.0f;
        lastTargetDmgMs = 0L;
        targetVisAnim.snapTo(0.0f);
        targetAbsVisAnim.snapTo(0.0f);
        targetHurtAnim.snapTo(0.0f);
        targetSwitchAnim.snapTo(1.0f);
        watermarkVisAnim.snapTo(0.0f);
        arrayListVisAnim.snapTo(0.0f);
        arrayRowYAnims.clear();
        potionVisAnim.snapTo(0.0f);
        keybindsVisAnim.snapTo(0.0f);
        armorVisAnim.snapTo(0.0f);
        totemPopAnim.snapTo(1.0f);
        lastArmorTotemCount = -1;
        keystrokesVisAnim.snapTo(0.0f);
        lmbClickPulse.snapTo(0.0f);
        rmbClickPulse.snapTo(0.0f);
        mediaVisAnim.snapTo(0.0f);
        mediaPlayAnim.snapTo(0.0f);
        mediaTrackSwapAnim.snapTo(1.0f);
        mediaPillAlphaAnim.snapTo(0.0f);
        mediaLyricScrollAnim.snapTo(0.0f);
        mediaLyricEnterAnim.snapTo(1.0f);
        lastWordSyncLine = "";
        snapWordPillPending = true;
        clearHudRows();
        cachedArmorItems.clear();
        cachedTotemCount = 0;
        warnedArmorSlots.clear();
        warnedEffects.clear();
        synchronized (leftClicks) {
            leftClicks.clear();
        }
        synchronized (rightClicks) {
            rightClicks.clear();
        }
        lastMediaTitle = "";
        mediaTitleScrollStartMs = 0L;
        lastMediaArtist = "";
        mediaArtistScrollStartMs = 0L;
        lastMediaLyric = "";
        mediaLyricScrollStartMs = 0L;
    }

    @Override
    public void onInputEvent(Bind.InputType type, int code, int action) {
        if (!isEnabled() || !isHudEnabled("Keystrokes") || type != Bind.InputType.MOUSE || action != InputConstants.PRESS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui.screen() != null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (code == InputConstants.MOUSE_BUTTON_LEFT) {
            synchronized (leftClicks) {
                leftClicks.addLast(now);
            }
            lmbClickPulse.snapTo(1.0f);
            lmbClickPulse.setTarget(0.0f);
        } else if (code == InputConstants.MOUSE_BUTTON_RIGHT) {
            synchronized (rightClicks) {
                rightClicks.addLast(now);
            }
            rmbClickPulse.snapTo(1.0f);
            rmbClickPulse.setTarget(0.0f);
        }
    }

    private void clearHudRows() {
        posRows.clear();
        negRows.clear();
        bindRows.clear();
        liveEffectsScratch.clear();
        livePosScratch.clear();
        liveNegScratch.clear();
        liveBindRowsScratch.clear();
        bindLabels.clear();
        effectsDirty = true;
    }

    @Override
    public void onTick(Minecraft mc) {
        effectsDirty = true;
        if (mc == null || mc.player == null || mc.level == null || !dynamicIsland.get()) {
            if (lastIslandWorld != null) resetIsland();
        } else {
            if (lastIslandWorld != mc.level) {
                resetIsland();
                lastIslandWorld = mc.level;
            }
            int level = mc.player.experienceLevel;
            if (previousLevel >= 0 && level > previousLevel && islandLevels.get()) {
                islandEvents.push("xp", PulseLocalization.ui("Новый уровень", "Level up"),
                        "XP   " + previousLevel + "  →  " + level, true, System.currentTimeMillis());
            }
            previousLevel = level;
            islandStatus = readIslandStatus(mc);
        }
        if (isHudEnabled("Media Player")) {
            MediaPlayerService.getInstance().ensureStarted();
        } else {
            AmbienceModule ambience = ModuleManager.getInstance().getAmbience();
            if (ambience == null || !ambience.isWorldMusicActive()) {
                MediaPlayerService.getInstance().shutdown();
            }
        }
        if (mc == null || mc.player == null || mc.level == null) {
            if (!posRows.isEmpty() || !negRows.isEmpty() || !bindRows.isEmpty() || !bindLabels.isEmpty()
                    || !liveEffectsScratch.isEmpty()) clearHudRows();
            trackedTarget = null;
            warnedArmorSlots.clear();
            warnedEffects.clear();
            return;
        }

        if (isHudEnabled("Target HUD")) {
            if (mc.crosshairPickEntity instanceof LivingEntity living && living.isAlive() && !living.isSpectator()) {
                trackedTarget = living;
                lastTargetSeenMs = System.currentTimeMillis();
            } else if (trackedTarget != null) {
                if (!trackedTarget.isAlive()
                        || trackedTarget.isRemoved()
                        || trackedTarget.isSpectator()
                        || mc.level.getEntity(trackedTarget.getId()) != trackedTarget
                        || mc.player.distanceToSqr(trackedTarget) > 28.0 * 28.0
                        || (System.currentTimeMillis() - lastTargetSeenMs) > 2500L) {
                    trackedTarget = null;
                }
            }
        } else {
            trackedTarget = null;
        }

        if (dynamicIsland.get() && isAlertEnabled("Поломка брони")) {
            float threshold = armorThreshold.getFloat();
            for (EquipmentSlot slot : ARMOR_SLOTS) {
                ItemStack stack = mc.player.getItemBySlot(slot);
                if (stack.isEmpty() || !stack.isDamageableItem() || stack.getMaxDamage() <= 0) {
                    warnedArmorSlots.remove(slot);
                    continue;
                }
                int dmg = stack.getDamageValue();
                int max = stack.getMaxDamage();
                double remainingPct = ((double) (max - dmg) * 100.0) / max;
                if (isArmorLow(dmg, max, threshold)) {
                    if (warnedArmorSlots.add(slot)) {
                        islandEvents.alert("armor:" + slot, "auto_armor", armorSlotName(slot),
                                PulseLocalization.ui("Прочность ", "Durability ") + Math.max(0, Math.round(remainingPct)) + "%",
                                false, 2600, System.currentTimeMillis());
                    }
                } else if (remainingPct > threshold + 5.0) {
                    warnedArmorSlots.remove(slot);
                }
            }
        } else {
            warnedArmorSlots.clear();
        }

        if (dynamicIsland.get() && isAlertEnabled("Окончание эффектов")) {
            int warnTicks = effectSeconds.getInt() * 20;
            activeTickEffectsScratch.clear();
            for (MobEffectInstance inst : mc.player.getActiveEffects()) {
                Holder<MobEffect> holder = inst.getEffect();
                activeTickEffectsScratch.add(holder);
                if (shouldWarnEffect(holder.value().getCategory(), inst.getDuration(), inst.isInfiniteDuration(), warnTicks)) {
                    if (warnedEffects.add(holder)) {
                        int secs = Math.max(1, (int) Math.ceil(inst.getDuration() / 20.0));
                        String name = holder.value().getDisplayName().getString();
                        islandEvents.alert("effect:" + name, "auto_potion", name,
                                PulseLocalization.ui("Истекает через " + secs + " с", "Expires in " + secs + " s"),
                                false, 2500, System.currentTimeMillis());
                    }
                } else if (inst.getDuration() > warnTicks + 40) {
                    warnedEffects.remove(holder);
                }
            }
            warnedEffects.retainAll(activeTickEffectsScratch);
        } else {
            warnedEffects.clear();
        }
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled() || ChatHudEditor.isActive()) {
            return;
        }
        renderHudElements(ctx, deltaTracker, M3ThemeManager.getInstance().animationDelta(dt), false);
    }

    public void renderHudElements(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt, boolean editorPreview) {
        Minecraft mc = Minecraft.getInstance();
        M3ThemeManager theme = M3ThemeManager.getInstance();
        M3ColorScheme scheme = theme.getScheme();
        boolean expressive = false;
        float sc = hudScale.getFloat();
        float modAlpha = editorPreview ? 1.0f : Math.max(0.0f, Math.min(1.0f, getToggleAnim().getValue()));
        if (modAlpha <= 0.02f) {
            return;
        }

        if (isHudEnabled("Watermark") || watermarkVisAnim.getValue() > 0.02f) {
            renderWatermark(ctx, mc, theme, scheme, expressive, sc, dt, modAlpha, editorPreview);
        }
        if (isHudEnabled("ArrayList") || arrayListVisAnim.getValue() > 0.02f) {
            renderArrayList(ctx, scheme, expressive, sc, dt, modAlpha, editorPreview);
        }
        if (isHudEnabled("Target HUD") || targetVisAnim.getValue() > 0.02f) {
            renderTargetHud(ctx, mc, scheme, sc, dt, modAlpha, editorPreview);
        }
        if (isHudEnabled("Potion HUD") || potionVisAnim.getValue() > 0.02f) {
            renderPotionHud(ctx, mc, scheme, expressive, sc, dt, modAlpha, editorPreview);
        }
        if (isHudEnabled("Keybinds HUD") || keybindsVisAnim.getValue() > 0.02f) {
            renderKeybindsHud(ctx, scheme, sc, dt, modAlpha, editorPreview);
        }
        if (isHudEnabled("Armor HUD") || armorVisAnim.getValue() > 0.02f) {
            renderArmorHud(ctx, mc, scheme, sc, dt, modAlpha, editorPreview);
        }
        if (isHudEnabled("Keystrokes") || keystrokesVisAnim.getValue() > 0.02f) {
            renderKeystrokes(ctx, mc, scheme, sc, dt, modAlpha, editorPreview);
        }
        if (isHudEnabled("Media Player") || mediaVisAnim.getValue() > 0.02f) {
            renderMediaPlayer(ctx, scheme, sc, dt, modAlpha, editorPreview);
        }
        if (dynamicIsland.get() && (editorPreview || !(mc.gui.screen() instanceof dev.workutadlc.gui.PulseClickGuiScreen))) {
            renderIsland(ctx,mc,scheme,sc,dt,modAlpha,false);
        }
    }

    private IslandStatus readIslandStatus(Minecraft mc) {
        var player = mc.player;
        if (player.isSpectator() || !player.isAlive()) return null;
        if (islandAir.get() && player.getAirSupply() < player.getMaxAirSupply()) {
            return IslandStatus.air(player.getAirSupply(), player.getMaxAirSupply());
        }
        if (islandUse.get() && player.isUsingItem()) {
            ItemStack stack = player.getUseItem();
            int duration = stack.getUseDuration(player);
            // Shields and other indefinite actions have no useful countdown.
            if (duration > 0 && duration <= 200) {
                return IslandStatus.use(stack.getHoverName().getString(), player.getUseItemRemainingTicks(), duration);
            }
        }
        ItemStack held = player.getMainHandItem();
        if (islandWear.get() && held.isDamageableItem()) {
            int max = held.getMaxDamage();
            int left = max - held.getDamageValue();
            int level = IslandStatus.wearLevel(left, max);
            if (level > 0) {
                long now = System.currentTimeMillis();
                if (held.getItem() != wornItem || level > wearLevel) wornUntil = now + 3100;
                wornItem = held.getItem();
                wearLevel = level;
                return now < wornUntil ? IslandStatus.wear(held.getHoverName().getString(), left, max) : null;
            }
        }
        wornItem = null;
        wearLevel = 0;
        return null;
    }

    private void resetIsland() {
        islandStatus = null;
        islandHovered = false;
        islandEvents.clear();
        journal.reset();
        pingReveal.snapTo(0);
        islandTransition.reset();
        meter.snapTo(0);
        equalizerReveal.snapTo(0);
        clockReveal.snapTo(1);
        clockMinute = -1;
        clockLabel = lastClockLabel = "";
        islandFocus.snapTo(0);
        islandDetail.snapTo(0);
        islandWidth.snapTo(68);
        islandHeight.snapTo(23);
        islandArtist = "";
        wornItem = null;
        wearLevel = 0;
        lastIslandBottomLogical = 0;
        warnedArmorSlots.clear();
        warnedEffects.clear();
        previousLevel = -1;
        lastIslandWorld = null;
        islandTrack = "";
        islandTrackUntil = islandHurtUntil = signalNext = 0;
        signalLatency = -1;
        signalLabel = "—";
        islandSignal.snapTo(0);
    }

    private void updateSignal(Minecraft mc, long now) {
        if (now < signalNext) return;
        signalNext = now + 750;
        boolean local = mc.hasSingleplayerServer();
        var info = !local && mc.getConnection() != null && mc.player != null
                ? mc.getConnection().getPlayerInfo(mc.player.getUUID()) : null;
        int ms = local ? -2 : info == null ? -1 : Math.max(-1, info.getLatency());
        if (ms == signalLatency && !local) return;
        signalLatency = ms;
        signalLabel = local ? PulseLocalization.ui("Мир", "Local") : ms < 0 ? "—" : ms + " ms";
        islandSignal.setTarget(local ? 4 : IslandEvents.signalBars(ms));
    }

    public void drawIslandJournal(PulseDrawContext ctx, M3ColorScheme scheme, float mx, float my, float dt, float alpha) {
        if (dynamicIsland.get()) journal.draw(ctx, scheme, mx, my, dt, alpha, isHudEnabled("Media Player"));
    }

    public boolean clickIsland(float mx, float my, int button) {
        return isEnabled() && dynamicIsland.get() && journal.click(mx, my, button, islandEvents);
    }

    public boolean scrollJournal(float mx, float my, double amount) {
        return isEnabled() && dynamicIsland.get() && journal.scroll(mx, my, amount);
    }

    public void closeJournal() { journal.reset(); }

    private static void drawIslandLabel(PulseDrawContext ctx, String text, float cx, float cy, float size, float alpha) {
        ctx.drawCenteredText(text, cx+.6f, cy+.8f, size, ColorUtil.scaleAlpha(0xff000000, .8f*alpha), true);
        ctx.drawCenteredText(text, cx, cy, size, ColorUtil.scaleAlpha(0xffffffff, alpha), true);
    }

    private void drawSignal(PulseDrawContext ctx, float x, float cy, float dt, int accent, float alpha) {
        float bars = islandSignal.update(dt);
        for (int i = 0; i < 4; i++) {
            float strength = Mth.clamp(bars - i, 0, 1);
            float h = 3 + i * 2;
            ctx.fillPill(x + i * 3.25f, cy + 4.5f - h, 2.15f, h,
                    ColorUtil.scaleAlpha(accent, alpha * (.22f + .78f * strength)));
        }
    }

    /** Draw above the menu blur at the same fixed top margin as the in-game HUD. */
    public void renderMenuIsland(PulseDrawContext ctx, Minecraft mc, M3ColorScheme scheme, float dt, float menuTop) {
        if (!isEnabled() || !dynamicIsland.get() || mc.player == null || mc.level == null
                || dev.workutadlc.render.VisualStealth.isHudSuppressed()) return;
        float scale = Math.min(hudScale.getFloat(), Math.max(.68f, (menuTop-8)/41f));
        renderIsland(ctx,mc,scheme,scale,dt,1,true);
    }

    private static void drawIslandSlot(PulseDrawContext ctx, M3ColorScheme scheme, IslandEvents.Event event,
                                       float x, float cy, float width, long now, float alpha) {
        if (alpha <= .01f) return;
        int accent = event.positive() ? ColorUtil.lerp(scheme.primary(),0xffffffff,.2f) : 0xffff808c;
        int tint = ColorUtil.scaleAlpha(accent,alpha);
        ctx.fillCircle(x+17,cy,10,ColorUtil.scaleAlpha(tint,.16f));
        ModuleIcons.draw(ctx,event.icon(),x+17,cy,14,tint);
        float available = Math.max(0,width-54);
        ctx.drawBoldText(ctx.truncateText(event.title(),available,9,true),x+32,cy-12,9,
                ColorUtil.scaleAlpha(0xffffffff,alpha));
        ctx.drawText(ctx.truncateText(event.detail(),available,7.5f,false),x+32,cy+1,7.5f,tint);
        ctx.drawIcon(event.positive() ? dev.workutadlc.render.PulseIcon.CHECK : dev.workutadlc.render.PulseIcon.CLOSE,
                x+width-14,cy,10,tint);
        ctx.fillPill(x+32,cy+13,Math.max(1.4f,available*event.remaining(now)),1.4f,tint);
    }

    private long lastBossIslandDrawMs;
    private float lastIslandBottomLogical;

    public float getBossBarShiftGuiY(Minecraft mc) {
        if (!isEnabled() || !dynamicIsland.get() || mc == null || mc.getWindow() == null) {
            return 0.0f;
        }
        if (System.currentTimeMillis() - lastBossIslandDrawMs > 500L) {
            return 0.0f;
        }
        if (lastIslandBottomLogical <= 0.0f) {
            return 0.0f;
        }
        int guiScale = Math.max(1, mc.getWindow().getGuiScale());
        float dpiScale = M3ThemeManager.getInstance().getEffectiveDpiScale();
        float bottomGuiY = lastIslandBottomLogical * (2.0f * dpiScale) / guiScale;
        // Vanilla boss bar title/bar starts near y = 12 in GUI coordinates.
        return Math.max(0.0f, bottomGuiY + 4.0f - 12.0f);
    }

    private void renderIsland(PulseDrawContext ctx, Minecraft mc, M3ColorScheme scheme, float sc,
                              float dt, float alpha, boolean menu) {
        long now = System.currentTimeMillis();
        if (now / 60000 != clockMinute) {
            clockMinute = now / 60000;
            lastClockLabel = clockLabel;
            clockLabel = CLOCK.format(java.time.LocalTime.now());
            if (!lastClockLabel.isEmpty()) {
                clockReveal.snapTo(0);
                clockReveal.setTarget(1);
            }
        }
        boolean network = islandNetwork.get();
        if (network) updateSignal(mc, now);
        var snap = isHudEnabled("Media Player") ? MediaPlayerService.getInstance().getSnapshot() : null;
        boolean playing = snap != null && snap.active() && snap.playing();
        String track = playing ? snap.title() : "";
        String artist = playing ? snap.artist() : "";
        if (!track.equals(islandTrack) || !artist.equals(islandArtist)) {
            islandTrack = track;
            islandArtist = artist;
            islandTrackUntil = now + 4300;
        }
        if (mc.player != null && mc.player.hurtTime > 0) islandHurtUntil = now + 1850;
        var event = islandEvents.current(now);
        var second = islandEvents.second();
        boolean hurt = event == null && mc.player != null && now < islandHurtUntil;
        IslandStatus status = event == null && !hurt ? islandStatus : null;
        boolean chat = !menu && ChatHudEditor.isActive();
        boolean music = event == null && !hurt && status == null && playing && !track.isBlank()
                && (now < islandTrackUntil || (chat && islandHovered));
        if (hurt) {
            float health = mc.player.getHealth();
            float max = Math.max(1,mc.player.getMaxHealth());
            status = new IslandStatus("health",PulseLocalization.ui("Здоровье","Health"),
                    Math.round(health*10)/10f+" / "+Math.round(max)+" HP",health/max,true);
        } else if (music) {
            long position = snap.interpolatedPosMs(now);
            String subtitle = chat && islandHovered && snap.durMs()>0
                    ? formatMediaTime(position)+" / "+formatMediaTime(snap.durMs()) : artist;
            status = new IslandStatus("music",track,subtitle,
                    snap.durMs()>0 ? (float)position/snap.durMs() : 0,false);
        }
        boolean expanded = event != null || status != null;
        boolean changed = islandTransition.update(event,second,status,dt);
        if (status!=null) {
            if (changed || Math.abs(meter.getValue()-status.progress())>.55f) meter.snapTo(status.progress());
            meter.setTarget(status.progress());
            meter.update(dt);
        }
        float pulse = islandTransition.progress();
        equalizerReveal.setTarget(playing ? 1 : 0);
        float equalizer = equalizerReveal.update(dt);
        float compactWidth = 68 + (playing ? 18 : 0);
        islandDetail.setTarget(expanded ? 1 : 0);
        islandWidth.setTarget(expanded ? 164 : compactWidth);
        islandHeight.setTarget(expanded ? 38 : 23);
        float w = Mth.clamp(islandWidth.update(dt), 68, 170);
        
        float row = Mth.clamp(islandHeight.update(dt), 20, 41);
        float extra = row * islandTransition.split() * Mth.clamp((row - 23) / 15, 0, 1);
        float h = row + extra;
        float detail = Mth.clamp(islandDetail.update(dt), 0, 1);
        // Reserve room for the clock and signal even at narrow screen widths.
        float fullWidth = w + ISLAND_SIDE * 2;
        sc = Math.min(sc * (.82f - .13f * detail), (ctx.getLogicalWidth()-10)/fullWidth);
        if (sc <= 0 || !Float.isFinite(sc)) {
            islandHovered = false;
            journal.reset();
            return;
        }
        float x = (ctx.getLogicalWidth() - w * sc) / 2f;
        float y = 4f;
        boolean signalHovered = false;
        islandHovered = false;
        if (chat) {
            journal.anchor(x,y,w*sc,h*sc,row*sc);
            float mx = ((float)mc.mouseHandler.xpos() / ctx.getPhysicalPixelsPerDp() - x) / sc;
            float my = ((float)mc.mouseHandler.ypos() / ctx.getPhysicalPixelsPerDp() - y) / sc;
            if (my >= 0 && my <= h) {
                islandHovered = mx >= 0 && mx <= w;
                signalHovered = mx > w + 2 && mx <= w + ISLAND_SIDE;
            }
        }
        islandFocus.setTarget(islandHovered ? 1 : 0);
        float focus = islandFocus.update(dt);
        if (!menu) {
            lastIslandBottomLogical = y + h * sc;
            lastBossIslandDrawMs = now;
        }
        ctx.pushTransform();
        ctx.scaleAround(x, y, sc, sc);
        float cy = y + h / 2;
        int primary = ColorUtil.lerp(scheme.primary(),0xffffffff,.19f);
        int accent = ColorUtil.lerp(islandTransition.previous().warning()?0xffff808c:primary,
                islandTransition.current().warning()?0xffff808c:primary,pulse);
        float corner = row * .5f;
        ctx.drawElevationShadow(x, y, w, h, corner, 2, ColorUtil.scaleAlpha(0xff000000, .65f * alpha));
        ctx.fillRoundedRect(x, y, w, h, corner, ColorUtil.scaleAlpha(0xff08090c, .97f * alpha));
        Frost.edge(ctx,x,y,w,corner,alpha,71);
        ctx.strokeRoundedRect(x, y, w, h, corner, .7f, ColorUtil.scaleAlpha(accent, (.28f + .36f * focus + .35f * (1-pulse)) * alpha));
        float minute = clockReveal.update(dt);
        if (minute < .99f) drawIslandLabel(ctx,lastClockLabel,x-21,cy-5*minute,9.5f,alpha*(1-minute));
        drawIslandLabel(ctx,clockLabel,x-21,cy+5*(1-minute),9.5f,alpha*minute);
        if (network) {
            pingReveal.setTarget(signalHovered ? 1 : 0);
            float ping = pingReveal.update(dt);
            if (ping > .01f) drawIslandLabel(ctx, signalLabel, x+w+20, cy+3*(1-ping), 8.5f, alpha*ping);
            if (ping < .99f) drawSignal(ctx, x+w+8, cy-3*ping, dt, signalLatency>220 ? 0xffffa26e : 0xffffffff, alpha*(1-ping));
        }
        ctx.pushScissor(x+4, y+1, w-8, h-2);
        var previous = islandTransition.previous();
        var current = islandTransition.current();
        if (pulse < 1 && previous.first() == null) {
            drawIslandPage(ctx,scheme,previous,x,cy-6*pulse,w,now,
                    alpha*islandTransition.outgoing(),focus,equalizer,false);
        }
        if (previous.first() != null || current.first() != null) {
            // The first row stays put as the second unfolds beneath it.
            float firstY = y + row / 2;
            drawSlotChange(ctx,scheme,previous.first(),current.first(),x,firstY,w,now,alpha);
            if (extra > 1) {
                float fade = alpha * Mth.clamp(extra / 18, 0, 1);
                ctx.fillPill(x+13,y+row-.4f,w-26,.8f,ColorUtil.scaleAlpha(0xffffffff,.15f*fade));
                ctx.pushScissor(x+4,y+row+1,w-8,extra-1);
                drawSlotChange(ctx,scheme,previous.second(),current.second(),x,firstY+row,w,now,fade);
                ctx.popScissor();
            }
        }
        if (current.first() == null) {
            drawIslandPage(ctx,scheme,current,x,cy+6*(1-pulse),w,now,
                    alpha*islandTransition.incoming(),focus,equalizer,true);
        }
        ctx.popScissor();
        ctx.popTransform();
    }

    private void drawSlotChange(PulseDrawContext ctx, M3ColorScheme scheme, IslandEvents.Event from,
                                IslandEvents.Event to, float x, float cy, float w, long now, float alpha) {
        if (from == to) {
            if (to != null) drawIslandSlot(ctx,scheme,to,x,cy,w,now,alpha);
            return;
        }
        float pulse = islandTransition.progress();
        if (from != null) {
            drawIslandSlot(ctx,scheme,from,x,cy-6*pulse,w,now,alpha*islandTransition.outgoing());
        }
        if (to != null) {
            drawIslandSlot(ctx,scheme,to,x,cy+6*(1-pulse),w,now,alpha*islandTransition.incoming());
        }
    }

    private void drawIslandPage(PulseDrawContext ctx, M3ColorScheme scheme, IslandTransition.Page page,
                                float x, float cy, float w, long now, float alpha, float focus,
                                float equalizer, boolean current) {
        if (alpha <= .01f) return;
        int primary = ColorUtil.lerp(scheme.primary(),0xffffffff,.19f);
        if (page == IslandTransition.Page.BRAND) {
            float start=x+(w-68-18*equalizer)*.5f;
            ThemeEmblemRenderer.drawW(ctx,scheme,start+13,cy,10+focus*1.5f,alpha);
            ctx.drawCenteredText("Workuta",start+40,cy,9.5f,ColorUtil.scaleAlpha(0xffffffff,alpha),true);
            if (equalizer>.01f) drawEqualizer(ctx,start+64,cy,now,primary,alpha*equalizer);
            return;
        }
        IslandStatus status = page.status();
        int accent = status.warning() ? 0xffff808c : primary;
        int tint = ColorUtil.scaleAlpha(accent,alpha);
        float progress = Mth.clamp(current ? meter.getValue() : status.progress(),0,1);
        switch (status.icon()) {
            case "music" -> {
                ThemeEmblemRenderer.drawW(ctx,scheme,x+16,cy,14,alpha);
                drawEqualizer(ctx,x+w-22,cy,now,accent,alpha);
            }
            case "health" -> ctx.drawHeart(x+16,cy,15,progress,tint,
                    ColorUtil.scaleAlpha(accent,.3f*alpha),ColorUtil.scaleAlpha(0xffffffff,.56f*alpha));
            default -> ModuleIcons.draw(ctx,status.icon(),x+16,cy,14,tint);
        }
        float available=Math.max(1,w-("music".equals(status.icon()) ? 62 : 47));
        ctx.drawBoldText(ctx.truncateText(status.title(),available,9,true),x+31,cy-12,9,ColorUtil.scaleAlpha(0xffffffff,alpha));
        ctx.drawText(ctx.truncateText(status.detail(),available,7.5f,false),x+31,cy+1,7.5f,tint);
        ctx.fillPill(x+31,cy+13,available,1.4f,ColorUtil.scaleAlpha(tint,.22f));
        if (progress>.01f) ctx.fillPill(x+31,cy+13,Math.max(1.4f,available*progress),1.4f,tint);
    }

    private static void drawEqualizer(PulseDrawContext ctx,float x,float cy,long now,int accent,float alpha) {
        ctx.beginSdfBatch();
        for (int i=0; i<5; i++) {
            float bar=4+7*Math.abs((float)Math.sin(now*.006+i*1.35));
            ctx.fillPill(x+3*i,cy-bar/2,1.8f,bar,ColorUtil.scaleAlpha(accent,alpha));
        }
        ctx.endSdfBatch();
    }

    private static void applyWindowEnterTransform(PulseDrawContext ctx, float x, float y, float w, float h, float vis) {
        float clamped = Math.max(0.0f, Math.min(1.06f, vis));
        float scale = 0.90f + 0.10f * clamped;
        float slideY = (1.0f - Math.min(1.0f, vis)) * 5.0f;
        ctx.translate(0.0f, slideY);
        ctx.scaleAround(x + w * 0.5f, y + h * 0.5f, scale, scale);
    }

    private float profileX, profileY, profileWidth, profileHeight;

    public boolean isProfileAt(float x, float y) {
        return x >= profileX && x < profileX + profileWidth && y >= profileY && y < profileY + profileHeight;
    }

    private static void hudSurface(PulseDrawContext ctx, M3ColorScheme scheme, float x, float y,
                                   float w, float h, float radius, float opacity, float alpha) {
        int base=ColorUtil.lerp(scheme.surfaceContainerLowest(),scheme.primary(),.11f);
        radius=Math.min(h*.45f,radius+1.5f);
        ctx.drawPanel(x,y,w,h,radius,base,opacity*.88f*alpha);
        ctx.strokeRoundedRect(x,y,w,h,radius,.65f,ColorUtil.scaleAlpha(scheme.onSurface(),.15f*alpha));
        // Two short, rounded reflections on opposite corners.
        int rim=ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.primary(),scheme.onSurface(),.57f),.68f*alpha);
        float len=Math.min(radius*.72f,6);
        ctx.fillPill(x+radius-1,y-.45f,len,1.2f,rim);
        ctx.fillPill(x+w-radius-len+1,y+h-.75f,len,1.2f,rim);
        ctx.fillPill(x-.45f,y+h-radius-len,1.2f,len,rim);
        ctx.fillPill(x+w-.75f,y+radius,1.2f,len,rim);
        Frost.edge(ctx,x,y,w,radius,alpha,Math.round(h * 3 + radius));
    }

    private void renderWatermark(
            PulseDrawContext ctx, Minecraft mc, M3ThemeManager theme, M3ColorScheme scheme,
            boolean expressive, float sc, float dt, float modAlpha, boolean preview
    ) {
        watermarkVisAnim.setTarget((isHudEnabled("Watermark") || preview) ? 1.0f : 0.0f);
        float vis = preview ? 1.0f : Math.max(0.0f, Math.min(1.06f, watermarkVisAnim.update(dt)));
        if (vis <= 0.02f) {
            return;
        }
        float alpha = Math.min(1.0f, vis) * modAlpha;
        float padH = expressive ? 6.5f : 5.5f;
        float pillH = expressive ? 24 : 21;
        float radius = Math.min(6, pillH * 0.32f);
        float brandSize = expressive ? 8.2f : 7.5f;
        float subSize = expressive ? 7.3f : 6.7f;
        float iconSize = expressive ? 14f : 12f;

        String brand = "WorkutaDLC";
        String userName = mc != null && mc.player != null ? mc.player.getName().getString() : "";
        if (userName.isEmpty() && mc != null && mc.player != null) {
            userName = mc.player.getName().getString();
        }
        if (userName.isEmpty()) {
            userName = "User";
        }
        NameProtectModule nameProtect = ModuleManager.getInstance().getNameProtect();
        if (nameProtect != null && nameProtect.isEnabled()) {
            userName = nameProtect.protectHudText(userName);
        }

        int rawFps = mc != null ? mc.getFps() : 144;
        watermarkFpsAnim.setTarget(rawFps);
        int shownFps = Math.max(0, Math.round(preview ? rawFps : watermarkFpsAnim.update(dt)));
        var info=mc!=null && mc.player!=null && mc.getConnection()!=null ? mc.getConnection().getPlayerInfo(mc.player.getUUID()) : null;
        String fpsText=shownFps+" fps   /   "+(info==null?"—":Math.max(0,info.getLatency()))+" ms";

        boolean showCoords = isHudOption("Coordinates");
        coordsVisAnim.setTarget(showCoords ? 1.0f : 0.0f);
        float cVis = preview ? (showCoords ? 1.0f : 0.0f) : Mth.clamp(coordsVisAnim.update(dt), 0.0f, 1.0f);
        String coordText = "";
        if ((showCoords || cVis > 0.03f) && mc != null && mc.player != null) {
            var pos = mc.player.blockPosition();
            double speed=mc.player.getDeltaMovement().horizontalDistance()*20;
            coordText=pos.getX()+"  "+pos.getY()+"  "+pos.getZ()+"    /    "+Math.round(speed*10)/10.0+" bps";
        } else if (showCoords || cVis > 0.03f) {
            coordText = "0, 64, 0";
        }

        float wBrand = ctx.measureBoldText(brand, brandSize);
        float wUser = ctx.measureBoldText(userName, subSize);
        float userPillW = wUser + 21.0f;
        float wFps = ctx.measureText(fpsText, subSize);
        float wCoords = coordText.isEmpty() ? 0.0f : ctx.measureText(coordText, subSize);
        float targetW=padH+iconSize+4.5f+wBrand+7.6f+userPillW+7.6f+wFps+padH;
        if(!coordText.isEmpty() && cVis>.03f) {
            float cw=wCoords+25,ch=19;
            var manager=HudDragManager.getInstance();
            float left=manager.resolveX("coordinates",cw*sc,ctx.getLogicalWidth());
            float top=manager.resolveY("coordinates",ch*sc,ctx.getLogicalHeight());
            if (mc != null && mc.gui != null) {
                top = manager.avoidChat(left,top,ch*sc,ctx.getLogicalHeight(),ctx.toLogicalY(1),
                        mc.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen);
            }
            manager.recordBounds("coordinates","XYZ / BPS",left,top,cw*sc,ch*sc);
            // Clip drifting flakes as well as the panel when it sits below a live chat.
            float boundary = manager.chatBottom(left,ctx.getLogicalHeight(),ctx.toLogicalY(1));
            boolean clipSnow = boundary > 0 && top > boundary && top - boundary < 40 * sc;
            if (clipSnow) ctx.pushScissor(0,boundary+1,ctx.getLogicalWidth(),ctx.getLogicalHeight()-boundary-1);
            ctx.pushTransform();
            ctx.scaleAround(left,top,sc,sc);
            hudSurface(ctx,scheme,left,top,cw,ch,6,theme.getEffectiveHudAlpha(),alpha*cVis);
            ctx.drawIcon(dev.workutadlc.render.PulseIcon.MOVEMENT,left+9,top+ch/2,9,ColorUtil.scaleAlpha(scheme.primary(),alpha*cVis));
            ctx.drawText(coordText,left+18,top+(ch-ctx.lineHeight(subSize))/2,subSize,ColorUtil.scaleAlpha(scheme.onSurface(),alpha*cVis));
            ctx.popTransform();
            if (clipSnow) ctx.popScissor();
        }
        watermarkWidthAnim.setTarget(targetW);
        float totalW = preview ? targetW : Math.max(48.0f, watermarkWidthAnim.update(dt));

        HudDragManager drag = HudDragManager.getInstance();
        float x = drag.resolveX("watermark", targetW * sc, ctx.getLogicalWidth());
        float y = drag.resolveY("watermark", pillH * sc, ctx.getLogicalHeight());
        drag.recordBounds("watermark", "Watermark", x, y, totalW * sc, pillH * sc);

        ctx.pushTransform();
        ctx.scaleAround(x, y, sc, sc);
        applyWindowEnterTransform(ctx, x, y, totalW, pillH, vis);
        boolean clipW = totalW < targetW - 0.5f;
        if (clipW) {
            ctx.pushScissor(x - 1.0f, y - 1.0f, totalW + 2.0f, pillH + 2.0f);
        }

        float cy = y + pillH * 0.5f;
        float cx = x + padH;
        float brandX = cx + iconSize + 4.5f;
        float dot1X = brandX + wBrand + 3.8f;
        float userPillX = dot1X + 3.8f;
        float dot2X = userPillX + userPillW + 3.8f;
        float fpsX = dot2X + 3.8f;

        profileX = x + (userPillX - x) * sc;
        profileY = y;
        profileWidth = userPillW * sc;
        profileHeight = pillH * sc;
        float cardAlpha = theme.getEffectiveHudAlpha();
        ctx.beginSdfBatch();
        if (expressive) {
            ctx.drawElevationShadow(x, y, totalW, pillH, radius, 1, ColorUtil.scaleAlpha(scheme.shadow(), alpha));
        }
        hudSurface(ctx, scheme, x, y, totalW, pillH, radius, cardAlpha, alpha);

        ctx.fillRoundedRect(cx-1,cy-iconSize/2-1,iconSize+2,iconSize+2,5,ColorUtil.scaleAlpha(scheme.primary(),.28f*alpha));
        ctx.fillPill(dot1X-.5f,cy-5,1,10,ColorUtil.scaleAlpha(scheme.onSurface(),.24f*alpha));
        ctx.fillPill(dot2X-.5f,cy-5,1,10,ColorUtil.scaleAlpha(scheme.onSurface(),.24f*alpha));
        ctx.endSdfBatch();
        ThemeEmblemRenderer.drawW(ctx,scheme,cx+iconSize/2,cy,iconSize,alpha);
        if(mc!=null && mc.player!=null) ctx.drawPlayerHead(resolveAvatarSkin(mc,mc.player),userPillX+2,cy-5.5f,11,ColorUtil.scaleAlpha(0xffffffff,alpha));

        ctx.beginTextBatch();
        ctx.drawBoldText(brand, brandX, cy - ctx.lineHeight(brandSize) * 0.5f, brandSize, ColorUtil.scaleAlpha(scheme.onSurface(), alpha));
        float subH = ctx.lineHeight(subSize);
        ctx.drawBoldText(userName, userPillX + 16.0f, cy - subH * 0.5f, subSize, ColorUtil.scaleAlpha(scheme.onPrimaryContainer(), alpha));
        int fpsCol = shownFps < 45
                ? ColorUtil.lerp(scheme.onSurfaceVariant(), scheme.error(), Mth.clamp((45.0f - shownFps) / 25.0f, 0.0f, 1.0f))
                : scheme.onSurfaceVariant();
        ctx.drawText(fpsText, fpsX, cy - subH * 0.5f, subSize, ColorUtil.scaleAlpha(fpsCol, alpha));
        ctx.endTextBatch();

        if (clipW) {
            ctx.popScissor();
        }
        ctx.popTransform();
    }

    private void renderArrayList(
            PulseDrawContext ctx, M3ColorScheme scheme, boolean expressive,
            float sc, float dt, float modAlpha, boolean preview
    ) {
        arrayListBuf.clear();
        for (Module m : ModuleManager.getInstance().getModules()) {
            if (m == this || !isCategoryVisibleInArrayList(m.getCategory())) {
                continue;
            }
            if (m.getToggleAnim().getValue() > 0.02f || (preview && arrayListBuf.size() < 4 && m.isEnabled())) {
                arrayListBuf.add(m);
            }
        }
        if (arrayListBuf.isEmpty() && preview) {
            for (Module m : ModuleManager.getInstance().getModules()) {
                if (m != this && isCategoryVisibleInArrayList(m.getCategory())) {
                    arrayListBuf.add(m);
                    if (arrayListBuf.size() >= 3) {
                        break;
                    }
                }
            }
        }
        boolean wantVisible = (isHudEnabled("ArrayList") && !arrayListBuf.isEmpty()) || preview;
        arrayListVisAnim.setTarget(wantVisible ? 1.0f : 0.0f);
        float listVis = preview ? 1.0f : Mth.clamp(arrayListVisAnim.update(dt), 0.0f, 1.0f);
        if (arrayListBuf.isEmpty() || listVis <= 0.02f) {
            if (!wantVisible) {
                arrayRowYAnims.clear();
            }
            return;
        }

        float fontSize = expressive ? 7.6f : 7.0f;
        float tagSize = fontSize - 1.0f;
        float pillH = expressive ? 15.0f : 13.0f;
        float gap = expressive ? 2.4f : 1.6f;
        float maxW = 48.0f;
        float totalH = 0.0f;
        arrayRowBuf.clear();
        for (int i = 0, n = arrayListBuf.size(); i < n; i++) {
            Module m = arrayListBuf.get(i);
            String name = m.getName();
            String keyTag = m.getBind().isBound() ? m.getBind().getKeyDisplayName() : "";
            float nameW = ctx.measureBoldText(name, fontSize);
            float keyTagW = keyTag.isEmpty() ? 0.0f : (ctx.measureText(keyTag, tagSize) + 5.0f);
            float pillW = 7.0f + nameW + (keyTagW > 0.0f ? 3.5f + keyTagW : 0.0f) + 7.5f;
            maxW = Math.max(maxW, pillW);
            float a = preview ? 1.0f : Math.min(1.0f, Math.max(0.0f, m.getToggleAnim().getValue()));
            totalH += (pillH + gap) * a;
            arrayRowBuf.add(new ArrayRow(m, name, keyTag, nameW, keyTagW, pillW,
                    preview ? 1.0f : Math.max(0.0f, Math.min(1.05f, m.getToggleAnim().getValue()))));
        }
        arrayRowBuf.sort((a, b) -> Float.compare(b.pillW(), a.pillW()));
        totalH = Math.max(pillH, totalH - gap);

        HudDragManager drag = HudDragManager.getInstance();
        float anchorX = drag.resolveX("arraylist", maxW * sc, ctx.getLogicalWidth());
        float anchorY = drag.resolveY("arraylist", totalH * sc, ctx.getLogicalHeight());
        boolean alignLeft = anchorX < (ctx.getLogicalWidth() - maxW * sc) * 0.5f;
        drag.recordBounds("arraylist", "ArrayList", anchorX, anchorY, maxW * sc, totalH * sc);

        // Compute smooth per-row Y offsets & prune stale row springs
        int rowCount = arrayRowBuf.size();
        if (arrayYOffsetsScratch.length < rowCount) {
            arrayYOffsetsScratch = new float[Math.max(32, rowCount)];
        }
        activeArrayIdsScratch.clear();
        float accY = 0.0f;
        for (int i = 0; i < rowCount; i++) {
            ArrayRow row = arrayRowBuf.get(i);
            String id = row.module().getId();
            activeArrayIdsScratch.add(id);
            final float targetOffset = accY;
            SpringAnimation yAnim = arrayRowYAnims.computeIfAbsent(id,
                    _ -> new SpringAnimation(targetOffset, SpringAnimation.SPATIAL_FAST));
            yAnim.setTarget(targetOffset);
            arrayYOffsetsScratch[i] = preview ? targetOffset : Math.max(0.0f, yAnim.update(dt));
            accY += (pillH + gap) * Math.min(1.0f, row.anim());
        }
        arrayRowYAnims.keySet().retainAll(activeArrayIdsScratch);

        ctx.pushTransform();
        ctx.scaleAround(anchorX, anchorY, sc, sc);

        double timeSec = System.currentTimeMillis() * 0.0022;
        float r = expressive ? 4.5f : 3.5f;
        float hudAlpha = M3ThemeManager.getInstance().getEffectiveHudAlpha();

        ctx.beginSdfBatch();
        for (int i = 0; i < rowCount; i++) {
            ArrayRow row = arrayRowBuf.get(i);
            float alpha = Math.max(0.0f, Math.min(1.0f, row.anim())) * modAlpha * listVis;
            float slideOffset = (1.0f - row.anim()) * 18.0f;
            float px = alignLeft ? anchorX - slideOffset : (anchorX + maxW - row.pillW() + slideOffset);
            float curY = anchorY + arrayYOffsetsScratch[i];

            float wave = (float) (0.5 + 0.5 * Math.sin(timeSec - i * 0.55));
            int stripeCol = ColorUtil.lerp(scheme.primary(), scheme.tertiary(), wave);
            int stripeBot = ColorUtil.lerp(scheme.tertiary(), scheme.primary(), wave);
            

            if (expressive) {
                ctx.drawElevationShadow(px, curY, row.pillW(), pillH, r, 1, ColorUtil.scaleAlpha(scheme.shadow(), alpha));
            }
            ctx.drawPanel(px, curY, row.pillW(), pillH, r, scheme.surfaceContainerLow(), hudAlpha * alpha);
            if (i == 0) Frost.edge(ctx,px,curY,row.pillW(),r,alpha);
            ctx.strokePanel(px, curY, row.pillW(), pillH, r, 0.55f, ColorUtil.scaleAlpha(scheme.outlineVariant(), 0.42f * alpha));
            ctx.fillRoundedRectGradientV(
                    alignLeft ? px + 2.2f : px + row.pillW() - 4.0f, curY + 3.0f, 1.9f, pillH - 6.0f, 0.95f,
                    ColorUtil.scaleAlpha(stripeCol, alpha),
                    ColorUtil.scaleAlpha(stripeBot, alpha)
            );
            if (!row.keyTag().isEmpty()) {
                float tx = alignLeft ? px + 7.0f : px + 6.5f;
                float tagX = tx + row.nameW() + 3.5f;
                ctx.fillRoundedRect(tagX, curY + (pillH - 9.2f) * 0.5f, row.keyTagW(), 9.2f, 2,
                        ColorUtil.scaleAlpha(scheme.surfaceContainerHighest(), 0.72f * alpha));
            }
        }
        ctx.endSdfBatch();

        // Split bold and regular text passes so the text batch flushes only twice total instead of per-row
        float textLineH = ctx.lineHeight(fontSize);
        float tagLineH = ctx.lineHeight(tagSize);
        ctx.beginTextBatch();
        for (int i = 0; i < rowCount; i++) {
            ArrayRow row = arrayRowBuf.get(i);
            float alpha = Math.max(0.0f, Math.min(1.0f, row.anim())) * modAlpha * listVis;
            float slideOffset = (1.0f - row.anim()) * 18.0f;
            float px = alignLeft ? anchorX - slideOffset : (anchorX + maxW - row.pillW() + slideOffset);
            float curY = anchorY + arrayYOffsetsScratch[i];
            float textY = curY + (pillH - textLineH) * 0.5f;
            float tx = alignLeft ? px + 7.0f : px + 6.5f;
            ctx.drawBoldText(row.name(), tx, textY, fontSize, ColorUtil.scaleAlpha(scheme.onSurface(), alpha));
        }
        for (int i = 0; i < rowCount; i++) {
            ArrayRow row = arrayRowBuf.get(i);
            if (row.keyTag().isEmpty()) continue;
            float alpha = Math.max(0.0f, Math.min(1.0f, row.anim())) * modAlpha * listVis;
            float slideOffset = (1.0f - row.anim()) * 18.0f;
            float px = alignLeft ? anchorX - slideOffset : (anchorX + maxW - row.pillW() + slideOffset);
            float curY = anchorY + arrayYOffsetsScratch[i];
            float tx = alignLeft ? px + 7.0f : px + 6.5f;
            float tagX = tx + row.nameW() + 3.5f;
            ctx.drawCenteredText(row.keyTag(), tagX + row.keyTagW() * 0.5f, curY + pillH * 0.5f + 0.1f, tagSize,
                    ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), alpha), false);
        }
        ctx.endTextBatch();

        ctx.popTransform();
    }

    private void renderTargetHud(PulseDrawContext ctx, Minecraft mc, M3ColorScheme scheme, float sc, float dt, float modAlpha, boolean preview) {
        long now = System.currentTimeMillis();
        boolean moduleWantsTarget = isHudEnabled("Target HUD") && trackedTarget != null;
        boolean shouldShow = moduleWantsTarget || preview;
        targetVisAnim.setTarget(shouldShow ? 1.0f : 0.0f);
        float vis = preview ? 1.0f : Math.max(0.0f, Math.min(1.08f, targetVisAnim.update(dt)));

        if (trackedTarget != null) {
            HealthResolver.ResolvedHealth resolvedHp = HealthResolver.resolve(trackedTarget);
            int tid = trackedTarget.getId();
            float hpRatio = resolvedHp.ratio();
            if (tid != cachedTargetId) {
                cachedTargetId = tid;
                targetSwitchAnim.snapTo(0.93f);
                targetSwitchAnim.setTarget(1.0f);
                targetHpAnim.snapTo(hpRatio);
                targetDamageTrailAnim.snapTo(hpRatio);
                targetDisplayHpAnim.snapTo(resolvedHp.health());
                targetDisplayAbsAnim.snapTo(resolvedHp.absorption());
                targetAbsVisAnim.snapTo(0);
                targetHurtAnim.snapTo(0.0f);
                lastTargetHp = resolvedHp.health();
                lastTargetDmgMs = now;
            } else if (trackedTarget.hurtTime > 0 || (lastTargetHp >= 0.0f && resolvedHp.health() < lastTargetHp - 0.1f)) {
                targetHurtAnim.snapTo(1.0f);
                lastTargetDmgMs = now;
            }
            lastTargetHp = resolvedHp.health();
            cachedTargetHp = resolvedHp.health();
            cachedTargetMaxHp = resolvedHp.maxHealth();
            cachedTargetAbs = resolvedHp.absorption();
            cachedTargetFriend = FriendManager.getInstance().isFriend(trackedTarget);
            cachedTargetName = trackedTarget.getName().getString();
            NameProtectModule npTarget = ModuleManager.getInstance().getNameProtect();
            if (npTarget != null && npTarget.isEnabled()) {
                cachedTargetName = npTarget.protectHudText(cachedTargetName);
            }
            cachedTargetDist = mc != null && mc.player != null ? mc.player.distanceTo(trackedTarget) : 3.2f;
            if (trackedTarget instanceof Avatar || trackedTarget instanceof ClientAvatarEntity) {
                cachedTargetSkin = resolveAvatarSkin(mc, trackedTarget);
                cachedTargetMobIcon = ItemStack.EMPTY;
                cachedMobIconEntityId = Integer.MIN_VALUE;
            } else {
                cachedTargetSkin = null;
                if (cachedMobIconEntityId != tid) {
                    cachedMobIconEntityId = tid;
                    cachedTargetMobIcon = resolveMobIconStack(trackedTarget);
                }
            }
        } else if (preview && cachedTargetName.isEmpty()) {
            cachedTargetName = (mc != null && mc.player != null) ? mc.player.getName().getString() : "WorkutaDLC Target";
            NameProtectModule npPreview = ModuleManager.getInstance().getNameProtect();
            if (npPreview != null && npPreview.isEnabled()) {
                cachedTargetName = npPreview.protectHudText(cachedTargetName);
            }
            cachedTargetHp = 16.5f;
            cachedTargetMaxHp = 20.0f;
            cachedTargetAbs = 4.0f;
            cachedTargetDist = 3.2f;
            cachedTargetFriend = false;
            cachedTargetSkin = (mc != null && mc.player != null) ? resolveAvatarSkin(mc, mc.player) : null;
            cachedTargetMobIcon = ItemStack.EMPTY;
            cachedMobIconEntityId = Integer.MIN_VALUE;
        }

        if (vis <= 0.02f || (!shouldShow && cachedTargetName.isEmpty())) {
            if (vis <= 0.02f && !moduleWantsTarget) {
                cachedTargetId = Integer.MIN_VALUE;
                cachedMobIconEntityId = Integer.MIN_VALUE;
                cachedTargetName = "";
                cachedTargetSkin = null;
                cachedTargetMobIcon = ItemStack.EMPTY;
                lastTargetHp = -1.0f;
            }
            return;
        }

        float hp = preview && trackedTarget == null ? 16.5f : cachedTargetHp;
        float maxHp = preview && trackedTarget == null ? 20.0f : cachedTargetMaxHp;
        float abs = preview && trackedTarget == null ? 4.0f : cachedTargetAbs;
        float hpRatio = Mth.clamp(hp / Math.max(1.0f, maxHp), 0.0f, 1.0f);

        targetHpAnim.setTarget(hpRatio);
        float animHpRatio = preview ? hpRatio : Mth.clamp(targetHpAnim.update(dt), 0.0f, 1.0f);

        if (hpRatio > targetDamageTrailAnim.getValue() || now - lastTargetDmgMs > 180L) {
            targetDamageTrailAnim.setTarget(hpRatio);
        }
        float trailRatio = preview ? hpRatio : Mth.clamp(targetDamageTrailAnim.update(dt), animHpRatio, 1.0f);

        targetHurtAnim.setTarget(0.0f);
        float hurt = preview ? 0.0f : Mth.clamp(targetHurtAnim.update(dt), 0.0f, 1.0f);

        targetSwitchAnim.setTarget(1.0f);
        float swScale = preview ? 1.0f : Mth.clamp(targetSwitchAnim.update(dt), 0.90f, 1.06f);

        targetDisplayHpAnim.setTarget(hp);
        targetDisplayAbsAnim.setTarget(abs);
        float shownHp = preview ? hp : Math.max(0.0f, targetDisplayHpAnim.update(dt));
        float shownAbs = preview ? abs : Math.max(0.0f, targetDisplayAbsAnim.update(dt));

        boolean hasAbs = abs > 0.05f || shownAbs > 0.05f;
        targetAbsVisAnim.setTarget(abs > 0.05f ? 1.0f : 0.0f);
        float absVis = Mth.clamp(targetAbsVisAnim.update(dt), 0.0f, 1.0f);

        float cardW = 160, headerH = 28, gap = 4, handsH = 19, armorH = 23, bonusW = 33;
        float cardH = handsH + headerH + armorH + 2 * gap;
        // Reserve the side badge so gaining absorption never moves the main card.
        float boundsW = cardW + gap + bonusW;
        HudDragManager drag = HudDragManager.getInstance();
        float x = drag.resolveX("target_hud", boundsW * sc, ctx.getLogicalWidth());
        float top = drag.resolveY("target_hud", cardH * sc, ctx.getLogicalHeight());
        drag.recordBounds("target_hud", "Target HUD", x, top, boundsW * sc, cardH * sc);
        float y = top + handsH + gap;

        float alpha = Math.max(0.0f, Math.min(1.0f, vis)) * modAlpha;
        float enterScale = (0.84f + 0.16f * vis) * swScale * (1.0f + 0.024f * hurt);
        boolean isFriend = cachedTargetFriend && !preview;

        ctx.pushTransform();
        ctx.scaleAround(x, top, sc, sc);
        ctx.scaleAround(x + cardW * 0.5f, top + cardH * 0.5f, enterScale, enterScale);

        float boxSize = 18, boxX = x + 6, boxY = y + 5;
        var theme = M3ThemeManager.getInstance();
        boolean dark = theme.isDarkMode();
        int accent = isFriend ? FriendManager.FRIEND_COLOR : dark ? 0xFF8AD4FF : 0xFF075E92;
        int gold = dark ? GOLD_HEART_LIGHT : GOLD_HEART_OUTLINE;
        String rawName = cachedTargetName.isEmpty() ? "WorkutaDLC" : cachedTargetName;
        String distance = Math.round((preview && trackedTarget == null ? 3.2f : cachedTargetDist)*10) / 10f + " m";
        String health = formatAbsorptionHp(shownHp);
        float hpSize = Math.min(11, 36 * 11 / Math.max(1, ctx.measureBoldText(health, 11)));
        float hpWidth = ctx.measureBoldText(health, hpSize);
        float hpX = x + cardW - 6 - hpWidth;
        float barX = boxX + boxSize + 6, barY = y + 19, barH = 2.5f;
        float barW = hpX - 7 - barX;
        float distanceX = barX + barW - ctx.measureText(distance, 7);
        String displayName = ctx.truncateText(rawName, distanceX - barX - 4, 9, true);

        // The gold readout always gives the full absorption value, even when the icons are capped.
        var hearts = computeGoldenHearts(shownAbs, 3);
        int heartCount = hearts.overflowHearts() > 0 ? 1 : hearts.visibleSlots();
        boolean bonus = hasAbs && absVis > .05f && heartCount > 0;
        String extra = "+" + formatAbsorptionHp(shownAbs);
        float bonusX = x + cardW + gap - 4 * (1 - absVis);
        float armorY = y + headerH + gap;
        float opacity = theme.getEffectiveHudAlpha();
        ctx.beginSdfBatch();
        ctx.drawElevationShadow(x, y, cardW, headerH, 5, 1, ColorUtil.scaleAlpha(scheme.shadow(), alpha * .65f));
        hudSurface(ctx, scheme, x, y, cardW, headerH, 4, opacity, alpha);
        hudSurface(ctx, scheme, x, top, 38, handsH, 4, opacity, alpha);
        hudSurface(ctx, scheme, x, armorY, 70, armorH, 4, opacity, alpha);
        ctx.fillPill(barX, barY, barW, barH, ColorUtil.scaleAlpha(scheme.onSurface(), alpha * .16f));
        if (trailRatio > animHpRatio + 0.005f) {
            float trailW = Math.min(barW, Math.max(barH, barW * trailRatio));
            int trailCol = hurt > 0.03f ? ColorUtil.lerp(scheme.error(), 0xFFFFFFFF, 0.25f * hurt) : scheme.error();
            ctx.fillPill(barX, barY, trailW, barH, ColorUtil.scaleAlpha(trailCol, (0.52f + 0.28f * hurt) * alpha));
        }
        int barLeft = ColorUtil.lerp(scheme.error(), accent, Mth.clamp(animHpRatio / .30f, 0, 1));
        int barRight = ColorUtil.lerp(barLeft, scheme.onSurface(), .18f);
        if (animHpRatio > 0.005f) {
            float fillW = Math.min(barW, Math.max(barH, barW * animHpRatio));
            ctx.fillRoundedRectGradientH(barX, barY, fillW, barH, barH * 0.5f,
                    ColorUtil.scaleAlpha(barLeft, alpha), ColorUtil.scaleAlpha(barRight, alpha));
        }
        if (bonus) {
            hudSurface(ctx, scheme, bonusX, y, bonusW, headerH, 4, opacity, alpha * absVis);
            for (int i = 0; i < heartCount; i++) {
                float fill = i < hearts.fullHearts() ? 1 : .5f;
                float t = Mth.clamp((absVis - .13f * i) / .74f, 0, 1);
                if (t <= .01f) continue;
                float pop = t + .38f * (float) Math.sin(Math.PI * t);
                float cx = bonusX + bonusW / 2 + (i - (heartCount - 1) * .5f) * 9;
                ctx.drawHeart(cx, y + 9 + 4 * (1 - pop), 7 * pop, fill,
                        ColorUtil.scaleAlpha(GOLD_HEART_LIGHT, alpha * t),
                        ColorUtil.scaleAlpha(GOLD_HEART_OUTLINE, alpha * t),
                        ColorUtil.scaleAlpha(0xFFFFF6B0, alpha * absVis));
            }
        }
        ctx.endSdfBatch();

        boolean renderedAvatar = false;
        PlayerSkin skin = (trackedTarget != null && (trackedTarget instanceof Avatar || trackedTarget instanceof ClientAvatarEntity))
                ? cachedTargetSkin : (preview && mc != null && mc.player != null ? resolveAvatarSkin(mc, mc.player) : cachedTargetSkin);
        if (skin != null) {
            float headPulse = 1.0f - 0.06f * hurt;
            int tint = hurt > 0.05f
                    ? ColorUtil.lerp(0xFFFFFFFF, scheme.error(), 0.50f * hurt)
                    : 0xFFFFFFFF;
            float headSize = boxSize * headPulse;
            ctx.drawPlayerHead(skin, boxX + (boxSize - headSize) * 0.5f, boxY + (boxSize - headSize) * 0.5f,
                    headSize, ColorUtil.scaleAlpha(tint, alpha));
            renderedAvatar = true;
        } else if (!cachedTargetMobIcon.isEmpty()) {
            float eggSize = boxSize * (1.0f - 0.06f * hurt);
            ctx.drawItem(cachedTargetMobIcon, boxX + (boxSize - eggSize) * 0.5f, boxY + (boxSize - eggSize) * 0.5f, eggSize);
            renderedAvatar = true;
        }

        ctx.beginTextBatch();
        if (!renderedAvatar) {
            String initial = rawName.isEmpty() ? "?" : rawName.substring(0, 1).toUpperCase(Locale.ROOT);
            ctx.drawCenteredText(initial, boxX + boxSize * 0.5f, boxY + boxSize * 0.5f, 11.5f,
                    ColorUtil.scaleAlpha(scheme.onPrimaryContainer(), alpha), true);
        }
        ctx.drawBoldText(displayName, barX, y + 4, 9, ColorUtil.scaleAlpha(isFriend ? accent : scheme.onSurface(), alpha));
        ctx.drawText(distance, distanceX, y + 6, 7, ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), alpha));
        ctx.drawCenteredText(health, hpX+hpWidth/2, y+headerH/2, hpSize, ColorUtil.scaleAlpha(accent, alpha), true);
        if (bonus) {
            ctx.drawCenteredText(ctx.truncateText(extra, 25, 8, true), bonusX + bonusW / 2, y + 19, 8,
                    ColorUtil.scaleAlpha(gold, alpha * absVis), true);
        }
        ctx.endTextBatch();
        if (isFriend) ctx.drawIcon(PulseIcon.FRIENDS, boxX + boxSize-2, boxY + boxSize-2, 10, ColorUtil.scaleAlpha(accent,alpha));
        LivingEntity model = trackedTarget != null ? trackedTarget : preview && mc != null ? mc.player : null;
        for (int i = 0; i < TARGET_GEAR.length; i++) {
            boolean armor = i < ARMOR_SLOTS.length;
            float sx = x + 4 + (armor ? i : i - ARMOR_SLOTS.length) * 16;
            float sy = armor ? armorY : top;
            ItemStack item = model == null ? ItemStack.EMPTY : model.getItemBySlot(TARGET_GEAR[i]);
            ctx.fillRoundedRect(sx, sy+3, 14, 14, 3, ColorUtil.scaleAlpha(scheme.onSurface(), alpha * .08f));
            if (item.isEmpty()) {
                ctx.fillPill(sx+5, sy+9.25f, 4, 1.5f, ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), alpha * .48f));
            } else if (alpha > .1f) {
                ctx.drawItem(item, sx+1, sy+4, 12);
                if (armor && item.isDamageableItem() && item.getMaxDamage() > 0) {
                    float remaining = Mth.clamp(1f - (float) item.getDamageValue() / item.getMaxDamage(), 0, 1);
                    int color = remaining <= .2f ? 0xFFFF6475 : remaining <= .5f ? 0xFFFFBF52 : 0xFF66E4AF;
                    ctx.fillPill(sx+1, sy+18, 12, 1.8f, ColorUtil.scaleAlpha(scheme.onSurface(), alpha * .22f));
                    if (remaining > 0) ctx.fillPill(sx+1, sy+18, Math.max(1, 12 * remaining), 1.8f,
                            ColorUtil.scaleAlpha(color, alpha));
                }
            }
        }
        ctx.popTransform();
    }

    private static PlayerSkin resolveAvatarSkin(Minecraft mc, LivingEntity entity) {
        if (entity instanceof ClientAvatarEntity cae) {
            return cae.getSkin();
        }
        if (entity instanceof Player player && mc != null && mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(player.getUUID());
            if (info != null) {
                return info.getSkin();
            }
        }
        return null;
    }

    private static ItemStack resolveMobIconStack(LivingEntity entity) {
        if (entity == null) {
            return ItemStack.EMPTY;
        }
        EntityType<?> type = entity.getType();
        Optional<Holder<Item>> egg = SpawnEggItem.byId(type);
        if (egg.isPresent()) {
            return new ItemStack(egg.get());
        }
        ItemStack pick = entity.getPickResult();
        if (pick != null && !pick.isEmpty()) {
            return pick;
        }
        if (type == EntityTypes.ENDER_DRAGON) {
            return new ItemStack(Items.DRAGON_HEAD);
        }
        if (type == EntityTypes.WITHER) {
            return new ItemStack(Items.WITHER_SKELETON_SKULL);
        }
        if (type == EntityTypes.ARMOR_STAND) {
            return new ItemStack(Items.ARMOR_STAND);
        }
        if (type == EntityTypes.IRON_GOLEM) {
            return new ItemStack(Items.IRON_BLOCK);
        }
        if (type == EntityTypes.SNOW_GOLEM) {
            return new ItemStack(Items.CARVED_PUMPKIN);
        }
        return ItemStack.EMPTY;
    }

    private void renderPotionHud(PulseDrawContext ctx, Minecraft mc, M3ColorScheme scheme, boolean expressive, float sc, float dt, float modAlpha, boolean preview) {
        boolean compact = !expressive;
        float textSize = compact ? 6.8f : 7.3f;
        float durSize = compact ? 6.0f : 6.4f;
        float iconSize = compact ? 9.5f : 11.0f;
        float rowH = compact ? 14 : 16;
        float headerH = compact ? 16 : 19;

        int effects = mc != null && mc.player != null ? mc.player.getActiveEffects().size() : 0;
        if (effectsDirty || effectsPreview != preview || effectsDpi != ctx.getPhysicalPixelsPerDp() || effectCount != effects) {
            effectsDirty = false;
            effectsPreview = preview;
            effectsDpi = ctx.getPhysicalPixelsPerDp();
            effectCount = effects;
            livePosScratch.clear();
            liveNegScratch.clear();
            if (mc != null && mc.player != null) {
                liveEffectsScratch.clear();
                liveEffectsScratch.addAll(mc.player.getActiveEffects());
                liveEffectsScratch.sort(Comparator.comparingInt(MobEffectInstance::getDuration));
                for (int i = 0; i < liveEffectsScratch.size(); i++) {
                    MobEffectInstance inst = liveEffectsScratch.get(i);
                    Holder<MobEffect> holder = inst.getEffect();
                    String baseName = holder.value().getDisplayName().getString();
                    String amp = romanAmplifier(inst.getAmplifier());
                    String fullName = amp.isEmpty() ? baseName : baseName + " " + amp;
                    String dur = formatDuration(inst.getDuration(), inst.isInfiniteDuration());
                    float durW = ctx.measureBoldText(dur, durSize) + 7.0f;
                    boolean exp = !inst.isInfiniteDuration() && inst.getDuration() > 0 && inst.getDuration() <= 200;
                    MobEffectCategory cat = holder.value().getCategory();
                    int effCol = 0xFF000000 | holder.value().getColor();
                    PotionRow row = new PotionRow(holder, fullName, dur, durW, cat, exp, effCol);
                    if (cat == MobEffectCategory.HARMFUL) {
                        liveNegScratch.add(row);
                    } else {
                        livePosScratch.add(row);
                    }
                }
            }
            if (livePosScratch.isEmpty() && liveNegScratch.isEmpty() && preview) {
                livePosScratch.add(new PotionRow(MobEffects.SPEED, "Speed II", "1:45", ctx.measureBoldText("1:45", durSize) + 7.0f, MobEffectCategory.BENEFICIAL, false, 0xFF33EBFF));
                livePosScratch.add(new PotionRow(MobEffects.STRENGTH, "Strength II", "0:08", ctx.measureBoldText("0:08", durSize) + 7.0f, MobEffectCategory.BENEFICIAL, true, 0xFFFFC700));
                liveNegScratch.add(new PotionRow(MobEffects.POISON, "Poison I", "0:12", ctx.measureBoldText("0:12", durSize) + 7.0f, MobEffectCategory.HARMFUL, true, 0xFF87A363));
            }
        }

        boolean hasLive = !livePosScratch.isEmpty() || !liveNegScratch.isEmpty();
        posRows.update(livePosScratch,preview,dt);
        negRows.update(liveNegScratch,preview,dt);
        potionVisAnim.setTarget(isHudEnabled("Potion HUD") && hasLive ? 1 : 0);
        float vis = preview ? 1 : Mth.clamp(potionVisAnim.update(dt),0,1.06f);
        if (vis <= .02f || (posRows.isEmpty() && negRows.isEmpty())) {
            if (!preview && vis <= .02f && potionVisAnim.getTarget() == 0) {
                if (!posRows.isEmpty()) posRows.clear();
                if (!negRows.isEmpty()) negRows.clear();
            }
            return;
        }
        float alpha = Math.min(1,vis)*modAlpha;
        float negativeAlpha = alpha * negRows.sectionVisibility();
        float negHeaderH = negRows.sectionVisibility() * (compact ? 11f : 12f);
        float sectionGap = 2.5f*posRows.sectionVisibility()*negRows.sectionVisibility();
        String negativeLabel = PulseLocalization.ui("Вредные", "Negative");
        float pad = compact ? 5.0f : 6.0f;

        float maxW = ctx.measureText(PulseLocalization.ui("Эффекты", "Effects"), 8.5f) + 36;
        if (!negRows.isEmpty()) {
            maxW = Math.max(maxW, ctx.measureBoldText(negativeLabel, 6.2f) + 24.0f);
        }
        for (int i = 0; i < posRows.size(); i++) {
            PotionRow r = posRows.get(i);
            float w = iconSize + 7.0f + ctx.measureText(r.name(), textSize) + 8.0f + r.durW() + 1.0f;
            maxW = Math.max(maxW, w);
        }
        for (int i = 0; i < negRows.size(); i++) {
            PotionRow r = negRows.get(i);
            float w = iconSize + 7.0f + ctx.measureBoldText(r.name(), textSize) + 8.0f + r.durW() + 1.0f;
            maxW = Math.max(maxW, w);
        }

        float targetCardW = Math.min(168.0f, maxW + pad * 2.0f);
        float targetCardH = pad + headerH + 3.5f
                + posRows.extent() * rowH + sectionGap + negHeaderH + negRows.extent() * rowH
                + pad;
        potionWidthAnim.setTarget(targetCardW);
        potionHeightAnim.setTarget(targetCardH);
        float cardW = preview ? targetCardW : Math.max(54.0f, potionWidthAnim.update(dt));
        float cardH = preview ? targetCardH : Math.max(24.0f, potionHeightAnim.update(dt));

        HudDragManager drag = HudDragManager.getInstance();
        float x = drag.resolveX("potion_hud", targetCardW * sc, ctx.getLogicalWidth());
        float y = drag.resolveY("potion_hud", targetCardH * sc, ctx.getLogicalHeight());
        drag.recordBounds("potion_hud", "Potion HUD", x, y, cardW * sc, cardH * sc);

        ctx.pushTransform();
        ctx.scaleAround(x, y, sc, sc);
        applyWindowEnterTransform(ctx, x, y, cardW, cardH, vis);
        boolean clipBox = cardH < targetCardH - 0.5f || cardW < targetCardW - 0.5f;
        if (clipBox) {
            ctx.pushScissor(x - 1.0f, y - 1.0f, cardW + 2.0f, cardH + 2.0f);
        }

        M3ThemeManager theme = M3ThemeManager.getInstance();
        boolean dark = theme.isDarkMode();
        float hudAlpha = theme.getEffectiveHudAlpha();
        int negAccent = dark ? 0xFFEF4444 : 0xFFDC2626;
        int negText = dark ? 0xFFFF7878 : 0xFFB91C1C;
        int negBg = dark ? 0xFF5A1616 : 0xFFFEE2E2;

        double nowSec = System.currentTimeMillis() * 0.0055;
        float expPulse = 0.65f + 0.35f * (float) Math.sin(nowSec * 1.4);

        float radius = compact ? 5.0f : 7.0f;
        float curY = y + pad;
        float headerCy = curY + headerH * 0.5f;
        String countBadge = String.valueOf(posRows.count() + negRows.count());
        float cbW = Math.max(12.0f, ctx.measureBoldText(countBadge, 6.2f) + 6.0f);
        boolean onlyNeg = posRows.isEmpty() && !negRows.isEmpty();
        float posY = y + pad + headerH + 3.5f;
        float negY = posY + posRows.extent()*rowH + sectionGap + negHeaderH;

        ctx.beginSdfBatch();
        ctx.drawElevationShadow(x, y, cardW, cardH, radius, 1, ColorUtil.scaleAlpha(scheme.shadow(), alpha));
        hudSurface(ctx, scheme, x, y, cardW, cardH, radius, hudAlpha, alpha);
        ctx.fillPill(x+pad+16,headerCy-5,1,10,ColorUtil.scaleAlpha(scheme.onSurface(),.23f*alpha));
        ctx.fillRoundedRect(x+pad-2,headerCy-7,14,14,5,ColorUtil.scaleAlpha(scheme.primary(),alpha));
        int effectInk = ColorUtil.scaleAlpha(scheme.onPrimary(), alpha);
        ctx.strokeCircle(x + pad + 5, headerCy, 4, 1, effectInk);
        ctx.fillRect(x + pad + 4.5f, headerCy - 2.5f, 1, 3, effectInk);
        ctx.fillRect(x + pad + 5, headerCy, 2, 1, effectInk);
        ctx.fillPill(x + cardW - pad - cbW, headerCy - 5.0f, cbW, 10.0f,
                ColorUtil.scaleAlpha(onlyNeg ? negBg : scheme.primaryContainer(), alpha));
        curY += headerH + 1.5f;
        ctx.fillPill(x + pad, curY, cardW - pad * 2.0f, 0.8f, ColorUtil.scaleAlpha(scheme.outlineVariant(), 0.45f * alpha));
        curY += 2.0f;

        for (int i = 0; i < posRows.size(); i++) {
            PotionRow r = posRows.get(i);
            curY = posY + posRows.y(i)*rowH;
            float ra = alpha * posRows.alpha(i);
            float cy = curY + rowH * 0.5f;
            int effTint = ColorUtil.lerp(r.effectColor(), scheme.primary(), 0.35f);
            ctx.fillPill(x + pad + (1.0f - posRows.alpha(i)) * -7.0f, curY + 2.2f, 1.5f, rowH - 4.4f, ColorUtil.scaleAlpha(effTint, 0.90f * ra));
            float durW = r.durW();
            int durBg = r.expiring()
                    ? ColorUtil.lerp(scheme.tertiaryContainer(), scheme.errorContainer(), expPulse * 0.55f)
                    : scheme.surfaceContainerHighest();
            float dx = x + cardW - pad - durW - (1.0f - posRows.alpha(i)) * 7.0f;
            ctx.fillRoundedRect(dx, cy - 5.0f, durW, 10.0f, 3, ColorUtil.scaleAlpha(durBg, ra));
        }

        if (!negRows.isEmpty()) {
            curY = negY - negHeaderH - sectionGap;
            if (!posRows.isEmpty()) {
                curY += sectionGap * .4f;
                ctx.fillPill(x + pad, curY, cardW - pad * 2.0f, 0.7f, ColorUtil.scaleAlpha(negAccent, 0.42f * alpha));
                curY += sectionGap * .6f;
            }
            float negHeaderCy = negY - negHeaderH * 0.5f;
            ctx.fillCircle(x + pad + 2.2f, negHeaderCy, 1.8f, ColorUtil.scaleAlpha(negAccent, expPulse * negativeAlpha));
            String negCount = String.valueOf(negRows.count());
            float ncbW = Math.max(11.0f, ctx.measureBoldText(negCount, 5.7f) + 5.5f);
            ctx.fillPill(x + cardW - pad - ncbW, negHeaderCy - 4.2f, ncbW, 8.4f, ColorUtil.scaleAlpha(negBg, 0.90f * negativeAlpha));

            for (int i = 0; i < negRows.size(); i++) {
                PotionRow r = negRows.get(i);
                curY = negY + negRows.y(i)*rowH;
                float ra = alpha * negRows.alpha(i);
                float cy = curY + rowH * 0.5f;
                ctx.fillRoundedRect(x + pad, curY + 0.8f, cardW - pad * 2.0f, rowH - 1.6f, 5.5f,
                        ColorUtil.scaleAlpha(negBg, 0.34f * ra));
                ctx.fillPill(x + pad + 1.0f, curY + 2.2f, 1.5f, rowH - 4.4f, ColorUtil.scaleAlpha(negAccent, 0.92f * ra));
                float durW = r.durW();
                float dx = x + cardW - pad - durW - (1.0f - negRows.alpha(i)) * 7.0f;
                ctx.fillRoundedRect(dx, cy - 5.0f, durW, 10.0f, 3, ColorUtil.scaleAlpha(negBg, 0.92f * ra));
            }
        }
        ctx.endSdfBatch();

        // Draw vanilla MobEffect sprite icons cleanly outside SDF/text batches
        float iconX = x + pad + 3.0f;
        for (int i = 0; i < posRows.size(); i++) {
            PotionRow r = posRows.get(i);
            curY = posY + posRows.y(i)*rowH;
            float ra = alpha * posRows.alpha(i);
            float slide = (1.0f - posRows.alpha(i)) * -7.0f;
            float cy = curY + rowH * 0.5f;
            ctx.drawMobEffectIcon(r.effect(), iconX + slide, cy - iconSize * 0.5f, iconSize, ColorUtil.scaleAlpha(0xFFFFFFFF, ra));
        }
        if (!negRows.isEmpty()) {
            for (int i = 0; i < negRows.size(); i++) {
                PotionRow r = negRows.get(i);
                curY = negY + negRows.y(i)*rowH;
                float ra = alpha * negRows.alpha(i);
                float slide = (1.0f - negRows.alpha(i)) * -7.0f;
                float cy = curY + rowH * 0.5f;
                ctx.drawMobEffectIcon(r.effect(), iconX + slide, cy - iconSize * 0.5f, iconSize, ColorUtil.scaleAlpha(0xFFFFFFFF, ra));
            }
        }

        // Batch bold text separately from regular text -> 2 atlas flushes total instead of 2*N!
        ctx.beginTextBatch();
        ctx.drawText(PulseLocalization.ui("Эффекты", "Effects"), x + pad + 21, headerCy - ctx.lineHeight(8.5f) / 2, 8.5f,
                ColorUtil.scaleAlpha(onlyNeg ? negAccent : scheme.primary(), alpha));
        ctx.drawCenteredText(countBadge, x + cardW - pad - cbW * 0.5f, headerCy, 6.2f,
                ColorUtil.scaleAlpha(onlyNeg ? negText : scheme.onPrimaryContainer(), alpha), true);

        float rowTextH = ctx.lineHeight(textSize);
        float textStartX = iconX + iconSize + 3.5f;
        for (int i = 0; i < posRows.size(); i++) {
            PotionRow r = posRows.get(i);
            curY = posY + posRows.y(i)*rowH;
            float ra = alpha * posRows.alpha(i);
            float durW = r.durW();
            int durFg = r.expiring() ? scheme.onTertiaryContainer() : scheme.onSurfaceVariant();
            float dx = x + cardW - pad - durW - (1.0f - posRows.alpha(i)) * 7.0f;
            ctx.drawCenteredText(r.duration(), dx + durW * 0.5f, curY + rowH * 0.5f, durSize, ColorUtil.scaleAlpha(durFg, ra), true);
        }
        if (!negRows.isEmpty()) {
            float negHeaderCy = negY - negHeaderH * 0.5f;
            ctx.drawBoldText(negativeLabel, x + pad + 7.0f, negHeaderCy - ctx.lineHeight(6.1f) * 0.5f, 6.1f,
                    ColorUtil.scaleAlpha(negAccent, negativeAlpha));
            String negCount = String.valueOf(negRows.count());
            float ncbW = Math.max(11.0f, ctx.measureBoldText(negCount, 5.7f) + 5.5f);
            ctx.drawCenteredText(negCount, x + cardW - pad - ncbW * 0.5f, negHeaderCy, 5.7f,
                    ColorUtil.scaleAlpha(negText, negativeAlpha), true);
            for (int i = 0; i < negRows.size(); i++) {
                PotionRow r = negRows.get(i);
                curY = negY + negRows.y(i)*rowH;
                float ra = alpha * negRows.alpha(i);
                float slide = (1.0f - negRows.alpha(i)) * -7.0f;
                float cy = curY + rowH * 0.5f;
                float durW = r.durW();
                float nameMaxW = (x + cardW - pad - durW - 4.0f) - textStartX;
                String title = ctx.truncateText(r.name(), Math.max(20.0f, nameMaxW), textSize, true);
                ctx.drawBoldText(title, textStartX + slide, cy - rowTextH * 0.5f, textSize,
                        ColorUtil.scaleAlpha(negText, ra));
                float dx = x + cardW - pad - durW - (1.0f - negRows.alpha(i)) * 7.0f;
                ctx.drawCenteredText(r.duration(), dx + durW * 0.5f, cy, durSize,
                        ColorUtil.scaleAlpha(negText, ra), true);
            }
        }
        for (int i = 0; i < posRows.size(); i++) {
            PotionRow r = posRows.get(i);
            curY = posY + posRows.y(i)*rowH;
            float ra = alpha * posRows.alpha(i);
            float slide = (1.0f - posRows.alpha(i)) * -7.0f;
            float cy = curY + rowH * 0.5f;
            float nameMaxW = (x + cardW - pad - r.durW() - 4.0f) - textStartX;
            String title = ctx.truncateText(r.name(), Math.max(20.0f, nameMaxW), textSize, false);
            ctx.drawText(title, textStartX + slide, cy - rowTextH * 0.5f, textSize,
                    ColorUtil.scaleAlpha(scheme.onSurface(), ra));
        }
        ctx.endTextBatch();
        if (clipBox) {
            ctx.popScissor();
        }
        ctx.popTransform();
    }

    private void renderKeybindsHud(PulseDrawContext ctx, M3ColorScheme scheme, float sc, float dt, float modAlpha, boolean preview) {
        float textSize = 7.3f;
        float keySize = 6.3f;
        liveBindRowsScratch.clear();
        for (Module m : ModuleManager.getInstance().getModules()) {
            if (m != this && m.getBind().isBound() && m.isEnabled()) {
                BindLabel label = bindLabels.get(m);
                if (label == null || label.bind() != m.getBind() || label.dpi() != ctx.getPhysicalPixelsPerDp()) {
                    String keyName = m.getBind().getKeyDisplayName();
                    float keyW = ctx.measureBoldText(keyName, keySize) + 7;
                    label = new BindLabel(m.getBind(),ctx.getPhysicalPixelsPerDp(),
                            new BindRow(m.getName(), keyName, keyW, m.getBind().mode()));
                    bindLabels.put(m,label);
                }
                liveBindRowsScratch.add(label.row());
            }
        }
        if (liveBindRowsScratch.isEmpty() && preview) {
            liveBindRowsScratch.add(new BindRow("TriggerBot", "R", ctx.measureBoldText("R", keySize) + 7.0f, BindMode.HOLD));
            liveBindRowsScratch.add(new BindRow("AirStuck", "G", ctx.measureBoldText("G", keySize) + 7.0f, BindMode.TOGGLE));
        }
        boolean hasLive = !liveBindRowsScratch.isEmpty();
        var rows = bindRows;
        rows.update(liveBindRowsScratch,preview,dt);
        keybindsVisAnim.setTarget(isHudEnabled("Keybinds HUD") && hasLive ? 1 : 0);
        float vis = preview ? 1 : Mth.clamp(keybindsVisAnim.update(dt),0,1.06f);
        if (vis <= .02f || rows.isEmpty()) {
            if (!preview && !rows.isEmpty() && keybindsVisAnim.getTarget() == 0) rows.clear();
            return;
        }

        float alpha = Math.min(1,vis)*modAlpha;
        float pad = 6, rowH = 14, headerH = 23;
        String title = PulseLocalization.ui("Клавиши", "Keybinds");
        String count = Integer.toString(rows.count());
        float countW = ctx.measureText(count, 7);
        float maxW = ctx.measureBoldText(title, 8.2f) + 29 + countW;
        for (int n=0; n<rows.size(); n++) {
            BindRow row = rows.get(n);
            maxW = Math.max(maxW, ctx.measureText(row.name(), textSize) + 6 + Math.max(12, row.keyW()));
        }
        float targetCardW = Mth.clamp(maxW + pad * 2, 74, 124);
        float targetCardH = headerH + 5 + rows.extent() * rowH;
        keybindsWidthAnim.setTarget(targetCardW);
        keybindsHeightAnim.setTarget(targetCardH);
        float cardW = preview ? targetCardW : Math.max(54.0f, keybindsWidthAnim.update(dt));
        float cardH = preview ? targetCardH : Math.max(24.0f, keybindsHeightAnim.update(dt));

        HudDragManager drag = HudDragManager.getInstance();
        float x = drag.resolveX("keybinds_hud", targetCardW * sc, ctx.getLogicalWidth());
        float y = drag.resolveY("keybinds_hud", targetCardH * sc, ctx.getLogicalHeight());
        drag.recordBounds("keybinds_hud", "Keybinds HUD", x, y, cardW * sc, cardH * sc);

        ctx.pushTransform();
        ctx.scaleAround(x, y, sc, sc);
        applyWindowEnterTransform(ctx, x, y, cardW, cardH, vis);
        boolean clipBox = cardH < targetCardH - 0.5f || cardW < targetCardW - 0.5f;
        if (clipBox) {
            ctx.pushScissor(x - 1.0f, y - 1.0f, cardW + 2.0f, cardH + 2.0f);
        }

        float hCy = y + headerH / 2;
        float right = x + cardW - pad;
        int accent = ColorUtil.scaleAlpha(scheme.primary(), alpha);
        ctx.beginSdfBatch();
        ctx.drawElevationShadow(x, y, cardW, cardH, 6, 1, ColorUtil.scaleAlpha(scheme.shadow(), .65f * alpha));
        hudSurface(ctx, scheme, x, y, cardW, cardH, 6, M3ThemeManager.getInstance().getEffectiveHudAlpha(), alpha);
        ctx.fillPill(x+pad+15,hCy-5,1,10,ColorUtil.scaleAlpha(scheme.onSurface(),.23f*alpha));
        ctx.fillRoundedRect(x+pad-2,hCy-6.5f,13,13,4,accent);
        accent = ColorUtil.scaleAlpha(scheme.onPrimary(),alpha);
        ctx.strokeRoundedRect(x + pad, hCy - 3, 9, 6, 1.5f, .8f, accent);
        for (int k = 0; k < 3; k++) ctx.fillCircle(x + pad + 2.5f + k * 2, hCy - .8f, .55f, accent);
        ctx.fillRect(x + pad + 2.5f, hCy + 1, 4, .75f, accent);
        accent = ColorUtil.scaleAlpha(scheme.primary(),alpha);
        ctx.fillRect(x + pad, y + headerH, cardW - pad * 2, .6f,
                ColorUtil.scaleAlpha(scheme.outlineVariant(), .42f * alpha));
        for (int i = 0; i < rows.size(); i++) {
            BindRow row = rows.get(i);
            float cy = y + headerH + 2 + (rows.y(i) + .5f) * rowH;
            float keyW = Mth.clamp(row.keyW(), 12, cardW - 40);
            int tint = row.mode() == BindMode.HOLD ? scheme.tertiary() : scheme.primary();
            ctx.fillRoundedRect(right - keyW, cy - 4.6f, keyW, 9.2f, 2.5f,
                    ColorUtil.scaleAlpha(tint, .14f * alpha * rows.alpha(i)));
            if (row.mode() == BindMode.HOLD) {
                ctx.fillRect(right - keyW + 2, cy + 3.8f, keyW - 4, .65f,
                        ColorUtil.scaleAlpha(tint, .8f * alpha * rows.alpha(i)));
            }
        }
        ctx.endSdfBatch();
        ctx.beginTextBatch();
        ctx.drawBoldText(title, x + pad + 21, hCy - ctx.lineHeight(8.2f) / 2, 8.2f,
                ColorUtil.scaleAlpha(scheme.onSurface(), alpha));
        ctx.drawText(count, right - countW, hCy - ctx.lineHeight(7) / 2, 7, accent);
        for (int i = 0; i < rows.size(); i++) {
            BindRow row = rows.get(i);
            float cy = y + headerH + 2 + (rows.y(i) + .5f) * rowH;
            float keyW = Mth.clamp(row.keyW(), 12, cardW - 40);
            float ra = alpha * rows.alpha(i);
            String name = ctx.truncateText(row.name(), cardW - 2 * pad - keyW - 6, textSize, false);
            ctx.drawText(name, x + pad - (1 - rows.alpha(i)) * 3, cy - ctx.lineHeight(textSize) / 2, textSize,
                    ColorUtil.scaleAlpha(scheme.onSurface(), ra));
            String key = ctx.truncateText(row.key(), keyW - 4, keySize, true);
            ctx.drawCenteredText(key, right - keyW / 2, cy, keySize,
                    ColorUtil.scaleAlpha(row.mode() == BindMode.HOLD ? scheme.tertiary() : scheme.primary(), ra), true);
        }
        ctx.endTextBatch();
        if (clipBox) {
            ctx.popScissor();
        }
        ctx.popTransform();
    }

    private void renderArmorHud(PulseDrawContext ctx, Minecraft mc, M3ColorScheme scheme, float sc, float dt, float modAlpha, boolean preview) {
        liveArmorScratch.clear();
        int liveTotems = 0;
        boolean showTotems = isHudOption("Show Totems");
        if (mc != null && mc.player != null) {
            for (EquipmentSlot slot : ARMOR_SLOTS) {
                ItemStack st = mc.player.getItemBySlot(slot);
                if (!st.isEmpty()) {
                    liveArmorScratch.add(st);
                }
            }
            if (showTotems) {
                Inventory inv = mc.player.getInventory();
                for (int i = 0; i < 36; i++) {
                    ItemStack st = inv.getItem(i);
                    if (st.is(Items.TOTEM_OF_UNDYING)) {
                        liveTotems += st.getCount();
                    }
                }
                ItemStack off = inv.getItem(Inventory.SLOT_OFFHAND);
                if (off.is(Items.TOTEM_OF_UNDYING)) {
                    liveTotems += off.getCount();
                }
            }
        }
        if (liveArmorScratch.isEmpty() && liveTotems == 0 && preview) {
            liveArmorScratch.add(new ItemStack(Items.NETHERITE_HELMET));
            liveArmorScratch.add(new ItemStack(Items.NETHERITE_CHESTPLATE));
            liveArmorScratch.add(new ItemStack(Items.NETHERITE_LEGGINGS));
            liveArmorScratch.add(new ItemStack(Items.NETHERITE_BOOTS));
            if (showTotems) {
                liveTotems = 3;
            }
        }
        int liveSlots = liveArmorScratch.size() + (showTotems && liveTotems > 0 ? 1 : 0);
        if (liveSlots > 0) {
            cachedArmorItems.clear();
            cachedArmorItems.addAll(liveArmorScratch);
            cachedTotemCount = liveTotems;
        }
        boolean wantVisible = (isHudEnabled("Armor HUD") && liveSlots > 0) || (preview && liveSlots > 0);
        armorVisAnim.setTarget(wantVisible ? 1.0f : 0.0f);
        float vis = preview ? 1.0f : Math.max(0.0f, Math.min(1.06f, armorVisAnim.update(dt)));
        int slotCount = cachedArmorItems.size() + (showTotems && cachedTotemCount > 0 ? 1 : 0);
        if (vis <= 0.02f || slotCount == 0) {
            if (vis <= 0.02f && liveSlots == 0) {
                cachedArmorItems.clear();
                cachedTotemCount = 0;
                lastArmorTotemCount = -1;
            }
            return;
        }
        List<ItemStack> armorItems = cachedArmorItems;
        int totemCount = cachedTotemCount;
        if (lastArmorTotemCount >= 0 && totemCount != lastArmorTotemCount && totemCount > 0) {
            totemPopAnim.snapTo(1.22f);
            totemPopAnim.setTarget(1.0f);
        }
        lastArmorTotemCount = totemCount;
        float totemScale = preview ? 1.0f : Mth.clamp(totemPopAnim.update(dt), 0.90f, 1.24f);

        float alpha = Math.min(1.0f, vis) * modAlpha;
        float slotW = 18.0f;
        float slotH = 22.5f;
        float gap = 3.0f;
        float pad = 4.0f;
        boolean vertical = armorLayout.is("Vertical");
        String anchor = vertical ? "armor_vertical" : "armor_hud";
        float stepX = vertical ? 0 : slotW + gap;
        float stepY = vertical ? slotH + gap : 0;
        armorSlotsAnim.setTarget(slotCount);
        float slots = preview ? slotCount : Mth.clamp(armorSlotsAnim.update(dt), 1, 5);
        float dockW = pad * 2 + slotW + (slots - 1) * stepX;
        float dockH = pad * 2 + slotH + (slots - 1) * stepY;
        HudDragManager drag = HudDragManager.getInstance();
        float x = drag.resolveX(anchor, dockW * sc, ctx.getLogicalWidth());
        float y = drag.resolveY(anchor, dockH * sc, ctx.getLogicalHeight());
        drag.recordBounds(anchor, "Armor HUD", x, y, dockW * sc, dockH * sc);

        ctx.pushTransform();
        ctx.scaleAround(x, y, sc, sc);
        applyWindowEnterTransform(ctx, x, y, dockW, dockH, vis);
        boolean clipSlots = slots < slotCount - .02f;
        if (clipSlots) {
            ctx.pushScissor(x - 1.0f, y - 1.0f, dockW + 2.0f, dockH + 2.0f);
        }

        float hudAlpha = M3ThemeManager.getInstance().getEffectiveHudAlpha();
        float lowPulse = 0.55f + 0.45f * (float) Math.sin(System.currentTimeMillis() * 0.008);
        float barW = slotW - 4.5f;

        ctx.beginSdfBatch();
        ctx.drawElevationShadow(x, y, dockW, dockH, 7.0f, 1, ColorUtil.scaleAlpha(scheme.shadow(), alpha));
        hudSurface(ctx, scheme, x, y, dockW, dockH, 7.0f, hudAlpha, alpha);

        float curX = x + pad;
        float sy = y + pad;
        for (int idx = 0; idx < armorItems.size(); idx++) {
            ItemStack st = armorItems.get(idx);
            ctx.fillRoundedRect(curX, sy, slotW, slotH, 4.0f, ColorUtil.scaleAlpha(scheme.surfaceContainerHigh(), 0.90f * alpha));
            if (st.isDamageableItem() && st.getMaxDamage() > 0) {
                float pct = Math.max(0.0f, Math.min(1.0f, (float) (st.getMaxDamage() - st.getDamageValue()) / st.getMaxDamage()));
                int barCol = pct <= 0.20f ? scheme.error() : (pct <= 0.50f ? scheme.tertiary() : scheme.primary());
                float animPct = pct;
                if (!preview && idx < armorDurAnims.length) {
                    armorDurAnims[idx].setTarget(pct);
                    animPct = Mth.clamp(armorDurAnims[idx].update(dt), 0.0f, 1.0f);
                }
                if (pct <= 0.20f) {
                    ctx.strokeRoundedRect(curX, sy, slotW, slotH, 4.0f, 0.75f,
                            ColorUtil.scaleAlpha(scheme.error(), 0.65f * lowPulse * alpha));
                }
                float barAlpha = pct <= 0.20f ? lowPulse * alpha : alpha;
                ctx.fillPill(curX + 2.25f, sy + 13.8f, barW, 2.0f, ColorUtil.scaleAlpha(scheme.surfaceContainerLow(), alpha));
                ctx.fillPill(curX + 2.25f, sy + 13.8f, Math.max(2.0f, barW * animPct), 2.0f, ColorUtil.scaleAlpha(barCol, barAlpha));
            }
            curX += stepX;
            sy += stepY;
        }
        ctx.endSdfBatch();

        curX = x + pad;
        sy = y + pad;
        for (int idx = 0; idx < armorItems.size(); idx++) {
            ctx.drawItem(armorItems.get(idx), curX + (slotW - 11.0f) * 0.5f, sy + 1.8f, 11.0f);
            curX += stepX;
            sy += stepY;
        }

        ctx.beginTextBatch();
        curX = x + pad;
        sy = y + pad;
        for (int idx = 0; idx < armorItems.size(); idx++) {
            ItemStack st = armorItems.get(idx);
            if (st.isDamageableItem() && st.getMaxDamage() > 0) {
                float pct = Math.max(0.0f, Math.min(1.0f, (float) (st.getMaxDamage() - st.getDamageValue()) / st.getMaxDamage()));
                int barCol = pct <= 0.20f ? scheme.error() : (pct <= 0.50f ? scheme.tertiary() : scheme.primary());
                float textAlpha = pct <= 0.20f ? (0.65f + 0.35f * lowPulse) * alpha : alpha;
                ctx.drawCenteredText(Math.round(pct * 100.0f) + "%", curX + slotW * 0.5f, sy + slotH - 3.5f, 5.5f,
                        ColorUtil.scaleAlpha(barCol, textAlpha), true);
            }
            curX += stepX;
            sy += stepY;
        }
        ctx.endTextBatch();

        if (showTotems && totemCount > 0) {
            if (lazyTotemIcon.isEmpty()) {
                lazyTotemIcon = new ItemStack(Items.TOTEM_OF_UNDYING);
            }
            boolean popScaled = Math.abs(totemScale - 1.0f) > 0.004f;
            if (popScaled) {
                ctx.pushTransform();
                ctx.scaleAround(curX + slotW * 0.5f, sy + slotH * 0.5f, totemScale, totemScale);
            }
            ctx.fillRoundedRect(curX, sy, slotW, slotH, 4.0f, ColorUtil.scaleAlpha(scheme.tertiaryContainer(), 0.82f * alpha));
            ctx.strokeRoundedRect(curX, sy, slotW, slotH, 4.0f, 0.7f, ColorUtil.scaleAlpha(scheme.outlineVariant(), 0.60f * alpha));
            ctx.drawItem(lazyTotemIcon, curX + (slotW - 11.0f) * 0.5f, sy + 2.0f, 11.0f);
            ctx.drawCenteredText(String.valueOf(totemCount), curX + slotW * 0.5f, sy + slotH - 4.0f, 6.4f,
                    ColorUtil.scaleAlpha(scheme.onTertiaryContainer(), alpha), true);
            if (popScaled) {
                ctx.popTransform();
            }
        }

        if (clipSlots) {
            ctx.popScissor();
        }
        ctx.popTransform();
    }

    private void renderKeystrokes(PulseDrawContext ctx, Minecraft mc, M3ColorScheme scheme, float sc, float dt, float modAlpha, boolean preview) {
        keystrokesVisAnim.setTarget((isHudEnabled("Keystrokes") || preview) ? 1.0f : 0.0f);
        float vis = preview ? 1.0f : Math.max(0.0f, Math.min(1.06f, keystrokesVisAnim.update(dt)));
        if (vis <= 0.02f) {
            return;
        }
        float alpha = Math.min(1.0f, vis) * modAlpha;

        boolean hasOpts = mc != null && mc.options != null;
        wAnim.setTarget(hasOpts && mc.options.keyUp.isDown() ? 1.0f : (preview ? 1.0f : 0.0f));
        aAnim.setTarget(hasOpts && mc.options.keyLeft.isDown() ? 1.0f : 0.0f);
        sAnim.setTarget(hasOpts && mc.options.keyDown.isDown() ? 1.0f : 0.0f);
        dAnim.setTarget(hasOpts && mc.options.keyRight.isDown() ? 1.0f : 0.0f);
        spaceAnim.setTarget(hasOpts && mc.options.keyJump.isDown() ? 1.0f : 0.0f);
        lmbAnim.setTarget(hasOpts && mc.options.keyAttack.isDown() ? 1.0f : 0.0f);
        rmbAnim.setTarget(hasOpts && mc.options.keyUse.isDown() ? 1.0f : 0.0f);
        lmbClickPulse.setTarget(0.0f);
        rmbClickPulse.setTarget(0.0f);

        float wP = wAnim.update(dt), aP = aAnim.update(dt), sP = sAnim.update(dt), dP = dAnim.update(dt);
        float spP = spaceAnim.update(dt);
        float lP = Math.max(lmbAnim.update(dt), Mth.clamp(lmbClickPulse.update(dt), 0.0f, 1.0f));
        float rP = Math.max(rmbAnim.update(dt), Mth.clamp(rmbClickPulse.update(dt), 0.0f, 1.0f));

        boolean showMouse = isHudOption("Mouse & CPS");
        float keySize = 18.0f;
        float gap = 2.5f;
        float totalW = keySize * 3.0f + gap * 2.0f;
        float mouseH = showMouse ? (16.5f + gap) : 0.0f;
        float targetH = keySize * 2.0f + gap + mouseH + 11.5f;
        keystrokesHeightAnim.setTarget(targetH);
        float totalH = preview ? targetH : Math.max(36.0f, keystrokesHeightAnim.update(dt));

        HudDragManager drag = HudDragManager.getInstance();
        float x = drag.resolveX("keystrokes", totalW * sc, ctx.getLogicalWidth());
        float y = drag.resolveY("keystrokes", targetH * sc, ctx.getLogicalHeight());
        drag.recordBounds("keystrokes", "Keystrokes", x, y, totalW * sc, totalH * sc);

        ctx.pushTransform();
        ctx.scaleAround(x, y, sc, sc);
        applyWindowEnterTransform(ctx, x, y, totalW, totalH, vis);
        boolean clipH = totalH < targetH - 0.5f;
        if (clipH) {
            ctx.pushScissor(x - 1.0f, y - 1.0f, totalW + 2.0f, totalH + 2.0f);
        }

        float curY = y;
        drawKeycap(ctx, scheme, x + keySize + gap, curY, keySize, keySize, "W", null, wP, alpha);
        curY += keySize + gap;
        drawKeycap(ctx, scheme, x, curY, keySize, keySize, "A", null, aP, alpha);
        drawKeycap(ctx, scheme, x + keySize + gap, curY, keySize, keySize, "S", null, sP, alpha);
        drawKeycap(ctx, scheme, x + (keySize + gap) * 2.0f, curY, keySize, keySize, "D", null, dP, alpha);
        curY += keySize + gap;

        if (showMouse) {
            long now = System.currentTimeMillis();
            int lCps;
            int rCps;
            synchronized (leftClicks) {
                lCps = countRecentClicks(leftClicks, now);
            }
            synchronized (rightClicks) {
                rCps = countRecentClicks(rightClicks, now);
            }
            lmbCpsAnim.setTarget(lCps);
            rmbCpsAnim.setTarget(rCps);
            int smoothLCps = Math.max(0, Math.round(preview ? lCps : lmbCpsAnim.update(dt)));
            int smoothRCps = Math.max(0, Math.round(preview ? rCps : rmbCpsAnim.update(dt)));
            float halfW = (totalW - gap) * 0.5f;
            drawKeycap(ctx, scheme, x, curY, halfW, 16.5f, "LMB", smoothLCps + " CPS", lP, alpha);
            drawKeycap(ctx, scheme, x + halfW + gap, curY, halfW, 16.5f, "RMB", smoothRCps + " CPS", rP, alpha);
            curY += 16.5f + gap;
        }
        drawKeycap(ctx, scheme, x, curY, totalW, 11.5f, "SPACE", null, spP, alpha);
        // Subtle M3 primary accent bar at the bottom of SPACE
        float spAccentW = (totalW * 0.44f) * (0.85f + 0.15f * spP);
        ctx.fillPill(x + (totalW - spAccentW) * 0.5f, curY + 8.6f + 0.65f * spP, spAccentW, 1.3f,
                ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.outline(), scheme.primary(), 0.45f + 0.55f * spP), alpha));

        if (clipH) {
            ctx.popScissor();
        }
        ctx.popTransform();
    }

    private static void drawKeycap(
            PulseDrawContext ctx, M3ColorScheme scheme,
            float x, float y, float w, float h,
            String label, String sub, float pressAnim, float modAlpha
    ) {
        float p = Math.max(0.0f, Math.min(1.0f, pressAnim));
        float scale = 1.0f - 0.06f * p;
        float sinkY = 0.65f * p;
        float rad = Math.min(4.0f, h * 0.30f);
        int bg = ColorUtil.lerp(scheme.surfaceContainerLow(), scheme.primary(), p);
        int fg = ColorUtil.lerp(scheme.onSurfaceVariant(), scheme.onPrimary(), p);
        int border = ColorUtil.lerp(scheme.outlineVariant(), scheme.primary(), p);

        ctx.pushTransform();
        ctx.translate(0.0f, sinkY);
        ctx.scaleAround(x + w * 0.5f, y + h * 0.5f, scale, scale);
        ctx.beginSdfBatch();
        ctx.drawElevationShadow(x, y, w, h, rad, 1, ColorUtil.scaleAlpha(scheme.shadow(), (1.0f - 0.5f * p) * modAlpha));
        ctx.drawPanel(x, y, w, h, rad, bg, M3ThemeManager.getInstance().getEffectiveHudAlpha() * modAlpha);
        Frost.edge(ctx,x,y,w,rad,modAlpha);
        if (M3ThemeManager.getInstance().isLiquidGlass() && p > .01f) {
            ctx.fillRoundedRect(x, y, w, h, rad, ColorUtil.scaleAlpha(scheme.primary(), modAlpha * p * .85f));
        }
        ctx.strokePanel(x, y, w, h, rad, 0.7f + 0.35f * p,
                ColorUtil.scaleAlpha(border, (0.72f + 0.24f * p) * modAlpha));
        ctx.endSdfBatch();

        if (sub == null) {
            ctx.drawCenteredText(label, x + w * 0.5f, y + h * 0.5f, label.length() > 2 ? 6.0f : 7.4f,
                    ColorUtil.scaleAlpha(fg, modAlpha), true);
        } else {
            ctx.drawCenteredText(label, x + w * 0.5f, y + h * 0.36f, 6.0f, ColorUtil.scaleAlpha(fg, modAlpha), true);
            ctx.drawCenteredText(sub, x + w * 0.5f, y + h * 0.72f, 4.9f,
                    ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.onSurfaceVariant(), scheme.onPrimaryContainer(), p), modAlpha), false);
        }
        ctx.popTransform();
    }

    private void renderMediaPlayer(
            PulseDrawContext ctx, M3ColorScheme scheme,
            float sc, float dt, float modAlpha, boolean preview
    ) {
        MediaPlayerService media = MediaPlayerService.getInstance();
        MediaPlayerService.MediaSnapshot snap = media.getSnapshot();
        long now = System.currentTimeMillis();
        boolean hasLive = snap.active() || preview;
        boolean showLyrics = isHudOption("Media Lyrics");

        String title;
        String artist;
        boolean playing;
        long posMs;
        long durMs;
        String lyricText;
        MediaPlayerService.LyricContext lyricCtx = MediaPlayerService.LyricContext.EMPTY;
        Identifier coverId;

        if (snap.active()) {
            title = snap.title().isEmpty() ? "Неизвестный трек" : snap.title();
            artist = snap.artist().isEmpty() ? "Исполнитель" : snap.artist();
            playing = snap.playing();
            posMs = snap.interpolatedPosMs(now);
            durMs = snap.durMs();
            lyricCtx = showLyrics ? media.getLyricContext(now) : MediaPlayerService.LyricContext.EMPTY;
            lyricText = showLyrics
                    ? (lyricCtx.hasWordSync() ? lyricCtx.currentLine() : media.getCurrentLyricLine(now))
                    : "";
            coverId = media.getUploadedCoverTexture();
            cachedMediaPlaying = playing;
            cachedMediaPosMs = posMs;
            cachedMediaDurMs = durMs;
            cachedMediaCover = coverId;
        } else if (preview) {
            title = "Midnight City";
            artist = "M83";
            playing = true;
            posMs = 64_000L;
            durMs = 243_000L;
            lyricText = showLyrics ? "Waiting in a car, waiting for a ride in the dark" : "";
            coverId = null;
        } else {
            title = lastMediaTitle;
            artist = lastMediaArtist;
            playing = cachedMediaPlaying;
            posMs = cachedMediaPosMs;
            durMs = cachedMediaDurMs;
            lyricText = showLyrics ? lastMediaLyric : "";
            coverId = cachedMediaCover;
        }

        mediaVisAnim.setTarget((isHudEnabled("Media Player") && hasLive) ? 1.0f : 0.0f);
        float vis = preview ? 1.0f : Math.max(0.0f, Math.min(1.06f, mediaVisAnim.update(dt)));
        if (vis <= .02f && !hasLive && isHudEnabled("Media Player")) {
            HudDragManager drag = HudDragManager.getInstance();
            float w = 142, h = 28;
            float x = drag.resolveX("media_hud", w * sc, ctx.getLogicalWidth());
            float y = drag.resolveY("media_hud", h * sc, ctx.getLogicalHeight());
            drag.recordBounds("media_hud", "Media Player", x, y, w * sc, h * sc);
            ctx.pushTransform();
            ctx.scaleAround(x, y, sc, sc);
            hudSurface(ctx, scheme, x, y, w, h, 8, M3ThemeManager.getInstance().getEffectiveHudAlpha(), modAlpha);
            int tint = ColorUtil.scaleAlpha(scheme.primary(), modAlpha);
            ctx.fillCircle(x + 15, y + 14, 9.5f, ColorUtil.scaleAlpha(tint, .18f));
            ctx.fillTriangle(x + 13, y + 10, tint, x + 19, y + 14, tint, x + 13, y + 18, tint);
            String idle = PulseLocalization.ui("Ничего не играет", "Nothing playing");
            ctx.drawBoldText(idle, x + 31, y + 14 - ctx.lineHeight(8) / 2, 8, ColorUtil.scaleAlpha(scheme.onSurface(), modAlpha));
            for (int i = 0; i < 3; i++) ctx.fillPill(x + w - 19 + 4*i, y + 13, 2, 2, tint);
            ctx.popTransform();
            return;
        }
        if (vis <= 0.02f || title.isEmpty()) {
            return;
        }
        float alpha = Math.min(1.0f, vis) * modAlpha;

        boolean hasLyricRow = showLyrics && lyricText != null && !lyricText.isEmpty();
        if (snap.active()) {
            if (!title.equals(lastMediaTitle)) {
                lastMediaTitle = title;
                mediaTitleScrollStartMs = now;
                mediaTrackSwapAnim.snapTo(0.95f);
                mediaTrackSwapAnim.setTarget(1.0f);
                float rawInitProg = durMs > 0L ? Mth.clamp((float) posMs / durMs, 0.0f, 1.0f) : 0.35f;
                mediaProgressAnim.snapTo(rawInitProg);
            }
            if (!artist.equals(lastMediaArtist)) {
                lastMediaArtist = artist;
                mediaArtistScrollStartMs = now;
            }
            String safeLyric = hasLyricRow ? lyricText : "";
            if (!safeLyric.equals(lastMediaLyric)) {
                lastMediaLyric = safeLyric;
                mediaLyricScrollStartMs = now;
            }
        }

        mediaTrackSwapAnim.setTarget(1.0f);
        float trackSwapScale = preview ? 1.0f : Mth.clamp(mediaTrackSwapAnim.update(dt), 0.92f, 1.03f);
        mediaPlayAnim.setTarget(playing ? 1.0f : 0.0f);
        float playT = preview ? 1.0f : Mth.clamp(mediaPlayAnim.update(dt), 0.0f, 1.0f);

        float cardW = 166.0f;
        float targetCardH = hasLyricRow ? 56.0f : 42.0f;
        mediaHeightAnim.setTarget(targetCardH);
        float cardH = preview ? targetCardH : Math.max(36.0f, mediaHeightAnim.update(dt));
        float radius = 8.0f;

        HudDragManager drag = HudDragManager.getInstance();
        float x = drag.resolveX("media_hud", cardW * sc, ctx.getLogicalWidth());
        float y = drag.resolveY("media_hud", targetCardH * sc, ctx.getLogicalHeight());
        drag.recordBounds("media_hud", "Media Player", x, y, cardW * sc, cardH * sc);

        ctx.pushTransform();
        ctx.scaleAround(x, y, sc, sc);
        applyWindowEnterTransform(ctx, x, y, cardW, cardH, vis * trackSwapScale);
        boolean clipHeight = cardH < targetCardH - 0.5f;
        if (clipHeight) {
            ctx.pushScissor(x - 1.0f, y - 1.0f, cardW + 2.0f, cardH + 2.0f);
        }

        int cardBg = ColorUtil.scaleAlpha(scheme.surfaceContainerLow(), M3ThemeManager.getInstance().getEffectiveHudAlpha() * alpha);
        int borderCol = ColorUtil.lerp(scheme.outlineVariant(), scheme.primary(), 0.72f * playT);
        ctx.drawElevationShadow(x, y, cardW, cardH, radius, 1, ColorUtil.scaleAlpha(scheme.shadow(), alpha));
        hudSurface(ctx, scheme, x, y, cardW, cardH, radius, M3ThemeManager.getInstance().getEffectiveHudAlpha(), alpha);

        // Update 3 EQ spring animations once per frame so cover fallback & top-right EQ don't fight
        for (int b = 0; b < 3; b++) {
            float targetLvl = playing ? 0.35f + 0.65f * ((float) Math.sin(now / 140.0 + b * 1.6) * 0.5f + 0.5f) : 0.22f;
            mediaEqAnims[b].setTarget(targetLvl);
            eqVals[b] = preview ? targetLvl : Mth.clamp(mediaEqAnims[b].update(dt), 0.15f, 1.0f);
        }

        // Left album artwork (30x30) with smooth alpha & 1dp rounded corner frame
        float coverSize = 30.0f;
        float coverX = x + 6.5f;
        float coverY = y + 6.0f;
        if (coverId != null) {
            ctx.drawTexture(coverId, coverX, coverY, coverSize, coverSize, alpha);
            ctx.strokeRoundedRect(coverX, coverY, coverSize, coverSize, 4.5f, 0.85f,
                    ColorUtil.scaleAlpha(scheme.outlineVariant(), 0.55f * alpha));
        } else {
            ctx.fillRoundedRect(coverX, coverY, coverSize, coverSize, 7.5f,
                    ColorUtil.scaleAlpha(scheme.primaryContainer(), alpha));
            ctx.strokeRoundedRect(coverX, coverY, coverSize, coverSize, 7.5f, 0.7f,
                    ColorUtil.scaleAlpha(scheme.primary(), 0.45f * alpha));
            for (int b = 0; b < 3; b++) {
                float bh = 4.5f + eqVals[b] * 9.5f;
                float bx = coverX + 8.5f + b * 5.0f;
                float by = coverY + coverSize - 8.0f - bh;
                ctx.fillPill(bx, by, 2.5f, bh, ColorUtil.scaleAlpha(scheme.onPrimaryContainer(), 0.88f * alpha));
            }
        }

        // Right metadata column: Title, Artist, Animated Bars, Progress Bar
        float infoX = coverX + coverSize + 7.0f;
        float infoMaxW = (x + cardW - 7.5f) - infoX;

        // Animated 3-bar equalizer with smooth spring smoothing
        float eqW = 13.0f;
        float eqX = x + cardW - 7.5f - eqW;
        int eqCol = ColorUtil.lerp(scheme.onSurfaceVariant(), scheme.primary(), playT);
        for (int b = 0; b < 3; b++) {
            float bh = 2.5f + eqVals[b] * 5.5f;
            ctx.fillPill(eqX + b * 4.2f, coverY + 9.0f - bh, 2.2f, bh, ColorUtil.scaleAlpha(eqCol, alpha));
        }

        drawMarqueeText(
                ctx, title,
                infoX, coverY + 1.0f, Math.max(30.0f, infoMaxW - eqW - 4.0f),
                8.0f, true, false,
                ColorUtil.scaleAlpha(scheme.onSurface(), alpha), cardBg,
                Math.max(0L, now - mediaTitleScrollStartMs), 24.0f, 1100L
        );

        drawMarqueeText(
                ctx, artist,
                infoX, coverY + 11.2f, infoMaxW,
                6.8f, false, false,
                ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), alpha), cardBg,
                Math.max(0L, now - mediaArtistScrollStartMs), 22.0f, 1100L
        );

        // Progress bar + smooth spring + playhead dot + duration timestamp + play/pause dot
        String durLabel = durMs > 0L ? formatMediaTime(posMs) + "/" + formatMediaTime(durMs) : (playing ? "LIVE" : "PAUSE");
        float durW = ctx.measureText(durLabel, 5.8f);
        float statusDotGap = 5.5f;
        float barX = infoX;
        float barW = Math.max(24.0f, infoMaxW - durW - 5.0f - statusDotGap);
        float barH = 2.2f;
        float barY = coverY + coverSize - 4.0f;
        float targetProgress = durMs > 0L ? Mth.clamp((float) posMs / durMs, 0.0f, 1.0f) : 0.35f;
        if (Math.abs(targetProgress - mediaProgressAnim.getValue()) > 0.22f) {
            mediaProgressAnim.snapTo(targetProgress);
        }
        mediaProgressAnim.setTarget(targetProgress);
        float progress = preview ? targetProgress : Mth.clamp(mediaProgressAnim.update(dt), 0.0f, 1.0f);

        ctx.fillPill(barX, barY, barW, barH, ColorUtil.scaleAlpha(scheme.surfaceContainerHighest(), alpha));
        float fillW = Math.max(barH, barW * progress);
        ctx.fillRoundedRectGradientH(barX, barY, fillW, barH, barH * 0.5f,
                ColorUtil.scaleAlpha(scheme.primary(), alpha),
                ColorUtil.scaleAlpha(scheme.tertiary(), alpha));
        ctx.fillCircle(barX + Math.min(barW, Math.max(1.5f, barW * progress)), barY + barH * 0.5f,
                playing ? 1.85f : 1.45f, ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.primary(), 0xFFFFFFFF, 0.25f * playT), alpha));
        int playDotCol = ColorUtil.lerp(scheme.onSurfaceVariant(), scheme.primary(), playT);
        ctx.fillCircle(barX + barW + 4.5f, barY + barH * 0.5f, 1.3f, ColorUtil.scaleAlpha(playDotCol, alpha));
        ctx.drawText(durLabel, barX + barW + 4.5f + statusDotGap - 1.5f, barY - 2.0f, 5.8f, ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), alpha));

        // Bottom live synced lyrics row (word-by-word karaoke highlight when timed, or marquee)
        if (hasLyricRow) {
            float divY = coverY + coverSize + 3.5f;
            ctx.fillPill(x + 8.0f, divY, cardW - 16.0f, 0.6f,
                    ColorUtil.scaleAlpha(scheme.outlineVariant(), 0.45f * alpha));
            float lyricSize = 7.1f;
            float lyricY = divY + 8.5f - ctx.lineHeight(lyricSize) * 0.5f;
            if (lyricCtx.hasWordSync()) {
                drawWordSyncedLyric(
                        ctx, scheme, lyricCtx.currentWords(), lyricCtx.posMs(), lyricCtx.currentLine(),
                        x + 8.0f, lyricY, cardW - 16.0f, lyricSize, cardBg, alpha, dt
                );
            } else {
                drawMarqueeText(
                        ctx, lyricText,
                        x + 8.0f, lyricY, cardW - 16.0f,
                        lyricSize, true, true,
                        ColorUtil.scaleAlpha(scheme.primary(), alpha), cardBg,
                        Math.max(0L, now - mediaLyricScrollStartMs), 36.0f, 550L
                );
            }
        }

        if (clipHeight) {
            ctx.popScissor();
        }
        ctx.popTransform();
    }

    public static float computeMarqueeOffset(
            float textW, float maxW, long elapsedMs,
            float speedDpPerSec, long pauseMs, float gapDp
    ) {
        if (textW <= maxW || maxW <= 0.0f || speedDpPerSec <= 0.0f || elapsedMs <= pauseMs) {
            return 0.0f;
        }
        float cycle = textW + Math.max(4.0f, gapDp);
        return (((elapsedMs - pauseMs) / 1000.0f) * speedDpPerSec) % cycle;
    }

    /**
     * Returns [leadEnd, trailStart] indices enclosing non-whitespace characters of {@code text}.
     */
    public static int[] trimWhitespaceSpan(String text) {
        if (text == null || text.isEmpty()) {
            return new int[]{0, 0};
        }
        int len = text.length();
        int start = 0;
        while (start < len && Character.isWhitespace(text.charAt(start))) {
            start++;
        }
        if (start >= len) {
            return new int[]{0, 0};
        }
        int end = len;
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        return new int[]{start, end};
    }

    /**
     * Computes exact non-bleeding pill bounds around a word's ink span ({@code wordX + leadW .. wordX + leadW + coreW})
     * so trailing/leading spaces or outer padding never overlap adjacent words or syllables.
     */
    public static WordPillBounds computeWordHighlightBounds(
            float wordX,
            float leadW,
            float coreW,
            float trailW,
            float prevTrailW,
            float nextLeadW
    ) {
        if (coreW <= 0.01f) {
            return new WordPillBounds(wordX + leadW, 0.0f);
        }
        float gapLeft = Float.isInfinite(prevTrailW) ? Float.POSITIVE_INFINITY : Math.max(0.0f, prevTrailW + leadW);
        float gapRight = Float.isInfinite(nextLeadW) ? Float.POSITIVE_INFINITY : Math.max(0.0f, trailW + nextLeadW);
        float padLeft = Float.isInfinite(gapLeft) ? 1.4f : (gapLeft <= 0.01f ? 0.0f : Math.min(1.4f, gapLeft * 0.35f));
        float padRight = Float.isInfinite(gapRight) ? 1.4f : (gapRight <= 0.01f ? 0.0f : Math.min(1.4f, gapRight * 0.35f));
        return new WordPillBounds(wordX + leadW - padLeft, coreW + padLeft + padRight);
    }

    private static void drawMarqueeText(
            PulseDrawContext ctx, String text,
            float x, float y, float maxW, float size, boolean bold,
            boolean centerWhenFits, int textColor, int bgColor,
            long elapsedMs, float speedDpPerSec, long pauseMs
    ) {
        if (text == null || text.isEmpty() || maxW <= 0.0f) {
            return;
        }
        float textW = bold ? ctx.measureBoldText(text, size) : ctx.measureText(text, size);
        if (textW <= maxW) {
            float drawX = centerWhenFits ? x + (maxW - textW) * 0.5f : x;
            if (bold) {
                ctx.drawBoldText(text, drawX, y, size, textColor);
            } else {
                ctx.drawText(text, drawX, y, size, textColor);
            }
            return;
        }

        float gap = 24.0f;
        float cycle = textW + gap;
        float offset = computeMarqueeOffset(textW, maxW, elapsedMs, speedDpPerSec, pauseMs, gap);
        float lineH = ctx.lineHeight(size);

        ctx.pushScissor(x, y - 2.0f, maxW, lineH + 4.0f);
        float x1 = x - offset;
        if (bold) {
            ctx.drawBoldText(text, x1, y, size, textColor);
        } else {
            ctx.drawText(text, x1, y, size, textColor);
        }
        if (x1 + cycle < x + maxW) {
            float x2 = x1 + cycle;
            if (bold) {
                ctx.drawBoldText(text, x2, y, size, textColor);
            } else {
                ctx.drawText(text, x2, y, size, textColor);
            }
        }
        ctx.popScissor();
    }

    private void drawWordSyncedLyric(
            PulseDrawContext ctx,
            M3ColorScheme scheme,
            List<MediaPlayerService.LyricWord> words,
            long posMs,
            String lineKey,
            float x, float y, float maxW, float size,
            int bgColor, float alpha, float dt
    ) {
        if (words == null || words.isEmpty() || maxW <= 0.0f) {
            return;
        }
        String safeKey = lineKey != null ? lineKey : "";
        if (!safeKey.equals(lastWordSyncLine)) {
            lastWordSyncLine = safeKey;
            snapWordPillPending = true;
            mediaLyricEnterAnim.snapTo(0.0f);
            mediaLyricEnterAnim.setTarget(1.0f);
            mediaLyricScrollAnim.snapTo(0.0f);
        }
        mediaLyricEnterAnim.setTarget(1.0f);
        float lineEnterT = Mth.clamp(mediaLyricEnterAnim.update(dt), 0.0f, 1.0f);
        float enterAlpha = alpha * lineEnterT;
        float drawYBase = y + (1.0f - lineEnterT) * 3.5f;

        int n = words.size();
        if (cachedLeadW.length < n) {
            cachedLeadW = new float[n];
            cachedCoreW = new float[n];
            cachedTrailW = new float[n];
            cachedWordW = new float[n];
            cachedWordStartX = new float[n];
            cachedWordProg = new float[n];
        }
        float dpiPx = ctx.getPhysicalPixelsPerDp();
        boolean remeasure = !safeKey.equals(cachedWordLineKey)
                || Math.abs(size - cachedWordLineSize) > 0.01f
                || Math.abs(dpiPx - cachedWordLineDpi) > 0.01f;
        if (remeasure) {
            cachedWordLineKey = safeKey;
            cachedWordLineSize = size;
            cachedWordLineDpi = dpiPx;
            float running = 0.0f;
            for (int i = 0; i < n; i++) {
                String raw = words.get(i).text() != null ? words.get(i).text() : "";
                int[] span = trimWhitespaceSpan(raw);
                float lw = span[0] > 0 ? ctx.measureBoldText(raw.substring(0, span[0]), size) : 0.0f;
                float cw = span[1] > span[0] ? ctx.measureBoldText(raw.substring(span[0], span[1]), size) : 0.0f;
                float tw = span[1] < raw.length() ? ctx.measureBoldText(raw.substring(span[1]), size) : 0.0f;
                float ww = lw + cw + tw;
                cachedLeadW[i] = lw;
                cachedCoreW[i] = cw;
                cachedTrailW[i] = tw;
                cachedWordW[i] = ww;
                cachedWordStartX[i] = running;
                running += ww;
            }
            cachedWordTotalW = running;
        }

        float[] leadWidths = cachedLeadW;
        float[] coreWidths = cachedCoreW;
        float[] trailWidths = cachedTrailW;
        float[] widths = cachedWordW;
        float[] wordStartXs = cachedWordStartX;
        float[] progressArr = cachedWordProg;
        float totalW = cachedWordTotalW;
        float activeCenter = 0.0f;
        boolean foundActive = false;
        int primaryIdx = -1;

        for (int i = 0; i < n; i++) {
            MediaPlayerService.LyricWord w = words.get(i);
            long nextStart = (i + 1 < n) ? words.get(i + 1).startMs() : w.startMs() + 650L;
            float prog = MediaPlayerService.evaluateWordProgress(w, posMs, nextStart);
            progressArr[i] = prog;
            if (prog >= 0.0f && prog < 1.0f) {
                if (primaryIdx < 0 && coreWidths[i] > 0.5f) {
                    primaryIdx = i;
                }
                activeCenter = wordStartXs[i] + leadWidths[i] + coreWidths[i] * 0.5f;
                foundActive = true;
            } else if (!foundActive && prog >= 1.0f) {
                activeCenter = wordStartXs[i] + widths[i];
            }
        }

        float lineH = ctx.lineHeight(size);
        float startX;
        float scrollOffset = 0.0f;
        boolean needsScissor = totalW > maxW;
        if (!needsScissor) {
            startX = x + (maxW - totalW) * 0.5f;
        } else {
            float targetScroll = Mth.clamp(activeCenter - maxW * 0.5f, 0.0f, totalW - maxW);
            mediaLyricScrollAnim.setTarget(targetScroll);
            scrollOffset = Mth.clamp(mediaLyricScrollAnim.update(dt), 0.0f, Math.max(0.0f, totalW - maxW));
            startX = x - scrollOffset;
            ctx.pushScissor(x, y - 3.0f, maxW, lineH + 6.0f);
        }

        // Update zero-overshoot sliding pill toward primary active word's trimmed ink bounds
        if (primaryIdx >= 0) {
            WordPillBounds targetBounds = computeWordHighlightBounds(
                    wordStartXs[primaryIdx],
                    leadWidths[primaryIdx],
                    coreWidths[primaryIdx],
                    trailWidths[primaryIdx],
                    primaryIdx == 0 ? Float.POSITIVE_INFINITY : trailWidths[primaryIdx - 1],
                    primaryIdx == n - 1 ? Float.POSITIVE_INFINITY : leadWidths[primaryIdx + 1]
            );
            if (snapWordPillPending) {
                mediaPillRelXAnim.snapTo(targetBounds.x());
                mediaPillWAnim.snapTo(targetBounds.width());
                snapWordPillPending = false;
            }
            mediaPillRelXAnim.setTarget(targetBounds.x());
            mediaPillWAnim.setTarget(targetBounds.width());
            mediaPillAlphaAnim.setTarget(1.0f);
        } else {
            mediaPillAlphaAnim.setTarget(0.0f);
        }
        float pillRelX = mediaPillRelXAnim.update(dt);
        float pillW = Math.max(0.0f, mediaPillWAnim.update(dt));
        float pillVis = Mth.clamp(mediaPillAlphaAnim.update(dt), 0.0f, 1.0f);

        // Glow pills behind active singing words (strictly bounded to non-whitespace ink!)
        ctx.beginSdfBatch();
        if (pillVis > 0.02f && pillW > 1.0f) {
            float psx = startX + pillRelX;
            ctx.fillPill(psx, drawYBase - 1.0f, pillW, lineH + 1.4f,
                    ColorUtil.scaleAlpha(scheme.primary(), 0.22f * pillVis * enterAlpha));
            ctx.strokePill(psx, drawYBase - 1.0f, pillW, lineH + 1.4f, 0.55f,
                    ColorUtil.scaleAlpha(scheme.primary(), 0.38f * pillVis * enterAlpha));
            if (primaryIdx >= 0) {
                float pProg = Mth.clamp(progressArr[primaryIdx], 0.0f, 1.0f);
                float sweepMax = Math.max(0.0f, pillW - 2.4f);
                float sweepW = sweepMax * pProg;
                if (sweepW > 0.6f) {
                    ctx.fillPill(psx + 1.2f, drawYBase + lineH - 0.8f, sweepW, 1.05f,
                            ColorUtil.scaleAlpha(scheme.primary(), 0.85f * pillVis * enterAlpha));
                }
            }
        }
        for (int i = 0; i < n; i++) {
            if (i == primaryIdx) {
                continue;
            }
            float prog = progressArr[i];
            if (prog >= 0.0f && prog < 1.0f && coreWidths[i] > 1.5f) {
                WordPillBounds wb = computeWordHighlightBounds(
                        startX + wordStartXs[i],
                        leadWidths[i], coreWidths[i], trailWidths[i],
                        i == 0 ? Float.POSITIVE_INFINITY : trailWidths[i - 1],
                        i == n - 1 ? Float.POSITIVE_INFINITY : leadWidths[i + 1]
                );
                if (wb.width() > 1.0f) {
                    ctx.fillPill(wb.x(), drawYBase - 1.0f, wb.width(), lineH + 1.4f,
                            ColorUtil.scaleAlpha(scheme.primary(), 0.20f * enterAlpha));
                }
            }
        }
        ctx.endSdfBatch();

        // Word-by-word colored text with smooth karaoke bounce
        int upcomingCol = ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), 0.54f * enterAlpha);
        int sungCol = ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.onSurface(), scheme.primary(), 0.34f), 0.90f * enterAlpha);
        int activeCol = ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.primary(), 0xFFFFFFFF, 0.35f), enterAlpha);

        ctx.beginTextBatch();
        for (int i = 0; i < n; i++) {
            float prog = progressArr[i];
            int col = prog < 0.0f ? upcomingCol : (prog < 1.0f ? activeCol : sungCol);
            float lift = (prog >= 0.0f && prog < 1.0f) ? -0.75f * (float) Math.sin(prog * Math.PI) : 0.0f;
            ctx.drawBoldText(words.get(i).text(), startX + wordStartXs[i], drawYBase + lift, size, col);
        }
        ctx.endTextBatch();

        if (needsScissor) {
            ctx.popScissor();
        }
    }

    private static String formatMediaTime(long ms) {
        return minutesAndSeconds(Math.max(0L, ms / 1000L));
    }

    private static String minutesAndSeconds(long seconds) {
        long remainder = seconds % 60;
        return (seconds / 60) + (remainder < 10 ? ":0" : ":") + remainder;
    }

    private static String armorSlotName(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> PulseLocalization.ui("Шлем", "Helmet");
            case CHEST -> PulseLocalization.ui("Нагрудник", "Chestplate");
            case LEGS -> PulseLocalization.ui("Поножи", "Leggings");
            case FEET -> PulseLocalization.ui("Ботинки", "Boots");
            default -> PulseLocalization.ui("Броня", "Armor");
        };
    }
}
