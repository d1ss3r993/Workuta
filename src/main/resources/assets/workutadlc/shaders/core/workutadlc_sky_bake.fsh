#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// Equirectangular procedural atmosphere bake shader (~30 Hz cached on GPU).
// Stars and Cyber Void AA grid stay at native screen resolution in workutadlc_sky.fsh.

vec3 mod289_3(vec3 x) {
    return x - floor(x * (1.0 / 289.0)) * 289.0;
}

vec4 mod289_4(vec4 x) {
    return x - floor(x * (1.0 / 289.0)) * 289.0;
}

vec4 permute4(vec4 x) {
    return mod289_4(((x * 34.0) + 10.0) * x);
}

vec4 taylorInvSqrt4(vec4 r) {
    return 1.79284291400159 - 0.85373472095314 * r;
}

float snoise3d(vec3 v) {
    const vec2 C = vec2(1.0 / 6.0, 1.0 / 3.0);
    const vec4 D = vec4(0.0, 0.5, 1.0, 2.0);

    vec3 i = floor(v + dot(v, C.yyy));
    vec3 x0 = v - i + dot(i, C.xxx);

    vec3 g = step(x0.yzx, x0.xyz);
    vec3 l = 1.0 - g;
    vec3 i1 = min(g.xyz, l.zxy);
    vec3 i2 = max(g.xyz, l.zxy);

    vec3 x1 = x0 - i1 + C.xxx;
    vec3 x2 = x0 - i2 + C.yyy;
    vec3 x3 = x0 - D.yyy;

    i = mod289_3(i);
    vec4 p = permute4(permute4(permute4(
                i.z + vec4(0.0, i1.z, i2.z, 1.0))
              + i.y + vec4(0.0, i1.y, i2.y, 1.0))
              + i.x + vec4(0.0, i1.x, i2.x, 1.0));

    float n_ = 0.142857142857;
    vec3 ns = n_ * D.wyz - D.xzx;

    vec4 j = p - 49.0 * floor(p * ns.z * ns.z);
    vec4 x_ = floor(j * ns.z);
    vec4 y_ = floor(j - 7.0 * x_);

    vec4 x = x_ * ns.x + ns.yyyy;
    vec4 y = y_ * ns.x + ns.yyyy;
    vec4 h = 1.0 - abs(x) - abs(y);

    vec4 b0 = vec4(x.xy, y.xy);
    vec4 b1 = vec4(x.zw, y.zw);

    vec4 s0 = floor(b0) * 2.0 + 1.0;
    vec4 s1 = floor(b1) * 2.0 + 1.0;
    vec4 sh = -step(h, vec4(0.0));

    vec4 a0 = b0.xzyw + s0.xzyw * sh.xxyy;
    vec4 a1 = b1.xzyw + s1.xzyw * sh.zzww;

    vec3 p0 = vec3(a0.xy, h.x);
    vec3 p1 = vec3(a0.zw, h.y);
    vec3 p2 = vec3(a1.xy, h.z);
    vec3 p3 = vec3(a1.zw, h.w);

    vec4 norm = taylorInvSqrt4(vec4(dot(p0, p0), dot(p1, p1), dot(p2, p2), dot(p3, p3)));
    p0 *= norm.x;
    p1 *= norm.y;
    p2 *= norm.z;
    p3 *= norm.w;

    vec4 m = max(0.5 - vec4(dot(x0, x0), dot(x1, x1), dot(x2, x2), dot(x3, x3)), 0.0);
    m = m * m;
    return 105.0 * dot(m * m, vec4(dot(p0, x0), dot(p1, x1), dot(p2, x2), dot(p3, x3)));
}

float snoise01(vec3 p) {
    return 0.5 + 0.5 * snoise3d(p);
}

const mat3 FBM_ROT = mat3(
     0.80,  0.60, 0.00,
    -0.48,  0.64, 0.60,
     0.36, -0.48, 0.80
);

