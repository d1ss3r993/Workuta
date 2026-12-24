package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.render.HardwareProfile;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.WorldProjection;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Render module (Rockstar ObjectInfo inspired + Material You):
 * floating tags over dropped ground items with smart stack clustering,
 * Shulker Box 9-column mini container preview, and rare/enchanted additive glow.
 */
public final class ItemEspModule extends Module {
    private final NumberSetting maxDistance = addSetting(new NumberSetting(
            "Max Distance", "Maximum item ESP distance", 12.0, 64.0, 4.0, 32.0, "m"
    ));
    private final MultiSelectSetting elements = addSetting(new MultiSelectSetting(
            "Elements", "Select ItemESP tag details and visual effects",
            List.of("Show Icon", "Show Count", "Group Items", "Shulker Preview", "Highlight Rare", "Glow"),
            Set.of("Show Icon", "Show Count", "Group Items", "Shulker Preview", "Highlight Rare", "Glow")
    ));
    private final NumberSetting scale = addSetting(new NumberSetting(
            "Scale", "Tag size multiplier", 0.7, 1.4, 0.1, 1.0, "x"
    ));

    private static final class DroppedCluster {
        double sumX, sumY, sumZ;
        int entityCount;
        double minDistSq = Double.MAX_VALUE;
        boolean enchanted;
        boolean rare;
        final Map<Item, Integer> itemCounts = new LinkedHashMap<>();
        final Map<Item, ItemStack> itemSamples = new LinkedHashMap<>();
        List<ItemStack> shulkerItems;
    }

    private record ItemTag(
            double distSq, float cx, float cy, float w, float h, float padH, float iconSize,
            float fontSize, boolean enchanted, boolean rare,
            List<ItemStack> stacks, String label, List<ItemStack> shulkerItems
    ) {
    }

    private static final int MAX_RENDERED_ITEM_ICONS = 24;
    private static final double CLUSTER_RADIUS_SQ = 1.25 * 1.25;

    private final List<DroppedCluster> clusters = new ArrayList<>(32);
    private final List<ItemTag> visibleBuf = new ArrayList<>(32);

    public ItemEspModule() {
        super("item_esp", "ItemESP", "Dropped item tags with smart grouping, Shulker preview & rare glow",
                Category.RENDER, Bind.NONE, false);
    }

    private static boolean isRareItem(ItemStack stack) {
        if (stack.isEnchanted()) return true;
        Item item = stack.getItem();
        return item == Items.TOTEM_OF_UNDYING
                || item == Items.ENCHANTED_GOLDEN_APPLE
                || item == Items.GOLDEN_APPLE
                || item == Items.ENDER_PEARL
                || item == Items.END_CRYSTAL
                || item == Items.NETHERITE_INGOT
                || item == Items.NETHERITE_SWORD
                || item == Items.NETHERITE_HELMET
                || item == Items.NETHERITE_CHESTPLATE
                || item == Items.NETHERITE_LEGGINGS
                || item == Items.NETHERITE_BOOTS
                || item == Items.MACE
                || item == Items.ELYTRA
                || item == Items.TRIDENT;
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gameRenderer == null || mc.gui.screen() != null) {
            return;
        }

        float modAlpha = Math.max(0.0f, Math.min(1.0f, getToggleAnim().getValue()));
        if (modAlpha <= 0.02f) {
            return;
        }

        Vec3 camPos = ctx.getCameraPos();
        Matrix4f viewProj = ctx.getViewProjMatrix();
        float partial = deltaTracker.getGameTimeDeltaPartialTick(true);
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        double maxDist = maxDistance.get();
        double maxDistSq = maxDist * maxDist;
        float userScale = scale.getFloat();
        boolean icons = elements.isSelected("Show Icon");
        boolean counts = elements.isSelected("Show Count");
        boolean clusterEnabled = elements.isSelected("Group Items");
        boolean shulkerEnabled = elements.isSelected("Shulker Preview");
        boolean rareEnabled = elements.isSelected("Highlight Rare");
        boolean bloom = elements.isSelected("Glow") && HardwareProfile.getInstance().allowHeavyGlow();

        float fontSize = 6.9f * userScale;
        float iconSize = icons ? 10.0f * userScale : 0.0f;
        float padH = 5.0f * userScale;
        float pillH = 13.5f * userScale;

