package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.EntityAnimTracker;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.util.HealthResolver;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Render module (Rockstar Nametags inspired + Material You):
 * smooth pop-in/fade-out spring animations, HP & gold absorption badge, ping, distance,
 * armor/held items with compact Enchantment badges, and Item Use Progress bar.
 */
public final class NameTagsModule extends Module {
    private final MultiSelectSetting elements = addSetting(new MultiSelectSetting(
            "Elements", "Select which player details and gear render in NameTags",
            List.of("Show Health", "Absorption", "Show Distance", "Show Ping", "Show Armor",
                    "Show Held Items", "Enchantments", "Item Progress", "Highlight Friends", "Show Self"),
            Set.of("Show Health", "Absorption", "Show Distance", "Show Ping", "Show Armor",
                    "Show Held Items", "Enchantments", "Item Progress", "Highlight Friends")
    ));
    public boolean previewElement(String name) { return elements.isSelected(name); }

    private final NumberSetting scale = addSetting(new NumberSetting(
            "Scale", "Nametag UI scale multiplier", 0.6, 1.6, 0.1, 1.0, "x"
    ));
    private final NumberSetting maxDistance = addSetting(new NumberSetting(
            "Max Distance", "Maximum player nametag render distance", 16.0, 128.0, 4.0, 64.0, "m"
    ));
    private final NumberSetting itemDistance = addSetting(new NumberSetting(
            "Item Distance", "Maximum distance to render armor & held items", 8.0, 64.0, 4.0, 24.0, "m"
    ));

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final int MAX_ITEM_TAG_PLAYERS = 10;

    private static final Map<String, String> ENCHANT_SHORT = Map.ofEntries(
            Map.entry("protection", "P"),
            Map.entry("fire_protection", "FP"),
            Map.entry("blast_protection", "BP"),
            Map.entry("projectile_protection", "PP"),
            Map.entry("thorns", "T"),
            Map.entry("feather_falling", "FF"),
            Map.entry("depth_strider", "DS"),
            Map.entry("respiration", "R"),
            Map.entry("aqua_affinity", "AA"),
            Map.entry("soul_speed", "SS"),
            Map.entry("swift_sneak", "Sn"),
            Map.entry("sharpness", "S"),
            Map.entry("smite", "Sm"),
            Map.entry("bane_of_arthropods", "BA"),
            Map.entry("knockback", "KB"),
            Map.entry("fire_aspect", "FA"),
            Map.entry("looting", "L"),
            Map.entry("sweeping_edge", "Sw"),
            Map.entry("unbreaking", "U"),
            Map.entry("mending", "M"),
            Map.entry("efficiency", "E"),
            Map.entry("fortune", "F"),
            Map.entry("silk_touch", "ST"),
            Map.entry("power", "Pw"),
            Map.entry("punch", "Pn"),
            Map.entry("flame", "Fl"),
            Map.entry("infinity", "Inf"),
            Map.entry("quick_charge", "QC"),
            Map.entry("multishot", "MS"),
            Map.entry("piercing", "Pc"),
            Map.entry("density", "Dn"),
            Map.entry("breach", "Br"),
            Map.entry("wind_burst", "WB"),
            Map.entry("loyalty", "Ly"),
            Map.entry("riptide", "Rp"),
            Map.entry("channeling", "Ch"),
            Map.entry("impaling", "Im"),
            Map.entry("curse_of_binding", "CB"),
            Map.entry("curse_of_vanishing", "CV")
    );

    private record TagTarget(Avatar player, float sx, float sy, double dist, float alpha, float popScale) {
    }

    private final EntityAnimTracker animTracker = new EntityAnimTracker();
    private final Vector4f clipScratch = new Vector4f();
    private final List<TagTarget> visibleScratch = new ArrayList<>(32);
    private final List<ItemStack> itemsScratch = new ArrayList<>(6);
    private final List<List<String>> enchScratch = new ArrayList<>(6);

    public NameTagsModule() {
        super("name_tags", "NameTags", "Expressive player tags with HP, enchants, use progress, ping & items",
                Category.RENDER, Bind.NONE, false);
    }

    public static boolean shouldHideVanillaNameTag(boolean moduleEnabled, boolean stealthSuppressed, boolean isAvatar) {
        return moduleEnabled && !stealthSuppressed && isAvatar;
    }

