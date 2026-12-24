package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.WorldProjection;
import dev.workutadlc.render.WorldRender3D;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Render module: highlights rare ores, ancient debris, spawners, obsidian and bedrock in 3D/X-Ray.
 */
public final class BlockEspModule extends Module {
    private static final int MAX_HIGHLIGHTS = 256;
    private static final int[][] BOX_EDGES = {
            {0, 1}, {1, 3}, {3, 2}, {2, 0},
            {4, 5}, {5, 7}, {7, 6}, {6, 4},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}
    };

    private final MultiSelectSetting blocks = addSetting(new MultiSelectSetting(
            "Blocks", "Select which valuable blocks to highlight",
            List.of("Diamond", "Ancient Debris", "Emerald", "Gold", "Iron", "Spawner", "Obsidian", "Bedrock"),
            Set.of("Diamond", "Ancient Debris", "Spawner")
    ));
    private final NumberSetting range = addSetting(new NumberSetting(
            "Range", "Horizontal scan radius around player", 8.0, 48.0, 4.0, 24.0, "m"
    ));
    private final BooleanSetting fill = addSetting(new BooleanSetting(
            "Fill", "Render translucent block faces inside wireframes", true
    ));
    private final BooleanSetting throughWalls = addSetting(new BooleanSetting(
            "Through Walls", "Project X-Ray wireframes through solid terrain", true
    ));

    private record BlockHit(int x, int y, int z, int color) {
    }

    private final List<BlockHit> hitsBuf = new ArrayList<>(128);
    private final float[] cornerScratch = new float[24];
    private final double[] boxXs = new double[2];
    private final double[] boxYs = new double[2];
    private final double[] boxZs = new double[2];
    private ClientLevel lastLevel;
    private int rescanCooldownTicks;
    private BlockPos lastScanCenter;

    public BlockEspModule() {
        super("block_esp", "BlockESP", "Highlights valuable ores, ancient debris and spawners in the world",
                Category.RENDER, Bind.NONE, false);
    }

    public static int classifyBlockColor(String blockPath, Set<String> selected) {
        if (blockPath == null || blockPath.isEmpty() || selected == null || selected.isEmpty()) {
            return 0;
        }
        if (selected.contains("Ancient Debris") && "ancient_debris".equals(blockPath)) {
            return 0xFFFF6D3A;
        }
        if (selected.contains("Diamond") && ("diamond_ore".equals(blockPath) || "deepslate_diamond_ore".equals(blockPath) || "diamond_block".equals(blockPath))) {
            return 0xFF3CE6FF;
        }
        if (selected.contains("Emerald") && ("emerald_ore".equals(blockPath) || "deepslate_emerald_ore".equals(blockPath) || "emerald_block".equals(blockPath))) {
            return 0xFF42F57E;
        }
        if (selected.contains("Gold") && ("gold_ore".equals(blockPath) || "deepslate_gold_ore".equals(blockPath) || "nether_gold_ore".equals(blockPath))) {
            return 0xFFFFD34E;
        }
        if (selected.contains("Iron") && ("iron_ore".equals(blockPath) || "deepslate_iron_ore".equals(blockPath))) {
            return 0xFFE3B796;
        }
        if (selected.contains("Spawner") && ("spawner".equals(blockPath) || "trial_spawner".equals(blockPath))) {
            return 0xFFD95BFF;
        }
        if (selected.contains("Obsidian") && ("obsidian".equals(blockPath) || "crying_obsidian".equals(blockPath))) {
            return 0xFF7B57FF;
        }
        if (selected.contains("Bedrock") && "bedrock".equals(blockPath)) {
            return 0xFFA4AAB8;
        }
        return 0;
    }

    @Override
    protected void onDisable() {
        hitsBuf.clear();
        lastLevel = null;
        lastScanCenter = null;
        rescanCooldownTicks = 0;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            hitsBuf.clear();
            lastLevel = null;
            return;
        }
        if (lastLevel != mc.level) {
            hitsBuf.clear();
            lastLevel = mc.level;
            rescanCooldownTicks = 0;
        }
        if (rescanCooldownTicks > 0) {
            rescanCooldownTicks--;
        }
        BlockPos center = mc.player.blockPosition();
        if (rescanCooldownTicks > 0 && lastScanCenter != null && lastScanCenter.distSqr(center) < 16.0) {
            return;
        }
        rescanCooldownTicks = 20;
        lastScanCenter = center;
        scanAround(mc.level, center);
    }

    private void scanAround(ClientLevel level, BlockPos center) {
        hitsBuf.clear();
        int rad = Math.min(48, Math.max(8, range.getInt()));
        int minY = Math.max(level.getMinY(), center.getY() - 24);
        int maxY = Math.min(level.getMaxY(), center.getY() + 24);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        Set<String> selected = blocks.get();
        if (selected.isEmpty()) {
            return;
        }

        int radSq = rad * rad;
        for (int dx = -rad; dx <= rad; dx++) {
            for (int dz = -rad; dz <= rad; dz++) {
                if (dx * dx + dz * dz > radSq) {
                    continue;
                }
                int bx = center.getX() + dx;
                int bz = center.getZ() + dz;
                for (int by = minY; by <= maxY; by++) {
                    cursor.set(bx, by, bz);
                    BlockState st = level.getBlockState(cursor);
                    if (st.isAir()) {
                        continue;
                    }
                    String path = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
                    int col = classifyBlockColor(path, selected);
                    if (col != 0) {
                        hitsBuf.add(new BlockHit(bx, by, bz, col));
                        if (hitsBuf.size() >= MAX_HIGHLIGHTS) {
                            return;
                        }
                    }
                }
            }
        }
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        if (!isEnabled() || hitsBuf.isEmpty()) {
            return;
        }
        float modAlpha = Math.max(0.0f, Math.min(1.0f, getToggleAnim().getValue()));
        if (modAlpha <= 0.02f) {
            return;
        }
        double cx = ctx.camX();
        double cy = ctx.camY();
        double cz = ctx.camZ();

        if (fill.get()) {
            ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(), (pose, vc) -> {
                for (int i = 0; i < hitsBuf.size(); i++) {
                    BlockHit h = hitsBuf.get(i);
                    int bot = ColorUtil.scaleAlpha(h.color(), 0.16f * modAlpha);
                    int top = ColorUtil.scaleAlpha(h.color(), 0.26f * modAlpha);
                    Draw3D.emitBoxFilled(pose, vc,
                            (float) (h.x() - cx), (float) (h.y() - cy), (float) (h.z() - cz),
                            (float) (h.x() + 1 - cx), (float) (h.y() + 1 - cy), (float) (h.z() + 1 - cz),
                            bot, top);
                }
            });
        }

        ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.linesTranslucentNoDepthWrite(), (pose, vc) -> {
            for (int i = 0; i < hitsBuf.size(); i++) {
                BlockHit h = hitsBuf.get(i);
                int line = ColorUtil.scaleAlpha(h.color(), 0.90f * modAlpha);
                Draw3D.emitBoxWireframe(pose, vc,
                        (float) (h.x() - cx), (float) (h.y() - cy), (float) (h.z() - cz),
                        (float) (h.x() + 1 - cx), (float) (h.y() + 1 - cy), (float) (h.z() + 1 - cz),
                        line, line, 1.4f, false, 0.0f);
            }
        });
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled() || !throughWalls.get() || hitsBuf.isEmpty()) {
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
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();

        ctx.beginMeshBatch();
        for (int i = 0; i < hitsBuf.size(); i++) {
            BlockHit h = hitsBuf.get(i);
            drawXrayBox(ctx, camPos, viewProj, lw, lh, h, ColorUtil.scaleAlpha(h.color(), 0.45f * modAlpha));
        }
        ctx.endMeshBatch();
    }

    private void drawXrayBox(
            PulseDrawContext ctx, Vec3 camPos, Matrix4f viewProj, float lw, float lh, BlockHit h, int lineCol
    ) {
        boxXs[0] = h.x();
        boxXs[1] = h.x() + 1.0;
        boxYs[0] = h.y();
        boxYs[1] = h.y() + 1.0;
        boxZs[0] = h.z();
        boxZs[1] = h.z() + 1.0;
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
