package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.*;
import dev.workutadlc.render.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.List;

/** Local precipitation. Sample loaded columns at 5 Hz, interpolate drops in world space. */
public final class RainCoreModule extends Module {
    private final ModeSetting style=addSetting(new ModeSetting("Осадки","Вид дождя",
            List.of("Ливень","Шторм","Дождь и сакура"),"Ливень"));
    private final NumberSetting density=addSetting(new NumberSetting("Плотность","Капли на квадрат",1,5,1,3,""));
    private final NumberSetting wind=addSetting(new NumberSetting("Ветер","Наклон дождя",-.7,.7,.05,.1,""));
    private final NumberSetting radius=addSetting(new NumberSetting("Радиус","Радиус осадков",4,13,1,9," м"));
    private final BooleanSetting puddles=addSetting(new BooleanSetting("Отражения","Блеск мокрой поверхности",true));
    private final NumberSetting gloss=addSetting(new NumberSetting("Блеск","Отражение неба и блоков",0,1,.05,.55,""),puddles::get);
    private final BooleanSetting rings=addSetting(new BooleanSetting("Круги","Всплески от капель",true));
    private record Surface(int x,int y,int z,int seed,int reflection,boolean solid) {}
    private Surface[] grid=new Surface[0];
    private long refresh;
    private int originX,originZ,range;
    private double lastHeight;
    private java.lang.ref.WeakReference<ClientLevel> previous;

    public RainCoreModule() {
        super("rain_core","RainCore","Local rain, storm and cherry petals",Category.RENDER,Bind.NONE,false);
    }

    public boolean active() {
        var manager=ModuleManager.getInstance();
        var ambience=manager.getAmbience();
        return isEnabled() || ambience!=null && ambience.stormScene();
    }

    @Override protected void onDisable() { previous=null; grid=new Surface[0]; }

    void invalidateSurface(ClientLevel level, BlockPos pos) {
        if (previous != null && previous.get() == level && Math.abs(pos.getX()-originX) <= range
                && Math.abs(pos.getZ()-originZ) <= range) refresh = 0;
    }

    int localRadius() { return radius.getInt(); }