float fbm3(vec3 p, int octaves) {
    float val = 0.0;
    float amp = 0.50;
    float norm = 0.0;
    for (int i = 0; i < 4; i++) {
        if (i >= octaves) break;
        val += amp * snoise01(p);
        norm += amp;
        p = FBM_ROT * p * 2.03 + vec3(13.7, 7.3, 19.1);
        amp *= 0.50;
    }
    return norm > 0.0 ? val / norm : 0.0;
}

float causticLayerFast(vec3 p) {
    float n1 = snoise01(p);
    vec2 w = vec2(
        snoise01(p + vec3(3.1, 1.7, 5.3)),
        snoise01(p + vec3(8.3, 4.1, 2.9))
    ) - 0.5;
    float n2 = fbm3(p * 1.45 + vec3(w.x, w.y, w.x - w.y) * 1.05, 2);
    float diff = abs(n1 - n2);
    float web = 1.0 - smoothstep(0.0, 0.24, diff);
    return web * web;
}

void main() {
    float lon = texCoord.x * 6.28318530718 - 3.14159265359;
    float lat = (texCoord.y - 0.5) * 3.14159265359;
    float cosLat = cos(lat);
    vec3 dir = vec3(cosLat * cos(lon), sin(lat), cosLat * sin(lon));

    float t = ModelOffset.x;
    float modeIdx = ModelOffset.y;
    float intensity = max(0.25, ModelOffset.z);

    vec3 primCol = ColorModulator.rgb;
    vec3 secCol = TextureMat[0].rgb;
    vec3 horCol = TextureMat[1].rgb;
    int octaves = clamp(int(TextureMat[1].a + 0.5), 2, 4);

    vec3 col = vec3(0.0);
    float yNorm = clamp(dir.y * 0.5 + 0.5, 0.0, 1.0);
    float horBand = exp(-abs(dir.y) * 4.8);

    float transmission = 1.0;
    if (modeIdx > 5.5) {
        // Scene IDs 6..20. Project onto a drifting cloud layer in direction space
        // so the weather stays continuous across the longitude seam.
        int scene=int(modeIdx+0.5);
        float y=max(dir.y,0.0);
        float cover=TextureMat[2].x;
        float softness=TextureMat[2].y;
        bool night=scene==13 || scene==14 || scene>=17;
        bool golden=scene==15;
        bool alpine=scene==16;
        float azimuth=TextureMat[2].z;
        float altitude=alpine?.63:(night?.32:(scene==11?.34:(golden?.085:.14)));
        vec3 sun=normalize(vec3(sin(azimuth),altitude,cos(azimuth)));
        float distanceToSun=length(dir-sun);
        float elevation=1.0-exp(-y*(scene==10?3.8:3.0));
        col=mix(primCol,secCol,elevation);
        // Long, pale cloud streets at the horizon, smaller wisps high overhead.
        float facing=max(0.,dot(dir,sun));
        float haze=exp(-y*7.)*smoothstep(.0,.055,y);
        if (!night && scene!=9 && scene!=12) {
            vec3 scatter=golden ? vec3(1.,.34,.12) : vec3(.96,.75,.55);
            col+=scatter*haze*(.08+.19*pow(facing,4.));
            if(golden) col=mix(col,vec3(.85,.35,.36),.37*exp(-abs(y-.24)*6.));
        }
        vec3 air=vec3(dir.x,0.38,dir.z)/max(0.13,y+0.1);
        air+=vec3(t*0.022,0.0,t*0.012);
        air.z*=.72;
        float mass=fbm3(air*0.79,octaves);
        float detail=fbm3(air*2.35+vec3(3.2,t*0.015,0.0),max(2,octaves-1));
        float thickness=mass*0.74+detail*0.26;
        float threshold=mix(.75,.35,cover);
        if(scene==12 || scene==8) threshold-=.155;
        if(night) threshold+=scene==20?-.12:.085;
        if(scene==18) threshold-=.055;
        float margin=.048+.12*softness;
        float cloud=smoothstep(threshold-margin,threshold+margin,thickness)*smoothstep(.0,.13,y);
        cloud*=smoothstep(.0,.17,cover);
        transmission=1.-cloud*.93;
        vec3 edge=mix(primCol,vec3(1.0,.95,.89),.46);
        vec3 shade=mix(secCol,primCol,.28);
        if(scene==8) {
            edge=mix(primCol,vec3(.95,.97,1.),.55);
            shade=mix(secCol,primCol,.28);
        }
        if(scene==9 || scene==12 || night) { edge=primCol*.7; shade=secCol*.66; }
        if (golden) { edge=vec3(1.,.74,.44); shade=vec3(.38,.25,.42); }
        if (alpine) { edge=vec3(1.,1.,.99); shade=vec3(.62,.76,.93); }
        float light=exp(-4.3*distanceToSun);
        if(scene==6 || scene==7 || scene==11 || scene==10 || golden || alpine) {
            vec3 tint=scene==10?vec3(1.,.72,.87):vec3(1.,.81,.49);
            if(scene==6 || scene==7 || scene==11) {
                tint=horCol;
                vec3 ray=dir-sun*dot(dir,sun);
                float streak=snoise01(ray/max(.001,length(ray))*mix(18.,5.,TextureMat[3].w)+t*.017);
                float beam=smoothstep(.35,.8,streak)*exp(-distanceToSun*2.35);
                col+=tint*beam*TextureMat[3].z*.48*(1.-.84*cloud);
            }
            float rayNoise=snoise01(normalize(dir-sun+vec3(0.,.0001,0.))*6.+t*.026);
            float halo=.33*light+.095*rayNoise*exp(-1.85*distanceToSun);
            col+=tint*halo*(1.-.53*clamp(col,0.,1.));
            col=mix(col,vec3(1.,.87,.57),.48*exp(-14.*distanceToSun));
            col=mix(col,vec3(1.,.97,.83),1.-smoothstep(.038,.047,distanceToSun));
            edge+=tint*.38*light;
            float rim=exp(-abs(thickness-threshold)*18.);
            edge+=tint*rim*(.12+.6*facing*facing*facing);
            float cirrus=fbm3(air*vec3(1.1,1.9,5.2)+vec3(-t*.012,2.,0.),2);
            col=mix(col,edge,.24*smoothstep(.47,.76,cirrus)*smoothstep(.08,.38,y)*cover);
        }
        if(scene==7 || scene==9) {
            float curtain=fbm3(dir*vec3(4.,.7,4.)+vec3(.05*t,.07*t,0.),octaves);
            col+=vec3(.49,.17,.036)*curtain*exp(-4.*y);
        }
        if (scene==14 || scene==10 || scene==13 || scene==18) {
            // Two moving folds. Use direction vectors to keep the seam behind the camera continuous.
            vec2 arc=dir.xz;
            float wave=.31+.095*sin(arc.x*6.+t*.12)+.056*sin(arc.y*12.-t*.21);
            float ribbon=0.;
            for (int layer=0;layer<2;layer++) {
                float offset=float(layer)*.135;
                float base=wave+offset+.026*sin(arc.x*17.+t*.35+offset*42.);
                float height=max(y-base,0.);
                float strands=snoise01(vec3(arc*vec2(57.,41.),t*.14+offset*70.));
                float glow=smoothstep(base-.042,base+.008,y)*exp(-height*7.);
                ribbon+=glow*(.36+.64*strands)*smoothstep(.08,.36,y)*(1.-.52*float(layer));
            }
            vec3 silk=mix(vec3(.055,.91,.72),vec3(.51,.21,.97),smoothstep(.02,.22,y-wave));
            if(scene==18) silk=mix(vec3(.18,.67,.91),vec3(.43,.5,1.),smoothstep(.0,.24,y-wave));
            col+=ribbon*TextureMat[3].y*(scene==10?vec3(.51,.23,.4):silk*(scene==14?1.63:scene==18?1.24:.53));
        }
        if(night) {
            float lane=abs(dot(dir,normalize(vec3(.34,.75,-.58))));
            float dust=fbm3(dir*6.2+vec3(3.,1.,0.),octaves);
            float filaments=snoise01(dir*29.);
            float galaxy=exp(-lane*6.)*smoothstep(.0,.29,y)*(.4+dust+filaments*.18);
            col+=galaxy*mix(vec3(.055,.11,.31),vec3(.57,.25,.47),smoothstep(.36,.7,dust))
                    *(scene==17?1.12:.23);
            float brightness=TextureMat[3].x;
            float moon=(1.-smoothstep(.044,.049,distanceToSun))*min(1.,brightness*3.);
            col+=vec3(.48,.66,1.)*brightness*1.65*(.21*exp(-8.*distanceToSun)+.13*exp(-45.*abs(distanceToSun-.04)));
            if (moon>0.) {
                // Local coordinates on the lunar sphere keep the terminator fixed as azimuth changes.
                vec3 east=vec3(cos(azimuth),0.,-sin(azimuth));
                vec2 disk=vec2(dot(dir,east),dot(dir,cross(sun,east)))/.048;
                vec3 normal=vec3(disk,sqrt(max(0.,1.-dot(disk,disk))));
                float phase=smoothstep(-.075,.09,dot(normal,normalize(vec3(-.72,.23,.63))));
                float albedo=.72+.25*snoise01(dir*69.)+.045*snoise01(dir*158.);
                col=mix(col,mix(vec3(.15,.19,.32),vec3(.86,.92,1.)*albedo*(.46+.9*brightness),phase),moon);
            }
            transmission*=1.-moon;
        }
        vec3 lit=mix(edge,shade,smoothstep(threshold-.025,threshold+.22,thickness));
        col=mix(col,lit,cloud*(scene==12?.96:scene==8?.72:night?.79:.68));
        if (scene==8) {
            // A diffuse winter ceiling. Soften contrast toward the snowy horizon.
            float veil=.32+.42*exp(-y*5.);
            col=mix(col,mix(primCol,secCol,elevation*.76),veil*cover);
        }
        if(scene==10) {
            vec3 lunar=normalize(vec3(-sun.x,.36,-sun.z));
            float d=distance(dir,lunar);
            col+=vec3(.8,.82,1.)*(.46*exp(-d*10.)+1.-smoothstep(.035,.04,d))*TextureMat[3].x;
        }
        col*=clamp(.65+intensity*.23,.6,1.32);
    } else if (modeIdx < 0.5) {
        // 0: Nebula — silky C2-smooth volumetric cosmic clouds with fast 1-octave warp
        vec3 deepZenith = mix(vec3(0.018, 0.022, 0.052), secCol * 0.18, 0.52);
        vec3 deepHor = mix(vec3(0.045, 0.055, 0.115), horCol * 0.30, 0.62);
        col = mix(deepHor, deepZenith, smoothstep(0.32, 0.90, yNorm));

        float bandAxis = abs(dir.y * 0.62 + dir.x * 0.52 - dir.z * 0.58);
        float milkyMask = exp(-bandAxis * bandAxis * 4.2);

        vec3 q = dir * 1.85 + vec3(t * 0.015, -t * 0.010, t * 0.012);
        float wx = snoise01(q) - 0.5;
        float wz = snoise01(q + vec3(5.2, 1.3, 2.8)) - 0.5;
        vec3 warpVec = vec3(wx, (wx - wz) * 0.65, wz);

        float baseDensity = fbm3(q + warpVec * 0.85, octaves);
        float wisp = fbm3(q * 2.15 + warpVec * 1.15 + vec3(2.4, -1.8, 3.1), max(2, octaves - 1));

        float softCloud = smoothstep(0.32, 0.78, baseDensity);
        float brightCore = smoothstep(0.50, 0.86, baseDensity * 0.6 + wisp * 0.4);
        float dustLane = smoothstep(0.28, 0.62, wisp);

        vec3 nebA = primCol * (0.42 * softCloud + 0.48 * brightCore * (0.55 + 0.45 * milkyMask));
        vec3 nebB = secCol * (0.36 * dustLane * softCloud + 0.34 * brightCore * brightCore);
        vec3 coreLift = mix(primCol, vec3(1.0), 0.38) * pow(brightCore, 2.2) * 0.30;

        col += (nebA + nebB + coreLift) * intensity * 0.72;
        col += horCol * horBand * 0.22 * intensity;
    } else if (modeIdx < 1.5) {
        // 1: Aurora — seamless 3D volumetric curtains & vertical shimmer rays
        vec3 polarNight = mix(vec3(0.018, 0.028, 0.062), secCol * 0.14, 0.42);
        col = mix(horCol * 0.26, polarNight, smoothstep(0.0, 0.55, max(0.0, dir.y)));

        vec2 horiz = normalize(dir.xz + vec2(1e-4, 0.0));
        vec3 warp = vec3(horiz.x * 1.9, dir.y * 1.8, horiz.y * 1.9) + vec3(t * 0.04, t * 0.018, -t * 0.035);
        float f = fbm3(warp, octaves);
        float waveA = sin((horiz.x * 2.6 + horiz.y * 2.1) + f * 4.4 + t * 0.30) * 0.5 + 0.5;
        float waveB = sin((horiz.y * 3.4 - horiz.x * 2.4) - f * 3.6 - t * 0.22) * 0.5 + 0.5;
        float curtain1 = pow(waveA, 2.8);
        float curtain2 = pow(waveB, 3.4);
        float bandH = smoothstep(0.03, 0.26, dir.y) * (1.0 - smoothstep(0.42, 0.94, dir.y));
        float rays = smoothstep(0.30, 0.80, fbm3(vec3(horiz * 4.5, dir.y * 0.65 + t * 0.08), max(2, octaves - 1)));

        vec3 aurora1 = mix(primCol, secCol, clamp(dir.y * 1.5, 0.0, 1.0)) * curtain1 * bandH * (0.65 + 0.55 * rays);
        vec3 aurora2 = mix(secCol, horCol, 0.4) * curtain2 * bandH * 0.72;
        col += (aurora1 + aurora2) * intensity * 0.90;
        col += horCol * horBand * 0.18 * intensity;
    } else if (modeIdx < 2.5) {
        // 2: Caustic — smooth 3D celestial light-web ripples
        vec3 baseSky = mix(horCol * 0.28, mix(vec3(0.02, 0.04, 0.09), secCol * 0.20, 0.5), smoothstep(0.0, 0.7, max(0.0, dir.y)));
        vec3 pA = dir * 2.8 + vec3(t * 0.07, t * 0.05, -t * 0.06);
        vec3 pB = dir * 2.1 + vec3(-t * 0.06, t * 0.04, t * 0.07);
        float c1 = causticLayerFast(pA);
        float c2 = causticLayerFast(pB);

        vec3 web = primCol * c1 * 0.88 + secCol * c2 * 0.78 + vec3(1.0) * pow(max(c1, c2), 2.2) * 0.28;
        float skyFade = 0.35 + 0.65 * smoothstep(-0.2, 0.65, dir.y);
        col = baseSky + web * skyFade * intensity * 0.74;
        col += horCol * horBand * 0.24 * intensity;
    } else if (modeIdx < 3.5) {
        // 3: Sunset — Rayleigh sky gradient + solar glow + soft simplex evening clouds
        vec3 zenithCol = mix(vec3(0.07, 0.06, 0.16), secCol * 0.42, 0.7);
        vec3 midCol = mix(primCol * 0.72, secCol * 0.55, 0.35);
        vec3 horizonGlow = mix(vec3(1.0, 0.52, 0.24), mix(primCol, horCol, 0.5), 0.55);

        float gradMid = smoothstep(-0.08, 0.35, dir.y);
        float gradTop = smoothstep(0.22, 0.85, dir.y);
        col = mix(horizonGlow * 0.9, midCol, gradMid);
        col = mix(col, zenithCol, gradTop);

        vec3 sunDir = normalize(vec3(cos(t * 0.015) * 0.4, 0.16, -0.9));
        float sunDot = max(0.0, dot(dir, sunDir));
        col += (horizonGlow * pow(sunDot, 12.0) * 0.75 + vec3(1.0, 0.92, 0.78) * pow(sunDot, 160.0) * 1.25) * intensity;

        vec3 cloudPos = vec3(dir.x / max(0.22, abs(dir.y) + 0.22), 0.0, dir.z / max(0.22, abs(dir.y) + 0.22));
        cloudPos += vec3(t * 0.035, t * 0.01, -t * 0.028);
        float cl = fbm3(cloudPos * 0.75, octaves);
        float cloudMask = smoothstep(0.45, 0.76, cl) * smoothstep(0.0, 0.25, dir.y) * (1.0 - smoothstep(0.62, 0.96, dir.y));
        vec3 cloudLit = mix(zenithCol * 0.7, horizonGlow * 1.20, pow(sunDot, 3.0) * 0.7 + 0.3);
        col = mix(col, cloudLit, cloudMask * 0.72);
    } else if (modeIdx > 4.5) {
        // Warm horizon, cool upper sky and backlit cloud banks. All noise uses
        // direction space, so rotating across the panorama seam is continuous.
        float y = max(dir.y, 0.0);
        float coverage = TextureMat[2].x;
        float softness = TextureMat[2].y;
        vec3 horizon = mix(primCol,vec3(1.0,0.84,0.65),0.63);
        vec3 dusk = mix(primCol,secCol,0.54);
        col = mix(horizon,primCol,smoothstep(0.0,0.16,y));
        col = mix(col,dusk,smoothstep(0.03,0.34,y));
        col = mix(col,secCol,smoothstep(0.18,0.68,y));
        vec3 sun = normalize(vec3(0.23,0.065,-1.0));
        float sunDot=max(0.0,dot(dir,sun));
        float light=pow(sunDot,10.0);
        col += vec3(1.0,0.72,0.45)*(0.17*light+pow(sunDot,560.0)*0.82);
        vec3 p=vec3(dir.x,0.13,dir.z)/max(0.14,y+0.07);
        p+=vec3(t*0.024,0.0,t*0.014);
        float mass=fbm3(p*0.78,octaves);
        float detail=fbm3(p*1.72+vec3(0.0,t*0.02,0.0),max(2,octaves-1));
        float cloud=mass*0.75+detail*0.25;
        float threshold=mix(0.75,0.34,coverage);
        float edge=0.018+softness*0.09;
        float mask=smoothstep(threshold-edge,threshold+edge,cloud)
                *smoothstep(0.012,0.095,y)*(1.0-smoothstep(0.31,0.66,y));
        vec3 cloudCol=mix(vec3(1.0,0.91,0.88),vec3(0.56,0.51,0.74),
                smoothstep(threshold-edge,threshold+0.16,cloud));
        cloudCol+=light*vec3(0.18,0.12,0.09);
        col=mix(col,cloudCol,mask*0.95);
        float veil=fbm3(dir*vec3(2.3,7.0,2.3)+vec3(0.0,0.0,t*.007),octaves);
        col+=vec3(0.26,0.23,0.49)*smoothstep(0.44,0.83,veil)*smoothstep(0.24,0.68,y);
        col*=clamp(0.7+intensity*0.2,0.65,1.3);
    } else {
        // 4: Cyber Void — base obsidian gradient + glowing horizon band (grid overlays natively in workutadlc_sky.fsh)
        vec3 voidCol = mix(vec3(0.012, 0.012, 0.025), secCol * 0.08, 0.5);
        col = mix(horCol * 0.32, voidCol, smoothstep(0.0, 0.42, abs(dir.y)));
        col += primCol * horBand * 0.55 * intensity;
    }

    // HDR pack 0.0..1.5 -> 0.0..1.0 for RGBA8_UNORM sky cache
    fragColor = vec4(clamp(col / 1.5, vec3(0.0), vec3(1.0)), transmission);
}
