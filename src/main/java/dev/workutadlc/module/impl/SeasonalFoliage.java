package dev.workutadlc.module.impl;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.Set;

import static dev.workutadlc.module.impl.AmbienceModule.fraction;
import static dev.workutadlc.module.impl.RainCoreModule.unit;
import static dev.workutadlc.render.ColorUtil.lerp;

/** Bake the season into ordinary leaf vertices instead of submitting another translucent forest per frame. */
final class SeasonalFoliage {
    private record Palette(String scene, int color, float amount, float variety, boolean evergreen) {
        int tint(int original, BlockState state, BlockPos pos) {
            int seed=pos.getX()*73856093 ^ pos.getZ()*19349663;
            float k=unit(seed);
            return switch(scene) {
                case "Япония" -> lerp(original,lerp(color,0xffff538d,.25f+k*.32f),amount);
                case "Осень" -> {
                    if(evergreen && state.is(Blocks.SPRUCE_LEAVES)) yield original;
                    int warm=lerp(0xffeda32a,k<.5f?0xffbe3116:0xffffde52,Math.abs(2*k-1)*variety);
                    yield lerp(original,warm,1-amount*unit(seed+4)*1.5f);
                }
                default -> lerp(original,color,amount);
            };
        }
    }

    // Chunk builders read only this immutable snapshot, never live settings or Minecraft state.
    private volatile Palette active;
    private Palette pending;
    private int stableTicks;

    static void install(Minecraft mc, AmbienceModule ambience) {
        var foliage=new SeasonalFoliage();
        var colors=mc.getBlockColors();
        for(var block:BuiltInRegistries.BLOCK) {
            if(!(block instanceof LeavesBlock)) continue;
            var sources=colors.getTintSources(block.defaultBlockState());
            if(!sources.isEmpty()) colors.register(sources.stream().map(foliage::wrap).toList(),block);
        }
        ClientTickEvents.END_CLIENT_TICK.register(client -> foliage.update(client,ambience));
    }

    private BlockTintSource wrap(BlockTintSource source) {
        return new BlockTintSource() {
            public int color(BlockState state) { return source.color(state); }
            public Set<Property<?>> relevantProperties() { return source.relevantProperties(); }
            public int colorAsTerrainParticle(BlockState state,BlockAndTintGetter world,BlockPos pos) {
                return source.colorAsTerrainParticle(state,world,pos);
            }
            public int colorInWorld(BlockState state,BlockAndTintGetter world,BlockPos pos) {
                int original=source.colorInWorld(state,world,pos);
                Palette palette=active;
                return palette==null || pos==null ? original : palette.tint(original,state,pos);
            }
        };
    }

    private void update(Minecraft mc,AmbienceModule a) {
        var world=mc.level;
        String scene=world!=null && world.dimension()==Level.OVERWORLD ? a.foliageScene() : "";
        Palette next=switch(scene) {
            case "Япония" -> new Palette(scene,a.flower.get(),Math.min(1,fraction(a.blossom)*1.26f),0,false);
            case "Осень" -> new Palette(scene,0,fraction(a.bare),fraction(a.variety),a.evergreen.get());
            case "Хэллоуин" -> new Palette(scene,0xff38243d,fraction(a.wither),0,false);
            default -> null;
        };
        if(!java.util.Objects.equals(next,pending)) {
            pending=next;
            stableTicks=0;
        }
        if(java.util.Objects.equals(active,next)) return;
        // Coalesce slider updates. Switching off always restores normal colours immediately.
        if(next!=null && active!=null && ++stableTicks<4) return;
        active=next;
        if(world==null || mc.player==null) return;
        var center=mc.gameRenderer.mainCamera().position();
        int cx=(int)Math.floor(center.x)>>4, cz=(int)Math.floor(center.z)>>4;
        int r=mc.options.getEffectiveRenderDistance()+2;
        for(int x=cx-r;x<=cx+r;x++) for(int z=cz-r;z<=cz+r;z++) {
            var chunk=world.getChunkSource().getChunk(x,z,ChunkStatus.FULL,false);
            if(chunk==null) continue;
            var sections=chunk.getSections();
            for(int i=0;i<sections.length;i++) {
                var section=sections[i];
                if(section.hasOnlyAir() || !section.maybeHas(s -> s.getBlock() instanceof LeavesBlock)) continue;
                int y=world.getSectionYFromSectionIndex(i);
                world.setSectionRangeDirty(x,y,z,x,y,z);
            }
        }
    }
}