    public static String formatTenths(float value) {
        int tenths = Math.max(0, Math.round(value * 10.0f));
        return (tenths / 10) + "." + (tenths % 10);
    }

    public static String formatMeters(double dist) {
        return Math.max(0, Math.round(dist)) + "m";
    }

    public static List<String> extractCompactEnchants(ItemStack stack, int maxBadges) {
        if (stack == null || stack.isEmpty()) {
            return List.of();
        }
        ItemEnchantments ie = stack.getEnchantments();
        if (ie == null || ie.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>(Math.min(maxBadges, ie.size()));
        for (Object2IntMap.Entry<Holder<Enchantment>> entry : ie.entrySet()) {
            if (out.size() >= maxBadges) {
                break;
            }
            var keyOpt = entry.getKey().unwrapKey();
            if (keyOpt.isEmpty()) {
                continue;
            }
            String path = keyOpt.get().identifier().getPath();
            String code = ENCHANT_SHORT.get(path);
            if (code == null) {
                code = path.length() >= 2 ? Character.toUpperCase(path.charAt(0)) + "" + path.charAt(1) : path.toUpperCase();
            }
            int lvl = entry.getIntValue();
            out.add("M".equals(code) && lvl == 1 ? "M" : code + lvl);
        }
        return out;
    }

    @Override
    protected void onDisable() {
        animTracker.clear();
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gameRenderer == null
                || (mc.gui.screen() != null && !(mc.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen))) {
            animTracker.clear();
            return;
        }

        float modAlpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (modAlpha <= 0.02f) {
            return;
        }

        Camera camera = mc.gameRenderer.mainCamera();
        Vec3 camPos = ctx.getCameraPos();
        Matrix4f viewProj = ctx.getViewProjMatrix();
        float partial = deltaTracker.getGameTimeDeltaPartialTick(true);
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        double maxDist = maxDistance.get();
        double maxDistSq = maxDist * maxDist;
        long nowMs = System.currentTimeMillis();

        animTracker.updateAll(dt, nowMs, mc.level);
        visibleScratch.clear();

        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> players = cache.isValidFor(mc.level)
                ? cache.getPlayers()
                : mc.level.entitiesForRendering();
        for (Entity e : players) {
            if (!(e instanceof Avatar p) || !p.isAlive() || p.isSpectator()) {
                continue;
            }
            if (p == mc.player && (!elements.isSelected("Show Self") || !camera.isDetached())) {
                continue;
            }
            double wx = Mth.lerp(partial, p.xo, p.getX());
            double wy = Mth.lerp(partial, p.yo, p.getY()) + p.getBbHeight() + 0.48;
            double wz = Mth.lerp(partial, p.zo, p.getZ());

            double dx = wx - camPos.x;
            double dy = wy - camPos.y;
            double dz = wz - camPos.z;
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq > maxDistSq) {
                continue;
            }

            clipScratch.set((float) dx, (float) dy, (float) dz, 1.0f).mul(viewProj);
            if (clipScratch.w <= 0.01f) {
                continue;
            }
            float ndcX = clipScratch.x / clipScratch.w;
            float ndcY = clipScratch.y / clipScratch.w;
            float sx = (ndcX * 0.5f + 0.5f) * lw;
            float sy = (0.5f - ndcY * 0.5f) * lh;
            if (sx < -140.0f || sx > lw + 140.0f || sy < -90.0f || sy > lh + 90.0f) {
                continue;
            }

            animTracker.markSeen(p.getId(), nowMs, p.getHealth(), p.getYRot(), p.hurtTime > 0);
            EntityAnimTracker.Entry anim = animTracker.get(p.getId());
            float entAlpha = modAlpha * Mth.clamp(anim != null ? anim.visibility : 1.0f, 0.0f, 1.0f);
            float pop = anim != null ? Mth.clamp(anim.popScale, 0.72f, 1.12f) : 1.0f;
            if (entAlpha > 0.02f) {
                visibleScratch.add(new TagTarget(p, sx, sy, Math.sqrt(distSq), entAlpha, pop));
            }
        }

        if (visibleScratch.isEmpty()) {
            return;
        }

