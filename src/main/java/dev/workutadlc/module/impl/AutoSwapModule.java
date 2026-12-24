package dev.workutadlc.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.bind.BindMode;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.KeybindSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Player module: dynamic custom radial AutoSwap wheel (0..8 user-added items).
 * Hold wheel bind -> LMB adds held item (runes, talismans, spheres, etc.) -> RMB removes hovered item -> release swaps to offhand.
 */
public final class AutoSwapModule extends Module {
    public static final int MAX_ENTRIES = 8;
    private static final float DEADZONE_DP = 12.0f;
    private static final Pattern COLOR_CODE_PATTERN = Pattern.compile("§.");
    private static final Pattern WHITESPACE_RUN_PATTERN = Pattern.compile("\\s+");
    private static final Pattern LEADING_TAG_PATTERN = Pattern.compile("^\\[[^\\]]{1,4}\\]\\s*");

    public record WheelEntry(
            String itemId,
            String matchName,
            String displayName,
            boolean hasCustomName
    ) {
    }

    private final KeybindSetting wheelBind = addSetting(new KeybindSetting(
            "Wheel Bind", "Hold to open radial swap wheel (LMB adds held item, RMB removes hovered)",
            Bind.ofKey(InputConstants.KEY_X, BindMode.HOLD)
    ));
    private final NumberSetting wheelRadius = addSetting(new NumberSetting(
            "Wheel Radius", "Outer radius of the radial ring", 48.0, 96.0, 4.0, 72.0, "dp"
    ));
    private final BooleanSetting workInGui = addSetting(new BooleanSetting(
            "Work In GUI", "Allow opening and using swap wheel over non-text GUI screens", false
    ));

    private final List<WheelEntry> entries = new ArrayList<>();
    private final List<SpringAnimation> sectorHoverAnims = new ArrayList<>();

    private boolean wheelOpen;
    private float cursorX;
    private float cursorY;
    private int selectedSector = -1;
    private int pendingSwapSector = -1;
    private String feedbackText = "";
    private long feedbackUntilMs = 0L;
    private LocalPlayer lastPlayer;
    private final Map<WheelEntry, Integer> cachedCounts = new java.util.IdentityHashMap<>();
    private final Map<WheelEntry, ItemStack> cachedStacks = new java.util.IdentityHashMap<>();

