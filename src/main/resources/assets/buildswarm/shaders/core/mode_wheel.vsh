#version 330
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
in vec3 Position;
in vec2 UV0;
in vec4 Color;
out vec2 wheelPoint;
flat out vec4 Wheel;
flat out vec2 Sectors;
void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    wheelPoint = vec2(UV0.x, sign(UV0.y) * abs(UV0.x));
    float radius = abs(UV0.x) - 5.0;
    Wheel = vec4(radius, abs(UV0.y), Color.b * 6.2831853, Color.a);
    Sectors = Color.rg;
}
