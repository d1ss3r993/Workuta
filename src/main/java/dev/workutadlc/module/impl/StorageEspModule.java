package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.WorldProjection;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.entity.vehicle.minecart.MinecartHopper;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Render module (Rockstar StorageESP inspired + improved):
 * highlights chests, trapped chests, ender chests, shulkers, barrels, furnaces, hoppers, dispensers & minecarts
 * with accurate VoxelShape 3D gradient Fill + Outline + Internal Diagonals + optional X-Ray & Tracers.
 */
public final class StorageEspModule extends Module {
    private final MultiSelectSetting containers = addSetting(new MultiSelectSetting(
            "Containers", "Select which storage containers to highlight",
            List.of("Chests", "Ender Chests", "Shulkers", "Barrels", "Furnaces", "Hoppers", "Dispensers"),
            Set.of("Chests", "Ender Chests", "Shulkers", "Barrels")
    ));
    private final MultiSelectSetting elements = addSetting(new MultiSelectSetting(
            "Elements", "Select StorageESP visual features",
            List.of("Fill", "Diagonals", "Through Walls", "Tracers", "Show Labels", "Theme Sync"),
            Set.of("Fill", "Diagonals", "Through Walls")
    ));
    private final NumberSetting maxDistance = addSetting(new NumberSetting(
            "Max Distance", "Scan radius for containers", 16.0, 96.0, 8.0, 48.0, "m"
    ));

    private record StorageEntry(AABB box, String label, int color) {
    }

    private record LabelTag(float x, float y, String text, int color) {
    }

