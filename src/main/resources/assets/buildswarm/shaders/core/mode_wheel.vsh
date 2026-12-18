#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;
layout(location = 0) out vec2 wheelPoint;
layout(location = 1) flat out vec4 Wheel;
layout(location = 2) flat out vec2 Sectors;
void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    wheelPoint = vec2(UV0.x, sign(UV0.y) * abs(UV0.x));
    float radius = abs(UV0.x) - 5.0;
    Wheel = vec4(radius, abs(UV0.y), Color.b * 6.2831853, Color.a);
    Sectors = Color.rg;
}
