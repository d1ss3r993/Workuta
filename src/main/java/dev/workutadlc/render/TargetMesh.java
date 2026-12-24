package dev.workutadlc.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

/** Target-local units: one unit is the standing height, positive Z faces the viewer. */
public final class TargetMesh {
    private static final float TAU = (float)(Math.PI * 2);
    private final PulseDrawContext ui;
    private final PoseStack.Pose pose;
    private final VertexConsumer vc;
    private final float ox,oy,oz,height,rx,rz;
    private final int pass;
    private float radius, t, opacity;
    private int primary, secondary;
    private boolean glow;
    private int steps;

    public TargetMesh(PoseStack.Pose pose,VertexConsumer vc,float x,float y,float z,float h,float rx,float rz) {
        this.pose=pose; this.vc=vc; ox=x; oy=y; oz=z; height=h; this.rx=rx; this.rz=rz;
        ui=null; pass=0;
    }

    public TargetMesh(PulseDrawContext ui,float x,float y,float h,boolean front) {
        this.ui=ui; ox=x; oy=y; height=h; pass=front?1:-1;
        pose=null; vc=null; oz=rx=rz=0;
    }

    public void draw(String mode,float time,float r,int c1,int c2,float alpha,boolean bloom,int quality) {
        t=time; radius=r; primary=c1; secondary=c2; opacity=alpha; glow=bloom; steps=quality;
        switch(mode) {
            case "Birds" -> birds();
            case "Scan" -> scan();
            case "Cards" -> cards();
            case "Glass Trails" -> glass();
            case "Dust" -> dust();
            case "Argent" -> argent();
            default -> throw new IllegalArgumentException(mode);
        }
    }

    private static float sin(float a) { return (float)Math.sin(a); }
    private static float cos(float a) { return (float)Math.cos(a); }
    private int color(int rgb,float a) { return ColorUtil.scaleAlpha(rgb,opacity*a); }

    private void vertex(float x,float y,float z,int c) {
        vc.addVertex(pose,ox+height*(rx*x-rz*z),oy+height*y,oz+height*(rz*x+rx*z)).setColor(c);
    }

    private void quad(float x,float y,float z,int c,float u,float v,float w,int d,
                      float p,float q,float l,int e,float a,float b,float k,int f) {
        if(ui==null) {
            vertex(x,y,z,c); vertex(u,v,w,d); vertex(p,q,l,e); vertex(a,b,k,f);
        } else if (((z+w+l+k)>=0)==(pass>0)) {
            ui.fillQuad(ox+x*height,oy-y*height,c,ox+u*height,oy-v*height,d,
                    ox+p*height,oy-q*height,e,ox+a*height,oy-b*height,f);
        }
    }

    private void disc(float x,float y,float z,float w,float h,int center,int edge,int n) {
        if (ui!=null && (z>=0)!=(pass>0)) return;
        float px=x+w,py=y;
        for(int i=1;i<=n;i++) {
            float a=TAU*i/n, nx=x+w*cos(a),ny=y+h*sin(a);
            quad(x,y,z,center,px,py,z,edge,nx,ny,z,edge,x,y,z,center);
            px=nx;py=ny;
        }
    }

    // Moving light band with a narrow white centre and a soft falloff on both sides.
    private void scan() {
        float y=.5f+.47f*sin(t*2.35f);
        float shoulders = Math.clamp(Math.min(y-.35f,.78f-y)*25,0f,1f);
        float r=radius*(.325f+.25f*shoulders);
        int tint=ColorUtil.lerp(secondary,primary,y);
        int edge=color(tint,.8f), core=color(0xffffffff,.98f), clear=ColorUtil.withAlpha(tint,0);
        float span=glow?.095f:.038f;
        float px=r,pz=0;
        for(int i=1;i<=steps;i++) {
            float a=TAU*i/steps,x=r*cos(a),z=radius*.41f*sin(a);
            for(int side=-1;side<=1;side+=2) {
                float y1=y+.009f*side,y2=y+span*side;
                quad(px,y,pz,core,x,y,z,core,x,y1,z,edge,px,y1,pz,edge);
                quad(px,y1,pz,edge,x,y1,z,edge,x,y2,z,clear,px,y2,pz,clear);
            }
            px=x;pz=z;
        }
    }

