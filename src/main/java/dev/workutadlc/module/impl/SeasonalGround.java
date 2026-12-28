package dev.workutadlc.module.impl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.WorldRender3D;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.Vector3f;

import java.lang.ref.WeakReference;

import static dev.workutadlc.module.impl.AmbienceModule.fraction;
import static dev.workutadlc.module.impl.RainCoreModule.unit;
import static dev.workutadlc.render.ColorUtil.lerp;
import static dev.workutadlc.render.ColorUtil.scaleAlpha;

/** Purely visual layers in loaded chunks. A rolling grid keeps terrain reads out of the draw loop. */
final class SeasonalGround {
    private static final int R=22, WIDTH=R*2+1;
    private static final int NONE=Integer.MIN_VALUE;
    private static final class Cell {
        int x,z,top,floor,seed;
        boolean tree,spruce,water,solid,grass;
        int layers;
        BlockState leaves;

        boolean hasLeaf(int height) {
            int depth=top-height;
            return top!=NONE && depth>=0 && depth<6 && (layers&(1<<depth))!=0;
        }
        long expires;
    }
    private final Cell[] grid=new Cell[WIDTH*WIDTH];
    private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    private WeakReference<ClientLevel> last=new WeakReference<>(null);
    private long nextUpdate;
    private int ox,oz;
    private double seconds;

    SeasonalGround() {
        for(int i=0;i<grid.length;i++) grid[i]=new Cell();
    }
    void clear() {
        last.clear();
        nextUpdate=0;
        for(Cell cell:grid) cell.expires=0;
    }
    private Cell cell(int x,int z) {
        return grid[Math.floorMod(x,WIDTH)*WIDTH+Math.floorMod(z,WIDTH)];
    }

