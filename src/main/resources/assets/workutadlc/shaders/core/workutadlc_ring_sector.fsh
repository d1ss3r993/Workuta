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
layout(location = 2) in vec2 radiiBounds;
layout(location = 3) in vec2 angleRange;
layout(location = 4) in float cornerRadius;
layout(location = 5) in float ringMode;

layout(location = 0) out vec4 fragColor;

void main() {
    float innerR = radiiBounds.x;
    float outerR = radiiBounds.y;
    float midAngle = angleRange.x;
    float halfSweep = angleRange.y;

    float r = length(localPos);
    float ang = (r > 1e-4) ? degrees(atan(localPos.y, localPos.x)) : midAngle;
    float da = mod(ang - midAngle + 540.0, 360.0) - 180.0;
    float dAng = (abs(da) - halfSweep) * (max(r, 0.05) * 0.01745329252);
    float dRad = max(innerR - r, r - outerR);

    float halfStroke = max(ringMode, 0.0) * 0.5;
    float dRim = (innerR <= 0.001 && ringMode >= outerR)
            ? (r - outerR)
            : (abs(r - (outerR - halfStroke)) - halfStroke);
    float dStroke = max(dRim, dAng);

    float cr = min(max(cornerRadius, 0.0), (outerR - innerR) * 0.45);
    vec2 q = vec2(dRad, dAng) + vec2(cr);
    float dFill = min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - cr;

    float d = mix(dFill, dStroke, step(0.0005, ringMode));

    float aa = max(fwidth(d), 0.35);
    float alpha = 1.0 - smoothstep(-aa * 0.5, aa * 0.5, d);

    vec4 outColor = vec4(vertexColor.rgb, vertexColor.a * alpha) * ColorModulator;
    if (outColor.a <= 0.001) {
        discard;
    }
    fragColor = outColor;
}
