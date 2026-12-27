package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.gui.PulseLocalization;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.WorldRender3D;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.PreferredGraphicsApi;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.server.level.ParticleStatus;
import java.util.ArrayList;
import java.util.List;

public final class OptimizationModule extends Module {
    private final BooleanSetting armor = flag("Distant armor", "Omit distant armor models. Equipment data is unchanged.",true);
    private final NumberSetting armorRange = range("Armor distance",48,armor);
    private final BooleanSetting capes = flag("Distant capes", "Skip distant cape layers",true);
    private final BooleanSetting cosmetics = flag("Distant cosmetics", "Skip distant cosmetic geometry",true);
    private final NumberSetting detailRange = addSetting(new NumberSetting("Detail distance","Cape and cosmetic range",12,160,4,36,"m"),
            () -> capes.get() || cosmetics.get());
    private final BooleanSetting lod = flag("Terrain LOD","Show a simplified surface of previously seen chunks",true);
    private final NumberSetting extra = addSetting(new NumberSetting("LOD extra chunks","Added to effective render distance",2,24,1,8,""),lod::get);
    private final BooleanSetting auto = flag("Auto graphics","Apply reversible graphics settings",true);
    private final BooleanSetting steady = tuning("Stable camera","Disable walking bob and damage tilt");
    private final BooleanSetting particles = tuning("Minimal particles","Keep essential Minecraft particles");
    private final BooleanSetting shadows = tuning("Disable entity shadows","Reduce shadow rendering");
    private final BooleanSetting clouds = tuning("Disable clouds","Skip the cloud pass");
    private final BooleanSetting vulkan = flag("Try Vulkan on restart","One-time preference. Requires restarting Minecraft.",false);
    private final TerrainLod terrain = new TerrainLod();
    private final List<OverrideValue<?>> overrides = new ArrayList<>();
    private int applied = -1;
    private boolean externalLod;
    private boolean checkedMods;

    public OptimizationModule() {
        super("optimization","Оптимизация","Distance detail, terrain LOD and graphics presets", Category.RENDER, Bind.NONE,false);
    }

    private BooleanSetting flag(String key,String hint,boolean initial) {
        return addSetting(new BooleanSetting(key,hint,initial));
    }

    private BooleanSetting tuning(String key,String hint) {
        return addSetting(new BooleanSetting(key,hint,true),auto::get);
    }

    private NumberSetting range(String key,int initial,BooleanSetting visible) {
        return addSetting(new NumberSetting(key,"Model visibility distance",12,160,4,initial,"m"),visible::get);
    }

    public int distantChunks() {
        return terrain.distantChunks();
    }

    public enum Layer { ARMOR, CAPE, COSMETIC }

    static boolean beyond(double distanceSquared, int distance, boolean local, boolean zoomed) {
        return !local && !zoomed && distanceSquared > distance * distance;
    }

    public static boolean skip(EntityRenderState state, Layer layer) {
        var manager = ModuleManager.getInstance();
        var mod = manager.getOptimization();
        if (mod == null || !mod.isEnabled() || state.distanceToCameraSq <= 0) return false;
        boolean enabled = switch (layer) {
            case ARMOR -> mod.armor.get();
            case CAPE -> mod.capes.get();
            case COSMETIC -> mod.cosmetics.get();
        };
        if (!enabled) return false;
        var mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) return false;
        boolean self = state instanceof AvatarRenderState avatar && avatar.id == mc.player.getId();
        int limit = (layer == Layer.ARMOR ? mod.armorRange : mod.detailRange).getInt();
        return beyond(state.distanceToCameraSq,limit,self,mc.player.isScoping()
                || (manager.getZoom()!=null && manager.getZoom().isEnabled()));
    }

    private record OverrideValue<T>(OptionInstance<T> option,T previous,T forced) {
        void restore() {
            if (option.get().equals(forced)) option.set(previous);
        }
    }

    private <T> void override(OptionInstance<T> option,T value) {
        if (option.get().equals(value)) return;
        overrides.add(new OverrideValue<>(option,option.get(),value));
        option.set(value);
    }

    public void releaseGraphics() {
        for (var entry : overrides) entry.restore();
        overrides.clear();
        applied = -1;
    }

    private void configure(Minecraft mc) {
        var options = mc.options;
        int mask = auto.get() ? (steady.get()?1:0) | (particles.get()?2:0)
                | (shadows.get()?4:0) | (clouds.get()?8:0) : 0;
        if (applied != mask) {
            releaseGraphics();
            applied = mask;
            if ((mask&1)!=0) {
                override(options.bobView(),false);
                override(options.damageTiltStrength(),0.0);
            }
            if ((mask&2)!=0) override(options.particles(),ParticleStatus.MINIMAL);
            if ((mask&4)!=0) override(options.entityShadows(),false);
            if ((mask&8)!=0) override(options.cloudStatus(),CloudStatus.OFF);
        }
        if (vulkan.get()) {
            vulkan.setValueQuiet(false);
            PulseConfig.getInstance().markDirty();
            boolean allowed = !externalLod && com.mojang.renderpearl.backend.vulkan.VulkanBackend.checkBackendAvailable()==null;
            if (allowed) {
                options.preferredGraphicsBackend().set(PreferredGraphicsApi.VULKAN);
                options.save();
            }
            var ui = ModuleManager.getInstance().getInterfaceModule();
            if (ui!=null) ui.pushInfoNotice("Vulkan",allowed
                    ? PulseLocalization.ui("После перезапуска","Restart required")
                    : PulseLocalization.ui("Недоступен или активен LOD-мод","Unavailable or LOD mod active"),allowed);
        }
    }

    @Override public void onTick(Minecraft mc) {
        if (mc==null || mc.options==null) return;
        if (!checkedMods) {
            var loader = FabricLoader.getInstance();
            externalLod = loader.isModLoaded("voxy") || loader.isModLoaded("distanthorizons");
            checkedMods = true;
        }
        configure(mc);
        if (lod.get() && !externalLod) terrain.tick(mc,extra.getInt());
        else terrain.clear();
    }

    @Override public void onWorldRender(WorldRender3D.Context ctx) {
        if (isEnabled() && lod.get() && !externalLod) terrain.draw(ctx);
    }

    @Override protected void onDisable() {
        terrain.clear();
        releaseGraphics();
    }
}
