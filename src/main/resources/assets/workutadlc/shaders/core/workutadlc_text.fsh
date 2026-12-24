#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

// Integrate the white atlas glyph's coverage over one screen pixel.
// Derivatives include GUI scale, HUD scale and animated transforms.
float glyphCoverage(vec2 uv) {
    vec2 dx = dFdx(uv);
    vec2 dy = dFdy(uv);
    vec2 atlas = vec2(textureSize(Sampler0, 0));
    float footprint = max(length(dx * atlas), length(dy * atlas));
    if (footprint <= 1.0) return textureLod(Sampler0, uv, 0.0).a;

    int taps = footprint > 2.5 ? 3 : 2;
    float coverage = 0.0;
    for (int y = 0; y < taps; ++y) {
        for (int x = 0; x < taps; ++x) {
            vec2 offset = (vec2(x, y) + 0.5) / float(taps) - 0.5;
            coverage += textureLod(Sampler0, uv + dx * offset.x + dy * offset.y, 0.0).a;
        }
    }
    return coverage / float(taps * taps);
}

void main() {
    vec4 color = vertexColor * ColorModulator;
    color.a *= glyphCoverage(texCoord0);
    if (color.a <= 0.002) {
        discard;
    }
    fragColor = color;
}
