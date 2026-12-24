package dev.workutadlc.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.bind.BindManager;
import dev.workutadlc.gui.ChatHudEditor;
import dev.workutadlc.gui.HudDragManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.KeybindSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Player module: quick hotbar/inventory swap-use-return in motion for FunTime PvP items
 * with Material You Expressive floating pill indicators and auction bargain highlights.
 */
public final class FuntimeHelperModule extends Module {
    public enum HelperItem {
        TRAPKA("Трапка", "ТРАП", () -> Items.NETHERITE_SCRAP, false, null),
        WIND_CHARGE("Порыв ветра", "ВЕТЕР", () -> Items.WIND_CHARGE, false, null),
        DUST("Явная Пыль", "ПЫЛЬ", () -> Items.SUGAR, false, null),
        DISORIENT("Дезориентация", "ДЕЗО", () -> Items.ENDER_EYE, false, null),
        SNOWBALL("Снежок", "СНЕГ", () -> Items.SNOWBALL, false, null),
        PLAST("Пласт", "ПЛАСТ", () -> Items.DRIED_KELP, false, null),
        CROSSBOW("Арбалет", "АРБ", () -> Items.CROSSBOW, false, null),
        GOD_AURA("Божья аура", "АУРА", () -> Items.PHANTOM_MEMBRANE, false, null),
        FIRE_WHIRL("Огненный смерч", "СМЕРЧ", () -> Items.FIRE_CHARGE, false, null),
        CHORUS("Хорус", "ХОРУС", () -> Items.CHORUS_FRUIT, false, null),
        CHARGA("Чарка", "ЧАРКА", () -> Items.ENCHANTED_GOLDEN_APPLE, false, null),
        GOLDEN_APPLE("Золотое яблоко", "ГЕПЛ", () -> Items.GOLDEN_APPLE, false, null),
        EXP_BOTTLE("Пузырёк опыта", "ОПЫТ", () -> Items.EXPERIENCE_BOTTLE, false, null),
        FIREWORK("Фейерверк", "САЛЮТ", () -> Items.FIREWORK_ROCKET, false, null),
        POTION_ASSASSIN("Зелье Ассасина", "АССАС", () -> Items.SPLASH_POTION, true, null, "ассасин", "assassin"),
        POTION_PALADIN("Зелье Палладина", "ПАЛАД", () -> Items.SPLASH_POTION, true, null, "паладин", "палладин", "paladin"),
        POTION_WRATH("Зелье Гнева", "ГНЕВ", () -> Items.SPLASH_POTION, true, null, "гнев", "ярост", "wrath", "rage"),
        POTION_SLEEP("Зелье Снотворки", "СНОТВ", () -> Items.SPLASH_POTION, true, null, "снотвор", "sleep"),
        POTION_RADIATION("Зелье Радиации", "РАДИАЦ", () -> Items.SPLASH_POTION, true, null, "радиац", "radiation");

        final String displayName;
        final String shortLabel;
        final Supplier<Item> itemSupplier;
        final boolean donatePotion;
        final Supplier<Holder<MobEffect>> fallbackEffectSupplier;
        final String[] keywords;

        HelperItem(
                String displayName,
                String shortLabel,
                Supplier<Item> itemSupplier,
                boolean donatePotion,
                Supplier<Holder<MobEffect>> fallbackEffectSupplier,
                String... keywords
        ) {
            this.displayName = displayName;
            this.shortLabel = shortLabel;
            this.itemSupplier = itemSupplier;
            this.donatePotion = donatePotion;
            this.fallbackEffectSupplier = fallbackEffectSupplier;
            this.keywords = keywords;
        }

        public String getDisplayName() {
            return displayName;
        }

        public String getShortLabel() {
            return shortLabel;
        }

        public Item getItem() {
            return itemSupplier.get();
        }

        public boolean isCore() {
            return ordinal() < 7;
        }

        public boolean matches(ItemStack stack) {
            if (stack == null || stack.isEmpty()) {
                return false;
            }
            if (!donatePotion) {
                return stack.is(itemSupplier.get());
            }
            if (!stack.is(Items.SPLASH_POTION) && !stack.is(Items.POTION) && !stack.is(Items.LINGERING_POTION)) {
                return false;
            }
            String hover = stack.getHoverName().getString();
            ItemLore lore = stack.get(DataComponents.LORE);
            List<String> lines = List.of();
            if (lore != null && !lore.lines().isEmpty()) {
                lines = new ArrayList<>(lore.lines().size());
                for (Component c : lore.lines()) {
                    lines.add(c.getString());
                }
            }
            if (matchesPotionKeywords(hover, lines, keywords)) {
                return true;
            }
            if (fallbackEffectSupplier != null) {
                Holder<MobEffect> fallback = fallbackEffectSupplier.get();
                PotionContents pc = stack.get(DataComponents.POTION_CONTENTS);
                if (pc != null && fallback != null) {
                    for (MobEffectInstance inst : pc.getAllEffects()) {
                        if (inst.getEffect().equals(fallback)) {
                            return true;
                        }
                    }
                }
            }
            return false;
        }
    }

