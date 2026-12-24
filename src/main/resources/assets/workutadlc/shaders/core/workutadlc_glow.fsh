#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 quadUv;
layout(location = 2) in vec2 glowParams;

layout(location = 0) out vec4 fragColor;

float sdSeg(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1e-6), 0.0, 1.0);
    return length(pa - ba * h);
}

// Per-pixel anti-aliased analytical Heart SDF (UV normalized, +Y down)
float sdHeart(vec2 p) {
    p.x = abs(p.x);
    if (p.y + p.x > 1.0) {
        return sqrt(dot(p - vec2(0.25, 0.75), p - vec2(0.25, 0.75))) - 0.35355339;
    }
    vec2 q1 = p - vec2(0.0, 1.0);
    float t = 0.5 * max(p.x + p.y, 0.0);
    vec2 q2 = p - vec2(t, t);
    return sqrt(min(dot(q1, q1), dot(q2, q2))) * sign(p.x - p.y);
}

void main() {
    float r = length(quadUv);
    if (r >= 1.0) {
        discard;
    }

    float shapeMode = glowParams.x;
    float softness = max(glowParams.y, 0.25);
    float edgeFade = 1.0 - smoothstep(0.76, 1.0, r);
    float aa = max(fwidth(quadUv.x), max(fwidth(quadUv.y), 0.015));
    float mask = 0.0;
    float hotCore = 0.0;

    if (shapeMode < 0.5) {
        // 0: Smooth Gaussian radial bloom orb + radiant inner pearl
        mask = exp(-softness * r * r) * edgeFade;
        hotCore = exp(-softness * 4.5 * r * r) * 0.45;
    } else if (shapeMode < 1.5) {
        // 1: 4-point anisotropic star flare + radiant circular core
        float core = exp(-softness * 1.65 * r * r);
        float ax = abs(quadUv.x);
        float ay = abs(quadUv.y);
        float rayH = exp(-softness * 4.8 * ay) * exp(-softness * 0.65 * ax);
        float rayV = exp(-softness * 4.8 * ax) * exp(-softness * 0.65 * ay);
        mask = max(core, max(rayH, rayV) * 0.94) * edgeFade;
        hotCore = exp(-12.0 * r * r) * 0.55;
    } else if (shapeMode < 2.5) {
        // 2: Per-pixel AA luminous hollow bloom ring
        float dRing = abs(r - 0.62);
        float crisp = 1.0 - smoothstep(0.06, 0.06 + aa * 1.4, dRing);
        float aura = 0.45 * exp(-(dRing * dRing) * softness * 18.0);
        mask = max(crisp, aura) * (1.0 - smoothstep(0.84, 1.0, r));
        hotCore = crisp * 0.40;
    } else if (shapeMode < 3.5) {
        // 3: Per-pixel AA faceted diamond / crystal flare
        float dDiam = (abs(quadUv.x) + abs(quadUv.y)) * 0.70710678;
        float crisp = 1.0 - smoothstep(0.32, 0.32 + aa * 1.4, dDiam);
        float aura = exp(-softness * 1.35 * dDiam * dDiam) * 0.68;
        mask = max(crisp, aura) * edgeFade;
        hotCore = (1.0 - smoothstep(0.16, 0.16 + aa * 1.4, dDiam)) * 0.45;
    } else if (shapeMode < 4.5) {
        // 4: Crisp 6-fold crystalline snowflake SDF + soft aura
        float minD = 10.0;
        for (int i = 0; i < 6; i++) {
            float ang = float(i) * 1.04719755;
            float ca = cos(ang);
            float sa = sin(ang);
            vec2 lp = vec2(quadUv.x * ca + quadUv.y * sa, -quadUv.x * sa + quadUv.y * ca);
            minD = min(minD, sdSeg(lp, vec2(0.0, 0.0), vec2(0.76, 0.0)));
            vec2 b = vec2(lp.x, abs(lp.y));
            minD = min(minD, sdSeg(b, vec2(0.32, 0.0), vec2(0.50, 0.18)));
            minD = min(minD, sdSeg(b, vec2(0.54, 0.0), vec2(0.68, 0.13)));
        }
        float crisp = 1.0 - smoothstep(0.032, 0.032 + aa * 1.3, minD);
        float aura = 0.45 * exp(-(minD * minD) * 42.0);
        mask = max(crisp, aura) * edgeFade;
        hotCore = (crisp * 0.45 + exp(-18.0 * r * r) * 0.35);
    } else if (shapeMode < 5.5) {
        // 5: Analytical anti-aliased Heart SDF (+Y down -> invert Y for standard upright heart)
        vec2 hp = vec2(quadUv.x * 1.35, -quadUv.y * 1.35 + 0.56);
        float dH = sdHeart(hp);
        float crisp = 1.0 - smoothstep(0.0, aa * 1.6, dH);
        float aura = 0.48 * exp(-max(dH, 0.0) * 6.5);
        mask = max(crisp, aura) * edgeFade;
        hotCore = (1.0 - smoothstep(-0.18, -0.18 + aa * 2.0, dH)) * 0.42;
    } else if (shapeMode < 6.5) {
        // 6: Smooth 5-petal Sakura blossom polar SDF
        float phi = atan(quadUv.y, quadUv.x);
        float petalR = 0.42 + 0.22 * cos(5.0 * phi);
        float dPetal = r - petalR;
        float crisp = 1.0 - smoothstep(0.0, aa * 1.5, dPetal);
        float aura = 0.45 * exp(-max(dPetal, 0.0) * 6.0);
        mask = max(crisp, aura) * edgeFade;
        hotCore = exp(-28.0 * r * r) * 0.65;
    } else {
        // 7: Swirl luminous tapered crescent arc
        float phi = atan(quadUv.y, quadUv.x);
        float arcMask = smoothstep(-2.4, -0.4, phi) * (1.0 - smoothstep(0.8, 2.4, phi));
        float dArc = abs(r - 0.56);
        float crisp = (1.0 - smoothstep(0.055, 0.055 + aa * 1.4, dArc)) * arcMask;
        float aura = 0.42 * exp(-(dArc * dArc) * 26.0) * arcMask;
        mask = max(crisp, aura) * (1.0 - smoothstep(0.82, 1.0, r));
        hotCore = crisp * 0.42;
    }

    vec3 tintedRgb = mix(vertexColor.rgb, vec3(1.0), clamp(hotCore, 0.0, 0.65));
    vec4 outColor = vec4(tintedRgb, vertexColor.a * clamp(mask, 0.0, 1.0)) * ColorModulator;
    if (outColor.a <= 0.002) {
        discard;
    }
    fragColor = outColor;
}
