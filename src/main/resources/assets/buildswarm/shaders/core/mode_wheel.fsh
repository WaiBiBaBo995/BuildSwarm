#version 150

uniform sampler2D Sampler0;
// Outer radius, inner radius, pointer angle, pointer opacity.
uniform vec4 Wheel;
// Framebuffer size and blur enabled.
uniform vec4 Backdrop;
uniform vec2 Sectors;
in vec2 wheelPoint;
out vec4 fragColor;

float stroke(vec2 p, vec2 a, vec2 b, float aa) {
    vec2 d = b - a;
    float along = clamp(dot(p - a, d) / dot(d, d), 0.0, 1.0);
    return 1.0 - smoothstep(0.4, 0.9 + aa, length(p - a - d * along));
}

vec3 frost(vec2 uv) {
    vec2 stepUV = 1.4 / vec2(textureSize(Sampler0, 0));
    vec3 color = texture(Sampler0, uv).rgb * 4.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            if (x != 0 || y != 0) {
                color += texture(Sampler0, uv + vec2(x, y) * stepUV).rgb * ((x == 0 || y == 0) ? 2.0 : 1.0);
            }
        }
    }
    return color / 16.0;
}

void main() {
    float r = length(wheelPoint);
    float aa = max(fwidth(r), 0.25);
    float highlight = wheelPoint.y < 0.0 ? Sectors.x : Sectors.y;
    float disc = 1.0 - smoothstep(Wheel.x - aa, Wheel.x + aa, r);
    if (disc <= 0.0) discard;
    float seam = smoothstep(0.6, 2.0 + aa, abs(wheelPoint.y));
    float sector = smoothstep(Wheel.y + 3.5, Wheel.y + 3.5 + aa, r) * seam * highlight;

    vec3 color = vec3(0.075, 0.08, 0.105);
    float alpha = 0.85;
    if (Backdrop.z > 0.5) {
        color = mix(frost(gl_FragCoord.xy / Backdrop.xy), color, 0.69);
        alpha = 1.0;
    }
    float radial = clamp((r-Wheel.y) / max(Wheel.x-Wheel.y,1.0),0.0,1.0);
    vec3 orange = mix(vec3(0.69,0.29,0.11), vec3(1.0,0.62,0.33), radial);
    color = mix(color, orange, sector * 0.53);
    float outer = 1.0 - smoothstep(0.35, 0.7 + aa, abs(r - (Wheel.x - 0.95)));
    float inner = 1.0 - smoothstep(0.34, 0.64 + aa, abs(r - Wheel.y));
    vec3 rimColor = mix(vec3(0.92, 0.94, 0.97), vec3(1.0, 0.74, 0.48), seam * highlight);
    color = mix(color, rimColor, outer * 0.81);
    color = mix(color, vec3(0.92, 0.94, 0.97), inner * 0.92);

    vec2 direction = vec2(sin(Wheel.z), -cos(Wheel.z));
    vec2 tangent = vec2(-direction.y, direction.x);
    vec2 arrow = vec2(dot(wheelPoint, tangent), dot(wheelPoint, direction) - Wheel.y);
    float chevron = max(stroke(arrow, vec2(-6.0, -8.0), vec2(0.0, -1.8), aa),
                        stroke(arrow, vec2(6.0, -8.0), vec2(0.0, -1.8), aa));
    color = mix(color, vec3(1.0), chevron * Wheel.w);
    fragColor = vec4(color * min(1.0,disc*3.0), alpha * disc);
}