    private void update(WorldRender3D.Context ctx) {
        ClientLevel world=ctx.level();
        int cx=(int)Math.floor(ctx.camX()), cz=(int)Math.floor(ctx.camZ());
        if(last.get()!=world) {
            clear();
            last=new WeakReference<>(world);
        }
        if(cx==ox && cz==oz && ctx.nowMs()<nextUpdate) return;
        ox=cx; oz=cz;
        nextUpdate=ctx.nowMs()+110;
        for(int x=cx-R;x<=cx+R;x++) for(int z=cz-R;z<=cz+R;z++) {
            Cell c=cell(x,z);
            if(c.x==x && c.z==z && c.expires>ctx.nowMs()) continue;
            c.x=x; c.z=z; c.seed=x*73856093 ^ z*19349663;
            c.expires=ctx.nowMs()+420+(c.seed&511);
            c.top=c.floor=NONE;
            if(!world.hasChunkAt(x,z)) continue;
            c.top=world.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z);
            var state=world.getBlockState(pos.set(x,c.top-1,z));
            c.tree=state.is(BlockTags.LEAVES);
            c.spruce=state.is(Blocks.SPRUCE_LEAVES);
            c.layers=c.tree?1:0;
            c.leaves=c.tree?state:null;
            if(c.tree) for(int depth=1;depth<6;depth++) {
                if(!world.getBlockState(pos.set(x,c.top-1-depth,z)).is(BlockTags.LEAVES)) break;
                c.layers|=1<<depth;
            }
            c.floor=c.tree?world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z):c.top;
            if(c.tree) state=world.getBlockState(pos.set(x,c.floor-1,z));
            c.grass=state.is(Blocks.GRASS_BLOCK)||state.is(Blocks.PODZOL)||state.is(Blocks.DIRT);
            c.water=state.is(Blocks.WATER) && state.getFluidState().isSource();
            c.solid=state.isSolidRender() && state.isCollisionShapeFullBlock(world,pos);
        }
    }

    private enum Scene { WINTER, SNOW, JAPAN, AUTUMN, FIREFLIES, DUST, HALLOWEEN, STORM }
    void render(WorldRender3D.Context ctx, AmbienceModule a, String name,float density,boolean cover,float speed) {
        if(ctx.level()==null || ctx.level().dimension()!=net.minecraft.world.level.Level.OVERWORLD) return;
        Scene scene=switch(name) {
            case "Зима" -> Scene.WINTER;
            case "Снег" -> Scene.SNOW;
            case "Япония" -> Scene.JAPAN;
            case "Осень" -> Scene.AUTUMN;
            case "Светлячки" -> Scene.FIREFLIES;
            case "Пыль" -> Scene.DUST;
            case "Хэллоуин" -> Scene.HALLOWEEN;
            case "Гроза" -> Scene.STORM;
            default -> null;
        };
        if(scene==null) return;
        float flash=a.lightning(ctx.nowMs());
        if(scene==Scene.STORM && flash==0) return;
        ParticleStatus quality=ctx.mc().options.particles().get();
        float amount=density*(quality==ParticleStatus.MINIMAL?0:quality==ParticleStatus.DECREASED?.45f:1f);
        boolean ground=cover && scene!=Scene.DUST && scene!=Scene.STORM;
        if(!ground && amount<=0 && flash==0) return;
        if(scene!=Scene.STORM) update(ctx);
        seconds+=Math.clamp(ctx.dt(),0f,.1f)*speed;
        Vector3f right=new Vector3f(),up=new Vector3f();
        ctx.fillCameraBasis(right,up);
        Frame f=new Frame(a,scene,right,up,new Vector3f(up).cross(right),seconds);
        if(ground && (scene==Scene.JAPAN || scene==Scene.AUTUMN || scene==Scene.HALLOWEEN)) {
            var models=ctx.mc().getModelManager().getBlockStateModelSet();
            var atlas=models.getParticleMaterial(Blocks.OAK_LEAVES.defaultBlockState()).sprite().atlasLocation();
            // Tint only exposed faces with the active resource pack's transparent leaf sprites.
            ctx.collector().submitCustomGeometry(ctx.poseStack(),RenderTypes.entityTranslucent(atlas,false),(p,v)->{
                for(Cell c:grid) {
                    if(c.top==NONE || !c.tree || scene==Scene.AUTUMN && c.spruce && a.evergreen.get()) continue;
                    float x=(float)(c.x-ctx.camX()),z=(float)(c.z-ctx.camZ()),y=(float)(c.top-ctx.camY());
                    float r2=(x+.5f)*(x+.5f)+(z+.5f)*(z+.5f);
                    if(r2>425 || y< -20 || y>25 || f.forward.dot(x,y,z)< -7) continue;
                    TextureAtlasSprite sprite=models.getParticleMaterial(c.leaves).sprite();
                    if(atlas.equals(sprite.atlasLocation())) f.canopy(p,v,c,sprite,x,y,z,Math.min(1,(425-r2)/185));
                }
            });
        }
        ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(),(p,v)->{
            if(flash>0) f.bolt(p,v,ctx.nowMs(),flash);
            if(scene==Scene.STORM) return;
            for(Cell c:grid) {
                if(c.top==NONE) continue;
                float x=(float)(c.x-ctx.camX()), z=(float)(c.z-ctx.camZ());
                float r2=(x+.5f)*(x+.5f)+(z+.5f)*(z+.5f);
                if(r2>425) continue;
                float y=(float)(c.floor-ctx.camY()), top=(float)(c.top-ctx.camY());
                float facing=f.forward.x*(x+.5f)+f.forward.z*(z+.5f);
                if(facing+Math.max(f.forward.y*top,f.forward.y*y)>-1.6f && ground && y<5 && top>-24) {
                    int higher=0;
                    if(cell(c.x-1,c.z).top>c.top) higher|=1;
                    if(cell(c.x+1,c.z).top>c.top) higher|=2;
                    if(cell(c.x,c.z-1).top>c.top) higher|=4;
                    if(cell(c.x,c.z+1).top>c.top) higher|=8;
                    f.surface(p,v,c,x,y,z,top,Math.min(1,(425-r2)/185),higher);
                }
                if(amount>0 && r2<200 && r2>.45f && facing+Math.abs(f.forward.y)*9>-2) {
                    f.air(p,v,c,x,z,top,ctx.camY(),r2,amount);
                }
            }
        });
    }

    private final class Frame {
        private final AmbienceModule a;
        private final Scene scene;
        private final Vector3f right,up,forward;
        private final double t;

        Frame(AmbienceModule a,Scene scene,Vector3f right,Vector3f up,Vector3f forward,double t) {
            this.a=a; this.scene=scene; this.right=right; this.up=up; this.forward=forward; this.t=t;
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

        private void canopy(PoseStack.Pose p,VertexConsumer v,Cell c,TextureAtlasSprite uv,float x,float y,float z,float fade) {
            for(int j=0;c.hasLeaf(c.top-j);j++) {
                int h=c.top-j;
                float k=unit(c.seed+j*71);
                int color=switch(scene) {
                    case JAPAN -> scaleAlpha(lerp(a.flower.get(),0xffff538d,.25f+k*.32f),Math.min(1,fraction(a.blossom)*1.26f));
                    case AUTUMN -> scaleAlpha(leaf(k),1-fraction(a.bare)*unit(c.seed+4)*1.5f);
                    default -> scaleAlpha(0xff38243d,fraction(a.wither));
                };
                int tint=scaleAlpha(color,fade);
                if((tint>>>24)==0) continue;
                float cy=y-j;
                if(j==0 && cy<0) face(p,v,uv,x+.5f,cy+.002f,z+.5f,0,1,0,tint);
                if(!c.hasLeaf(h-1) && cy>1) face(p,v,uv,x+.5f,cy-1.002f,z+.5f,0,-1,0,tint);
                if(x>0 && !cell(c.x-1,c.z).hasLeaf(h)) face(p,v,uv,x-.002f,cy-.5f,z+.5f,-1,0,0,tint);
                if(x< -1 && !cell(c.x+1,c.z).hasLeaf(h)) face(p,v,uv,x+1.002f,cy-.5f,z+.5f,1,0,0,tint);
                if(z>0 && !cell(c.x,c.z-1).hasLeaf(h)) face(p,v,uv,x+.5f,cy-.5f,z-.002f,0,0,-1,tint);
                if(z< -1 && !cell(c.x,c.z+1).hasLeaf(h)) face(p,v,uv,x+.5f,cy-.5f,z+1.002f,0,0,1,tint);
            }
        }

        private void face(PoseStack.Pose p,VertexConsumer v,TextureAtlasSprite uv,float x,float y,float z,
                          int nx,int ny,int nz,int color) {
            for(int j=0;j<4;j++) {
                float u=j<2?-.5f:.5f,b=j==0||j==3?-.5f:.5f;
                float px=ny!=0?x+u:x+nz*u,py=ny!=0?y:y+b,pz=ny!=0?z-ny*b:z-nx*u;
                v.addVertex(p,px,py,pz).setColor(color)
                        .setUv(u<0?uv.getU0():uv.getU1(),b<0?uv.getV1():uv.getV0())
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000e0).setNormal(p,nx,ny,nz);
            }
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

        private void surface(PoseStack.Pose p, VertexConsumer v, Cell c,float x,float y,float z,float top,float fade,int higher) {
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
            if(y>=0 || y< -18 || (!c.solid && !c.water)) return;
            y+=c.water?-.096f:.009f;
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
                        +((higher!=0 || c.tree)?.52f*fraction(a.shade):0)+.17f*(seed-.5f)*fraction(a.texture)):.13f;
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
            if(autumn && higher!=0) count*=1+fraction(a.drift);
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

        private void air(PoseStack.Pose p,VertexConsumer v,Cell c,float x,float z,float top,double cy,float r2,float amount) {
            float fade=Math.min(1,(200-r2)/92)*Math.min(1,(r2-.45f)*.65f);
            boolean japan=scene==Scene.JAPAN, spooky=scene==Scene.HALLOWEEN;
            float rnd=unit(c.seed+29);
            if(scene==Scene.FIREFLIES || japan) {
                if(rnd < amount*fraction(a.flies)*(japan?.19f:.57f)) {
                    double phase=t*.85+unit(c.seed)*37;
                    float fx=x+.5f+.54f*(float)Math.sin(phase),fz=z+.5f+.52f*(float)Math.cos(phase*.89);
                    float fy=top+.8f+unit(c.seed+17)*2.1f+.4f*(float)Math.sin(phase*1.6);
                    if(fy>-5 && fy<8) {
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
                if(py<9 && py>-3) {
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
                float y=(float)(cycle-13*Math.floor((cycle-cy+5)/13)-cy);
                if(y<=top || y< -4.95f) continue;
                double phase=t*(.72+unit(k+19)*.55)+r*48;
                float wind=japan?fraction(a.gusts):spooky?.35f:fraction(a.wind);
                float px=x+.5f+(.14f+wind*.67f)*(float)Math.sin(phase)-y*wind*.13f;
                float pz=z+.5f+.37f*(float)Math.cos(phase*.85);
                float alpha=fade*Math.min(1,Math.min(8-y,Math.min(y+5,(y-top)*3)));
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
            if(glow>0) Draw3D.emitAdditiveGlowDisc(p,v,x,y,z,right.x,right.y,right.z,up.x,up.y,up.z,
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