    private void birds() {
        int white=color(0xfffafaff,.97f);
        int shade=color(ColorUtil.lerp(0xff9ca1bd,primary,.34f),.94f);
        for (int i=0;i<3;i++) {
            float a=t*1.7f+i*TAU/3, x=radius*cos(a), z=radius*sin(a);
            float y=.55f+.24f*sin(2*a+t*.6f), flap=sin(12*t+i*2);
            // Smooth foreshortening as the bird turns towards or away from the viewer.
            float dir=-sin(a), span=.088f+.042f*Math.abs(cos(a));
            if (glow) disc(x,y,z,.135f,.054f,color(primary,.17f),0x00ffffff,12);
            for (int side=-1;side<=1;side+=2) {
                float root=x+side*.009f;
                float elbow=x+side*span*.49f-dir*.009f;
                float tip=x+side*span-dir*.033f;
                float bend=y+.032f+.044f*flap, lift=y+.088f*flap-.013f;
                float depth=z+side*.036f*dir;
                quad(root,y+.011f,z,white,elbow,bend,depth,white,
                        elbow,bend-.031f,depth,shade,root,y-.012f,z,shade);
                quad(elbow,bend,depth,white,tip,lift,depth,white,
                        tip-side*.019f,lift-.019f,depth,shade,elbow,bend-.031f,depth,shade);
                quad(elbow,bend-.019f,depth,white,tip-side*.018f,lift-.016f,depth,white,
                        tip-side*.034f,lift-.032f,depth,shade,elbow,bend-.031f,depth,shade);
            }
            disc(x,y,z,.018f+.038f*Math.abs(dir),.016f,white,shade,12);
            disc(x+.048f*dir,y+.012f,z,.015f,.015f,white,white,10);
        }
    }

    // Tile the artwork into a single surface. No competing depths or coplanar overlays.
    private static final float[] CARD_X={-1,-.86f,-.58f,-.22f,.22f,.58f,.86f,1};
    private static final float[] CARD_Y={-1,-.90f,-.73f,-.44f,-.15f,.15f,.44f,.73f,.90f,1};
    private static final String[] BACK={
        "       "," ##### "," #...# "," #.*.# "," #***# "," #.*.# "," #...# "," ##### ","       "};
    private static final String[] ACE={
        "       "," *     ","       ","   *   ","  ***  ","   *   ","       ","     * ","       "};
    private static final String[] FIVE={
        "       "," *     ","  * *  ","       ","   *   ","       ","  * *  ","     * ","       "};

    private void cards() {
        int paper=color(0xfff7f2eb,.97f);
        int dark=color(ColorUtil.lerp(0xff14182a,primary,.21f),.98f);
        int light=color(ColorUtil.lerp(0xff414764,secondary,.36f),.98f);
        for (int i=0;i<18;i++) {
            float a=t*1.32f+i*TAU/6+i/6*.19f;
            float turn=cos(a-TAU*.25f+.67f*sin(t*2+i)+(i%4==0?t*2:0));
            float x=radius*.86f*cos(a),z=radius*.86f*sin(a);
            float y=.23f+i/6*.27f+.055f*sin(a*2+t);
            float tilt=.38f*sin(i+t*2),u=.046f*Math.abs(turn)*cos(tilt),v=.046f*Math.abs(turn)*sin(tilt);
            float p=-.066f*sin(tilt),q=.066f*cos(tilt);
            String[] pattern=turn<0?BACK:(i%3==0?ACE:FIVE);
            int ink=color(turn<0?0xffffda8a:i%2==0?0xffbe1934:0xff191b28,1);
            for (int row=0;row<pattern.length;row++) {
                String line=pattern[row];
                for (int col=0;col<line.length();) {
                    char mark=line.charAt(col);
                    int end=col+1;
                    while (end<line.length() && line.charAt(end)==mark) end++;
                    int c=switch(mark) {case '*' -> ink; case '#' -> dark; case '.' -> light; default -> paper;};
                    float left=CARD_X[col],right=CARD_X[end],low=CARD_Y[row],high=CARD_Y[row+1];
                    quad(x+left*u+low*p,y+left*v+low*q,z,c,x+right*u+low*p,y+right*v+low*q,z,c,
                            x+right*u+high*p,y+right*v+high*q,z,c,x+left*u+high*p,y+left*v+high*q,z,c);
                    col=end;
                }
            }
        }
        if(glow) disc(0,.01f,.03f,radius,.045f,color(primary,.32f),0x00ffffff,20);
    }