    public static boolean matchesPotionKeywords(String displayName, List<String> loreLines, String... keywords) {
        if (keywords == null || keywords.length == 0) {
            return false;
        }
        String cleanName = displayName != null
                ? MC_COLOR_PATTERN.matcher(displayName).replaceAll("").toLowerCase(Locale.ROOT)
                : "";
        for (String kw : keywords) {
            if (kw != null && !kw.isEmpty() && cleanName.contains(kw.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        if (loreLines != null) {
            for (String raw : loreLines) {
                if (raw == null || raw.isEmpty()) {
                    continue;
                }
                String clean = MC_COLOR_PATTERN.matcher(raw).replaceAll("").toLowerCase(Locale.ROOT);
                for (String kw : keywords) {
                    if (kw != null && !kw.isEmpty() && clean.contains(kw.toLowerCase(Locale.ROOT))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public enum AuctionTier {
        CHEAP,
        DEAL
    }

    public record AuctionLot(int slotIndex, long totalPrice, int count, String itemKey) {
        public AuctionLot(int slotIndex, long totalPrice, int count) {
            this(slotIndex, totalPrice, count, "");
        }

        public double unitPrice(boolean perItem) {
            return perItem && count > 1 ? (double) totalPrice / count : (double) totalPrice;
        }
    }

    public static final float SILENT_DOWN_PITCH = 89.5f;
    public static final float MIN_THROW_PITCH = 87.5f;
    private static final float MAX_PITCH_STEP_DOWN = 90.0f;
    private static final float MAX_PITCH_STEP_RETURN = 90.0f;

    private static final Pattern MC_COLOR_PATTERN = Pattern.compile("(?i)§[0-9a-fk-orx]");
    private static final Pattern AUCTION_CURRENCY_PRICE_PATTERN = Pattern.compile(
            "(?i)(\\d+(?:[\\s\\u00A0.,']\\d+)*)\\s*(ккк|kkk|кк|kk|к|k|m|м|b|б)?\\s*(?:[$₽€]|монет|coin|руб)"
    );
    private static final Pattern AUCTION_PRICE_PATTERN = Pattern.compile(
            "(?i)(\\d+(?:[\\s\\u00A0.,']\\d+)*)\\s*(ккк|kkk|кк|kk|к|k|m|м|b|б)?(?![\\p{L}\\d])"
    );

    private enum WindPitchState {
        IDLE,
        LOWERING,
        READY_TO_JUMP,
        WAITING_THROW,
        POST_THROW_HOLD,
        RETURNING
    }

    private final Map<HelperItem, KeybindSetting> itemBinds = new EnumMap<>(HelperItem.class);
    private final BooleanSetting showHud = addSetting(new BooleanSetting(
            "Show HUD", "Render Funtime floating item pills", true
    ));
    private final MultiSelectSetting hudOptions = addSetting(new MultiSelectSetting(
            "HUD Options", "Configure which Funtime pills & counters are shown",
            List.of("Only Available", "Only Bound", "Show Count"),
            Set.of("Show Count")
    ), showHud::get);
    private final NumberSetting returnDelay = addSetting(new NumberSetting(
            "Return Delay", "Ticks before swapping the used item back (0 = instant)", 0.0, 5.0, 1.0, 0.0, "t"
    ));
    private final NumberSetting windDelay = addSetting(new NumberSetting(
            "Wind Delay", "Delay after jump before throwing Wind Charge", 0.0, 0.40, 0.05, 0.0, "s"
    ));
    private final BooleanSetting auctionHighlight = addSetting(new BooleanSetting(
            "Аукцион", "Подсвечивать дешёвые (зелёный) и выгодные (синий) лоты на аукционе", true
    ));
    private final BooleanSetting auctionPerItem = addSetting(new BooleanSetting(
            "Цена за 1 шт", "Сравнивать цену на аукционе в пересчёте на 1 предмет", true
    ), auctionHighlight::get);
    private final BooleanSetting workInGui = addSetting(new BooleanSetting(
            "Work In GUI", "Allow hotkeys while non-text GUI screens are open", false
    ));

    private final SpringAnimation hudVisAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation hudBoxWidthAnim = new SpringAnimation(90.0f, SpringAnimation.SPATIAL_DEFAULT);
    private final SpringAnimation hudBoxHeightAnim = new SpringAnimation(18.0f, SpringAnimation.SPATIAL_DEFAULT);
    private final Map<HelperItem, SpringAnimation> pillCooldownAnims = new EnumMap<>(HelperItem.class);
    private final Map<HelperItem, SpringAnimation> pillPopAnims = new EnumMap<>(HelperItem.class);
    private final Map<HelperItem, Integer> lastRenderedCounts = new EnumMap<>(HelperItem.class);
    private final Map<Integer, AuctionTier> auctionHighlights = new HashMap<>();
    private int lastAuctionContainerId = -1;
    private long lastAuctionScanMs = 0L;

    private int pendingInvSlot = -1;
    private int pendingHotbarSlot = -1;
    private int restoreHotbarSlot = -1;
    private int restoreTicksRemaining = 0;
    private boolean pendingSwapInFlight = false;
    private int windChargeDelayTicks = 0;
    private WindPitchState windPitchState = WindPitchState.IDLE;
    private float silentServerPitch = 0.0f;
    private float silentServerYaw = 0.0f;
    private boolean windSwapPending = false;
    private boolean pendingWindJumpInput = false;
    private HelperItem queuedItem = null;
    private Bind queuedItemBind = null;
    private boolean queuedWindCharge = false;
    private HelperItem activeConsumeItem = null;
    private InteractionHand activeConsumeHand = null;
    private int consumeStartCount = 0;
    private double lastConsumeX = 0.0;
    private double lastConsumeY = 0.0;
    private double lastConsumeZ = 0.0;
    private int consumeTicksHeld = 0;
    private int consumeStartHotbarSlot = -1;
    private boolean cancelActiveConsumeRequested = false;
    private final AtomicInteger actionEpoch = new AtomicInteger();
    private LocalPlayer lastPlayer = null;
    private ClientLevel lastLevel = null;
    private final Map<HelperItem, ItemStack> cachedFallbackStacks = new EnumMap<>(HelperItem.class);
    private final Map<HelperItem, Integer> cachedTickCounts = new EnumMap<>(HelperItem.class);
    private final Map<HelperItem, ItemStack> cachedTickIcons = new EnumMap<>(HelperItem.class);
    private boolean tickCacheValid = false;

    public static boolean shouldRestoreImmediately(int returnDelayTicks, boolean holdUse) {
        return !holdUse && returnDelayTicks <= 0;
    }

    public static int effectiveReturnDelay(HelperItem target, int configuredDelayTicks) {
        int delay = Math.max(0, configuredDelayTicks);
        return target == HelperItem.WIND_CHARGE ? Math.max(1, delay) : delay;
    }

    public static boolean requiresHoldUse(HelperItem item, ItemStack stack) {
        if (item == HelperItem.CHORUS || item == HelperItem.CHARGA || item == HelperItem.GOLDEN_APPLE) {
            return true;
        }
        if (stack != null && !stack.isEmpty()) {
            return stack.is(Items.CHORUS_FRUIT)
                    || stack.is(Items.GOLDEN_APPLE)
                    || stack.is(Items.ENCHANTED_GOLDEN_APPLE)
                    || stack.is(Items.POTION);
        }
        return false;
    }

    public FuntimeHelperModule() {
        super("funtime_helper", "FuntimeHelper", "Swap-use-return FunTime items in motion with HUD indicator",
                Category.PLAYER, Bind.NONE, false, ModuleTier.RAGE);
        for (HelperItem hi : HelperItem.values()) {
            itemBinds.put(hi, addSetting(new KeybindSetting(
                    hi.displayName, "Bind to swap & use " + hi.displayName, Bind.NONE
            )));
        }
    }

    public static int computeWindDelayTicks(double seconds) {
        return Math.max(0, (int) Math.round(seconds * 20.0));
    }

    public int getWindChargeDelayTicks() {
        return computeWindDelayTicks(windDelay.get());
    }

    public boolean consumeWindJumpInput() {
        if (!isEnabled() || !pendingWindJumpInput) {
            return false;
        }
        pendingWindJumpInput = false;
        return true;
    }

    private static double gcdOf(double sensitivity) {
        double f = sensitivity * 0.6 + 0.2;
        return f * f * f * 1.2;
    }

    public static float stepSilentPitch(float currentPitch, float targetPitch, float maxStepDeg, double sensitivity) {
        double gcd = gcdOf(sensitivity);
        float diff = targetPitch - currentPitch;
        float clamped = Mth.clamp(diff, -maxStepDeg, maxStepDeg);
        if (gcd < 1e-5) {
            return Mth.clamp(currentPitch + clamped, -90.0f, 90.0f);
        }
        double rawSteps = clamped / gcd;
        long steps = (long) (rawSteps >= 0.0 ? Math.floor(rawSteps) : Math.ceil(rawSteps));
        if (steps == 0L && Math.abs(diff) >= gcd * 0.5) {
            steps = diff > 0.0f ? 1L : -1L;
        }
        float next = (float) (currentPitch + steps * gcd);
        if (next > 90.0f) {
            long maxUp = (long) Math.floor((90.0 - currentPitch) / gcd);
            next = (float) (currentPitch + maxUp * gcd);
        } else if (next < -90.0f) {
            long maxDn = (long) Math.ceil((-90.0 - currentPitch) / gcd);
            next = (float) (currentPitch + maxDn * gcd);
        }
        return Mth.clamp(next, -90.0f, 90.0f);
    }

    public boolean isSilentPitchDownActive() {
        return isEnabled() && (windPitchState != WindPitchState.IDLE || windSwapPending);
    }

    public boolean isWindChargeBusy() {
        return isEnabled() && (queuedWindCharge || windPitchState != WindPitchState.IDLE || windSwapPending);
    }

    public boolean isSilentYawLocked() {
        return isEnabled() && (windPitchState == WindPitchState.LOWERING
                || windPitchState == WindPitchState.READY_TO_JUMP
                || windPitchState == WindPitchState.WAITING_THROW
                || windPitchState == WindPitchState.POST_THROW_HOLD
                || windSwapPending);
    }

    public float getSilentPitch() {
        return silentServerPitch;
    }

    public float getSilentYaw() {
        return silentServerYaw;
    }

    @Override
    protected void onDisable() {
        actionEpoch.incrementAndGet();
        windChargeDelayTicks = 0;
        windPitchState = WindPitchState.IDLE;
        windSwapPending = false;
        pendingWindJumpInput = false;
        queuedItem = null;
        queuedItemBind = null;
        queuedWindCharge = false;
        pendingSwapInFlight = false;
        cancelActiveConsumeRequested = false;
        auctionHighlights.clear();
        lastAuctionContainerId = -1;
        tickCacheValid = false;
        cachedTickCounts.clear();
        cachedTickIcons.clear();
        lastPlayer = null;
        lastLevel = null;
        stopActiveConsume(Minecraft.getInstance());
    }

    public static boolean isAuctionTitle(String title) {
        if (title == null || title.isBlank()) {
            return false;
        }
        String lower = MC_COLOR_PATTERN.matcher(title).replaceAll("").toLowerCase(Locale.ROOT);
        return lower.contains("аукцион") || lower.contains("auction") || lower.contains("[ah]");
    }

    public static long parseAuctionPrice(List<String> loreLines) {
        if (loreLines == null || loreLines.isEmpty()) {
            return -1L;
        }
        for (String rawLine : loreLines) {
            if (rawLine == null || rawLine.isBlank()) {
                continue;
            }
            String line = MC_COLOR_PATTERN.matcher(rawLine).replaceAll("").trim();
            String lower = line.toLowerCase(Locale.ROOT);
            int keyIdx = findPriceKeywordIndex(lower);
            boolean hasCurrency = line.indexOf('$') >= 0 || line.indexOf('₽') >= 0 || line.indexOf('€') >= 0
                    || lower.contains("монет") || lower.contains("coin") || lower.contains("руб");
            if (keyIdx < 0 && !hasCurrency) {
                continue;
            }
            String searchSlice = line;
            if (keyIdx >= 0) {
                int colonIdx = line.indexOf(':', keyIdx);
                searchSlice = (colonIdx >= 0 && colonIdx - keyIdx <= 24)
                        ? line.substring(colonIdx + 1)
                        : line.substring(keyIdx);
            }
            Matcher mCurr = AUCTION_CURRENCY_PRICE_PATTERN.matcher(searchSlice);
            while (mCurr.find()) {
                long parsed = parseNumericAmount(mCurr.group(1), mCurr.group(2));
                if (parsed > 0L) {
                    return parsed;
                }
            }
            Matcher m = AUCTION_PRICE_PATTERN.matcher(searchSlice);
            while (m.find()) {
                long parsed = parseNumericAmount(m.group(1), m.group(2));
                if (parsed > 0L) {
                    return parsed;
                }
            }
        }
        return -1L;
    }

    private static int findPriceKeywordIndex(String lower) {
        String[] keys = {"цена", "стоимость", "price", "cost"};
        int best = -1;
        for (String k : keys) {
            int idx = lower.indexOf(k);
            if (idx >= 0 && (best < 0 || idx < best)) {
                best = idx;
            }
        }
        return best;
    }

    private static long parseNumericAmount(String numStr, String suffix) {
        if (numStr == null || numStr.isBlank()) {
            return -1L;
        }
        String compact = numStr.trim().replaceAll("[\\s'\\u00A0]+", "");
        if (compact.isEmpty()) {
            return -1L;
        }
        double mult = 1.0;
        if (suffix != null && !suffix.isEmpty()) {
            String s = suffix.toLowerCase(Locale.ROOT);
            mult = switch (s) {
                case "k", "к" -> 1_000.0;
                case "kk", "кк", "m", "м" -> 1_000_000.0;
                case "kkk", "ккк", "b", "б" -> 1_000_000_000.0;
                default -> 1.0;
            };
        }
        try {
            if (mult > 1.0) {
                String normalized = compact.replace(',', '.');
                int lastDot = normalized.lastIndexOf('.');
                if (lastDot > 0 && normalized.indexOf('.') != lastDot) {
                    normalized = normalized.substring(0, lastDot).replace(".", "") + normalized.substring(lastDot);
                }
                return Math.round(Double.parseDouble(normalized) * mult);
            }
            if (compact.matches(".*\\d[.,]\\d{1,2}$")) {
                int sepIdx = Math.max(compact.lastIndexOf('.'), compact.lastIndexOf(','));
                compact = compact.substring(0, sepIdx);
            }
            String digitsOnly = compact.replace(".", "").replace(",", "");
            return digitsOnly.isEmpty() ? -1L : Long.parseLong(digitsOnly);
        } catch (NumberFormatException ignored) {
            return -1L;
        }
    }

    public static Map<Integer, AuctionTier> classifyAuctionSlotsByItem(List<AuctionLot> lots, boolean perItem) {
        if (lots == null || lots.size() < 2) {
            return Map.of();
        }
        Map<String, List<AuctionLot>> byKey = new HashMap<>();
        for (AuctionLot lot : lots) {
            String key = (lot.itemKey() == null || lot.itemKey().isEmpty()) ? "__all__" : lot.itemKey();
            byKey.computeIfAbsent(key, _ -> new ArrayList<>()).add(lot);
        }
        Map<Integer, AuctionTier> result = new HashMap<>();
        for (List<AuctionLot> group : byKey.values()) {
            if (group.size() >= 2) {
                result.putAll(classifyAuctionSlots(group, perItem));
            }
        }
        return result;
    }

    public static Map<Integer, AuctionTier> classifyAuctionSlots(List<AuctionLot> lots, boolean perItem) {
        if (lots == null || lots.size() < 2) {
            return Map.of();
        }
        List<AuctionLot> valid = new ArrayList<>(lots.size());
        double minPrice = Double.MAX_VALUE;
        double maxPrice = 0.0;
        for (AuctionLot lot : lots) {
            double p = lot.unitPrice(perItem);
            if (p <= 0.0 || !Double.isFinite(p)) {
                continue;
            }
            valid.add(lot);
            if (p < minPrice) minPrice = p;
            if (p > maxPrice) maxPrice = p;
        }
        if (valid.size() < 2 || maxPrice <= minPrice * 1.02) {
            return Map.of();
        }

        double[] sorted = new double[valid.size()];
        for (int i = 0; i < valid.size(); i++) {
            sorted[i] = valid.get(i).unitPrice(perItem);
        }
        Arrays.sort(sorted);
        int mid = sorted.length / 2;
        double median = (sorted.length % 2 == 1) ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) * 0.5;

        double cheapCutoff = minPrice * 1.05;
        double dealCutoff = Math.min(median * 0.92, Math.max(median * 0.85, minPrice * 1.25));
        Map<Integer, AuctionTier> result = new HashMap<>();
        for (AuctionLot lot : valid) {
            double p = lot.unitPrice(perItem);
            if (p <= cheapCutoff) {
                result.put(lot.slotIndex(), AuctionTier.CHEAP);
            } else if (p < median && p <= dealCutoff) {
                result.put(lot.slotIndex(), AuctionTier.DEAL);
            }
        }
        return result;
    }

    public void updateAuctionHighlights(AbstractContainerMenu menu, Component screenTitle) {
        if (!isEnabled() || !auctionHighlight.get() || menu == null || screenTitle == null
                || !isAuctionTitle(screenTitle.getString())) {
            auctionHighlights.clear();
            lastAuctionContainerId = -1;
            return;
        }
        long now = System.currentTimeMillis();
        if (menu.containerId == lastAuctionContainerId && now - lastAuctionScanMs < 120L) {
            return;
        }
        lastAuctionContainerId = menu.containerId;
        lastAuctionScanMs = now;

        List<AuctionLot> lots = new ArrayList<>();
        for (Slot slot : menu.slots) {
            if (slot == null || slot.container instanceof Inventory || !slot.hasItem()) {
                continue;
            }
            ItemStack stack = slot.getItem();
            ItemLore lore = stack.get(DataComponents.LORE);
            if (lore == null || lore.lines().isEmpty()) {
                continue;
            }
            List<String> lines = new ArrayList<>(lore.lines().size());
            for (Component c : lore.lines()) {
                lines.add(c.getString());
            }
            long price = parseAuctionPrice(lines);
            if (price > 0L) {
                String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                String itemName = MC_COLOR_PATTERN.matcher(stack.getHoverName().getString()).replaceAll("").trim().toLowerCase(Locale.ROOT);
                lots.add(new AuctionLot(slot.index, price, Math.max(1, stack.getCount()), itemId + "|" + itemName));
            }
        }
        auctionHighlights.clear();
        auctionHighlights.putAll(classifyAuctionSlotsByItem(lots, auctionPerItem.get()));
    }

    public AuctionTier getAuctionTier(Slot slot) {
        if (!isEnabled() || !auctionHighlight.get() || slot == null || slot.container instanceof Inventory) {
            return null;
        }
        return auctionHighlights.get(slot.index);
    }

    @Override
    public void onInputEvent(Bind.InputType type, int code, int action, int modifiers) {
        if (!isEnabled() || action != InputConstants.PRESS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gameMode == null
                || Module.isScreenBlocking(mc, workInGui.get())
                || AutoSwapModule.isWheelActive() || EmotesModule.isWheelActive()) {
            return;
        }
        Map.Entry<HelperItem, KeybindSetting> matched = findMatchedItemBind(type, code, modifiers);
        if (matched == null) {
            return;
        }
        HelperItem hi = matched.getKey();
        if (hi == HelperItem.WIND_CHARGE) {
            queuedWindCharge = true;
        } else if (activeConsumeItem == hi && queuedItem == null) {
            cancelActiveConsumeRequested = true;
        } else {
            cancelActiveConsumeRequested = false;
            queuedItem = hi;
            queuedItemBind = matched.getValue().get();
        }
    }

    private Map.Entry<HelperItem, KeybindSetting> findMatchedItemBind(Bind.InputType type, int code, int modifiers) {
        for (Map.Entry<HelperItem, KeybindSetting> entry : itemBinds.entrySet()) {
            Bind bind = entry.getValue().get();
            if (bind.hasModifiers() && bind.matchesExact(type, code, modifiers)) {
                return entry;
            }
        }
        boolean chordConsumed = BindManager.getInstance().hasMatchingChord(type, code, modifiers);
        for (Map.Entry<HelperItem, KeybindSetting> entry : itemBinds.entrySet()) {
            Bind bind = entry.getValue().get();
            if (!bind.hasModifiers() && bind.matchesPress(type, code, modifiers, chordConsumed)) {
                return entry;
            }
        }
        return null;
    }

    private static boolean hasItem(LocalPlayer player, HelperItem target) {
        Inventory inv = player.getInventory();
        if (target.matches(inv.getSelectedItem()) || target.matches(player.getOffhandItem())) {
            return true;
        }
        for (int slot = 0; slot < 36; slot++) {
            if (target.matches(inv.getItem(slot))) {
                return true;
            }
        }
        return false;
    }

    private void startWindChargeJump(Minecraft mc, double sensitivity) {
        LocalPlayer player = mc.player;
        if (player == null || windPitchState != WindPitchState.IDLE || !hasItem(player, HelperItem.WIND_CHARGE)) {
            return;
        }
        silentServerYaw = player.getYRot();
        silentServerPitch = stepSilentPitch(player.getXRot(), SILENT_DOWN_PITCH, MAX_PITCH_STEP_DOWN, sensitivity);
        if (silentServerPitch >= MIN_THROW_PITCH) {
            if (getWindChargeDelayTicks() == 0) {
                if (player.onGround() && isWindReadyInHotbarOrOffhand(player)) {
                    pendingWindJumpInput = true;
                }
                // Send the look-down rotation in this tick's movement packet first;
                // the UseItem packet is sent next tick with the matching rotation.
                windChargeDelayTicks = 1;
                windPitchState = WindPitchState.WAITING_THROW;
            } else {
                windPitchState = WindPitchState.READY_TO_JUMP;
            }
        } else {
            windPitchState = WindPitchState.LOWERING;
        }
    }

    private static boolean isWindReadyInHotbarOrOffhand(LocalPlayer player) {
        Inventory inv = player.getInventory();
        if (HelperItem.WIND_CHARGE.matches(inv.getSelectedItem())
                || HelperItem.WIND_CHARGE.matches(player.getOffhandItem())) {
            return true;
        }
        for (int s = 0; s < 9; s++) {
            if (HelperItem.WIND_CHARGE.matches(inv.getItem(s))) {
                return true;
            }
        }
        return false;
    }

    private void stepReturnPitch(float targetPitch, double sensitivity) {
        silentServerPitch = stepSilentPitch(silentServerPitch, targetPitch, MAX_PITCH_STEP_RETURN, sensitivity);
        float settleThreshold = Math.max(0.8f, (float) gcdOf(sensitivity) * 1.5f);
        windPitchState = Math.abs(targetPitch - silentServerPitch) <= settleThreshold
                ? WindPitchState.IDLE
                : WindPitchState.RETURNING;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.gameMode == null) {
            actionEpoch.incrementAndGet();
            windChargeDelayTicks = 0;
            windPitchState = WindPitchState.IDLE;
            windSwapPending = false;
            pendingWindJumpInput = false;
            queuedItem = null;
            queuedItemBind = null;
            queuedWindCharge = false;
            pendingSwapInFlight = false;
            pendingInvSlot = -1;
            pendingHotbarSlot = -1;
            restoreHotbarSlot = -1;
            restoreTicksRemaining = 0;
            tickCacheValid = false;
            cachedTickCounts.clear();
            cachedTickIcons.clear();
            lastPlayer = null;
            lastLevel = null;
            stopActiveConsume(mc);
            return;
        }
        if (mc.player != lastPlayer || mc.level != lastLevel) {
            actionEpoch.incrementAndGet();
            lastPlayer = mc.player;
            lastLevel = mc.level;
            pendingInvSlot = -1;
            pendingHotbarSlot = -1;
            restoreHotbarSlot = -1;
            restoreTicksRemaining = 0;
            pendingSwapInFlight = false;
            windSwapPending = false;
            pendingWindJumpInput = false;
        }
        refreshHudItemCache(mc.player);

        if (cancelActiveConsumeRequested) {
            cancelActiveConsumeRequested = false;
            stopActiveConsume(mc);
        }

        double sens = mc.options != null ? mc.options.sensitivity().get() : 0.5;
        if (queuedWindCharge) {
            queuedWindCharge = false;
            startWindChargeJump(mc, sens);
        } else {
            switch (windPitchState) {
                case LOWERING -> {
                    silentServerPitch = stepSilentPitch(silentServerPitch, SILENT_DOWN_PITCH, MAX_PITCH_STEP_DOWN, sens);
                    if (silentServerPitch >= MIN_THROW_PITCH) {
                        windPitchState = WindPitchState.READY_TO_JUMP;
                    }
                }
                case READY_TO_JUMP -> {
                    if (mc.player.onGround() && isWindReadyInHotbarOrOffhand(mc.player)) {
                        pendingWindJumpInput = true;
                    }
                    int delayTicks = getWindChargeDelayTicks();
                    windChargeDelayTicks = Math.max(1, delayTicks);
                    windPitchState = WindPitchState.WAITING_THROW;
                }
                case WAITING_THROW -> {
                    if (windChargeDelayTicks > 0) {
                        windChargeDelayTicks--;
                    }
                    if (windChargeDelayTicks <= 0) {
                        executeSilentWindCharge(mc);
                        windPitchState = WindPitchState.POST_THROW_HOLD;
                    }
                }
                case POST_THROW_HOLD -> {
                    if (!windSwapPending) {
                        windPitchState = WindPitchState.RETURNING;
                    }
                }
                case RETURNING -> stepReturnPitch(mc.player.getXRot(), sens);
                case IDLE -> {
                }
            }
        }

        if (restoreTicksRemaining > 0 && activeConsumeItem == null) {
            restoreTicksRemaining--;
            if (restoreTicksRemaining == 0) {
                executePendingRestore(mc);
            }
        }

        if (queuedItem != null && !pendingSwapInFlight) {
            HelperItem toUse = queuedItem;
            Bind toUseBind = queuedItemBind;
            queuedItem = null;
            queuedItemBind = null;
            triggerItem(mc, toUse, toUseBind);
        } else if (activeConsumeItem != null) {
            tickActiveConsume(mc);
        }
    }

    private void executeSilentWindCharge(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) {
            return;
        }
        float savedPitch = player.getXRot();
        float savedPitchO = player.xRotO;
        float savedYaw = player.getYRot();
        float savedYawO = player.yRotO;
        try {
            // Temporarily align both yaw & pitch so ServerboundUseItemPacket & client prediction throw straight down
            player.setYRot(silentServerYaw);
            player.yRotO = silentServerYaw;
            player.setXRot(silentServerPitch);
            player.xRotO = silentServerPitch;
            triggerItem(mc, HelperItem.WIND_CHARGE, null);
        } finally {
            player.setYRot(savedYaw);
            player.yRotO = savedYawO;
            player.setXRot(savedPitch);
            player.xRotO = savedPitchO;
        }
    }

    private void triggerItem(Minecraft mc, HelperItem target, Bind triggerBind) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || pendingSwapInFlight) {
            return;
        }

        // Complete any active consume or previous restore before initiating a new swap
        if (activeConsumeItem != null) {
            stopActiveConsume(mc);
        } else if (restoreHotbarSlot >= 0 || pendingInvSlot >= 0) {
            executePendingRestore(mc);
        }

        Inventory inv = player.getInventory();
        int currentHotbar = inv.getSelectedSlot();

        // 1. Check currently held item (main hand or offhand)
        ItemStack currentStack = inv.getSelectedItem();
        if (target.matches(currentStack)) {
            activateItemInHand(mc, player, target, triggerBind, InteractionHand.MAIN_HAND, false);
            return;
        }
        if (target.matches(player.getOffhandItem())) {
            activateItemInHand(mc, player, target, triggerBind, InteractionHand.OFF_HAND, false);
            return;
        }

        // 2. Check hotbar (0..8)
        for (int slot = 0; slot < 9; slot++) {
            if (target.matches(inv.getItem(slot))) {
                restoreHotbarSlot = currentHotbar;
                inv.setSelectedSlot(slot);
                activateItemInHand(mc, player, target, triggerBind, InteractionHand.MAIN_HAND, true);
                return;
            }
        }

        // 3. Check main inventory (9..35) -> atomic SWAP in motion without opening inventory
        if (player.containerMenu != player.inventoryMenu) {
            return;
        }
        for (int slot = 9; slot < 36; slot++) {
            if (target.matches(inv.getItem(slot))) {
                final int swapSlot = slot;
                final int hotbarSlot = currentHotbar;
                final boolean isWind = target == HelperItem.WIND_CHARGE;
                final boolean silentPitch = isWind && isSilentPitchDownActive();
                final float pitchToUse = silentServerPitch;
                final float yawToUse = silentServerYaw;
                final int expectedEpoch = actionEpoch.get();
                GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
                pendingSwapInFlight = true;
                if (isWind) {
                    windSwapPending = true;
                }
                Runnable postAction = () -> {
                    pendingSwapInFlight = false;
                    if (isWind) {
                        windSwapPending = false;
                    }
                    if (!isEnabled() || actionEpoch.get() != expectedEpoch || mc.player != player || mc.gameMode == null) {
                        return;
                    }
                    int curSel = inv.getSelectedSlot();
                    if (curSel != hotbarSlot && target.matches(inv.getItem(hotbarSlot))) {
                        if (restoreHotbarSlot < 0) {
                            restoreHotbarSlot = curSel;
                        }
                        inv.setSelectedSlot(hotbarSlot);
                    }
                    pendingInvSlot = swapSlot;
                    pendingHotbarSlot = hotbarSlot;
                    if (!target.matches(player.getItemInHand(InteractionHand.MAIN_HAND))) {
                        executePendingRestore(mc);
                        return;
                    }
                    if (isWind && player.onGround()) {
                        pendingWindJumpInput = true;
                    }
                    if (silentPitch) {
                        float sp = player.getXRot();
                        float spo = player.xRotO;
                        float sy = player.getYRot();
                        float syo = player.yRotO;
                        try {
                            player.setYRot(yawToUse);
                            player.yRotO = yawToUse;
                            player.setXRot(pitchToUse);
                            player.xRotO = pitchToUse;
                            activateItemInHand(mc, player, target, triggerBind, InteractionHand.MAIN_HAND, true);
                        } finally {
                            player.setYRot(sy);
                            player.yRotO = syo;
                            player.setXRot(sp);
                            player.xRotO = spo;
                        }
                    } else {
                        activateItemInHand(mc, player, target, triggerBind, InteractionHand.MAIN_HAND, true);
                    }
                };
                Runnable onCancel = () -> {
                    pendingSwapInFlight = false;
                    if (isWind) {
                        windSwapPending = false;
                    }
                };
                if (guiMove != null) {
                    guiMove.runOrEnqueueWithPostAction(
                            mc, player.inventoryMenu.containerId, swapSlot, hotbarSlot,
                            ContainerInput.SWAP, postAction, onCancel
                    );
                } else {
                    mc.gameMode.handleContainerInput(
                            player.inventoryMenu.containerId, swapSlot, hotbarSlot, ContainerInput.SWAP, player
                    );
                    postAction.run();
                }
                return;
            }
        }
    }

    private void activateItemInHand(
            Minecraft mc, LocalPlayer player, HelperItem target, Bind triggerBind,
            InteractionHand hand, boolean swappedSlot
    ) {
        ItemStack stack = player.getItemInHand(hand);
        if (requiresHoldUse(target, stack)) {
            activeConsumeItem = target;
            activeConsumeHand = hand;
            consumeStartCount = stack.getCount();
            consumeStartHotbarSlot = hand == InteractionHand.MAIN_HAND ? player.getInventory().getSelectedSlot() : -1;
            lastConsumeX = player.getX();
            lastConsumeY = player.getY();
            lastConsumeZ = player.getZ();
            consumeTicksHeld = 0;
            restoreTicksRemaining = 0;
            if (mc.options != null) {
                mc.options.keyUse.setDown(true);
            }
            useHand(mc, player, hand);
        } else {
            useHand(mc, player, hand);
            if (swappedSlot) {
                int delay = effectiveReturnDelay(target, returnDelay.getInt());
                if (pendingInvSlot >= 0) {
                    // Wait at least 1 tick after inventory swap + useItem so the server processes
                    // the item use before the swap-back packet arrives.
                    restoreTicksRemaining = Math.max(1, delay);
                } else if (shouldRestoreImmediately(delay, false)) {
                    executePendingRestore(mc);
                } else {
                    restoreTicksRemaining = delay;
                }
            }
        }
    }

    private void tickActiveConsume(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || activeConsumeItem == null || activeConsumeHand == null) {
            stopActiveConsume(mc);
            return;
        }
        consumeTicksHeld++;
        boolean screenOpen = mc.gui != null && mc.gui.screen() != null;
        ItemStack handStack = player.getItemInHand(activeConsumeHand);
        boolean itemGoneOrChanged = handStack.isEmpty() || !activeConsumeItem.matches(handStack);
        boolean slotSwitched = activeConsumeHand == InteractionHand.MAIN_HAND
                && consumeStartHotbarSlot >= 0
                && player.getInventory().getSelectedSlot() != consumeStartHotbarSlot;
        boolean countDropped = !handStack.isEmpty() && handStack.getCount() < consumeStartCount;
        double dx = player.getX() - lastConsumeX;
        double dy = player.getY() - lastConsumeY;
        double dz = player.getZ() - lastConsumeZ;
        boolean chorusTeleported = activeConsumeItem == HelperItem.CHORUS && (dx * dx + dy * dy + dz * dz > 12.25);
        boolean finishedUsing = consumeTicksHeld >= 4 && !player.isUsingItem();
        boolean timedOut = consumeTicksHeld >= 45;

        if (screenOpen || itemGoneOrChanged || slotSwitched || countDropped
                || chorusTeleported || finishedUsing || timedOut) {
            if (slotSwitched) {
                restoreHotbarSlot = -1;
            }
            stopActiveConsume(mc);
            return;
        }
        if (mc.options != null) {
            mc.options.keyUse.setDown(true);
        }
        if (consumeTicksHeld <= 2 && !player.isUsingItem()) {
            useHand(mc, player, activeConsumeHand);
        }
        lastConsumeX = player.getX();
        lastConsumeY = player.getY();
        lastConsumeZ = player.getZ();
    }

    private void stopActiveConsume(Minecraft mc) {
        if (activeConsumeItem != null) {
            if (mc != null && mc.options != null) {
                mc.options.keyUse.setDown(false);
            }
            if (mc != null && mc.player != null && mc.gameMode != null && mc.player.isUsingItem()) {
                mc.gameMode.releaseUsingItem(mc.player);
            }
        }
        activeConsumeItem = null;
        activeConsumeHand = null;
        consumeStartCount = 0;
        consumeStartHotbarSlot = -1;
        consumeTicksHeld = 0;
        cancelActiveConsumeRequested = false;
        executePendingRestore(mc);
    }

    private static void useHand(Minecraft mc, LocalPlayer player, InteractionHand hand) {
        if (player.isUsingItem()) {
            mc.gameMode.releaseUsingItem(player);
        }
        ItemStack stack = player.getItemInHand(hand);
        InteractionResult result = mc.gameMode.useItem(player, hand);
        if (result instanceof InteractionResult.Success success
                && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
            player.swing(hand, stack.getInteractAnimation(), false);
        }
    }

    private void executePendingRestore(Minecraft mc) {
        restoreTicksRemaining = 0;
        if (mc == null || mc.player == null || mc.gameMode == null) {
            pendingInvSlot = -1;
            pendingHotbarSlot = -1;
            restoreHotbarSlot = -1;
            pendingSwapInFlight = false;
            return;
        }
        LocalPlayer player = mc.player;
        if (pendingInvSlot >= 0 && pendingHotbarSlot >= 0) {
            if (player.containerMenu != player.inventoryMenu) {
                restoreTicksRemaining = 1;
                return;
            }
            int invSlot = pendingInvSlot;
            int hotSlot = pendingHotbarSlot;
            pendingInvSlot = -1;
            pendingHotbarSlot = -1;
            GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
            if (guiMove != null) {
                guiMove.runOrEnqueueWithPostAction(
                        mc, player.inventoryMenu.containerId, invSlot, hotSlot, ContainerInput.SWAP, null, null
                );
            } else {
                mc.gameMode.handleContainerInput(
                        player.inventoryMenu.containerId,
                        invSlot,
                        hotSlot,
                        ContainerInput.SWAP,
                        player
                );
            }
        }
        if (restoreHotbarSlot >= 0 && restoreHotbarSlot < 9) {
            player.getInventory().setSelectedSlot(restoreHotbarSlot);
            restoreHotbarSlot = -1;
        }
    }

    private void refreshHudItemCache(LocalPlayer player) {
        cachedTickCounts.clear();
        cachedTickIcons.clear();
        Inventory inv = player.getInventory();
        for (HelperItem hi : HelperItem.values()) {
            int count = 0;
            ItemStack matched = ItemStack.EMPTY;
            for (int s = 0; s < 36; s++) {
                ItemStack st = inv.getItem(s);
                if (hi.matches(st)) {
                    count += st.getCount();
                    if (matched.isEmpty()) {
                        matched = st;
                    }
                }
            }
            ItemStack offhand = inv.getItem(Inventory.SLOT_OFFHAND);
            if (hi.matches(offhand)) {
                count += offhand.getCount();
                if (matched.isEmpty()) {
                    matched = offhand;
                }
            }
            cachedTickCounts.put(hi, count);
            cachedTickIcons.put(hi, matched.isEmpty()
                    ? cachedFallbackStacks.computeIfAbsent(hi, h -> new ItemStack(h.getItem()))
                    : matched);
        }
        tickCacheValid = true;
    }

    public static int computeTopRowCount(int totalItems) {
        if (totalItems <= 4) {
            return totalItems;
        }
        return totalItems / 2;
    }

    private static String shortItemLabel(HelperItem hi) {
        return hi.getShortLabel();
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if ((!isEnabled() && getToggleAnim().getValue() <= 0.02f) || !showHud.get() || ChatHudEditor.isActive()) {
            return;
        }
        renderHudPills(ctx, dt, false);
    }

    public void renderHudPills(PulseDrawContext ctx, float dt, boolean editorPreview) {
        if (!showHud.get() || (!isEnabled() && getToggleAnim().getValue() <= 0.02f && !editorPreview)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null && !editorPreview) {
            return;
        }

        float targetVis = editorPreview ? 1.0f : Math.max(0.0f, Math.min(1.0f, getToggleAnim().getValue()));
        hudVisAnim.setTarget(targetVis);
        float vis = editorPreview ? 1.0f : Math.max(0.0f, Math.min(1.06f, hudVisAnim.update(dt)));
        float anim = Math.min(1.0f, vis);
        if (anim <= 0.02f) {
            return;
        }

        Inventory inv = player != null ? player.getInventory() : null;
        HelperItem[] allItems = HelperItem.values();
        record PillEntry(HelperItem item, ItemStack iconStack, int count, float cooldown, String label, boolean bound) {}
        List<PillEntry> visible = new ArrayList<>();

        boolean onlyAvail = hudOptions.isSelected("Only Available");
        boolean onlyBnd = hudOptions.isSelected("Only Bound");
        boolean dispCount = hudOptions.isSelected("Show Count");

        for (HelperItem hi : allItems) {
            int count = 0;
            ItemStack icon = cachedFallbackStacks.computeIfAbsent(hi, h -> new ItemStack(h.getItem()));
            if (inv != null) {
                if (!tickCacheValid) {
                    refreshHudItemCache(player);
                }
                count = cachedTickCounts.getOrDefault(hi, 0);
                icon = cachedTickIcons.getOrDefault(hi, icon);
            } else if (editorPreview && visible.size() < 6) {
                count = 4;
            }
            Bind bind = itemBinds.get(hi).get();
            if (!hi.isCore() && count == 0 && !bind.isBound()) {
                continue;
            }
            if (!editorPreview && onlyAvail && count == 0) {
                continue;
            }
            if (!editorPreview && onlyBnd && !bind.isBound()) {
                continue;
            }
            float rawCd = player != null ? player.getCooldowns().getCooldownPercent(icon, 0.0f) : 0.0f;
            SpringAnimation cdAnim = pillCooldownAnims.computeIfAbsent(hi,
                    _ -> new SpringAnimation(rawCd, SpringAnimation.EFFECTS_FAST));
            if (rawCd > cdAnim.getValue() + 0.2f) {
                cdAnim.snapTo(rawCd);
            }
            cdAnim.setTarget(rawCd);
            float cd = editorPreview ? rawCd : Mth.clamp(cdAnim.update(dt), 0.0f, 1.0f);

            SpringAnimation popAnim = pillPopAnims.computeIfAbsent(hi,
                    _ -> new SpringAnimation(1.0f, SpringAnimation.SPATIAL_FAST));
            Integer prevCnt = lastRenderedCounts.put(hi, count);
            if (!editorPreview && prevCnt != null && count < prevCnt) {
                popAnim.snapTo(1.16f);
            }
            popAnim.setTarget(1.0f);
            if (!editorPreview) {
                popAnim.update(dt);
            }

            String label = bind.isBound() ? bind.getKeyDisplayName() : shortItemLabel(hi);
            visible.add(new PillEntry(hi, icon, count, cd, label, bind.isBound()));
        }

        if (visible.isEmpty()) {
            return;
        }

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
        float sc = ui != null ? ui.getHudScale() : 1.0f;

        float pillH = 17.0f;
        float radius = 5;
        float iconSize = 11.0f;
        float padL = 5.5f;
        float gapIconLabel = 4.0f;
        float padR = 7.0f;
        float hGap = 4.0f;
        float rowGap = 3.5f;
        float labelSize = 7.4f;
        float countSize = 6.2f;

        float[] pillWidths = new float[visible.size()];
        float[] labelWidths = new float[visible.size()];
        for (int i = 0; i < visible.size(); i++) {
            PillEntry e = visible.get(i);
            float labelW = ctx.measureBoldText(e.label(), labelSize);
            labelWidths[i] = labelW;
            float countExtra = (dispCount && e.count() > 0)
                    ? 3.0f + ctx.measureText(e.count() > 99 ? "×99+" : "×" + e.count(), countSize)
                    : 0.0f;
            pillWidths[i] = padL + iconSize + gapIconLabel + labelW + countExtra + padR;
        }

        List<int[]> rowRanges = new ArrayList<>();
        if (visible.size() <= 8) {
            int topCount = computeTopRowCount(visible.size());
            rowRanges.add(new int[]{0, topCount});
            if (visible.size() - topCount > 0) {
                rowRanges.add(new int[]{topCount, visible.size()});
            }
        } else {
            for (int start = 0; start < visible.size(); start += 5) {
                rowRanges.add(new int[]{start, Math.min(visible.size(), start + 5)});
            }
        }
        int rows = rowRanges.size();

        float maxRowW = 0.0f;
        for (int[] range : rowRanges) {
            int countInRow = range[1] - range[0];
            if (countInRow <= 0) {
                continue;
            }
            float rowW = Math.max(0, countInRow - 1) * hGap;
            for (int i = range[0]; i < range[1]; i++) {
                rowW += pillWidths[i];
            }
            maxRowW = Math.max(maxRowW, rowW);
        }

        float targetTotalH = rows * pillH + (rows - 1) * rowGap;
        hudBoxWidthAnim.setTarget(maxRowW);
        hudBoxHeightAnim.setTarget(targetTotalH);
        float smoothW = editorPreview ? maxRowW : Math.max(24.0f, hudBoxWidthAnim.update(dt));
        float totalH = editorPreview ? targetTotalH : Math.max(pillH, hudBoxHeightAnim.update(dt));
        HudDragManager drag = HudDragManager.getInstance();
        float boxX = drag.resolveX("funtime_hud", maxRowW * sc, ctx.getLogicalWidth());
        float topY = drag.resolveY("funtime_hud", targetTotalH * sc, ctx.getLogicalHeight());
        float centerX = boxX + smoothW * 0.5f;
        drag.recordBounds("funtime_hud", "FuntimeHelper", boxX, topY, smoothW * sc, totalH * sc);

        ctx.pushTransform();
        ctx.scaleAround(boxX, topY, sc, sc);
        ctx.translate(0.0f, (1.0f - anim) * 5.0f);
        ctx.scaleAround(centerX, topY + totalH * 0.5f, 0.90f + 0.10f * vis, 0.90f + 0.10f * vis);

        float hudAlpha = M3ThemeManager.getInstance().getEffectiveHudAlpha();
        for (int row = 0; row < rows; row++) {
            int start = rowRanges.get(row)[0];
            int end = rowRanges.get(row)[1];
            int countInRow = end - start;
            if (countInRow <= 0) {
                continue;
            }

            float rowW = Math.max(0, countInRow - 1) * hGap;
            for (int i = start; i < end; i++) {
                rowW += pillWidths[i];
            }

            float curX = centerX - rowW * 0.5f;
            float rowY = topY + row * (pillH + rowGap);

            for (int i = start; i < end; i++) {
                PillEntry e = visible.get(i);
                float pw = pillWidths[i];
                boolean available = e.count() > 0;
                float cd = e.cooldown();
                float popS = editorPreview ? 1.0f : Mth.clamp(pillPopAnims.get(e.item()).getValue(), 0.92f, 1.18f);
                boolean hasPop = Math.abs(popS - 1.0f) > 0.004f;
                if (hasPop) {
                    ctx.pushTransform();
                    ctx.scaleAround(curX + pw * 0.5f, rowY + pillH * 0.5f, popS, popS);
                }

                ctx.drawElevationShadow(curX, rowY, pw, pillH, radius, 1,
                        ColorUtil.scaleAlpha(scheme.shadow(), (available ? 0.95f : 0.45f) * anim));

                int bg = available ? scheme.surfaceContainerLow() : scheme.surfaceDim();
                ctx.drawPanel(curX, rowY, pw, pillH, radius, bg,
                        (available ? hudAlpha : Math.max(0.50f, hudAlpha - 0.24f)) * anim);

                if (cd > 0.01f) {
                    float fillW = Math.max(1, (pw - 8) * Math.min(1, cd));
                    ctx.fillPill(curX + 4, rowY + pillH - 2, fillW, 1.2f, ColorUtil.scaleAlpha(scheme.primary(), anim));
                }

                int borderCol = cd > 0.01f
                        ? scheme.tertiary()
                        : (available && e.bound() ? scheme.primary() : scheme.outlineVariant());
                float borderAlpha = cd > 0.01f ? 0.85f : (available && e.bound() ? 0.50f : 0.55f);
                ctx.strokePanel(curX, rowY, pw, pillH, radius, 0.85f,
                        ColorUtil.scaleAlpha(borderCol, borderAlpha * anim));

                float iconX = curX + padL;
                float iconY = rowY + (pillH - iconSize) * 0.5f;
                ctx.drawItem(e.iconStack(), iconX, iconY, iconSize);

                float labelX = iconX + iconSize + gapIconLabel;
                float labelY = rowY + (pillH - ctx.lineHeight(labelSize)) * 0.5f;
                int labelCol = available ? scheme.onSurface() : ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), 0.60f);
                ctx.drawBoldText(e.label(), labelX, labelY, labelSize, ColorUtil.scaleAlpha(labelCol, anim));

                if (dispCount && e.count() > 0) {
                    String cnt = e.count() > 99 ? "×99+" : "×" + e.count();
                    float labelW = labelWidths[i];
                    float cntY = rowY + (pillH - ctx.lineHeight(countSize)) * 0.5f + 0.4f;
                    ctx.drawText(cnt, labelX + labelW + 4.0f, cntY, countSize,
                            ColorUtil.scaleAlpha(scheme.primary(), 0.90f * anim));
                }

                if (hasPop) {
                    ctx.popTransform();
                }
                curX += pw + hGap;
            }
        }

        ctx.popTransform();
    }
}