        clusters.clear();
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> items = cache.isValidFor(mc.level)
                ? cache.getItems()
                : mc.level.entitiesForRendering();
        for (Entity entity : items) {
            if (!(entity instanceof ItemEntity itemEntity) || !itemEntity.isAlive()) {
                continue;
            }
            ItemStack stack = itemEntity.getItem();
            if (stack.isEmpty()) {
                continue;
            }
            double distSq = mc.player.distanceToSqr(itemEntity);
            if (distSq > maxDistSq) {
                continue;
            }

            double wx = Mth.lerp(partial, itemEntity.xo, itemEntity.getX());
            double wy = Mth.lerp(partial, itemEntity.yo, itemEntity.getY()) + 0.48;
            double wz = Mth.lerp(partial, itemEntity.zo, itemEntity.getZ());

            DroppedCluster target = null;
            if (clusterEnabled) {
                for (int i = 0; i < clusters.size(); i++) {
                    DroppedCluster c = clusters.get(i);
                    double cx = c.sumX / c.entityCount;
                    double cy = c.sumY / c.entityCount;
                    double cz = c.sumZ / c.entityCount;
                    double dx = wx - cx, dy = wy - cy, dz = wz - cz;
                    if (dx * dx + dy * dy + dz * dz <= CLUSTER_RADIUS_SQ) {
                        target = c;
                        break;
                    }
                }
            }
            if (target == null) {
                target = new DroppedCluster();
                clusters.add(target);
            }
            target.sumX += wx;
            target.sumY += wy;
            target.sumZ += wz;
            target.entityCount++;
            if (distSq < target.minDistSq) target.minDistSq = distSq;
            if (stack.isEnchanted()) target.enchanted = true;
            if (rareEnabled && isRareItem(stack)) target.rare = true;

            target.itemCounts.merge(stack.getItem(), stack.getCount(), Integer::sum);
            target.itemSamples.putIfAbsent(stack.getItem(), stack);

            if (shulkerEnabled && target.shulkerItems == null && stack.has(DataComponents.CONTAINER)) {
                ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
                if (contents != null) {
                    List<ItemStack> preview = new ArrayList<>();
                    contents.nonEmptyItemCopyStream().limit(27).forEach(preview::add);
                    if (!preview.isEmpty()) {
                        target.shulkerItems = preview;
                    }
                }
            }
        }

        visibleBuf.clear();
        for (int i = 0; i < clusters.size(); i++) {
            DroppedCluster c = clusters.get(i);
            double wx = c.sumX / c.entityCount;
            double wy = c.sumY / c.entityCount;
            double wz = c.sumZ / c.entityCount;
            WorldProjection.Projected p = WorldProjection.project(wx, wy, wz, camPos, viewProj, lw, lh);
            if (!WorldProjection.isOnScreen(p, lw, lh, 72.0f)) {
                continue;
            }

            List<ItemStack> stacks = new ArrayList<>(Math.min(4, c.itemSamples.size()));
            String label;
            if (c.itemSamples.size() == 1) {
                Map.Entry<Item, ItemStack> only = c.itemSamples.entrySet().iterator().next();
                int totalCount = c.itemCounts.getOrDefault(only.getKey(), only.getValue().getCount());
                label = only.getValue().getHoverName().getString();
                if (counts && totalCount > 1) {
                    label = label + " ×" + totalCount;
                }
                stacks.add(only.getValue());
            } else {
                StringBuilder sb = new StringBuilder();
                int shown = 0;
                for (Map.Entry<Item, Integer> e : c.itemCounts.entrySet()) {
                    ItemStack sample = c.itemSamples.get(e.getKey());
                    if (shown < 4 && sample != null) {
                        stacks.add(sample);
                    }
                    if (shown < 2) {
                        if (shown > 0) sb.append(", ");
                        if (sample != null) {
                            sb.append(sample.getHoverName().getString());
                            if (counts) sb.append(" ×").append(e.getValue());
                        }
                    }
                    shown++;
                }
                if (c.itemCounts.size() > 2) {
                    sb.append(" +").append(c.itemCounts.size() - 2);
                }
                label = sb.toString();
            }

            float textW = ctx.measureBoldText(label, fontSize);
            float iconsW = icons ? (stacks.size() * (iconSize + 1.5f) + 2.0f) : 0.0f;
            float pillW = padH + iconsW + textW + padH;
            visibleBuf.add(new ItemTag(
                    c.minDistSq, p.x(), p.y(), pillW, pillH,
                    padH, iconSize, fontSize, c.enchanted, c.rare, stacks, label, c.shulkerItems
            ));
        }

        if (visibleBuf.isEmpty()) {
            return;
        }
        if (visibleBuf.size() > 1) {
            visibleBuf.sort(Comparator.comparingDouble(ItemTag::distSq));
        }

        if (bloom) {
            ctx.beginGlowBatch();
            for (int i = 0, n = visibleBuf.size(); i < n; i++) {
                ItemTag tag = visibleBuf.get(i);
                if (tag.rare() || tag.enchanted()) {
                    int halo = tag.enchanted() ? scheme.tertiary() : 0xFFFACC15;
                    ctx.drawGlowSprite(tag.cx(), tag.cy(), tag.w() * 0.72f, tag.h() * 1.15f,
                            ColorUtil.scaleAlpha(halo, 0.28f * modAlpha), 0.0f, 1.8f);
                }
            }
            ctx.endGlowBatch();
        }

