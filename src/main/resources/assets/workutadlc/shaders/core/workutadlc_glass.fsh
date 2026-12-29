#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 localPos;
layout(location = 2) in vec2 halfSize;
layout(location = 3) in vec4 cornerRadii;
layout(location = 4) in float sdfMode;

layout(location = 0) out vec4 fragColor;

// Exact Inigo Quilez per-corner rounded box SDF
// cornerRadii = vec4(topLeft, topRight, bottomRight, bottomLeft)
// Screen coords: +X right, +Y down
float sdRoundedBox(vec2 p, vec2 b, vec4 r) {
    // Branchless selection: right pair (TR, BR) vs left pair (TL, BL), then bottom vs top
    vec2 pair = mix(vec2(r.x, r.w), vec2(r.y, r.z), step(0.0, p.x));
    float radius = mix(pair.x, pair.y, step(0.0, p.y));
    radius = min(radius, min(b.x, b.y));
    vec2 q = abs(p) - b + vec2(radius);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - radius;
}

uniform sampler2D Sampler0;

vec3 soften(vec2 uv, vec2 stepSize) {
    vec3 result = texture(Sampler0, uv).rgb * 0.20;
    for (int i = 0; i < 8; ++i) {
        float angle = float(i) * 0.78539816;
        vec2 delta = vec2(cos(angle), sin(angle)) * stepSize;
        result += texture(Sampler0, uv + delta).rgb * 0.06;
        result += texture(Sampler0, uv + 2.2 * delta).rgb * 0.04;
    }
    return result;
}

void main() {
    vec2 size = vec2(textureSize(Sampler0, 0));
    vec2 uv = gl_FragCoord.xy / size;
    float d = sdRoundedBox(localPos, halfSize, cornerRadii);
    float aa = max(fwidth(d), 0.25);
    vec2 normal = vec2(dFdx(d), dFdy(d));
    normal /= max(length(normal), 0.001);
    float pixelScale = clamp(1.0 / max(fwidth(localPos.x), 0.08), 0.5, 6.0);
    // GUI coordinates point down. The orientation of the render target depends on the backend.
    float ySign = sign(dFdy(localPos.y));
    if (d > aa) discard;
    float mask = 1.0 - smoothstep(-0.5 * aa, 0.5 * aa, d);
    if (sdfMode > 4.5) {
        vec3 result;
        if (sdfMode < 5.5) {
            float ratio = (halfSize.x * size.y) / (halfSize.y * size.x);
            vec2 crop = min(vec2(ratio, 1.0 / ratio), vec2(1.0));
            vec2 view = 0.5 + 0.5 * localPos / halfSize * vec2(1.0, ySign) * crop;
            result = texture(Sampler0, view).rgb;
        } else {
            // An even disc of samples only inside the editor's silhouette.
            vec2 radius = (4.0 + (sdfMode - 6.0) * 2.25) * pixelScale / size;
            vec3 scene = vec3(0.0);
            vec2 dir = vec2(1.0, 0.0);
            const mat2 turn = mat2(-0.73737, 0.67549, -0.67549, -0.73737);
            for (int i = 0; i < 24; ++i) {
                scene += texture(Sampler0, uv + dir * radius * sqrt((float(i) + 0.5) / 24.0)).rgb;
                dir = turn * dir;
            }
            scene /= 24.0;
            float light = dot(scene, vec3(0.2126, 0.7152, 0.0722));
            float tint = vertexColor.r < 0.5 ? 0.55 + 0.24 * light : 0.79 - 0.20 * light;
            result = mix(scene, vertexColor.rgb, tint);
        }
        fragColor = vec4(result, mask * vertexColor.a) * ColorModulator;
        return;
    }
    // 0: blur panel, 1: blur card, 2..3: liquid panel, 4: liquid card.
    bool liquid = sdfMode > 1.5;
    bool card = sdfMode > 3.5 || (sdfMode > 0.5 && !liquid);
    vec3 color;
    if (liquid) {
        // Rounded lens cross-section. Bend rays toward the panel interior,
        // leaving the centre flat and scaling the falloff for small HUD pills.
        float span = min(halfSize.x, halfSize.y);
        float bevel = min(span * 0.70, 26.0);
        float slope = clamp(1.0 + d / max(bevel, 0.001), 0.0, 1.0);
        float incidence = asin(0.98 * slope * slope);
        float bend = incidence - asin(sin(incidence) / 1.5);
        float depth = bevel * (0.65 + 0.55 * cos(incidence));
        vec2 texel = pixelScale / size;
        vec2 shift = normal * depth * tan(bend) * texel;
        vec2 sampleUv = clamp(uv - shift, 0.5 / size, 1.0 - 0.5 / size);
        vec3 scene = soften(sampleUv, texel * (card ? mix(3.2, 1.6, slope) : mix(2.40, 0.65, slope)));
        float lum = dot(scene, vec3(0.2126, 0.7152, 0.0722));
        bool dark = vertexColor.r < 0.5;
        // Compress highlights behind bright text and shadows behind dark text.
        float shade = dark ? (0.40 + 0.35 * lum) : (0.72 - 0.29 * lum);
        color = mix(scene, vertexColor.rgb, shade);
        vec2 light = normalize(vec2(card ? 0.0 : (sdfMode - 2.5) * 1.6, 1.0));
        // A soft directional reflection across the shoulder, fading at the silhouette.
        float shoulder = slope * (1.0 - slope);
        float highlight = max(0.0, dot(normal, light));
        float rim = smoothstep(0.82, 0.99, slope);
        color += vec3(0.11 * shoulder * highlight + rim * (0.035 + 0.22 * pow(highlight, 6.0)));
    } else {
        vec3 scene = soften(uv, pixelScale * (card ? 4.8 : 2.6) / size);
        color = mix(scene, vertexColor.rgb, card ? 0.30 : 0.80);
    }
    fragColor = vec4(color, mask * vertexColor.a) * ColorModulator;
}
