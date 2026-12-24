package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.HardwareProfile;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Render module: true depth-tested 3D spring-gliding Material You highlight
 * with accurate VoxelShape vertical gradient fill & glowing outline.
 */
public final class BlockOverlayModule extends Module {
    private final BooleanSetting glow = addSetting(new BooleanSetting(
            "Glow", "Render soft bloom fill & glow inside block outline", true
    ));
    private final BooleanSetting smoothGlide = addSetting(new BooleanSetting(
            "Smooth Glide", "Interpolate selection smoothly across blocks with spring physics", true
    ));
    private final NumberSetting lineWidth = addSetting(new NumberSetting(
            "Line Width", "Outline stroke thickness", 1.0, 3.5, 0.25, 1.8, "dp"
    ));

    private final SpringAnimation gx = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation gy = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation gz = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation visAnim = new SpringAnimation(0.0f, SpringAnimation.EFFECTS_FAST);
    private boolean initialized;
    private BlockPos lastPos;
    private AABB lastLocalBounds;

    public BlockOverlayModule() {
        super("block_overlay", "BlockOverlay", "Spring-gliding 3D Material You highlight around aimed block",
                Category.RENDER, Bind.NONE, false);
    }

    @Override
    protected void onDisable() {
        initialized = false;
        lastPos = null;
        lastLocalBounds = null;
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        boolean active = isEnabled();
        boolean hasBlock = active && ctx.mc().hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK;
        visAnim.setTarget(hasBlock ? 1.0f : 0.0f);
        float vis = active ? visAnim.update(ctx.dt()) : visAnim.getValue();
        float alpha = Mth.clamp(vis * getToggleAnim().getValue(), 0.0f, 1.0f);

        if (hasBlock) {
            BlockPos pos = ((BlockHitResult) ctx.mc().hitResult).getBlockPos();
            lastPos = pos;
            VoxelShape shape = ctx.level().getBlockState(pos).getShape(ctx.level(), pos);
            lastLocalBounds = shape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : shape.bounds();
            if (!initialized || !smoothGlide.get()) {
                gx.snapTo(pos.getX());
                gy.snapTo(pos.getY());
                gz.snapTo(pos.getZ());
                initialized = true;
            } else {
                gx.setTarget(pos.getX());
                gy.setTarget(pos.getY());
                gz.setTarget(pos.getZ());
            }
        } else if (alpha <= 0.02f) {
            initialized = false;
            lastPos = null;
            lastLocalBounds = null;
            return;
        }

        if (alpha <= 0.02f || lastPos == null || lastLocalBounds == null) {
            return;
        }

        double bx = gx.update(ctx.dt());
        double by = gy.update(ctx.dt());
        double bz = gz.update(ctx.dt());

        AABB local = lastLocalBounds;
        double cx = ctx.camX(), cy = ctx.camY(), cz = ctx.camZ();

        float x0 = (float) (bx + local.minX - 0.004 - cx);
        float y0 = (float) (by + local.minY - 0.004 - cy);
        float z0 = (float) (bz + local.minZ - 0.004 - cz);
        float x1 = (float) (bx + local.maxX + 0.004 - cx);
        float y1 = (float) (by + local.maxY + 0.004 - cy);
        float z1 = (float) (bz + local.maxZ + 0.004 - cz);

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        boolean bloom = glow.get() && HardwareProfile.getInstance().allowHeavyGlow();

        if (bloom) {
            ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(), (pose, vc) ->
                    Draw3D.emitBoxFilled(pose, vc, x0, y0, z0, x1, y1, z1,
                            ColorUtil.scaleAlpha(scheme.tertiary(), 0.14f * alpha),
                            ColorUtil.scaleAlpha(scheme.primary(), 0.28f * alpha))
            );
        }

        float lw = lineWidth.getFloat();
        int botCol = ColorUtil.scaleAlpha(scheme.tertiary(), 0.92f * alpha);
        int topCol = ColorUtil.scaleAlpha(scheme.primary(), 0.96f * alpha);
        ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.linesTranslucentNoDepthWrite(), (pose, vc) ->
                Draw3D.emitBoxWireframe(pose, vc, x0, y0, z0, x1, y1, z1, botCol, topCol, lw, false, 0.0f)
        );
    }
}