        int pillBg = ColorUtil.scaleAlpha(scheme.surfaceContainer(), 0.88f * modAlpha);
        int normalStroke = ColorUtil.scaleAlpha(scheme.outlineVariant(), 0.62f * modAlpha);
        int enchStroke = ColorUtil.scaleAlpha(scheme.tertiary(), 0.90f * modAlpha);
        int rareStroke = ColorUtil.scaleAlpha(0xFFFACC15, 0.92f * modAlpha);

        ctx.beginSdfBatch();
        for (int i = 0, n = visibleBuf.size(); i < n; i++) {
            ItemTag tag = visibleBuf.get(i);
            float x = tag.cx() - tag.w() * 0.5f;
            float y = tag.cy() - tag.h() * 0.5f;
            int stroke = tag.enchanted() ? enchStroke : (tag.rare() ? rareStroke : normalStroke);
            ctx.fillPill(x, y, tag.w(), tag.h(), pillBg);
            ctx.strokePill(x, y, tag.w(), tag.h(), (tag.rare() || tag.enchanted()) ? 1.0f : 0.75f, stroke);

            if (tag.shulkerItems() != null && !tag.shulkerItems().isEmpty()) {
                int cols = Math.min(9, tag.shulkerItems().size());
                int rows = (int) Math.ceil(tag.shulkerItems().size() / 9.0);
                float slotSz = 10.5f * userScale;
                float gw = cols * slotSz + 6.0f;
                float gh = rows * slotSz + 6.0f;
                float gx = tag.cx() - gw * 0.5f;
                float gy = y - gh - 3.5f;
                ctx.fillRoundedRect(gx, gy, gw, gh, 4.5f, pillBg);
                ctx.strokeRoundedRect(gx, gy, gw, gh, 4.5f, 0.8f, enchStroke);
            }
        }
        ctx.endSdfBatch();

        int normalFg = ColorUtil.scaleAlpha(scheme.onSurface(), modAlpha);
        int enchFg = ColorUtil.scaleAlpha(scheme.tertiary(), modAlpha);
        int rareFg = ColorUtil.scaleAlpha(0xFFFDE047, modAlpha);
        float textHeight = ctx.lineHeight(fontSize);
        ctx.beginTextBatch();
        for (int i = 0, n = visibleBuf.size(); i < n; i++) {
            ItemTag tag = visibleBuf.get(i);
            float x = tag.cx() - tag.w() * 0.5f;
            float y = tag.cy() - tag.h() * 0.5f;
            float iconsW = icons ? (tag.stacks().size() * (tag.iconSize() + 1.5f) + 2.0f) : 0.0f;
            int fg = tag.enchanted() ? enchFg : (tag.rare() ? rareFg : normalFg);
            ctx.drawBoldText(tag.label(), x + tag.padH() + iconsW, y + (tag.h() - textHeight) * 0.5f, tag.fontSize(), fg);
        }
        ctx.endTextBatch();

        int drawnIcons = 0;
        for (int i = 0, n = visibleBuf.size(); i < n && drawnIcons < MAX_RENDERED_ITEM_ICONS; i++) {
            ItemTag tag = visibleBuf.get(i);
            float x = tag.cx() - tag.w() * 0.5f;
            float y = tag.cy() - tag.h() * 0.5f;
            if (icons) {
                float ix = x + tag.padH();
                float iy = y + (tag.h() - tag.iconSize()) * 0.5f;
                for (ItemStack st : tag.stacks()) {
                    if (drawnIcons >= MAX_RENDERED_ITEM_ICONS) break;
                    ctx.drawItem(st, ix, iy, tag.iconSize());
                    ix += tag.iconSize() + 1.5f;
                    drawnIcons++;
                }
            }
            if (tag.shulkerItems() != null && !tag.shulkerItems().isEmpty()) {
                int cols = Math.min(9, tag.shulkerItems().size());
                int rows = (int) Math.ceil(tag.shulkerItems().size() / 9.0);
                float slotSz = 10.5f * userScale;
                float gw = cols * slotSz + 6.0f;
                float gh = rows * slotSz + 6.0f;
                float gx = tag.cx() - gw * 0.5f + 3.0f;
                float gy = y - gh - 0.5f;
                for (int idx = 0; idx < tag.shulkerItems().size() && drawnIcons < MAX_RENDERED_ITEM_ICONS; idx++) {
                    int r = idx / 9;
                    int c = idx % 9;
                    ctx.drawItem(tag.shulkerItems().get(idx), gx + c * slotSz, gy + r * slotSz, slotSz - 1.0f);
                    drawnIcons++;
                }
            }
        }
    }
}
