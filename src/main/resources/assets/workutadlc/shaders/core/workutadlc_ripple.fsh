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
layout(location = 3) in vec2 rippleCenter;
layout(location = 4) in vec2 lrRadii;
layout(location = 5) in float rippleRadius;

layout(location = 0) out vec4 fragColor;

float sdRoundedBoxLR(vec2 p, vec2 b, vec2 lr) {
    float radius = mix(lr.x, lr.y, step(0.0, p.x));
    radius = min(radius, min(b.x, b.y));
    vec2 q = abs(p) - b + vec2(radius);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - radius;
}

void main() {
    vec2 b = max(halfSize, vec2(0.001));
    float dBox = sdRoundedBoxLR(localPos, b, lrRadii);
    float aa = max(fwidth(dBox), 0.45);
    float boxMask = 1.0 - smoothstep(-aa * 0.5, aa * 0.5, dBox);

    float dist = length(localPos - rippleCenter);
    float edgeSoft = max(aa * 1.5, min(14.0, rippleRadius * 0.24));
    float circleMask = 1.0 - smoothstep(rippleRadius - edgeSoft, rippleRadius + aa, dist);

    float alpha = boxMask * circleMask;
    vec4 outColor = vec4(vertexColor.rgb, vertexColor.a * alpha) * ColorModulator;
    if (outColor.a <= 0.001) {
        discard;
    }
    fragColor = outColor;
}