    private void glass() {
        for(int j=0;j<3;j++) {
            for(int i=12;i>=0;i--) {
                float a=t*2.5f+j*TAU/3-i*.09f,f=1-i/14f;
                float x=radius*cos(a),z=radius*sin(a),y=.52f+.18f*sin(a*2+j+t);
                float r=.008f+.054f*f;
                int tint=ColorUtil.lerp(primary,0xfffbfbff,.75f);
                disc(x,y,z,r,r*.79f,color(tint,.025f),color(tint,(i==0?.68f:.33f)*f),12);
                disc(x,y,z,r*.84f,r*.67f,color(0xff20212a,.15f*f),color(0xff20212a,.12f*f),10);
                disc(x-r*.28f,y+r*.49f,z,r*.38f,r*.11f,color(0xffffffff,.91f*f),0x00ffffff,7);
                if(glow && i==0) disc(x,y,z,r*1.5f,r*1.4f,color(tint,.2f),0x00ffffff,12);
            }
        }
    }

    private void dust() {
        int count=steps*3;
        for(int i=0;i<count;i++) {
            float f=(i*.618034f+t*.3f)%1f;
            float a=i*2.4f+t*1.4f,r=radius*(.68f+.35f*sin(i*7f));
            float x=r*cos(a),z=r*sin(a),y=.48f+.1f*sin(2*a+t)+.24f*(f-.5f)+.04f*sin(i*1.71f);
            float sz=.001f+.0035f*sin(f*3.14f);
            int tint=ColorUtil.lerp(0xffffdcc6,primary,.25f);
            if(glow && i%5==0) disc(x,y,z,.16f,.12f,color(tint,.12f),ColorUtil.withAlpha(tint,0),10);
            int c=color(tint,.82f*sin(f*3.14f));
            quad(x-sz,y,z,c,x,y+sz,z,c,x+sz,y,z,c,x,y-sz,z,c);
        }
    }

    // Two tilted orbits. Separate longitudinal bands simulate polished silver.
    private static final int[] METAL={0xfffaffff,0xff778699,0xff38465b,0xffaabed2,0xffffffff,0xfff1f8ff,0xff8292a4,0xffffffff};

    private void argent() {
        for(int j=-1;j<=1;j+=2) {
            float prevX=0,prevY=0,prevZ=0,prevU=0,prevV=0;
            for(int i=0;i<=steps;i++) {
                float a=TAU*i/steps;
                float x=radius*cos(a),z=radius*.84f*sin(a);
                float y=.51f+j*(.34f*cos(a)+.082f*sin(2*a+t*2.7f))+.065f*sin(a-t*1.6f);
                // Offset along the projected curve normal so the bends retain their thickness.
                float dx=-radius*sin(a);
                float dy=j*(-.34f*sin(a)+.164f*cos(2*a+t*2.7f))+.065f*cos(a-t*1.6f);
                float width=(.044f+.008f*sin(3*a+t*3+j))/(float)Math.sqrt(dx*dx+dy*dy+.00004f);
                float u=-dy*width,v=dx*width;
                float light=.08f+.16f*Math.max(0,sin(3*a-t*3+j));
                if(i>0) {
                    int last=color(METAL[0],.95f);
                    for(int k=1;k<METAL.length;k++) {
                        float lo=2f*(k-1)/(METAL.length-1)-1,hi=2f*k/(METAL.length-1)-1;
                        int steel=ColorUtil.lerp(METAL[k],j>0?primary:secondary,.075f);
                        int next=color(ColorUtil.lerp(steel,0xffffffff,light),.99f);
                        quad(prevX+lo*prevU,prevY+lo*prevV,prevZ,last,x+lo*u,y+lo*v,z,last,
                                x+hi*u,y+hi*v,z,next,prevX+hi*prevU,prevY+hi*prevV,prevZ,next);
                        last=next;
                    }
                    if(glow && i%5==0) disc(x,y,z,.075f,.075f,color(0xffecf6ff,.15f),0x00ffffff,8);
                }
                prevX=x;prevY=y;prevZ=z;prevU=u;prevV=v;
            }
        }
    }
}