    private final SpringAnimation wheelAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);

    public AutoSwapModule() {
        super("auto_swap", "AutoSwap",
                "Dynamic radial wheel: LMB adds held item, RMB removes hovered item, release swaps to offhand",
                Category.PLAYER, Bind.NONE, false, ModuleTier.RAGE);
    }

    public static boolean isWheelActive() {
        AutoSwapModule mod = ModuleManager.getInstance().getAutoSwap();
        return mod != null && mod.isWheelOpen();
    }

    public boolean isWheelOpen() {
        return isEnabled() && wheelOpen;
    }

    public void closeWheel() {
        wheelOpen = false;
        selectedSector = -1;
        pendingSwapSector = -1;
        wheelAnim.snapTo(0.0f);
    }

    public List<WheelEntry> getEntries() {
        return List.copyOf(entries);
    }

    public void setEntriesQuiet(List<WheelEntry> loaded) {
        entries.clear();
        sectorHoverAnims.clear();
        if (loaded != null) {
            for (WheelEntry e : loaded) {
                if (entries.size() >= MAX_ENTRIES) {
                    break;
                }
                if (e != null && e.itemId() != null && !e.itemId().isBlank()) {
                    entries.add(e);
                    sectorHoverAnims.add(new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST));
                }
            }
        }
        selectedSector = -1;
        pendingSwapSector = -1;
    }

    public boolean addEntry(WheelEntry entry) {
        if (entry == null || entry.itemId() == null || entry.itemId().isBlank() || entries.size() >= MAX_ENTRIES) {
            return false;
        }
        for (WheelEntry existing : entries) {
            if (existing.itemId().equals(entry.itemId())
                    && existing.hasCustomName() == entry.hasCustomName()
                    && existing.matchName().equals(entry.matchName())) {
                return false;
            }
        }
        entries.add(entry);
        sectorHoverAnims.add(new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST));
        PulseConfig.getInstance().markDirty();
        return true;
    }

    public boolean removeEntry(int index) {
        if (index < 0 || index >= entries.size()) {
            return false;
        }
        entries.remove(index);
        if (index < sectorHoverAnims.size()) {
            sectorHoverAnims.remove(index);
        }
        PulseConfig.getInstance().markDirty();
        return true;
    }

    @Override
    public void resetToDefaults() {
        super.resetToDefaults();
        entries.clear();
        sectorHoverAnims.clear();
        selectedSector = -1;
        pendingSwapSector = -1;
    }

    @Override
    protected void onDisable() {
        wheelOpen = false;
        selectedSector = -1;
        pendingSwapSector = -1;
        wheelAnim.snapTo(0.0f);
    }

    @Override
    public void onInputEvent(Bind.InputType type, int code, int action, int modifiers) {
        if (!isEnabled()) {
            return;
        }
        Bind wb = wheelBind.get();
        if (!wb.isBound()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (action == InputConstants.PRESS && wb.matchesPress(
                type, code, modifiers, dev.workutadlc.bind.BindManager.getInstance().hasMatchingChord(type, code, modifiers))) {
            if (mc != null && !Module.isScreenBlocking(mc, workInGui.get()) && !wheelOpen) {
                wheelOpen = true;
                cursorX = 0.0f;
                cursorY = 0.0f;
                selectedSector = -1;
                wheelAnim.setTarget(1.0f);
            }
        } else if (action == InputConstants.RELEASE && wheelOpen && wb.matchesRelease(type, code)) {
            int chosen = selectedSector;
            wheelOpen = false;
            wheelAnim.setTarget(0.0f);
            selectedSector = -1;
            if (chosen >= 0 && chosen < entries.size()) {
                pendingSwapSector = chosen;
            }
        }
    }

    /**
     * Handles LMB (add held item) & RMB (remove hovered item) while the radial wheel is open.
     * Returns true if the mouse event should be consumed instead of reaching vanilla game actions.
     */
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
        if (mc == null || mc.player == null) {
            return true;
        }

        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            ItemStack held = mc.player.getMainHandItem();
            if (held.isEmpty()) {
                held = mc.player.getOffhandItem();
            }
            if (held.isEmpty()) {
                setFeedback("Возьми предмет в руку");
                return true;
            }
            if (entries.size() >= MAX_ENTRIES) {
                setFeedback("Макс. " + MAX_ENTRIES + " слотов");
                return true;
            }
            WheelEntry entry = fromStack(held);
            if (addEntry(entry)) {
                setFeedback("+ " + entry.displayName());
                playClickSound();
                selectedSector = selectSector(cursorX, cursorY, DEADZONE_DP, entries.size());
            } else {
                setFeedback("Уже в колесе");
            }
            return true;
        }

        // RMB removes the currently hovered item
        if (selectedSector >= 0 && selectedSector < entries.size()) {
            String removedName = entries.get(selectedSector).displayName();
            if (removeEntry(selectedSector)) {
                cursorX = 0.0f;
                cursorY = 0.0f;
                selectedSector = -1;
                setFeedback("- " + removedName);
                playClickSound();
            }
        } else if (!entries.isEmpty()) {
            setFeedback("Наведи на слот для удаления");
        }
        return true;
    }

    private void setFeedback(String text) {
        this.feedbackText = text;
        this.feedbackUntilMs = System.currentTimeMillis() + 1200L;
    }

    private static void playClickSound() {
        ClientSoundModule snd = ModuleManager.getInstance().getClientSound();
        if (snd != null) {
            snd.playUiClick();
        }
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null) {
            wheelOpen = false;
            selectedSector = -1;
            pendingSwapSector = -1;
            wheelAnim.setTarget(0.0f);
            cachedCounts.clear();
            cachedStacks.clear();
            lastPlayer = null;
            return;
        }
        if (mc.player != lastPlayer) {
            lastPlayer = mc.player;
            wheelOpen = false;
            selectedSector = -1;
            pendingSwapSector = -1;
            wheelAnim.snapTo(0.0f);
        }
        if (wheelOpen && (!mc.isWindowActive()
                || Module.isScreenBlocking(mc, workInGui.get())
                || !dev.workutadlc.bind.BindManager.getInstance().isBindHeld(mc, wheelBind.get()))) {
            int chosen = selectedSector;
            wheelOpen = false;
            selectedSector = -1;
            wheelAnim.setTarget(0.0f);
            if (!mc.isWindowActive() && mc.gui == null) {
                chosen = -1;
            }
            if (chosen >= 0 && chosen < entries.size() && !Module.isScreenBlocking(mc, workInGui.get())) {
                pendingSwapSector = chosen;
            }
        }
        if (pendingSwapSector >= 0) {
            int sector = pendingSwapSector;
            pendingSwapSector = -1;
            swapSectionToOffhand(mc, sector);
        }
        refreshHudCache(mc.player);
    }

    private void refreshHudCache(LocalPlayer player) {
        cachedCounts.clear();
        cachedStacks.clear();
        for (WheelEntry entry : entries) {
            ItemStack best = ItemStack.EMPTY;
            int total = 0;
            Inventory inv = player.getInventory();
            ItemStack off = inv.getItem(Inventory.SLOT_OFFHAND);
            if (matchesStack(entry, off)) {
                total += off.getCount();
                best = off;
            }
            for (int s = 0; s < 36; s++) {
                ItemStack st = inv.getItem(s);
                if (matchesStack(entry, st)) {
                    total += st.getCount();
                    if (best.isEmpty()) {
                        best = st;
                    }
                }
            }
            cachedCounts.put(entry, total);
            cachedStacks.put(entry, best);
        }
    }

    public void onMouseDelta(double dx, double dy) {
        if (!wheelOpen) {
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
        selectedSector = selectSector(cursorX, cursorY, DEADZONE_DP, entries.size());
    }

    public static int selectSector(float dx, float dy, float deadzone) {
        return selectSector(dx, dy, deadzone, 3);
    }

    /**
     * Maps virtual cursor offset (dx, dy) to one of {@code count} radial sections centered around -90° (Top).
     */
    public static int selectSector(float dx, float dy, float deadzone, int count) {
        if (count <= 0 || Math.hypot(dx, dy) < deadzone) {
            return -1;
        }
        if (count == 1) {
            return 0;
        }
        double deg = Math.toDegrees(Math.atan2(dy, dx));
        double sectorSpan = 360.0 / count;
        double startDeg = -90.0 - sectorSpan * 0.5;
        double shifted = ((deg - startDeg) % 360.0 + 360.0) % 360.0;
        return Math.min(count - 1, (int) (shifted / sectorSpan));
    }

    public static String normalizeName(String raw) {
        if (raw == null) {
            return "";
        }
        String stripped = WHITESPACE_RUN_PATTERN.matcher(
                COLOR_CODE_PATTERN.matcher(raw).replaceAll("").trim()).replaceAll(" ");
        return stripped.toLowerCase(Locale.ROOT);
    }

    public static String cleanDisplayLabel(String raw) {
        if (raw == null) {
            return "Предмет";
        }
        String stripped = COLOR_CODE_PATTERN.matcher(raw).replaceAll("").trim();
        // Strip leading bracket tags like "[★]" or similar icon prefixes while preserving main name
        String noTag = LEADING_TAG_PATTERN.matcher(stripped).replaceFirst("").trim();
        int idx = 0;
        while (idx < noTag.length() && !Character.isLetterOrDigit(noTag.charAt(idx))) {
            idx++;
        }
        String cleaned = WHITESPACE_RUN_PATTERN.matcher(
                idx < noTag.length() ? noTag.substring(idx) : noTag).replaceAll(" ").trim();
        return cleaned.isEmpty() ? (stripped.isEmpty() ? "Предмет" : stripped) : cleaned;
    }

    public static boolean matches(
            WheelEntry entry,
            String stackItemId,
            String stackHoverName,
            boolean stackHasCustomName
    ) {
        if (entry == null || stackItemId == null || !entry.itemId().equals(stackItemId)) {
            return false;
        }
        if (entry.hasCustomName()) {
            return normalizeName(stackHoverName).equals(entry.matchName());
        }
        return !stackHasCustomName;
    }

    public static boolean matchesStack(WheelEntry entry, ItemStack stack) {
        if (entry == null || stack == null || stack.isEmpty()) {
            return false;
        }
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        boolean custom = stack.has(DataComponents.CUSTOM_NAME) || stack.has(DataComponents.ITEM_NAME);
        return matches(entry, id, stack.getHoverName().getString(), custom);
    }

    public static WheelEntry fromStack(ItemStack stack) {
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        boolean custom = stack.has(DataComponents.CUSTOM_NAME) || stack.has(DataComponents.ITEM_NAME);
        String rawHover = stack.getHoverName().getString();
        String matchName = custom ? normalizeName(rawHover) : "";
        String displayName = cleanDisplayLabel(rawHover);
        return new WheelEntry(id, matchName, displayName, custom);
    }

    private void swapSectionToOffhand(Minecraft mc, int index) {
        if (index < 0 || index >= entries.size()) {
            return;
        }
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || player.containerMenu != player.inventoryMenu) {
            return;
        }
        WheelEntry target = entries.get(index);
        Inventory inv = player.getInventory();
        if (matchesStack(target, inv.getItem(Inventory.SLOT_OFFHAND))) {
            return;
        }

        int containerSlot = -1;
        for (int s = 9; s < 36; s++) {
            if (matchesStack(target, inv.getItem(s))) {
                containerSlot = s;
                break;
            }
        }
        if (containerSlot == -1) {
            for (int s = 0; s < 9; s++) {
                if (matchesStack(target, inv.getItem(s))) {
                    containerSlot = 36 + s;
                    break;
                }
            }
        }
        if (containerSlot != -1) {
            GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
            if (guiMove != null) {
                guiMove.runOrEnqueueWithPostAction(
                        mc,
                        player.inventoryMenu.containerId,
                        containerSlot,
                        Inventory.SLOT_OFFHAND,
                        ContainerInput.SWAP,
                        null,
                        null
                );
            } else {
                mc.gameMode.handleContainerInput(
                        player.inventoryMenu.containerId,
                        containerSlot,
                        Inventory.SLOT_OFFHAND,
                        ContainerInput.SWAP,
                        player
                );
            }
        }
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        wheelAnim.setTarget(isWheelOpen() ? 1.0f : 0.0f);
        float open = Math.max(0.0f, Math.min(1.06f, wheelAnim.update(dt)));
        if (open <= 0.01f) {
            return;
        }
        float alpha = Math.max(0.0f, Math.min(1.0f, open));
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;

        float cx = ctx.getLogicalWidth() * 0.5f;
        float cy = ctx.getLogicalHeight() * 0.5f;
        float outerR = wheelRadius.getFloat();
        float innerR = outerR * 0.38f;
        int count = entries.size();

        ctx.pushTransform();
        ctx.scaleAround(cx, cy, 0.84f + 0.16f * open, 0.84f + 0.16f * open);

        if (count == 0) {
            ctx.fillRingSector(cx, cy, innerR, outerR, -90.0f, 179.5f, 0.0f,
                    ColorUtil.scaleAlpha(scheme.surfaceContainer(), 0.78f * alpha));
            ctx.strokeCircle(cx, cy, outerR, 1.0f, ColorUtil.scaleAlpha(scheme.outlineVariant(), 0.55f * alpha));
            ctx.drawCenteredText("Возьми предмет и нажми ЛКМ", cx, (innerR + outerR) * 0.5f + cy - 4.0f,
                    7.4f, ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), alpha), false);
        } else {
            float sectorSpan = 360.0f / count;
            float gapDeg = count == 1 ? 0.0f : Math.min(6.0f, sectorSpan * 0.08f);
            float halfSweep = count == 1 ? 179.5f : (sectorSpan - gapDeg) * 0.5f;

            while (sectorHoverAnims.size() < count) {
                sectorHoverAnims.add(new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST));
            }

            for (int i = 0; i < count; i++) {
                boolean hovered = wheelOpen && selectedSector == i;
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
                ctx.fillRingSector(cx, cy, rIn, rOut, midAngle, halfSweep, count == 1 ? 0.0f : 6.0f,
                        ColorUtil.scaleAlpha(fill, alpha));

                if (h > 0.05f) {
                    ctx.strokeRingArc(cx, cy, rOut, midAngle, halfSweep, 1.6f,
                            ColorUtil.scaleAlpha(scheme.primary(), alpha * h));
                }

                WheelEntry entry = entries.get(i);
                ItemStack renderStack = cachedStacks.getOrDefault(entry, ItemStack.EMPTY);
                int itemCount = cachedCounts.getOrDefault(entry, 0);
                if (renderStack.isEmpty()) {
                    Identifier parsed = Identifier.tryParse(entry.itemId());
                    Item fallback = parsed != null ? BuiltInRegistries.ITEM.getValue(parsed) : Items.TOTEM_OF_UNDYING;
                    renderStack = new ItemStack(fallback);
                }

                double rad = Math.toRadians(midAngle);
                float iconDist = (rIn + rOut) * 0.5f;
                float ix = cx + (float) Math.cos(rad) * iconDist;
                float iy = cy + (float) Math.sin(rad) * iconDist;

                ctx.drawItem(renderStack, ix - 8.0f, iy - 10.5f, 16.0f);

                String rawLabel = itemCount > 1 ? entry.displayName() + " ×" + itemCount : entry.displayName();
                float maxTextW = Math.max(36.0f, (rOut - rIn) * 1.15f);
                String label = ctx.truncateText(rawLabel, maxTextW, 7.1f, hovered);
                int labelCol = hovered ? scheme.onPrimaryContainer()
                        : (itemCount > 0 ? scheme.onSurface() : ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), 0.72f));
                ctx.drawCenteredText(label, ix, iy + 11.0f, 7.1f, ColorUtil.scaleAlpha(labelCol, alpha), hovered);
            }
        }

        // Center Material You hub
        float hubR = innerR - 4.0f;
        ctx.drawElevationShadow(cx - hubR, cy - hubR, hubR * 2.0f, hubR * 2.0f, hubR, 2,
                ColorUtil.scaleAlpha(scheme.shadow(), alpha));
        ctx.fillCircle(cx, cy, hubR, ColorUtil.scaleAlpha(scheme.surfaceContainerHigh(), 0.96f * alpha));
        boolean hasSelection = selectedSector >= 0 && selectedSector < count;
        ctx.strokeCircle(cx, cy, hubR, 1.0f,
                ColorUtil.scaleAlpha(hasSelection ? scheme.primary() : scheme.outlineVariant(), alpha));

        boolean showFb = !feedbackText.isEmpty() && System.currentTimeMillis() < feedbackUntilMs;
        String hubRaw = showFb
                ? feedbackText
                : (hasSelection ? entries.get(selectedSector).displayName() : (count == 0 ? "Пусто" : "Отмена"));
        String hubText = ctx.truncateText(hubRaw, Math.max(24.0f, hubR * 1.7f), 7.6f, true);
        int hubCol = showFb || hasSelection ? scheme.primary() : scheme.onSurfaceVariant();
        ctx.drawCenteredText(hubText, cx, cy, 7.6f, ColorUtil.scaleAlpha(hubCol, alpha), true);

        // Direction indicator dot showing virtual mouse offset
        float dotX = cx + Mth.clamp(cursorX, -outerR * 0.72f, outerR * 0.72f);
        float dotY = cy + Mth.clamp(cursorY, -outerR * 0.72f, outerR * 0.72f);
        ctx.fillCircle(dotX, dotY, 3.2f, ColorUtil.scaleAlpha(scheme.primary(), alpha));

        // Bottom Material You hint pill
        String hint = hasSelection
                ? "Отпустить — свап  •  ПКМ — удалить  •  ЛКМ — добавить"
                : "ЛКМ — добавить предмет в руке  •  ПКМ — удалить слот";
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

    private static ItemStack findMatchingStack(LocalPlayer player, WheelEntry entry) {
        if (player == null) {
            return ItemStack.EMPTY;
        }
        Inventory inv = player.getInventory();
        ItemStack offhand = inv.getItem(Inventory.SLOT_OFFHAND);
        if (matchesStack(entry, offhand)) {
            return offhand;
        }
        for (int s = 0; s < 36; s++) {
            ItemStack st = inv.getItem(s);
            if (matchesStack(entry, st)) {
                return st;
            }
        }
        return ItemStack.EMPTY;
    }

    private static int countInInventory(LocalPlayer player, WheelEntry entry) {
        if (player == null) {
            return 0;
        }
        Inventory inv = player.getInventory();
        int total = 0;
        ItemStack offhand = inv.getItem(Inventory.SLOT_OFFHAND);
        if (matchesStack(entry, offhand)) {
            total += offhand.getCount();
        }
        for (int s = 0; s < 36; s++) {
            ItemStack st = inv.getItem(s);
            if (matchesStack(entry, st)) {
                total += st.getCount();
            }
        }
        return total;
    }
}
