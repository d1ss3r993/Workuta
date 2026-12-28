#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

uniform sampler2D Sampler0;

layout(location = 0) in vec3 skyDir;

layout(location = 0) out vec4 fragColor;

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 hash33(vec3 p) {
    p = fract(p * vec3(443.8975, 397.2973, 491.1871));
    p += dot(p, p.yxz + 19.19);
    return fract(vec3((p.x + p.y) * p.z, (p.y + p.z) * p.x, (p.z + p.x) * p.y));
}

const mat3 STAR_ROT = mat3(
     0.80,  0.60, 0.00,
    -0.48,  0.64, 0.60,
     0.36, -0.48, 0.80
);

// Fast native-resolution twinkling stars (1 hash33 + quartic falloff, upper hemisphere only)
vec3 starLayerFast(vec3 dir, float scale, float density, float t) {
    vec3 sp = dir * scale;
    vec3 cell = floor(sp);
    vec3 h = hash33(cell);
    float threshold = clamp(1.0 - 0.022 * density, 0.86, 0.9985);
    if (h.x < threshold) {
        return vec3(0.0);
    }
    vec3 jitter = fract(h.yzx * 17.31 + vec3(0.13, 0.37, 0.61));
    vec3 center = cell + vec3(0.28) + 0.44 * jitter;
    vec3 diff = sp - center;
    float d2 = dot(diff, diff);
    if (d2 >= 0.0625) {
        return vec3(0.0);
    }
    float d = sqrt(d2);
    float k = max(0.0, 1.0 - d * 4.5);
    float k2 = k * k;
    float starLum = k2 * k2 * 1.15;
    float twinkle = 0.72 + 0.28 * sin(t * (2.0 + h.y * 4.0) + h.z * 48.0);
    vec3 tint = mix(vec3(0.84, 0.92, 1.0), vec3(1.0, 0.92, 0.82), h.y);
    return tint * starLum * twinkle;
}

vec3 renderStarsFast(vec3 dir, float t, float density, vec3 primCol, vec3 secCol) {
    if (density <= 0.01 || dir.y < -0.08) {
        return vec3(0.0);
    }
    float horizonMask = smoothstep(-0.08, 0.30, dir.y);
    vec3 s1 = starLayerFast(dir, 130.0, density, t);
    vec3 s2 = starLayerFast(STAR_ROT * dir, 195.0, density * 0.85, t * 1.18);
    vec3 tintMix = mix(vec3(1.0), mix(primCol, secCol, 0.5), 0.28);
    return tintMix * (s1 * 1.15 + s2 * 0.72) * horizonMask;
}

void main() {
    vec3 dir = normalize(skyDir);
    float t = ModelOffset.x;
    float modeIdx = ModelOffset.y;
    float intensity = max(0.25, ModelOffset.z);

    vec3 primCol = ColorModulator.rgb;
    float opacity = clamp(ColorModulator.a, 0.0, 1.0);
    vec3 secCol = TextureMat[0].rgb;
    float starDensity = TextureMat[0].a;

    // Sample HDR-packed cached atmosphere texture
    float u = atan(dir.z, dir.x) * 0.15915494309 + 0.5;
    float v = asin(clamp(dir.y, -1.0, 1.0)) * 0.31830988618 + 0.5;
    vec4 sky = texture(Sampler0, vec2(u, v));
    vec3 col = sky.rgb * 1.5;

    float yNorm = clamp(dir.y * 0.5 + 0.5, 0.0, 1.0);
    float effectiveStars = starDensity * sky.a;
    int scene = int(modeIdx+.5);
    bool night = scene==13 || scene==14 || scene>=17;

    if (modeIdx >= 1.5 && modeIdx < 2.5) {
        effectiveStars *= 0.45;
    } else if (modeIdx >= 2.5 && modeIdx < 3.5) {
        effectiveStars *= smoothstep(0.30, 0.85, dir.y) * 0.8;
    } else if (modeIdx>5.5 && !night) {
        effectiveStars*=scene==10?1.9:(scene==9?.56:0.);
    } else if (modeIdx > 4.5) {
        effectiveStars*=scene==17?3.5:2.6;
        if(dir.y>0.065 && effectiveStars>0.01) {
            vec3 grid=dir*31.0;
            vec3 seed=hash33(floor(grid));
            vec3 delta=fract(grid)-vec3(0.5);
            float d=length(delta);
            float sparkle=smoothstep(0.86,1.0,seed.x)*(1.0-smoothstep(0.13,0.47,d));
            float rays=exp(-35.0*abs(delta.y))+exp(-40.0*abs(dot(delta,vec3(-dir.z,0.0,dir.x))));
            col+=vec3(0.87,0.9,1.0)*sparkle*(exp(-10.0*d)+rays*0.49)
                *(0.78+0.22*sin(t*2.0+seed.y*63.0))*starDensity*sky.a;
            if (TextureMat[2].w > .5) {
            float phase=fract(t*0.087);
            vec3 head=normalize(vec3(0.9-phase*1.6,0.65-phase*0.58,-1.0));
            vec3 axis=normalize(cross(head,vec3(-1.6,-0.58,0.0)));
            float trail=dot(dir,cross(head,axis));
            float glow=exp(-abs(dot(dir,axis))*630.0)*exp(-abs(trail)*16.0);
            col+=vec3(1.0,0.88,0.76)*glow*smoothstep(-0.005,0.0,trail)
                *smoothstep(0.85,0.99,dot(dir,head))*sin(phase*3.14159265)*sky.a;
            }
        }
    } else if (modeIdx >= 3.5) {
        // Cyber Void native-resolution AA geodesic grid overlay
        float phi = atan(dir.z, dir.x);
        float theta = acos(clamp(dir.y, -1.0, 1.0));
        vec2 gridCoord = vec2(phi * 12.0 / 6.2831853, theta * 12.0 / 3.1415926);
        vec2 gridDist = abs(fract(gridCoord) - 0.5);
        vec2 fw = max(fwidth(gridCoord), vec2(0.02));
        vec2 aaLine = 1.0 - smoothstep(vec2(0.018), vec2(0.018) + fw * 1.6, gridDist);
        float grid = max(aaLine.x, aaLine.y);
        float pulse = 0.55 + 0.45 * sin(theta * 8.0 - t * 2.4 + sin(phi * 3.0 + t * 0.6) * 0.9);
        col += mix(primCol, secCol, yNorm) * grid * pulse * 0.38 * intensity;
        effectiveStars *= 0.9;
    }

    if(scene==12 || scene==20) col+=vec3(.39,.50,.77)*TextureMat[3].z*(1.-.7*sky.a);
    col += renderStarsFast(dir, t, effectiveStars, primCol, secCol);
    col += (hash12(gl_FragCoord.xy) - 0.5) / 255.0;
    col = clamp(col, vec3(0.0), vec3(1.5));
    fragColor = vec4(col, opacity);
}