        visibleScratch.sort((a, b) -> Double.compare(b.dist(), a.dist()));

        float baseScale = scale.getFloat();
        double itemMaxDist = itemDistance.get();
        int totalVisible = visibleScratch.size();
        int itemCutoffIndex = Math.max(0, totalVisible - MAX_ITEM_TAG_PLAYERS);
        for (int i = 0; i < totalVisible; i++) {
            TagTarget tt = visibleScratch.get(i);
            boolean allowItems = i >= itemCutoffIndex && tt.dist() <= itemMaxDist;
            renderPlayerTag(ctx, mc, scheme, tt.player(), tt.sx(), tt.sy(), tt.dist(), baseScale, allowItems, tt.alpha(), tt.popScale());
        }
    }

    private void renderPlayerTag(
            PulseDrawContext ctx,
            Minecraft mc,
            M3ColorScheme scheme,
            Avatar player,
            float sx,
            float sy,
            double dist,
            float userScale,
            boolean allowItems,
            float alpha,
            float popScale
    ) {
        float distFactor = (float) Mth.clamp(1.18 - dist * 0.012, 0.72, 1.15);
        float s = userScale * distFactor * popScale;

        String name = player.getName().getString();
        NameProtectModule nameProtect = ModuleManager.getInstance().getNameProtect();
        if (nameProtect != null && nameProtect.isEnabled()) {
            name = nameProtect.protectHudText(name);
        }
        HealthResolver.ResolvedHealth resolvedHp = HealthResolver.resolve(player);
        float totalHp = resolvedHp.total();
        float absHp = resolvedHp.absorption();
        float hpRatio = resolvedHp.ratio();

        boolean dispHealth = elements.isSelected("Show Health");
        String hpText = dispHealth ? formatTenths(totalHp) : "";
        String absText = (dispHealth && elements.isSelected("Absorption") && absHp >= 0.5f) ? ("+" + formatTenths(absHp)) : "";
        String distText = elements.isSelected("Show Distance") ? formatMeters(dist) : "";
        String pingText = "";
        if (elements.isSelected("Show Ping") && mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(player.getUUID());
            if (info != null) {
                pingText = info.getLatency() + "ms";
            }
        }

        boolean isFriend = elements.isSelected("Highlight Friends") && FriendManager.getInstance().isFriend(player);
        float friendBadgeW = isFriend ? 13.0f : 0.0f;

        float nameW = ctx.measureBoldText(name, 9.5f);
        float hpW = hpText.isEmpty() ? 0.0f : ctx.measureBoldText(hpText, 8.2f) + 10.0f;
        float absW = absText.isEmpty() ? 0.0f : ctx.measureBoldText(absText, 7.6f) + 7.0f;
        float pingW = pingText.isEmpty() ? 0.0f : ctx.measureText(pingText, 8.0f) + 8.0f;
        float distW = distText.isEmpty() ? 0.0f : ctx.measureText(distText, 8.0f) + 8.0f;

        float totalW = 8.0f
                + (friendBadgeW > 0 ? friendBadgeW + 4.0f : 0.0f)
                + nameW
                + (hpW > 0 ? 5.0f + hpW : 0.0f)
                + (absW > 0 ? 3.5f + absW : 0.0f)
                + (pingW > 0 ? 4.0f + pingW : 0.0f)
                + (distW > 0 ? 4.0f + distW : 0.0f)
                + 8.0f;
        float tagH = 19.0f;

        itemsScratch.clear();
        enchScratch.clear();
        boolean showEnch = elements.isSelected("Enchantments");
        boolean heldItemsOn = elements.isSelected("Show Held Items");
        boolean armorOn = elements.isSelected("Show Armor");
        if (allowItems) {
            if (heldItemsOn) {
                ItemStack main = player.getItemBySlot(EquipmentSlot.MAINHAND);
                if (!main.isEmpty()) {
                    itemsScratch.add(main);
                    enchScratch.add(showEnch ? extractCompactEnchants(main, 3) : List.of());
                }
            }
            if (armorOn) {
                for (EquipmentSlot slot : ARMOR_SLOTS) {
                    ItemStack st = player.getItemBySlot(slot);
                    if (!st.isEmpty()) {
                        itemsScratch.add(st);
                        enchScratch.add(showEnch ? extractCompactEnchants(st, 3) : List.of());
                    }
                }
            }
            if (heldItemsOn) {
                ItemStack off = player.getItemBySlot(EquipmentSlot.OFFHAND);
                if (!off.isEmpty()) {
                    itemsScratch.add(off);
                    enchScratch.add(showEnch ? extractCompactEnchants(off, 3) : List.of());
                }
            }
        }

        // Item use progress ratio (eating gapple/food, drinking potion, drawing bow, blocking)
        float useFrac = 0.0f;
        if (elements.isSelected("Item Progress") && player.isUsingItem() && player.getUseItemRemainingTicks() > 0) {
            int maxTicks = Math.max(1, player.getUseItem().getUseDuration(player));
            useFrac = Mth.clamp(1.0f - (player.getUseItemRemainingTicks() / (float) maxTicks), 0.02f, 1.0f);
        }

        ctx.pushTransform();
        ctx.scaleAround(sx, sy, s, s);

        float tx = sx - totalW * 0.5f;
        float ty = sy - tagH;
        float cy = ty + tagH * 0.5f;

        int cardBg = isFriend
                ? ColorUtil.lerp(scheme.surface(), FriendManager.FRIEND_COLOR, 0.16f)
                : scheme.surface();
        int borderCol = isFriend
                ? ColorUtil.scaleAlpha(FriendManager.FRIEND_COLOR, 0.85f * alpha)
                : ColorUtil.scaleAlpha(scheme.onSurface(), 0.14f * alpha);

        float itemSize = 12.0f;
        float itemGap = 3.0f;
        float rowW = itemsScratch.isEmpty() ? 0.0f : itemsScratch.size() * itemSize + (itemsScratch.size() - 1) * itemGap;
        float rowStartX = sx - rowW * 0.5f;
        float rowY = ty - itemSize - 4.0f;

        ctx.beginSdfBatch();
        ctx.fillRoundedRect(tx, ty, totalW, tagH, 6.0f, ColorUtil.scaleAlpha(cardBg, 0.86f * alpha));
        ctx.strokeRoundedRect(tx, ty, totalW, tagH, 6.0f, isFriend ? 0.9f : 0.7f, borderCol);
        ctx.drawGlassSheen(tx, ty, totalW, tagH, 6.0f, 0.25f * alpha);

        float pillX = tx + 8.0f;
        float friendX = pillX;
        if (isFriend) {
            ctx.fillRoundedRect(friendX, cy - 6.0f, friendBadgeW, 12.0f, 3.5f, ColorUtil.scaleAlpha(FriendManager.FRIEND_COLOR, alpha));
            pillX += friendBadgeW + 4.0f;
        }
        float nameX = pillX;
        pillX += nameW;

        float hpPillX = 0.0f;
        int hpFg = hpRatio < 0.35f ? scheme.error() : scheme.primary();
        if (hpW > 0) {
            pillX += 5.0f;
            hpPillX = pillX;
            float track = totalW-16;
            ctx.fillPill(tx+8,ty+tagH-2.2f,track,1.3f,ColorUtil.scaleAlpha(scheme.onSurface(),.14f*alpha));
            if(hpRatio>0) ctx.fillPill(tx+8,ty+tagH-2.2f,track*Math.min(1,hpRatio),1.3f,ColorUtil.scaleAlpha(hpFg,.94f*alpha));
            int hpBg = ColorUtil.scaleAlpha(hpFg, 0.15f * alpha);
            ctx.fillRoundedRect(hpPillX, cy - 6.0f, hpW, 12.0f, 3.5f, hpBg);
            ctx.strokeRoundedRect(hpPillX, cy - 6.0f, hpW, 12.0f, 3.5f, 0.55f, ColorUtil.scaleAlpha(hpFg, 0.32f * alpha));
            pillX += hpW;
        }

        float absPillX = 0.0f;
        if (absW > 0) {
            pillX += 3.5f;
            absPillX = pillX;
            ctx.fillRoundedRect(absPillX, cy - 5.5f, absW, 11.0f, 3.0f, ColorUtil.scaleAlpha(0x33FACC15, alpha));
            pillX += absW;
        }

        float pingPillX = 0.0f;
        if (pingW > 0) {
            pillX += 4.0f;
            pingPillX = pillX;
            ctx.fillRoundedRect(pingPillX, cy - 5.5f, pingW, 11.0f, 3.0f, ColorUtil.scaleAlpha(scheme.onSurface(), 0.08f * alpha));
            pillX += pingW;
        }

        float distPillX = 0.0f;
        if (distW > 0) {
            pillX += 4.0f;
            distPillX = pillX;
            ctx.fillRoundedRect(distPillX, cy - 5.5f, distW, 11.0f, 3.0f, ColorUtil.scaleAlpha(scheme.onSurface(), 0.08f * alpha));
        }

        if (!itemsScratch.isEmpty()) {
            ctx.fillPill(rowStartX - 4.0f, rowY - 1.5f, rowW + 8.0f, itemSize + 3.0f,
                    ColorUtil.scaleAlpha(scheme.surfaceContainerLow(), 0.85f * alpha));
            float ax = rowStartX;
            for (int i = 0; i < itemsScratch.size(); i++) {
                if (itemsScratch.get(i).isEnchanted()) {
                    ctx.fillPill(ax + 1.5f, rowY + itemSize - 0.5f, itemSize - 3.0f, 1.5f,
                            ColorUtil.scaleAlpha(scheme.tertiary(), alpha));
                }
                ax += itemSize + itemGap;
            }
        }

        if (useFrac > 0.0f) {
            float barW = totalW - 14.0f;
            float barX = tx + 7.0f;
            float barY = ty + tagH + 1.8f;
            ctx.fillPill(barX, barY, barW, 2.4f, ColorUtil.scaleAlpha(scheme.surfaceContainerHighest(), 0.82f * alpha));
            ctx.fillPill(barX, barY, barW * useFrac, 2.4f, ColorUtil.scaleAlpha(scheme.tertiary(), 0.96f * alpha));
        }
        ctx.endSdfBatch();

        ctx.beginTextBatch();
        if (isFriend) {
            ctx.drawCenteredText("F", friendX + friendBadgeW * 0.5f, cy, 7.6f,
                    ColorUtil.scaleAlpha(FriendManager.FRIEND_ON_COLOR, alpha), true);
        }
        ctx.drawBoldText(name, nameX, cy - ctx.lineHeight(9.5f) * 0.5f, 9.5f,
                ColorUtil.scaleAlpha(isFriend ? FriendManager.FRIEND_COLOR : scheme.onSurface(), alpha));
        if (hpW > 0) {
            ctx.drawCenteredText(hpText, hpPillX + hpW * 0.5f, cy, 8.2f, ColorUtil.scaleAlpha(hpFg, alpha), true);
        }
        if (absW > 0) {
            ctx.drawCenteredText(absText, absPillX + absW * 0.5f, cy, 7.6f, ColorUtil.scaleAlpha(0xFFFACC15, alpha), true);
        }
        if (pingW > 0) {
            ctx.drawCenteredText(pingText, pingPillX + pingW * 0.5f, cy, 8.0f,
                    ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), alpha), false);
        }
        if (distW > 0) {
            ctx.drawCenteredText(distText, distPillX + distW * 0.5f, cy, 8.0f,
                    ColorUtil.scaleAlpha(scheme.onSecondaryContainer(), alpha), false);
        }

        if (showEnch && !itemsScratch.isEmpty()) {
            float ix = rowStartX;
            int enchCol = ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.tertiary(), 0xFFFFFFFF, 0.3f), alpha);
            for (int i = 0; i < itemsScratch.size(); i++) {
                List<String> lines = enchScratch.get(i);
                for (int j = 0; j < lines.size(); j++) {
                    float ey = rowY - 5.5f - (lines.size() - 1 - j) * 5.2f;
                    ctx.drawCenteredText(lines.get(j), ix + itemSize * 0.5f, ey, 5.0f, enchCol, true);
                }
                ix += itemSize + itemGap;
            }
        }
        ctx.endTextBatch();

        if (!itemsScratch.isEmpty()) {
            float ix = rowStartX;
            for (int i = 0; i < itemsScratch.size(); i++) {
                ctx.drawItem(itemsScratch.get(i), ix, rowY, itemSize);
                ix += itemSize + itemGap;
            }
        }

        ctx.popTransform();
    }
}
