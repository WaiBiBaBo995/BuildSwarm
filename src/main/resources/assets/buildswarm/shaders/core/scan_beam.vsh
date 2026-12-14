#version 330

in vec3 Position;
in vec2 UV0;
in vec4 Color;
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
out vec2 uv;
flat out vec4 beam;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    uv = UV0;
    beam = Color;
}