    private void sample(WorldRender3D.Context ctx,int r,int tint) {
        ClientLevel world=ctx.level();
        int ox=(int)Math.floor(ctx.camX()), oz=(int)Math.floor(ctx.camZ());
        if(previous!=null && previous.get()==world && range==r && ctx.nowMs()<refresh && Math.abs(ox-originX)<3 && Math.abs(oz-originZ)<3 && Math.abs(ctx.camY()-lastHeight)<2) return;
        lastHeight=ctx.camY(); originX=ox; originZ=oz; range=r; refresh=ctx.nowMs()+200; previous=new java.lang.ref.WeakReference<>(world);
        Surface[] next=new Surface[(2*r+1)*(2*r+1)];
        int n=0;
        var pos=new BlockPos.MutableBlockPos();
        for(int dx=-r;dx<=r;dx++) for(int dz=-r;dz<=r;dz++) {
            if(dx*dx+dz*dz>r*r) continue;
            int x=ox+dx,z=oz+dz;
            if(!world.hasChunkAt(x,z)) continue;
            int y=world.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z);
            if(y>ctx.camY()+10) continue;
            var state=world.getBlockState(pos.set(x,y-1,z));
            boolean solid=state.isSolidRender() || !state.getFluidState().isEmpty();
            int color=tint;
            if(solid && puddles.get() && y<ctx.camY() && y>ctx.camY()-9) {
                // Approximate a mirrored view along the reflected ray with coarse block colours.
                double rise=Math.max(.4,ctx.camY()-y);
                for(int j=1;j<=6;j++) {
                    double step=j/3.0;
                    pos.set((int)Math.floor(x+.5+(x+.5-ctx.camX())*step),
                            y+(int)(rise*step),(int)Math.floor(z+.5+(z+.5-ctx.camZ())*step));
                    if(!world.hasChunkAt(pos)) break;
                    var hit=world.getBlockState(pos);
                    if(hit.isSolidRender()) {
                        color=ColorUtil.lerp(0xff000000|hit.getMapColor(world,pos).col,tint,.19f);
                        break;
                    }
                }
            }
            int seed=(x*73856093)^(z*19349663);
            next[n++]=new Surface(x,y,z,seed,color,solid);
        }
        grid=java.util.Arrays.copyOf(next,n);
    }

    static float unit(int seed) {
        int value=(seed^(seed>>>16))*0x7feb352d;
        value=(value^(value>>>15))*0x846ca68b;
        return ((value^(value>>>16)) & 0x7fffff)/8388608f;
    }

    // Evaluate shared corners continuously across tiles, including the outer falloff.
    static float wetness(float x,float z,float y,int worldX,int worldZ,float radius) {
        float d=(float)Math.sqrt(x*x+z*z);
        float edge=Math.clamp((radius-1-d)/3f,0f,1f);
        float noise=.55f+.26f*(float)Math.sin(.69*worldX+.47*worldZ)
                        +.19f*(float)Math.sin(.85*worldZ-.42*worldX);
        return edge*noise*(.15f+.71f*d/(d+Math.abs(y)+1));
    }

    @Override public void onWorldRender(WorldRender3D.Context ctx) {
        if(!active() || ctx.level()==null || ctx.level().dimension()!=net.minecraft.world.level.Level.OVERWORLD) {
            previous=null;
            return;
        }
        var mm=ModuleManager.getInstance();
        if(mm.getNoRender()!=null && mm.getNoRender().isEnabled() && mm.getNoRender().hideWeather()) return;
        boolean storm=!isEnabled() || style.is("Шторм");
        int r=radius.getInt();
        var ambience=mm.getAmbience();
        sample(ctx,r,storm?0xff7988ae:ambience.reflectionTint());
        Surface[] cells=grid;
        double time=ctx.nowMs()*.001;
        boolean standalone = isEnabled();
        float slope=standalone ? wind.getFloat()+(storm?.24f+.065f*(float)Math.sin(time*1.7):0)
                : ambience.stormWind() * (.95f+.22f*(float)Math.sin(time*1.7));
        int count=standalone ? density.getInt()+(storm?2:0) : Math.round(4 * ambience.rainScale());
        float wet=standalone ? (puddles.get()?gloss.getFloat():0) : ambience.wetGround();
        boolean ripple=count>0 && (!standalone || rings.get());
        double cx=ctx.camX(),cy=ctx.camY(),cz=ctx.camZ();
        ctx.collector().submitCustomGeometry(ctx.poseStack(),RenderTypes.debugQuads(),(pose,vc)->{
            for(Surface cell:cells) {
                float x=(float)(cell.x-cx), y=(float)(cell.y-cy)+.012f,z=(float)(cell.z-cz);
                float dist=(float)Math.sqrt((x+.5f)*(x+.5f)+(z+.5f)*(z+.5f));
                float a=Math.clamp((r-dist)*.5f,0f,1f);
                if(a<=0) continue;
                float px=unit(cell.seed), pz=unit(cell.seed+1);
                if(cell.solid && y<0 && y>-9) {
                    if(wet>0) {
                        int c=cell.reflection;
                        int tl=ColorUtil.scaleAlpha(c,wet*wetness(x,z,y,cell.x,cell.z,r));
                        int tr=ColorUtil.scaleAlpha(c,wet*wetness(x+1,z,y,cell.x+1,cell.z,r));
                        int bl=ColorUtil.scaleAlpha(c,wet*wetness(x,z+1,y,cell.x,cell.z+1,r));
                        int br=ColorUtil.scaleAlpha(c,wet*wetness(x+1,z+1,y,cell.x+1,cell.z+1,r));
                        Draw3D.emitQuad(pose,vc,x,y,z,tl,x,y,z+1,bl,x+1,y,z+1,br,x+1,y,z,tr);
                    }
                    float t=(float)((time*(storm?2.8:1.75)+px*7)%1);
                    if(ripple && t<.58f && (cell.seed&3)==0) {
                        float rad=.025f+.32f*t;
                        Draw3D.emitGroundRing(pose,vc,x+.2f+px*.6f,y+.005f,z+.2f+pz*.6f,rad,rad+.015f,
                                ColorUtil.scaleAlpha(0x9fe5f6ff,a*(1-t/.58f)),0x12ffffff,12);
                    }
                }
                float bottom=Math.max(-7,y);
                for(int i=0;i<count;i++) {
                    float dy=(float)((unit(cell.seed+3*i+2)*17+time*(storm?24:16))%17);
                    float py=10-dy;
                    if(py<bottom) continue;
                    float len=Math.min(10-py,.4f+.32f*px);
                    float dx=x+unit(cell.seed+3*i)+slope*(dy-10+bottom);
                    float dz=z+unit(cell.seed+3*i+1);
                    float width=.006f+dist*.00075f;
                    float wx=width*dz/Math.max(.7f,dist),wz=-width*dx/Math.max(.7f,dist);
                    int c=ColorUtil.scaleAlpha(0x90d5eaff,a*(.45f+pz*.5f));
                    float end=dx-slope*len;
                    Draw3D.emitDoubleSidedQuad(pose,vc,dx-wx,py,dz-wz,c,dx+wx,py,dz+wz,c,
                            end+wx,py+len,dz+wz,0x00d5eaff,end-wx,py+len,dz-wz,0x00d5eaff);
                }
            }
        });
    }

    @Override public void onTick(net.minecraft.client.Minecraft mc) {
        if(mc.level==null || mc.level.dimension()!=net.minecraft.world.level.Level.OVERWORLD || mc.player==null || !style.is("Дождь и сакура")) return;
        var rng=mc.player.getRandom();
        for(int i=0;i<3;i++) {
            double x=mc.player.getX()+rng.nextDouble()*14-7,z=mc.player.getZ()+rng.nextDouble()*14-7;
            double y=mc.player.getY()+rng.nextDouble()*6+2;
            if(mc.level.canSeeSky(BlockPos.containing(x,y,z)))
                mc.level.addParticle(ParticleTypes.CHERRY_LEAVES,x,y,z,wind.getFloat()*.1,-.03,.01);
        }
    }
}