    private static final int[][] BOX_EDGES = {
            {0, 1}, {1, 3}, {3, 2}, {2, 0},
            {4, 5}, {5, 7}, {7, 6}, {6, 4},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}
    };

    private final List<StorageEntry> entriesBuf = new ArrayList<>(64);
    private final List<LabelTag> pendingLabelsBuf = new ArrayList<>(64);
    private final float[] cornerScratch = new float[24];
    private final double[] boxXs = new double[2];
    private final double[] boxYs = new double[2];
    private final double[] boxZs = new double[2];
    private ClientLevel lastScanLevel;
    private int scanCooldownTicks;
    private double lastScanDist = Double.NaN;
    private int lastPrimaryCol;

    public StorageEspModule() {
        super("storage_esp", "StorageESP", "3D Storage ESP with VoxelShape fill, diagonals, X-Ray & tracers",
                Category.RENDER, Bind.NONE, false);
    }

    @Override
    protected void onEnable() {
        scanCooldownTicks = 0;
    }

    @Override
    protected void onDisable() {
        entriesBuf.clear();
        pendingLabelsBuf.clear();
        lastScanLevel = null;
        scanCooldownTicks = 0;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            entriesBuf.clear();
            lastScanLevel = null;
            scanCooldownTicks = 0;
            return;
        }
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        double curDist = maxDistance.get();
        if (mc.level != lastScanLevel || curDist != lastScanDist || scheme.primary() != lastPrimaryCol) {
            scanCooldownTicks = 0;
        }
        if (scanCooldownTicks-- > 0) {
            return;
        }
        scanCooldownTicks = 9;
        lastScanLevel = mc.level;
        lastScanDist = curDist;
        lastPrimaryCol = scheme.primary();
        collectContainers(mc, scheme);
    }

    private void ensureFreshEntries(Minecraft mc, M3ColorScheme scheme) {
        if (mc == null || mc.level == null || mc.player == null) {
            return;
        }
        if (mc.level != lastScanLevel || maxDistance.get() != lastScanDist || entriesBuf.isEmpty()) {
            lastScanLevel = mc.level;
            lastScanDist = maxDistance.get();
            lastPrimaryCol = scheme.primary();
            scanCooldownTicks = 9;
            collectContainers(mc, scheme);
        }
    }

    private void collectContainers(Minecraft mc, M3ColorScheme scheme) {
        entriesBuf.clear();
        double maxDist = maxDistance.get();
        double maxDistSq = maxDist * maxDist;
        int chunkRad = (int) Math.ceil(maxDist / 16.0);
        int playerChunkX = mc.player.blockPosition().getX() >> 4;
        int playerChunkZ = mc.player.blockPosition().getZ() >> 4;
        boolean sync = elements.isSelected("Theme Sync");
        boolean doChests = containers.isSelected("Chests");
        boolean doEnders = containers.isSelected("Ender Chests");
        boolean doShulkers = containers.isSelected("Shulkers");
        boolean doBarrels = containers.isSelected("Barrels");
        boolean doFurnaces = containers.isSelected("Furnaces");
        boolean doHoppers = containers.isSelected("Hoppers");
        boolean doDispensers = containers.isSelected("Dispensers");
        double px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();

        for (int cx = playerChunkX - chunkRad; cx <= playerChunkX + chunkRad; cx++) {
            for (int cz = playerChunkZ - chunkRad; cz <= playerChunkZ + chunkRad; cz++) {
                LevelChunk chunk = mc.level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    BlockPos pos = be.getBlockPos();
                    if (pos.distToCenterSqr(px, py, pz) > maxDistSq) {
                        continue;
                    }
                    String label = null;
                    int color = 0;
                    if (be instanceof TrappedChestBlockEntity && doChests) {
                        label = "Trapped";
                        color = sync ? scheme.error() : 0xFFEF4444;
                    } else if (be instanceof ChestBlockEntity && doChests) {
                        label = "Chest";
                        color = sync ? scheme.primary() : 0xFFF59E0B;
                    } else if (be instanceof EnderChestBlockEntity && doEnders) {
                        label = "Ender";
                        color = sync ? scheme.tertiary() : 0xFFA855F7;
                    } else if (be instanceof ShulkerBoxBlockEntity sbe && doShulkers) {
                        label = "Shulker";
                        if (sync) {
                            color = scheme.secondary();
                        } else {
                            var dye = sbe.getColor();
                            color = dye != null ? (0xFF000000 | dye.getTextureDiffuseColor()) : 0xFFEC4899;
                        }
                    } else if (be instanceof BarrelBlockEntity && doBarrels) {
                        label = "Barrel";
                        color = sync ? scheme.primaryContainer() : 0xFF38BDF8;
                    } else if (be instanceof AbstractFurnaceBlockEntity && doFurnaces) {
                        label = "Furnace";
                        color = sync ? scheme.secondary() : 0xFF94A3B8;
                    } else if (be instanceof HopperBlockEntity && doHoppers) {
                        label = "Hopper";
                        color = sync ? scheme.secondaryContainer() : 0xFF64748B;
                    } else if (be instanceof DispenserBlockEntity && doDispensers) {
                        label = "Dispenser";
                        color = sync ? scheme.primaryContainer() : 0xFF22D3EE;
                    }
                    if (label == null) {
                        continue;
                    }

                    BlockState st = mc.level.getBlockState(pos);
                    VoxelShape shape = st.getShape(mc.level, pos);
                    AABB local = shape.isEmpty() ? new AABB(0.05, 0.02, 0.05, 0.95, 0.94, 0.95) : shape.bounds();
                    entriesBuf.add(new StorageEntry(local.inflate(0.003).move(pos), label, color));
                }
            }
        }

        if (doChests || doHoppers) {
            EntityCache cache = EntityCache.getInstance();
            List<? extends Entity> carts = cache.isValidFor(mc.level) ? cache.getMinecartContainers() : null;
            Iterable<? extends Entity> iter = carts != null ? carts : mc.level.entitiesForRendering();
            for (Entity entity : iter) {
                if (entity.distanceToSqr(px, py, pz) > maxDistSq) continue;
                if (entity instanceof MinecartChest && doChests) {
                    entriesBuf.add(new StorageEntry(entity.getBoundingBox().inflate(0.003), "CartChest", sync ? scheme.primary() : 0xFFFBBF24));
                } else if (entity instanceof MinecartHopper && doHoppers) {
                    entriesBuf.add(new StorageEntry(entity.getBoundingBox().inflate(0.003), "CartHopper", sync ? scheme.secondary() : 0xFF64748B));
                }
            }
        }
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        float modAlpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (modAlpha <= 0.02f) {
            return;
        }
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        if (isEnabled()) {
            ensureFreshEntries(ctx.mc(), scheme);
        }
        if (entriesBuf.isEmpty()) {
            return;
        }

        double cx = ctx.camX(), cy = ctx.camY(), cz = ctx.camZ();
        if (elements.isSelected("Fill")) {
            ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(), (pose, vc) -> {
                for (int i = 0; i < entriesBuf.size(); i++) {
                    StorageEntry e = entriesBuf.get(i);
                    AABB b = e.box();
                    int bot = ColorUtil.scaleAlpha(e.color(), 0.14f * modAlpha);
                    int top = ColorUtil.scaleAlpha(e.color(), 0.24f * modAlpha);
                    Draw3D.emitBoxFilled(pose, vc,
                            (float) (b.minX - cx), (float) (b.minY - cy), (float) (b.minZ - cz),
                            (float) (b.maxX - cx), (float) (b.maxY - cy), (float) (b.maxZ - cz),
                            bot, top);
                }
            });
        }

        boolean diag = elements.isSelected("Diagonals");
        ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.linesTranslucentNoDepthWrite(), (pose, vc) -> {
            for (int i = 0; i < entriesBuf.size(); i++) {
                StorageEntry e = entriesBuf.get(i);
                AABB b = e.box();
                int line = ColorUtil.scaleAlpha(e.color(), 0.90f * modAlpha);
                Draw3D.emitBoxWireframe(pose, vc,
                        (float) (b.minX - cx), (float) (b.minY - cy), (float) (b.minZ - cz),
                        (float) (b.maxX - cx), (float) (b.maxY - cy), (float) (b.maxZ - cz),
                        line, line, 1.4f, diag, 0.0f);
            }
        });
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
        boolean doXray = elements.isSelected("Through Walls");
        boolean doTracers = elements.isSelected("Tracers");
        boolean doLabels = elements.isSelected("Show Labels");
        if (!doXray && !doTracers && !doLabels) {
            return;
        }

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        ensureFreshEntries(mc, scheme);
        if (entriesBuf.isEmpty()) {
            return;
        }

        Vec3 camPos = ctx.getCameraPos();
        Matrix4f viewProj = ctx.getViewProjMatrix();
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        float midX = lw * 0.5f;
        float midY = lh * 0.5f;

        pendingLabelsBuf.clear();
        List<LabelTag> pendingLabels = doLabels ? pendingLabelsBuf : null;

        if (doXray || doTracers) {
            ctx.beginMeshBatch();
            for (int i = 0; i < entriesBuf.size(); i++) {
                StorageEntry e = entriesBuf.get(i);
                AABB b = e.box();
                if (doXray) {
                    drawXrayBox(ctx, camPos, viewProj, lw, lh, b, ColorUtil.scaleAlpha(e.color(), 0.42f * modAlpha));
                }
                if (doTracers) {
                    Vec3 center = b.getCenter();
                    WorldProjection.Projected cp = WorldProjection.project(center.x, center.y, center.z, camPos, viewProj, lw, lh);
                    if (WorldProjection.isOnScreen(cp, lw, lh, 180.0f)) {
                        ctx.drawLine(midX, midY, cp.x(), cp.y(), 0.9f, ColorUtil.scaleAlpha(e.color(), 0.45f * modAlpha));
                    }
                }
            }
            ctx.endMeshBatch();
        }

        if (doLabels) {
            for (int i = 0; i < entriesBuf.size(); i++) {
                StorageEntry e = entriesBuf.get(i);
                Vec3 c = e.box().getCenter();
                WorldProjection.Projected cp = WorldProjection.project(c.x, e.box().maxY + 0.25, c.z, camPos, viewProj, lw, lh);
                if (WorldProjection.isOnScreen(cp, lw, lh, 36.0f)) {
                    pendingLabels.add(new LabelTag(cp.x(), cp.y(), e.label(), e.color()));
                }
            }
            if (!pendingLabels.isEmpty()) {
                ctx.beginSdfBatch();
                for (LabelTag tag : pendingLabels) {
                    float pw = ctx.measureBoldText(tag.text(), 6.4f) + 7.0f;
                    ctx.fillPill(tag.x() - pw * 0.5f, tag.y() - 5.0f, pw, 10.0f,
                            ColorUtil.scaleAlpha(scheme.surfaceContainer(), 0.85f * modAlpha));
                }
                ctx.endSdfBatch();
                ctx.beginTextBatch();
                for (LabelTag tag : pendingLabels) {
                    ctx.drawCenteredText(tag.text(), tag.x(), tag.y(), 6.4f, ColorUtil.scaleAlpha(tag.color(), modAlpha), true);
                }
                ctx.endTextBatch();
            }
        }
    }

    private void drawXrayBox(
            PulseDrawContext ctx, Vec3 camPos, Matrix4f viewProj, float lw, float lh, AABB b, int lineCol
    ) {
        boxXs[0] = b.minX;
        boxXs[1] = b.maxX;
        boxYs[0] = b.minY;
        boxYs[1] = b.maxY;
        boxZs[0] = b.minZ;
        boxZs[1] = b.maxZ;
        for (int ix = 0; ix < 2; ix++) {
            for (int iy = 0; iy < 2; iy++) {
                for (int iz = 0; iz < 2; iz++) {
                    int idx = ix * 4 + iy * 2 + iz;
                    if (!WorldProjection.projectInto(boxXs[ix], boxYs[iy], boxZs[iz], camPos, viewProj, lw, lh, cornerScratch, idx * 3)) {
                        cornerScratch[idx * 3] = Float.NaN;
                    }
                }
            }
        }
        for (int[] edge : BOX_EDGES) {
            int o0 = edge[0] * 3;
            int o1 = edge[1] * 3;
            float ax = cornerScratch[o0], ay = cornerScratch[o0 + 1];
            float bx = cornerScratch[o1], by = cornerScratch[o1 + 1];
            if (!Float.isFinite(ax) || !Float.isFinite(bx)) continue;
            if ((ax >= -60 && ax <= lw + 60 && ay >= -60 && ay <= lh + 60)
                    || (bx >= -60 && bx <= lw + 60 && by >= -60 && by <= lh + 60)) {
                ctx.drawLine(ax, ay, bx, by, 1.0f, lineCol);
            }
        }
    }
}
