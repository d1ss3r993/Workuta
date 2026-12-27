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
            case "Souls" -> souls();
            case "Crystals" -> crystals();
            case "Halo" -> halo();
            default -> throw new IllegalArgumentException(mode);
        }
    }

    private void halo() {
        int n=Math.max(32,steps);
        for(int orbit=-1;orbit<=1;orbit+=2) {
            float phase=t*orbit, r=radius*(1+.05f*sin(t*2+orbit));
            for(int i=0;i<n;i++) {
                float a=TAU*i/n, b=TAU*(i+1)/n;
                float y=.52f+orbit*.23f*sin(a+phase), v=.52f+orbit*.23f*sin(b+phase);
                float x=r*cos(a),z=r*sin(a),u=r*cos(b),w=r*sin(b);
                float f=.57f+.38f*cos(a-phase*2);
                int c=color(orbit>0?primary:secondary,f);
                float h=.006f+f*.009f;
                quad(x,y-h,z,c,u,v-h,w,c,u,v+h,w,c,x,y+h,z,c);
                if(glow) {
                    int edge=color(primary,0), inner=color(primary,f*.35f);
                    for(int sign=-1;sign<=1;sign+=2)
                        quad(x,y,z,inner,u,v,w,inner,u,v+sign*h*4,w,edge,x,y+sign*h*4,z,edge);
                }
            }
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

    // Moving light band tracing the Minecraft player skin silhouette (head, torso+arms, and legs).
    private void scan() {
        float y = .5f + .47f * sin(t * 2.35f);
        float sc = radius / .445f;
        int tint = ColorUtil.lerp(secondary, primary, y);
        int edge = color(tint, .84f), core = color(0xffffffff, .98f), clear = ColorUtil.withAlpha(tint, 0);
        float span = glow ? .085f : .036f;

        if (y >= .75f) {
            drawScanRect(0f, y, .145f * sc, .145f * sc, span, core, edge, clear);
        } else if (y >= .375f) {
            drawScanRect(0f, y, .285f * sc, .115f * sc, span, core, edge, clear);
        } else {
            float legX = .075f * sc;
            float legHx = .068f * sc;
            float legHz = .115f * sc;
            drawScanRect(-legX, y, legHx, legHz, span, core, edge, clear);
            drawScanRect(legX, y, legHx, legHz, span, core, edge, clear);
        }
    }

    private void drawScanRect(float cx, float y, float hx, float hz, float span, int core, int edge, int clear) {
        float[] xs = {cx + hx, cx - hx, cx - hx, cx + hx, cx + hx};
        float[] zs = {hz, hz, -hz, -hz, hz};
        for (int i = 0; i < 4; i++) {
            float x0 = xs[i], z0 = zs[i];
            float x1 = xs[i + 1], z1 = zs[i + 1];
            for (int side = -1; side <= 1; side += 2) {
                float y1 = y + .009f * side, y2 = y + span * side;
                quad(x0, y, z0, core, x1, y, z1, core, x1, y1, z1, edge, x0, y1, z0, edge);
                quad(x0, y1, z0, edge, x1, y1, z1, edge, x1, y2, z1, clear, x0, y2, z0, clear);
            }
        }
    }

    // YouGame-style Souls: 3 helical glowing soul streams with soft trails orbiting the target.
    private void souls() {
        int streams = 3;
        int trailLen = glow ? 18 : 13;
        float r = radius * .92f;
        for (int s = 0; s < streams; s++) {
            float phase = s * TAU / streams;
            for (int i = trailLen - 1; i >= 0; i--) {
                float frac = 1f - (float) i / trailLen;
                float a = t * 2.4f + phase - i * .16f;
                float y = .50f + .32f * sin(a * .85f + phase);
                float x = r * cos(a);
                float z = r * sin(a);
                int tint = ColorUtil.lerp(secondary, primary, frac);
                float sz = (.014f + .034f * frac) * (radius / .445f);
                if (glow && i % 2 == 0) {
                    disc(x, y, z, sz * 2.2f, sz * 2.2f, color(tint, .22f * frac), ColorUtil.withAlpha(tint, 0), 10);
                }
                int headCol = color(ColorUtil.lerp(tint, 0xffffffff, frac * .72f), .92f * frac);
                int edgeCol = color(tint, .12f * frac);
                disc(x, y, z, sz, sz, headCol, edgeCol, 10);
            }
        }
    }

    // YouGame-style Crystals: 6 faceted 3D octahedron crystals orbiting & spinning around the target.
    private void crystals() {
        int count = 6;
        float sc = radius / .445f;
        float orbitR = radius * .95f;
        for (int i = 0; i < count; i++) {
            float a = t * 1.45f + i * TAU / count;
            float cx = orbitR * cos(a);
            float cz = orbitR * sin(a);
            float cy = .22f + (i % 3) * .26f + .06f * sin(t * 2.3f + i * 1.4f);
            float spin = t * 2.8f + i * 1.05f;
            float w = .042f * sc;
            float h = .078f * sc;

            if (glow) {
                disc(cx, cy, cz, w * 2.6f, h * 1.5f, color(primary, .20f), ColorUtil.withAlpha(primary, 0), 10);
            }

            int base = ColorUtil.lerp(primary, secondary, (float) i / Math.max(1, count - 1));
            int topTip = color(ColorUtil.lerp(base, 0xffffffff, .65f), .96f);
            int botTip = color(ColorUtil.lerp(base, 0xff0d101c, .35f), .94f);
            for (int f = 0; f < 4; f++) {
                float a0 = spin + f * TAU / 4f;
                float a1 = spin + (f + 1) * TAU / 4f;
                float x0 = cx + w * cos(a0), z0 = cz + w * sin(a0);
                float x1 = cx + w * cos(a1), z1 = cz + w * sin(a1);
                float shade = .5f + .5f * sin((a0 + a1) * .5f);
                int sideCol = color(ColorUtil.lerp(base, 0xffffffff, .15f + .45f * shade), .90f);
                // Upper pyramid facet
                quad(cx, cy + h, cz, topTip, x0, cy, z0, sideCol, x1, cy, z1, sideCol, cx, cy + h, cz, topTip);
                // Lower pyramid facet
                quad(cx, cy - h, cz, botTip, x1, cy, z1, sideCol, x0, cy, z0, sideCol, cx, cy - h, cz, botTip);
            }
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
