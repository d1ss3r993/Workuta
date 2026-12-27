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
layout(location = 5) flat in float edgeScale;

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

void main() {
    vec2 b = max(halfSize, vec2(0.001));
    float d = sdRoundedBox(localPos, b, cornerRadii);
    float aa = max(fwidth(d), 0.25) * edgeScale;
    float halfAa = aa * 0.5;

    // Branchless evaluation across fill, stroke, and shadow to eliminate SIMD wave divergence on AMD/Intel
    float fillAlpha = 1.0 - smoothstep(-halfAa, halfAa, d);

    float halfStroke = max(sdfMode, 0.0) * 0.5;
    float strokeDist = abs(d + halfStroke) - halfStroke;
    float strokeAlpha = 1.0 - smoothstep(-halfAa, halfAa, strokeDist);

    float blur = max(-sdfMode, 0.001);
    float t = clamp((d + blur * 0.25) / blur, 0.0, 1.0);
    float falloff = 1.0 - smoothstep(0.0, 1.0, t);
    float shadowAlpha = falloff * falloff;

    float isStroke = step(0.0005, sdfMode);
    float isShadow = step(0.0005, -sdfMode);
    float isFill = 1.0 - isStroke - isShadow;
    float alpha = fillAlpha * isFill + strokeAlpha * isStroke + shadowAlpha * isShadow;

    vec4 outColor = vec4(vertexColor.rgb, vertexColor.a * alpha) * ColorModulator;
    if (outColor.a <= 0.001) {
        discard;
    }
    fragColor = outColor;
}
