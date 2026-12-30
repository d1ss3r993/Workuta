package dev.workutadlc.module.impl;

import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.WorldRender3D;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import java.util.ArrayList;
import java.util.List;

/** Session-only surface cache. Never requests a chunk from the server. */
final class TerrainLod {
    private record Tile(int x, int z, long tick, int[] height, int[] color, AABB bounds) {}
    private record Patch(Tile tile, Tile east, Tile south, Tile corner) {
        int y(int x, int z) {
            Tile source = x == 4 ? (z == 4 ? corner : east) : (z == 4 ? south : tile);
            if (source == null) return tile.height[Math.min(z,3)*4 + Math.min(x,3)];
            return source.height[(z%4)*4 + x%4];
        }
    }

    private final Long2ObjectLinkedOpenHashMap<Tile> cache = new Long2ObjectLinkedOpenHashMap<>();
    private ClientLevel level;
    private List<Patch> ring = List.of();
    private long tick;
    private int cursor, centerX, centerZ, radius, extension;
    private boolean dirty;

    int distantChunks() {
        return ring.size();
    }

    void clear() {
        if (level == null) return;
        level = null;
        cache.clear();
        ring = List.of();
        cursor = radius = 0;
    }

    private Tile sample(LevelChunk chunk) {
        int x = chunk.getPos().getMinBlockX(), z = chunk.getPos().getMinBlockZ();
        int[] heights = new int[16], colors = new int[16];
        var pos = new BlockPos.MutableBlockPos();
        for (int i=0; i<16; i++) {
            int dx = (i%4)*4, dz = (i/4)*4;
            int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE,dx,dz);
            heights[i] = y+1;
            if (y < chunk.getMinY()) continue;
            pos.set(x+dx,y,z+dz);
            colors[i] = 0xff000000 | chunk.getBlockState(pos).getMapColor(level,pos).col;
        }
        return new Tile(x,z,tick,heights,colors,
                new AABB(x,chunk.getMinY(),z,x+16,chunk.getMaxY()+1,z+16));
    }

    void tick(Minecraft mc, int extra) {
        if (mc.level != level) clear();
        if (mc.player == null || mc.level == null || mc.level.dimensionType().hasCeiling()) {
            clear();
            return;
        }
        level = mc.level;
        tick++;
        int cx = mc.player.getBlockX() >> 4, cz = mc.player.getBlockZ() >> 4;
        int r = mc.options.getEffectiveRenderDistance();
        int width = 2*r+1;
        for (int n=0; n<16; n++) {
            int index = cursor++ % (width*width);
            int x = cx-r+index%width, z = cz-r+index/width;
            long key = ChunkPos.pack(x,z);
            var prior = cache.get(key);
            if (prior != null && tick-prior.tick < 240) continue;
            var chunk = level.getChunkSource().getChunk(x,z,ChunkStatus.FULL,false);
            if (chunk == null) continue;
            cache.putAndMoveToLast(key,sample(chunk));
            if (cache.size()>6144) cache.removeFirst();
            dirty = true;
        }
        if (cx==centerX && cz==centerZ && radius==r && extra==extension && (!dirty || tick%10!=0)) return;
        centerX=cx;
        centerZ=cz;
        radius=r;
        extension=extra;
        dirty=false;
        var next = new ArrayList<Patch>();
        for (Tile tile : cache.values()) {
            int x = tile.x>>4, z = tile.z>>4;
            if ((x-cx)*(x-cx)+(z-cz)*(z-cz) < Math.max(1,r-2)*Math.max(1,r-2)
                    || !ChunkTrackingView.isInViewDistance(cx,cz,r+extra,x,z)) continue;
            next.add(new Patch(tile,cache.get(ChunkPos.pack(x+1,z)),
                    cache.get(ChunkPos.pack(x,z+1)),cache.get(ChunkPos.pack(x+1,z+1))));
        }
        ring = next;
    }

    void draw(WorldRender3D.Context ctx) {
        if (level != ctx.level() || ring.isEmpty() || ctx.cameraState()==null || ctx.cameraState().fogType != net.minecraft.world.level.material.FogType.NONE) return;
        var fog=ctx.cameraState().fogData;
        if (fog==null || fog.color==null) return;
        var mist=TerrainFog.from(fog);
        float start=Math.max(16f,radius*16f-12f);
        // The nearest corner of the first overlapping quad is at least start-7 away.
        if (mist.hiddenBeyond(start-7)) return;
        var camera = ctx.cameraPos();
        var frustum = ctx.cameraState().cullFrustum;
        var visible = new ArrayList<Patch>();
        for (Patch p : ring) if (frustum == null || frustum.isVisible(p.tile.bounds)) visible.add(p);
        if (visible.isEmpty()) return;
        int haze = ARGB.colorFromVector4f(fog.color) | 0xff000000;
        float span = extension*16f;
        float light = 0.76f - level.getSkyDarken()*0.06f;
        int floor = level.getMinY();
        ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(), (pose,vc) -> {
            for (Patch p : visible) {
                for (int i=0; i<16; i++) {
                    if (p.tile.color[i]==0) continue;
                    int u=i%4, v=i/4;
                    int a=p.y(u,v), b=p.y(u,v+1), c=p.y(u+1,v+1), d=p.y(u+1,v);
                    if (Math.min(Math.min(a,b),Math.min(c,d))<=floor) continue;
                    float x=(float)(p.tile.x+4*u-camera.x), z=(float)(p.tile.z+4*v-camera.z);
                    // Overlap the last row of vanilla terrain without coplanar faces.
                    float dist=(float)Math.hypot(x+2,z+2);
                    if (dist < start-4 || dist > start+span+12) continue;
                    float y=(float)camera.y+0.12f;
                    float va=mist.visibility(x,a-y,z), vb=mist.visibility(x,b-y,z+4);
                    float vcorn=mist.visibility(x+4,c-y,z+4), vd=mist.visibility(x+4,d-y,z);
                    if (va+vb+vcorn+vd==0) continue;
                    int col=Draw3D.shadeColor(p.tile.color[i],light*Math.clamp(1f+(b-d)*0.035f,0.65f,1.1f));
                    Draw3D.emitQuad(pose,vc,x,a-y,z,ARGB.srgbLerp(va,haze,col),
                            x,b-y,z+4,ARGB.srgbLerp(vb,haze,col),
                            x+4,c-y,z+4,ARGB.srgbLerp(vcorn,haze,col),
                            x+4,d-y,z,ARGB.srgbLerp(vd,haze,col));
                }
            }
        });
    }
}
