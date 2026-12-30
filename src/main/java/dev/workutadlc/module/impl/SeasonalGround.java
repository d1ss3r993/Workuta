package dev.workutadlc.module.impl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.WorldRender3D;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.Vector3f;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;

import static dev.workutadlc.module.impl.AmbienceModule.fraction;
import static dev.workutadlc.module.impl.RainCoreModule.unit;
import static dev.workutadlc.render.ColorUtil.lerp;
import static dev.workutadlc.render.ColorUtil.scaleAlpha;

/** Purely visual layers in loaded chunks. Cache surface columns until a client-side edit or chunk replacement. */
final class SeasonalGround {
    private static final int NONE = Integer.MIN_VALUE;
    private static final class Cell {
        int x,z,top=NONE,floor=NONE,seed;
        boolean tree,water,solid,grass;
    }
    private record Patch(Cell first,int width,int depth,AABB fieldBounds) {
        Patch(Cell c,int width,int depth) {
            this(c,width,depth,c.grass ? new AABB(c.x-.4,c.floor-.5,c.z-.4,
                    c.x+width+.4,c.floor+1.2,c.z+depth+.4) : null);
        }
    }

    private static final class Tile {
        final List<Patch> patches=new ArrayList<>();

        private static boolean matches(Cell c,Cell n) {
            return n.floor==c.floor && n.top==c.top && n.water==c.water && n.solid==c.solid
                    && n.grass==c.grass && n.tree==c.tree;
        }

        // Greedy rectangles stay valid until a column in this chunk changes.
        void rebuildPatches() {
            patches.clear();
            BitSet used=new BitSet(256);
            for(int i=0;i<256;i=used.nextClearBit(i+1)) {
                Cell c=cells[i];
                if(c.top==NONE) continue;
                int width=1,depth=1;
                int limit=16;
                while(width<limit && (i&15)+width<16 && !used.get(i+width)
                        && matches(c,cells[i+width])) width++;
                rows: while(depth<limit && i+depth*16<256) {
                    int row=i+depth*16;
                    for(int j=row;j<row+width;j++)
                        if(used.get(j) || !matches(c,cells[j])) break rows;
                    depth++;
                }
                for(int row=i;row<i+depth*16;row+=16) used.set(row,row+width);
                patches.add(new Patch(c,width,depth));
            }
        }

        final Cell[] cells=new Cell[256];
        final BitSet dirty=new BitSet(256);
        AABB bounds;
        boolean water;
        Tile(int x, int z) {
            for(int i=0;i<256;i++) {
                Cell c=cells[i]=new Cell();
                c.x=x+(i&15);
                c.z=z+(i>>4);
                c.seed=c.x*73856093 ^ c.z*19349663;
            }
            dirty.set(0,256);
        }
    }

    private static final Cell EMPTY = new Cell();
    private final Long2ObjectOpenHashMap<Tile> tiles=new Long2ObjectOpenHashMap<>();
    private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    private WeakReference<ClientLevel> last=new WeakReference<>(null);
    private double seconds;
    private int lastRadius;

    void clear() {
        last.clear();
        tiles.clear();
    }

    void invalidate(ClientLevel world, BlockPos block) {
        if(last.get()!=world) return;
        Tile tile=tiles.get(ChunkPos.pack(block));
        if(tile!=null) tile.dirty.set(index(block.getX(),block.getZ()));
    }

    void forget(ClientLevel world, ChunkPos chunk) {
        if(last.get()==world) tiles.remove(chunk.pack());
    }

    private static int index(int x,int z) { return (z&15)*16+(x&15); }

    private Cell cell(int x,int z) {
        Tile tile=tiles.get(ChunkPos.pack(x>>4,z>>4));
        return tile==null ? EMPTY : tile.cells[index(x,z)];
    }

