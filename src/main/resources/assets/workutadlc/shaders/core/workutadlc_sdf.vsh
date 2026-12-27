#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(std140) uniform Projection {
    mat4 ProjMat;
};

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in vec2 UV3;
layout(location = 6) in float LineWidth;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec2 localPos;
layout(location = 2) out vec2 halfSize;
layout(location = 3) out vec4 cornerRadii;
layout(location = 4) out float sdfMode;

layout(location = 5) flat out float edgeScale;
void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color;
    localPos = UV0;
    halfSize = UV3;
    ivec4 encoded = ivec4(UV1, UV2);
    int level = (UV1.x < 0 ? 1 : 0) + (UV1.y < 0 ? 2 : 0) + (UV2.x < 0 ? 4 : 0);
    edgeScale = 0.625 + float(level) * 0.125;
    cornerRadii = vec4(max(encoded, ~encoded)) * 0.1;
    sdfMode = LineWidth;
}
