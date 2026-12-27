package dev.workutadlc.module.impl;

import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.WorldRender3D;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import java.lang.ref.WeakReference;
import java.util.ArrayList;

/** Only client geometry. Cache exposed columns, never change terrain or load chunks. */
final class SeasonalGround {
    private static final int RANGE=26;
    private record Column(int x,int y,int z,int seed,boolean ground) {}
    private Column[] columns=new Column[0];
    private WeakReference<ClientLevel> last=new WeakReference<>(null);
    private int x0,z0;
    private long refresh;
    void clear() {
        last.clear();
        columns=new Column[0];
    }

    private void update(WorldRender3D.Context ctx) {
        ClientLevel world=ctx.level();
        int ox=(int)Math.floor(ctx.camX()), oz=(int)Math.floor(ctx.camZ());
        if (last.get()==world && ctx.nowMs()<refresh && Math.abs(ox-x0)<3 && Math.abs(oz-z0)<3) return;
        x0=ox; z0=oz;
        last=new WeakReference<>(world);
        refresh=ctx.nowMs()+550;
        var samples=new ArrayList<Column>();
        var pos=new BlockPos.MutableBlockPos();
        for(int dx=-RANGE;dx<=RANGE;dx++) for(int dz=-RANGE;dz<=RANGE;dz++) {
            if(dx*dx+dz*dz>RANGE*RANGE) continue;
            int x=ox+dx,z=oz+dz;
            if(!world.hasChunkAt(x,z)) continue;
            int y=world.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z);
            var state=world.getBlockState(pos.set(x,y-1,z));
            boolean tint=state.is(Blocks.GRASS_BLOCK)||state.is(Blocks.PODZOL)||state.is(Blocks.DIRT)
                    ||state.is(net.minecraft.tags.BlockTags.LEAVES);
            samples.add(new Column(x,y,z,x*73856093^z*19349663,tint));
        }
        columns=samples.toArray(Column[]::new);
    }

    void render(WorldRender3D.Context ctx,String scene,float amount,boolean ground) {
        boolean snow=scene.equals("Снег"), gold=scene.equals("Осень");
        if ((!snow && !gold && !scene.equals("Япония")) || ctx.level()==null
                || ctx.level().dimension()!=net.minecraft.world.level.Level.OVERWORLD) return;
        if(!ground && (!snow || amount<=0)) return;
        update(ctx);
        var cells=columns;
        double time=ctx.nowMs()*.001;
        if(ground) ctx.collector().submitCustomGeometry(ctx.poseStack(),RenderTypes.debugQuads(),(p,v)-> {
            for(var c:cells) {
                if(!c.ground) continue;
                float x=(float)(c.x-ctx.camX()),y=(float)(c.y-ctx.camY())+.006f,z=(float)(c.z-ctx.camZ());
                if(y>0 || y< -20) continue;
                float fade=Math.clamp((544-x*x-z*z)/363f,0f,1f);
                if(fade<=0) continue;
                float seed=RainCoreModule.unit(c.seed);
                fade*=.94f+.06f*(float)Math.sin(c.x*.51+c.z*.43);
                if (snow || gold) {
                    int color=ColorUtil.scaleAlpha(snow?0xffddecff:0xffe98a21,fade*(snow?.84f:.44f)*(.93f+.07f*seed));
                    Draw3D.emitQuad(p,v,x,y,z,color,x,y,z+1,color,x+1,y,z+1,color,x+1,y,z,color);
                }
                if(snow || seed<.31f) continue;
                float px=x+.12f+.76f*seed,pz=z+.12f+.76f*RainCoreModule.unit(c.seed+1);
                int leaf=ColorUtil.scaleAlpha(gold?0xffc25717:0xffffaddb,fade*.9f);
                y+=.005f;
                Draw3D.emitQuad(p,v,px-.062f,y,pz,leaf,px,y,pz+.045f,leaf,px+.06f,y,pz+.023f,leaf,px,y,pz-.024f,leaf);
            }
        });
        if(!snow || amount<=0) return;
        var right=new org.joml.Vector3f();
        var up=new org.joml.Vector3f();
        ctx.fillCameraBasis(right,up);
        ctx.collector().submitCustomGeometry(ctx.poseStack(),RenderTypes.debugQuads(),(p,v)->{
            for(var c:cells) {
                float x=(float)(c.x-ctx.camX()),z=(float)(c.z-ctx.camZ());
                float r2=x*x+z*z;
                if(r2>210 || r2<1) continue;
                float a=Math.min(1,(210-r2)/82)*Math.min(1,(r2-1)*.52f);
                for(int i=0;i<5;i++) {
                    int seed=c.seed+11*i;
                    float k=RainCoreModule.unit(seed+2);
                    if (i+k>2.5f*amount) continue;
                    float px=x+.5f+.42f*(float)Math.sin(time*.96+seed);
                    float pz=z+RainCoreModule.unit(seed+5);
                    double height=RainCoreModule.unit(seed)*13-time*(.68+k*1.12);
                    float y=(float)(height-13*Math.floor((height-ctx.camY()+5)/13)-ctx.camY());
                    float fade=(float)Math.min(1,(y+ctx.camY()-c.y)*3);
                    if(fade<=0) continue;
                    int col=ColorUtil.scaleAlpha(0xffeaf6ff,a*fade*(.40f+.46f*k));
                    float size=.009f+.019f*k;
                    float rx=right.x*size,ry=right.y*size,rz=right.z*size;
                    float ux=up.x*size,uy=up.y*size,uz=up.z*size;
                    Draw3D.emitDoubleSidedQuad(p,v,px-rx,y-ry,pz-rz,col,px+ux,y+uy,pz+uz,col,
                            px+rx,y+ry,pz+rz,col,px-ux,y-uy,pz-uz,col);
                    if (r2<20 && k>.47f) {
                        for(int j=0;j<3;j++){
                            double angle=time*.67+i+j*Math.PI/3;
                            float cos=(float)Math.cos(angle),sin=(float)Math.sin(angle);
                            float ax=(rx*cos+ux*sin)*1.62f,ay=(ry*cos+uy*sin)*1.62f,az=(rz*cos+uz*sin)*1.62f;
                            float bx=(ux*cos-rx*sin)*.19f,by=(uy*cos-ry*sin)*.19f,bz=(uz*cos-rz*sin)*.19f;
                            Draw3D.emitDoubleSidedQuad(p,v,px-ax-bx,y-ay-by,pz-az-bz,col,px-ax+bx,y-ay+by,pz-az+bz,col,
                                    px+ax+bx,y+ay+by,pz+az+bz,col,px+ax-bx,y+ay-by,pz+az-bz,col);
                        }
                    }
                }
            }
        });
    }
}