    private void sample(ClientLevel world, LevelChunk chunk, Cell c) {
        int x=c.x,z=c.z;
        c.top=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,x&15,z&15)+1;
        c.floor=c.top;
        c.tree=c.grass=c.water=c.solid=false;
        if(c.top<=chunk.getMinY()) { c.top=c.floor=NONE; return; }
        var state=chunk.getBlockState(pos.set(x,c.top-1,z));
        c.tree=state.is(BlockTags.LEAVES);
        if(c.tree) {
            c.floor=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)+1;
            state=chunk.getBlockState(pos.set(x,c.floor-1,z));
        }
        c.grass=state.is(Blocks.GRASS_BLOCK)||state.is(Blocks.PODZOL)||state.is(Blocks.DIRT);
        c.water=state.is(Blocks.WATER) && state.getFluidState().isSource();
        c.solid=state.isSolidRender() && state.isCollisionShapeFullBlock(world,pos);
    }

    private void update(Tile tile,ClientLevel world,LevelChunk chunk) {
        for(int i=tile.dirty.nextSetBit(0);i>=0;i=tile.dirty.nextSetBit(i+1))
            sample(world,chunk,tile.cells[i]);
        tile.dirty.clear();
        tile.rebuildPatches();
        int low=world.getMaxY(), high=world.getMinY();
        tile.water=false;
        for(Cell c:tile.cells) if(c.top!=NONE) {
            low=Math.min(low,c.floor);
            high=Math.max(high,c.top);
            tile.water|=c.water;
        }
        int x=tile.cells[0].x,z=tile.cells[0].z;
        tile.bounds=new AABB(x-2,low-7,z-2,x+18,Math.max(high,low)+9,z+18);
    }

    private List<Tile> visible(WorldRender3D.Context ctx) {
        ClientLevel world=ctx.level();
        if(last.get()!=world) {
            clear();
            last=new WeakReference<>(world);
        }
        int cx=(int)Math.floor(ctx.camX())>>4,cz=(int)Math.floor(ctx.camZ())>>4;
        int radius=ctx.mc().options.getEffectiveRenderDistance()+1;
        if(radius<lastRadius) tiles.clear();
        lastRadius=radius;
        var frustum=ctx.cameraState()==null?null:ctx.cameraState().cullFrustum;
        var result=new ArrayList<Tile>();
        // Visit near chunks first. Only cold reads are budgeted; edits are refreshed this frame.
        int budget=12;
        for(int r=0;r<=radius;r++) for(int dx=-r;dx<=r;dx++) {
            int step=Math.abs(dx)==r ? 1 : 2*r;
            for(int dz=-r;dz<=r;dz+=step) {
                int x=cx+dx,z=cz+dz;
                long key=ChunkPos.pack(x,z);
                Tile tile=tiles.get(key);
                if(tile==null || !tile.dirty.isEmpty()) {
                    if(tile==null && r>1) {
                        if(budget<=0) continue;
                        if(frustum!=null && !frustum.isVisible(new AABB(x*16,world.getMinY(),z*16,
                                x*16+16,world.getMaxY()+1,z*16+16))) continue;
                    }
                    var chunk=world.getChunkSource().getChunk(x,z,ChunkStatus.FULL,false);
                    if(chunk==null) { tiles.remove(key); continue; }
                    if(tile==null) {
                        tile=new Tile(x*16,z*16);
                        tiles.put(key,tile);
                        budget--;
                    }
                    update(tile,world,chunk);
                }
                if(frustum==null || frustum.isVisible(tile.bounds) ||
                        ctx.camY()>tile.bounds.maxY && ctx.camY()<world.getMaxY()+8 &&
                        Math.abs(dx)<=1 && Math.abs(dz)<=1) result.add(tile);
            }
        }
        return result;
    }

    private enum Scene { WINTER, SNOW, JAPAN, AUTUMN, FIREFLIES, DUST, HALLOWEEN, STORM, EMBERS, FIELD, MEADOW }
    void render(WorldRender3D.Context ctx, AmbienceModule a, String name,float density,boolean cover,float speed) {
        if(ctx.level()==null || ctx.level().dimension()!=net.minecraft.world.level.Level.OVERWORLD) return;
        Scene scene=switch(name) {
            case "Золотое поле" -> Scene.FIELD;
            case "Альпийский луг" -> Scene.MEADOW;
            case "Зима" -> Scene.WINTER;
            case "Снег" -> Scene.SNOW;
            case "Япония" -> Scene.JAPAN;
            case "Осень" -> Scene.AUTUMN;
            case "Светлячки" -> Scene.FIREFLIES;
            case "Пыль" -> Scene.DUST;
            case "Хэллоуин" -> Scene.HALLOWEEN;
            case "Гроза" -> Scene.STORM;
            case "Угли" -> Scene.EMBERS;
            default -> null;
        };
        if(scene==null) return;
        float flash=a.lightning(ctx.nowMs());
        int rainRadius=0;
        if(scene==Scene.STORM) {
            var manager=dev.workutadlc.module.ModuleManager.getInstance();
            var rain=manager.getRainCore();
            var hidden=manager.getNoRender();
            density=rain==null || rain.isEnabled() || (hidden!=null && hidden.isEnabled() && hidden.hideWeather())
                    ? 0 : a.rainScale();
            if(rain!=null) rainRadius=rain.localRadius();
        }
        ParticleStatus quality=ctx.mc().options.particles().get();
        if(scene==Scene.FIELD || scene==Scene.MEADOW) {
            if(!cover || a.meadow.getFloat()<=0) return;
            density=0;
        }
        float amount=density*(quality==ParticleStatus.MINIMAL?0:quality==ParticleStatus.DECREASED?.45f:1f);
        boolean ground=cover && scene!=Scene.DUST && scene!=Scene.STORM && scene!=Scene.EMBERS;
        if(!ground && amount<=0 && flash==0) return;
        List<Tile> visible=!ground && amount<=0 ? List.of() : visible(ctx);
        seconds+=Math.clamp(ctx.dt(),0f,.1f)*speed;
        Vector3f right=new Vector3f(),up=new Vector3f();
        ctx.fillCameraBasis(right,up);
        TerrainFog fog=TerrainFog.from(ctx.cameraState()==null?null:ctx.cameraState().fogData);
        Frame f=new Frame(a,scene,right,up,rainRadius,seconds,fog);
        ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(),(p,v)->{
            if(flash>0) f.bolt(p,v,ctx.nowMs(),flash);
            for(Tile tile:visible) {
                double dx=tile.cells[0].x+8-ctx.camX(), dz=tile.cells[0].z+8-ctx.camZ();
                double distance2=dx*dx+dz*dz;
                if(fog.hiddenBeyond((float)Math.sqrt(distance2)-12)) continue;
                double height=Math.max(0,ctx.camY()-tile.bounds.maxY);
                distance2+=height*height;
                boolean detailed=scene!=Scene.FIELD && distance2<21*21;
                if(ground && !detailed) f.distant(p,v,tile,ctx);
                if(ground && detailed) {
                    boolean shade=scene==Scene.WINTER || scene==Scene.AUTUMN;
                    for(Cell c:tile.cells) {
                        if(c.top==NONE) continue;
                        float x=(float)(c.x-ctx.camX()), z=(float)(c.z-ctx.camZ());
                        float y=(float)(c.floor-ctx.camY()), top=(float)(c.top-ctx.camY());
                        boolean higher=shade && (cell(c.x-1,c.z).top>c.top || cell(c.x+1,c.z).top>c.top
                                || cell(c.x,c.z-1).top>c.top || cell(c.x,c.z+1).top>c.top);
                        f.surface(p,v,c,x,y,z,top,fog.visibility(x+.5f,y,z+.5f),higher);
                    }
                }
                if(amount<=0) continue;
                int stride=distance2<18*18 ? 1 : distance2<36*36 ? 4 : distance2<80*80 ? 16 : 32;
                for(int i=0;i<256;i+=stride) {
                    // Scatter samples inside each group so sparse particles don't form lines.
                    int seed=tile.cells[i].seed;
                    Cell c=tile.cells[i+((seed*31 ^ (seed>>>8))&(stride-1))];
                    if(c.top==NONE) continue;
                    float x=(float)(c.x-ctx.camX()), z=(float)(c.z-ctx.camZ());
                    float r2=(x+.5f)*(x+.5f)+(z+.5f)*(z+.5f);
                    if(r2>.45f) f.air(p,v,c,x,z,(float)(c.top-ctx.camY()),ctx.camY(),r2,amount*Math.min(1,105/(r2+1))*fog.visibility(x,Math.max(0,c.top-(float)ctx.camY()),z));
                }
            }
        });
    }

    private final class Frame {
        private final AmbienceModule a;
        private final Scene scene;
        private final Vector3f right,up;
        private final int rainRadius;
        private final double t;
        private final TerrainFog fog;

        Frame(AmbienceModule a,Scene scene,Vector3f right,Vector3f up,int rainRadius,double t,TerrainFog fog) {
            this.fog=fog;
            this.a=a; this.scene=scene; this.right=right; this.up=up; this.rainRadius=rainRadius; this.t=t;
        }
        private int leaf(float k) {
            return switch(scene) {
                case JAPAN -> lerp(a.flower.get(),0xfffff8f6,k*.33f);
                case HALLOWEEN -> lerp(0xff441f32,0xffdb5b24,k);
                default -> lerp(0xffeda32a,k<.5f?0xffbe3116:0xffffde52,Math.abs(2*k-1)*fraction(a.variety));
            };
        }

        private int lowerSides(Cell c) {
            int mask=0;
            if(cell(c.x-1,c.z).top<c.top) mask|=1;
            if(cell(c.x+1,c.z).top<c.top) mask|=2;
            if(cell(c.x,c.z-1).top<c.top) mask|=4;
            if(cell(c.x,c.z+1).top<c.top) mask|=8;
            return mask;
        }

        // A corner belongs to four tiles. Shared heights avoid cracks between adjacent snow caps.
        private float height(int x,int z,int floor,float base) {
            if(base==0) return 0;
            int wall=Math.max(Math.max(cell(x,z).floor,cell(x-1,z).floor),
                    Math.max(cell(x,z-1).floor,cell(x-1,z-1).floor));
            float drift=wall>floor ? fraction(a.drift)*1.6f : 0;
            float texture=(unit(x*73856093 ^ z*19349663)-.5f)*fraction(a.texture)*.28f;
            return base*(1+texture+drift);
        }

        private boolean exposed(Cell next,int floor) {
            return next.top==NONE || next.floor<floor || next.water || !next.solid
                    || next.tree && unit(next.seed)>fraction(a.roof);
        }

        private void snow(PoseStack.Pose p,VertexConsumer v,Cell c,float x,float y,float z,float base,int cap) {
            float nw=y+height(c.x,c.z,c.floor,base),sw=y+height(c.x,c.z+1,c.floor,base);
            float ne=y+height(c.x+1,c.z,c.floor,base),se=y+height(c.x+1,c.z+1,c.floor,base);
            Draw3D.emitQuad(p,v,x,nw,z,cap,x,sw,z+1,cap,x+1,se,z+1,cap,x+1,ne,z,cap);
            if(base==0) return;
            int side=lerp(cap,ColorUtil.withAlpha(0xff6483b0,cap>>>24),.32f);
            if(exposed(cell(c.x-1,c.z),c.floor)) Draw3D.emitQuad(p,v,x,nw,z,cap,x,y,z,side,x,y,z+1,side,x,sw,z+1,cap);
            if(exposed(cell(c.x+1,c.z),c.floor)) Draw3D.emitQuad(p,v,x+1,se,z+1,cap,x+1,y,z+1,side,x+1,y,z,side,x+1,ne,z,cap);
            if(exposed(cell(c.x,c.z-1),c.floor)) Draw3D.emitQuad(p,v,x+1,ne,z,cap,x+1,y,z,side,x,y,z,side,x,nw,z,cap);
            if(exposed(cell(c.x,c.z+1),c.floor)) Draw3D.emitQuad(p,v,x,sw,z+1,cap,x,y,z+1,side,x+1,y,z+1,side,x+1,se,z+1,cap);
        }

        // Distant ground uses cached rectangles: no per-block snow skirts, sparkles or individual litter.
        private void distant(PoseStack.Pose p, VertexConsumer v, Tile tile, WorldRender3D.Context ctx) {
            if(scene==Scene.MEADOW || !tile.water && (scene==Scene.JAPAN || scene==Scene.FIREFLIES)) return;
            boolean winter=scene==Scene.WINTER, snow=winter || scene==Scene.SNOW;
            for(Patch patch:tile.patches) {
                Cell c=patch.first;
                int length=patch.width,depth=patch.depth;
                float x=(float)(c.x-ctx.camX()), z=(float)(c.z-ctx.camZ());
                float y=(float)(c.floor-ctx.camY());
                if(c.tree && snow && c.top<ctx.camY())
                    run(p,v,x,(float)(c.top-ctx.camY())+.011f,z,length,depth,
                            scaleAlpha(0xffe6f3ff,winter?fraction(a.caps):.74f));
                if((y>=0 && scene!=Scene.FIELD) || (!c.water && !c.solid)) continue;
                if(c.water) {
                    if(winter) run(p,v,x,y-.096f,z,length,depth,scaleAlpha(0xffa5ddff,fraction(a.ice)*.78f));
                    else if(scene==Scene.JAPAN || scene==Scene.FIREFLIES)
                        run(p,v,x,y-.096f,z,length,depth,scaleAlpha(0xffd9dcff,fraction(a.reflection)*.15f));
                } else if(snow) {
                    if(!winter && (!c.grass || c.tree) || c.tree && unit(c.seed)>fraction(a.roof)) continue;
                    float shadow=winter?.11f+.25f*fraction(a.lunar)+(c.tree?.52f*fraction(a.shade):0):.13f;
                    run(p,v,x,y+.009f+(winter?.26f*fraction(a.thickness):0),z,length,depth,
                            scaleAlpha(lerp(0xfff8fbff,0xff7694c4,shadow),winter?.97f:.8f));
                } else if(c.grass && scene==Scene.FIELD) {
                    var frustum=ctx.cameraState()==null?null:ctx.cameraState().cullFrustum;
                    if(frustum!=null && !frustum.isVisible(patch.fieldBounds)) continue;
                    float amount=fraction(a.meadow);
                    run(p,v,x,y+.009f,z,length,depth,scaleAlpha(0xffdfae51,.76f*amount));
                    int start=index(c.x,c.z);
                    for(int row=0;row<depth;row++) for(int col=0;col<length;col++) {
                        Cell plant=tile.cells[start+row*16+col];
                        float px=x+col,pz=z+row;
                        float fade=fog.visibility(px+.5f,y,pz+.5f);
                        if(fade<=0) continue;
                        float d2=px*px+y*y+pz*pz;
                        if(d2<361) pasture(p,v,plant,px,y+.009f,pz,fade);
                        if(d2>181) distantWheat(p,v,plant,px,y+.009f,pz,d2,amount,fade);
                    }
                } else if(c.grass && (scene==Scene.AUTUMN || scene==Scene.HALLOWEEN)) {
                    boolean autumn=scene==Scene.AUTUMN;
                    run(p,v,x,y+.009f,z,length,depth,scaleAlpha(autumn?0xffd89834:0xff26132a,
                            fraction(autumn?a.grass:a.wither)*.88f));
                }
            }
        }

        private void run(PoseStack.Pose p,VertexConsumer v,float x,float y,float z,int length,int depth,int color) {
            if((color>>>24)==0) return;
            Draw3D.emitQuad(p,v,x,y,z,scaleAlpha(color,fog.visibility(x,y,z)),
                    x,y,z+depth,scaleAlpha(color,fog.visibility(x,y,z+depth)),
                    x+length,y,z+depth,scaleAlpha(color,fog.visibility(x+length,y,z+depth)),
                    x+length,y,z,scaleAlpha(color,fog.visibility(x+length,y,z)));
        }

        private void surface(PoseStack.Pose p, VertexConsumer v, Cell c,float x,float y,float z,float top,float fade,boolean higher) {
            float seed=unit(c.seed);
            boolean winter=scene==Scene.WINTER, autumn=scene==Scene.AUTUMN, japan=scene==Scene.JAPAN;
            if(c.tree && (winter || scene==Scene.SNOW)) {
                int tint=scaleAlpha(0xffe6f3ff,fade*(winter?fraction(a.caps):.74f));
                tile(p,v,x,top+.011f,z,tint);
                int sides=lowerSides(c);
                skirt(p,v,x,top+.011f,z,winter?.07f+seed*.18f:.055f,sides,tint);
                if(winter && sides!=0 && seed<fraction(a.warm)*.56f) {
                    float bx=x+((sides&1)!=0?-.06f:(sides&2)!=0?1.06f:.48f);
                    float bz=z+((sides&4)!=0?-.06f:(sides&8)!=0?1.06f:.5f);
                    light(p,v,bx,top-.32f-seed*.6f,bz,a.bulb.get(),fade*(.78f+.21f*(float)Math.sin(t*2+c.seed)),.042f);
                }
            }
            if(y>=0 || (!c.solid && !c.water)) return;
            y+=c.water?-.096f:.009f;
            if(scene==Scene.MEADOW) {
                if(c.grass && !c.tree) pasture(p,v,c,x,y,z,fade);
                return;
            }
            float wave=(float)Math.sin(c.x*.52+c.z*.43+t*.41);
            if(c.water && (japan || scene==Scene.FIREFLIES)) {
                tile(p,v,x,y,z,scaleAlpha(0xffd9dcff,fade*fraction(a.reflection)*(.15f+.13f*wave)));
            }
            if(scene==Scene.FIREFLIES) return;
            if(winter || scene==Scene.SNOW) {
                if(!winter && (!c.grass || c.tree)) return;
                if(c.water) {
                    tile(p,v,x,y,z,scaleAlpha(0xffa5ddff,fade*fraction(a.ice)*(.68f+seed*.21f)));
                    return;
                }
                if(c.tree && (!winter || seed>fraction(a.roof))) return;
                float base=winter?.26f*fraction(a.thickness):0;
                float shadow=winter?(.11f+.25f*fraction(a.lunar)+(.11f+.1f*wave)*fraction(a.cloudShadow)
                        +((higher || c.tree)?.52f*fraction(a.shade):0)+.17f*(seed-.5f)*fraction(a.texture)):.13f;
                int cap=scaleAlpha(lerp(0xfff8fbff,0xff7694c4,Math.clamp(shadow,0f,1f)),fade*(winter?.97f:.8f));
                snow(p,v,c,x,y,z,base,cap);
                if(winter && seed<.2f*fraction(a.glints)) sparkle(p,v,x+seed*3,y+base+.025f,z+.53f,c.seed,fade);
                return;
            }
            if(c.water && (!japan || seed>fraction(a.floating))) return;
            if(autumn || scene==Scene.HALLOWEEN) {
                if(c.grass) tile(p,v,x,y,z,scaleAlpha(autumn?0xffd89834:0xff26132a,fade*fraction(autumn?a.grass:a.wither)*.88f));
                if(autumn && seed<.16f*fraction(a.dew)) sparkle(p,v,x+.46f,y+.023f,z+.28f,c.seed,fade);
                float wet=autumn?fraction(a.puddles):fraction(a.darkPuddles);
                if(seed<wet) tile(p,v,x,y+.002f,z,scaleAlpha(autumn?0xffaae2ee:0xff9aabcf,fade*(.16f+.095f*wave)*(autumn?1:fraction(a.darkWet))));
            }
            float count=fraction(a.litter)*(japan?2.45f:1.45f);
            if(japan && c.tree) count*=1+fraction(a.nearTrees);
            if(autumn && higher) count*=1+fraction(a.drift);
            for(int j=0;j+seed<count;j++) {
                int k=c.seed+11*j;
                float bx=x+.12f+.76f*unit(k+7),bz=z+.12f+.76f*unit(k+8),by=y+.006f+j*.002f;
                float l=(japan?.053f:.106f)*(.58f+unit(k+5));
                int col=scaleAlpha(leaf(unit(k+3)),fade*.94f);
                float dx=l*(float)Math.cos(k),dz=l*(float)Math.sin(k);
                Draw3D.emitDoubleSidedQuad(p,v,bx-dx,by,bz-dz,col,bx+dz*.54f,by,bz-dx*.54f,col,
                        bx+dx,by,bz+dz,col,bx-dz*.54f,by,bz+dx*.54f,col);
            }
        }

        // Fade the straw over exposed grass edges, leaving the soil texture visible.
        private void fieldEdge(PoseStack.Pose p,VertexConsumer v,Cell c,float x,float y,float z,float alpha) {
            for(int side=0;side<4;side++) {
                int nx=side==0?-1:side==1?1:0, nz=side==2?-1:side==3?1:0;
                Cell next=cell(c.x+nx,c.z+nz);
                if(next.floor==NONE || next.floor>=c.floor) continue;
                float ax=x+.5f+nx*.504f-nz*.5f, az=z+.5f+nz*.504f+nx*.5f;
                float drop=.32f;
                int straw=scaleAlpha(0xffd6a44b,alpha), shade=scaleAlpha(0xff97622b,alpha*.65f);
                int seed=c.seed+side*91;
                for(int n=1;n<=6;n++) {
                    float bx=ax+nz/6f,bz=az-nx/6f;
                    float end=n==6?.32f:.24f+.24f*unit(seed+n);
                    Draw3D.emitQuad(p,v,ax,y,az,straw,ax,y-.17f,az,shade,
                            bx,y-.17f,bz,shade,bx,y,bz,straw);
                    Draw3D.emitQuad(p,v,ax,y-.17f,az,shade,ax,y-drop,az,0x00865b27,
                            bx,y-end,bz,0x00865b27,bx,y-.17f,bz,shade);
                    ax=bx; az=bz; drop=end;
                }
            }
        }

        // One camera-facing blade replaces the close stalk as its leaves and grains fade.
        private void distantWheat(PoseStack.Pose p,VertexConsumer v,Cell c,float x,float y,float z,
                                  float d2,float amount,float fade) {
            int k=c.seed;
            float density=Math.clamp(4096f/d2,.12f,1f);
            float alpha=fade*Math.clamp((d2-181)/180,0,1)*Math.clamp((amount*density-unit(k+42))*7,0,1);
            if(alpha<.01f) return;
            float bx=x+.06f+unit(k+17)*.88f,bz=z+.06f+unit(k+3)*.88f;
            float ty=y+.73f+unit(k+41)*.27f;
            float width=Math.clamp(.025f+d2*.000008f,.025f,.16f);
            float dx=right.x*width,dz=right.z*width;
            float tx=bx+.06f*(unit(k)-.5f);
            int root=scaleAlpha(0xff97662a,alpha),tip=scaleAlpha(0xffffdf87,alpha);
            Draw3D.emitDoubleSidedQuad(p,v,bx-dx*.4f,y,bz-dz*.4f,root,bx+dx*.4f,y,bz+dz*.4f,root,
                    tx+dx,ty,bz+dz,tip,tx-dx,ty,bz-dz,tip);
        }

        // Ground decorations never place blocks or change collision. Geometry and
        // seed positions are fixed in the world, so crossing a chunk cannot reshuffle flowers.
        private void pasture(PoseStack.Pose p,VertexConsumer v,Cell c,float x,float y,float z,float fade) {
            boolean wheat=scene==Scene.FIELD;
            float amount=fraction(a.meadow);
            float dist=x*x+y*y+z*z;
            float near=Math.clamp((361-dist)/180,0,1);
            if(near<=0 || amount<=0) return;
            if(wheat) fieldEdge(p,v,c,x,y,z,fade*near*Math.min(1,amount*1.3f));
            float breeze=(float)Math.sin(c.x*.71+c.z*.54+t*1.63)*fraction(a.wind);
            float count=wheat?amount*(1+4*Math.clamp((166-dist)/128,0,1)):amount*.45f;
            for(int i=0;i<5 && i<count;i++) {
                int k=c.seed+i*251;
                float age=Math.clamp((count-i-unit(k+42))*7,0,1)*near;
                if(age<.02f) continue;
                float bx=x+.06f+unit(k+17)*.88f, bz=z+.06f+unit(k+3)*.88f;
                float height=(wheat?.62f:.42f)+unit(k+41)*.27f;
                float tx=bx+.19f*breeze+.06f*(unit(k)-.5f),ty=y+height;
                int base=scaleAlpha(wheat?0xff906126:0xff385824,fade*age);
                int tip=scaleAlpha(wheat?0xffffe39b:0xffa1c25f,fade*age);
                float r=wheat?.012f:.011f;
                float dx=right.x*r,dz=right.z*r;
                Draw3D.emitDoubleSidedQuad(p,v,bx-dx,y,bz-dz,base,bx+dx,y,bz+dz,base,
                        tx+dx,ty,bz+dz,tip,tx-dx,ty,bz-dz,tip);
                if(wheat) {
                    if(dist<121) {
                        float opacity=fade*age*Math.min(1,(121-dist)/40);
                        int root=scaleAlpha(0xff99732e,opacity);
                        int leafTip=scaleAlpha(lerp(0xffcab34d,0xffffd577,unit(k+33)),opacity);
                        for(int n=0;n<3;n++) {
                            float f=.07f+n*.165f, stem=bx+(tx-bx)*f, sy=y+height*f;
                            double angle=unit(k+58)*6.283185+n*2.4;
                            float ux=(float)Math.cos(angle),uz=(float)Math.sin(angle);
                            float reach=.14f+.12f*unit(k+73+n), rise=.19f+.13f*unit(k+97+n);
                            float mx=stem+ux*reach*.42f+.035f*breeze,mz=bz+uz*reach*.42f;
                            float my=sy+rise*.74f, width=.032f;
                            Draw3D.emitDoubleSidedQuad(p,v,stem,sy,bz,root,
                                    mx-uz*width,my,mz+ux*width,leafTip,
                                    stem+ux*reach+.08f*breeze,sy+rise,bz+uz*reach,leafTip,
                                    mx+uz*width,my,mz-ux*width,root);
                        }
                    }
                    int grain=scaleAlpha(lerp(0xffe6a544,0xffffeeaf,unit(k+19)),fade*age);
                    float bend=.25f*breeze+(unit(k+7)-.5f)*.38f;
                    sprite(p,v,tx,ty-.04f,bz,.034f,.147f,-bend,grain);
                    if (dist<65) {
                        // Alternating grains on the rachis. Only the nearest stalks need detail.
                        float detail=Math.min(1,(65-dist)/22);
                        for (int n=0;n<6;n++) {
                            float side=(n%2==0?1:-1), offset=(n-2.5f)*.034f;
                            float lx=offset*bend+side*.021f;
                            int hue=lerp(grain,tip,.45f+.35f*side);
                            sprite(p,v,tx+right.x*lx,ty-.046f+offset,bz+right.z*lx,.018f,.063f,
                                    -bend-side*.42f,scaleAlpha(hue,detail));
                        }
                    }
                } else {
                    int petals=scaleAlpha(unit(k+9)<.19f?0xff99afff:0xfffff9e9,age*fade);
                    for(int n=0;n<6;n++) {
                        double angle=n*Math.PI/3+unit(k+82);
                        float px=.072f*(float)Math.cos(angle),py=.072f*(float)Math.sin(angle);
                        sprite(p,v,tx+right.x*px+up.x*py,ty+up.y*py,bz+right.z*px+up.z*py,
                                .055f,.034f,angle,petals);
                    }
                    sprite(p,v,tx,ty,bz,.043f,.043f,.78,scaleAlpha(0xffffb935,age*fade));
                    float side=unit(k+16)>.5f?1:-1;
                    sprite(p,v,(tx+bx)*.5f+right.x*.059f*side,(ty+y)*.5f,bz+right.z*.059f*side,
                            .094f,.028f,.6f*side,scaleAlpha(0xff79ad42,age*fade));
                }
            }
        }

        private void goldStar(PoseStack.Pose p,VertexConsumer v,float x,float y,float z,float size,double angle,float alpha) {
            int color=scaleAlpha(0xffffe787,alpha);
            Draw3D.emitAdditiveGlowDisc(p,v,x,y,z,right.x,right.y,right.z,up.x,up.y,up.z,
                    size*2.9f,scaleAlpha(0xffffa127,alpha*.44f),0x00ff9227,10);
            for(int i=0;i<5;i++) {
                double a=angle+i*Math.PI*.4;
                float dx=(float)Math.cos(a)*size,dy=(float)Math.sin(a)*size;
                sprite(p,v,x+.46f*(right.x*dx+up.x*dy),y+.46f*(right.y*dx+up.y*dy),
                        z+.46f*(right.z*dx+up.z*dy),size*.55f,size*.32f,a,color);
            }
        }

        private void air(PoseStack.Pose p,VertexConsumer v,Cell c,float x,float z,float top,double cy,float r2,float amount) {
            float fade=Math.min(1,(r2-.45f)*.65f);
            boolean japan=scene==Scene.JAPAN, spooky=scene==Scene.HALLOWEEN;
            float rnd=unit(c.seed+29);
            if(scene==Scene.STORM || scene==Scene.EMBERS) {
                boolean rain=scene==Scene.STORM;
                if(r2<(rain?rainRadius*rainRadius:81) || rnd>=amount*(rain?1.6f:.09f)) return;
                double phase=unit(c.seed+18)+t*(rain?1.7:.32);
                float progress=(float)(phase-Math.floor(phase));
                float y=Math.max(top,-5)+(rain?1-progress:progress)*(rain?14:4);
                float alpha=Math.min(1,Math.min(progress,1-progress)*8);
                if(rain) {
                    float wind=a.stormWind();
                    sprite(p,v,x+unit(c.seed)+wind*progress*2,y,z+.5f,.014f,.46f,wind*.14,
                            scaleAlpha(0x88d5eaff,alpha));
                } else {
                    light(p,v,x+.5f+progress,y,z+.5f,0xffff8732,alpha,.035f);
                }
                return;
            }
            if(scene==Scene.FIREFLIES || japan) {
                if(rnd < amount*fraction(a.flies)*(japan?.19f:.57f)) {
                    double phase=t*.85+unit(c.seed)*37;
                    float fx=x+.5f+.54f*(float)Math.sin(phase),fz=z+.5f+.52f*(float)Math.cos(phase*.89);
                    float fy=top+.8f+unit(c.seed+17)*2.1f+.4f*(float)Math.sin(phase*1.6);
                    {
                        float pulse=.55f+.45f*(float)Math.sin(phase*2.7);
                        light(p,v,fx,fy,fz,japan?0xffffdc87:lerp(0xff9bfd70,0xffffef87,unit(c.seed+4)),
                                fade*pulse,.017f+unit(c.seed+2)*.018f);
                    }
                }
                if(!japan) return;
            }
            if(spooky && rnd<.062f*fraction(a.bats)*amount) {
                double phase=c.seed+t*2.1;
                float px=x+(float)Math.sin(phase)*1.6f,py=top+2+unit(c.seed+26)*3+(float)Math.cos(phase*1.6)*.55f;
                float pz=z+(float)Math.cos(phase)*1.4f;
                {
                    int bat=scaleAlpha(0xff150f21,fade);
                    sprite(p,v,px,py,pz,.042f,.086f,0,bat);
                    float flap=(float)Math.sin(phase*6);
                    for(int side=-1;side<=1;side+=2)
                        sprite(p,v,px+right.x*.125f*side,py+.079f*flap,pz+right.z*.125f*side,
                                .162f,.063f,side*flap*.67f,bat);
                }
            }
            boolean snow=scene==Scene.SNOW || scene==Scene.WINTER;
            float rate=amount*(snow?3.35f:spooky?.24f:japan?1.08f:.86f);
            for(int j=0;j<rate;j++) {
                int k=c.seed+j*107;
                float r=unit(k+7);
                if(j+r>rate) continue;
                double cycle=unit(k+18)*13-t*(scene==Scene.DUST?.095:snow?.65+r*.93:.45+.38*r);
                float center=Math.max(0,top);
                float y=(float)(cycle-13*Math.floor((cycle-cy-center+5)/13)-cy);
                if(y<=top || y<center-4.95f) continue;
                double phase=t*(.72+unit(k+19)*.55)+r*48;
                float wind=japan?fraction(a.gusts):spooky?.35f:fraction(a.wind);
                float px=x+.5f+(.14f+wind*.67f)*(float)Math.sin(phase)-y*wind*.13f;
                float pz=z+.5f+.37f*(float)Math.cos(phase*.85);
                float alpha=fade*Math.min(1,Math.min(center+8-y,Math.min(y-center+5,(y-top)*3)));
                if(alpha<=.015f) continue;
                if(snow) {
                    float size=(.013f+.022f*r)*fraction(a.flakes);
                    if(unit(k+14)<fraction(a.clumps)) size*=1.68f;
                    int col=scaleAlpha(0xfff0f8ff,alpha*(.46f+.5f*r));
                    if(r2<68 && unit(k+3)<fraction(a.crystals)) {
                        for(int n=0;n<3;n++) sprite(p,v,px,y,pz,size*1.65f,size*.16f,phase*.46+n*Math.PI/3,col);
                    } else sprite(p,v,px,y,pz,size,size,phase*.4,col);
                } else if(scene==Scene.DUST) {
                    sprite(p,v,px,y,pz,.008f,.012f,phase,scaleAlpha(0xffffdf93,alpha*.67f));
                } else {
                    float size=(japan?.041f:.082f)*(.62f+.79f*r);
                    int col=scaleAlpha(leaf(unit(k+23)),alpha*.92f);
                    if(japan && unit(k+5)<fraction(a.flowers) && r2<100) {
                        for(int n=0;n<5;n++) {
                            double angle=phase+n*Math.PI*.4;
                            float dx=size*(float)Math.cos(angle),dy=size*(float)Math.sin(angle);
                            sprite(p,v,px+right.x*dx+up.x*dy,y+up.y*dy,pz+right.z*dx+up.z*dy,size*.91f,size*.58f,angle,col);
                        }
                    } else {
                        float height=size*(.17f+.55f*Math.abs((float)Math.sin(phase*1.4)));
                        sprite(p,v,px,y,pz,size,height,phase,col);
                    }
                }
            }
        }

        private void sprite(PoseStack.Pose p,VertexConsumer v,float x,float y,float z,float w,float h,double angle,int col) {
            float s=(float)Math.sin(angle), c=(float)Math.cos(angle);
            float ax=w*(right.x*c+up.x*s),ay=w*(right.y*c+up.y*s),az=w*(right.z*c+up.z*s);
            float bx=h*(up.x*c-right.x*s),by=h*(up.y*c-right.y*s),bz=h*(up.z*c-right.z*s);
            Draw3D.emitDoubleSidedQuad(p,v,x-ax,y-ay,z-az,col,x+bx,y+by,z+bz,col,x+ax,y+ay,z+az,col,x-bx,y-by,z-bz,col);
        }

        private void light(PoseStack.Pose p,VertexConsumer v,float x,float y,float z,int color,float fade,float size) {
            if(fade<.03f) return;
            float glow=fraction(a.glow);
            if(glow>0 && x*x+z*z<144) Draw3D.emitAdditiveGlowDisc(p,v,x,y,z,right.x,right.y,right.z,up.x,up.y,up.z,
                    size*(3+7*glow),scaleAlpha(color,fade*.33f),color&0xffffff,8);
            sprite(p,v,x,y,z,size,size,0,scaleAlpha(lerp(color,0xffffffff,.36f),fade));
        }

        private void sparkle(PoseStack.Pose p,VertexConsumer v,float x,float y,float z,int k,float fade) {
            float b=(float)Math.sin(t*2.2+k);
            if(b<.84f) return;
            light(p,v,x,y,z,0xffffffff,fade*(b-.84f)*6,.011f);
        }

        private void bolt(PoseStack.Pose p,VertexConsumer v,long now,float flash) {
            int k=(int)(now/a.stormInterval());
            double angle=unit(k)*Math.PI*2;
            float radius=unit(k+3)<fraction(a.nearby)?11:41;
            float x=(float)Math.sin(angle)*radius,z=(float)Math.cos(angle)*radius;
            for(int j=0;j<19;j++) {
                float nx=x+unit(k+j*5)*3-1.5f,nz=z+unit(k+j*5+1)*3-1.5f;
                float y=j*2-3;
                for(int l=0;l<2;l++) {
                    float w=l==0?.23f:.041f;
                    float dx=right.x*w,dz=right.z*w;
                    int col=scaleAlpha(l==0?0x665f91ff:0xffe6f4ff,Math.min(1,flash*1.7f));
                    Draw3D.emitDoubleSidedQuad(p,v,x-dx,y,z-dz,col,x+dx,y,z+dz,col,
                            nx+dx,y+2,nz+dz,col,nx-dx,y+2,nz-dz,col);
                }
                x=nx;z=nz;
            }
        }
    }

    private static void tile(PoseStack.Pose p,VertexConsumer v,float x,float y,float z,int color) {
        if((color>>>24)!=0) Draw3D.emitQuad(p,v,x,y,z,color,x,y,z+1,color,x+1,y,z+1,color,x+1,y,z,color);
    }

    private static void skirt(PoseStack.Pose p,VertexConsumer v,float x,float y,float z,float h,int mask,int col) {
        if((col>>>24)==0) return;
        float a=x-.003f,b=x+1.003f,c=z-.003f,d=z+1.003f;
        int base=lerp(col,ColorUtil.withAlpha(0xff36557b,col>>>24),.32f);
        if((mask&1)!=0) Draw3D.emitQuad(p,v,a,y,c,col,a,y-h,c,base,a,y-h,d,base,a,y,d,col);
        if((mask&2)!=0) Draw3D.emitQuad(p,v,b,y,d,col,b,y-h,d,base,b,y-h,c,base,b,y,c,col);
        if((mask&4)!=0) Draw3D.emitQuad(p,v,b,y,c,col,b,y-h,c,base,a,y-h,c,base,a,y,c,col);
        if((mask&8)!=0) Draw3D.emitQuad(p,v,a,y,d,col,a,y-h,d,base,b,y-h,d,base,b,y,d,col);
    }
}
