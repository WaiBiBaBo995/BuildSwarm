#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 uv;
layout(location = 1) flat in vec4 beam;
layout(location = 0) out vec4 fragColor;

const vec3 amber = vec3(1.0, 0.48, 0.075);
const vec3 gold = vec3(1.0, 0.75, 0.24);
const vec3 white = vec3(1.0, 0.98, 0.84);
const float tau = 6.2831853;

// Keep the line core legible at a grazing angle and fade out subpixel detail.
float line(float d, float width) {
    float px = clamp(fwidth(d), 0.0001, 0.35);
    return 1.0 - smoothstep(width, width + px, abs(d));
}

void main() {
    float phase = beam.r;
    float weight = beam.g;
    vec3 color;
    float alpha;
    if (beam.b < 0.25) {
        // The fan narrows to a point. Recover lateral position from barycentric UVs.
        float v = uv.y;
        float u = uv.x / max(v, 0.001);
        float edge = 1.0 - abs(u);
        float rails = line(edge, 0.006 * weight);
        float rim = line(1.0 - v, 0.002 * weight);
        float highlight = line(u - 0.88 * sin(tau * phase), 0.009 * weight);
        float strands = line(fract(u * 6.0 + 0.5) - 0.5, 0.016);
        strands *= 1.0 - smoothstep(0.1, 0.6, fwidth(u) * 6.0);
        float wave = fract(v * 3.0 - phase * 2.0);
        float pulse = exp(-wave * 10.0) * smoothstep(0.0, 0.025, wave);
        float flare = exp(-edge * 15.0) + exp(-v * 9.0);
        color = mix(amber, gold, min(1.0, rails + highlight + 0.5 * pulse + 0.2 * v));
        color = mix(color, white, rim);
        alpha = 0.11 + 0.09 * v + 0.16 * flare + pulse * 0.23;
        alpha += (rails * 0.55 + strands * 0.082 + highlight * 0.24) * smoothstep(0.0, 0.18, v);
        alpha += 0.85 * rim;
    } else if (beam.b < 0.75) {
        // This quad lies on the target face. The fading trail reverses with the sweep.
        float d = uv.y + 0.92 * cos(tau * phase);
        float speed = sin(tau * phase);
        float behind = 1.0 - smoothstep(-0.025, 0.025, d * speed);
        float trail = exp(-abs(d) * 4.8) * behind * abs(speed);
        float core = line(d, 0.025 * weight);
        float hot = exp(-abs(d) * 11.0);
        float glint = exp(-abs(uv.x - 0.88 * speed) * 18.0 - abs(d) * 9.0);
        float tips = line(1.0 - abs(uv.x), 0.009 * weight) * (1.0 - smoothstep(0.0, 0.26, abs(d)));
        color = mix(amber, gold, hot);
        color = mix(color, white, max(max(core, tips), glint));
        alpha = 0.36 * trail + 0.49 * hot + 0.95 * core + 0.83 * tips + 0.6 * glint;
    } else {
        float radius = length(uv);
        float core = 1.0 - smoothstep(0.03, 0.26, radius);
        float glint = exp(-abs(uv.y) * 26.0) * (1.0 - smoothstep(0.0, 1.0, abs(uv.x)));
        color = mix(amber, white, max(core, glint));
        alpha = core + 0.7 * glint + 0.58 * (1.0 - smoothstep(0.0, 1.0, radius));
    }
    fragColor = vec4(color, min(alpha, 1.0) * weight * beam.a);
}
