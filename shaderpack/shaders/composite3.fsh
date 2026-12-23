#version 330 compatibility
#include "/lib/common.glsl"

uniform sampler2D colortex3;
in vec2 uv;
/* RENDERTARGETS: 3 */
layout(location = 0) out vec4 outGlow;

void main() {
    vec2 px = vec2(0.0, 1.0 / viewHeight), at = uv * 0.25, most = vec2(0.25) - 1.0 / vec2(viewWidth, viewHeight);
    vec3 sum = vec3(0.0);
    float total = 0.0;
    for (int i = -16; i <= 16; i++) {
        float x = float(i) * (0.6 + abs(float(i)) * 0.11), w = exp(-x * x * 0.10) + 0.30 * exp(-x * x * 0.010) + 0.07 * exp(-x * x * 0.0016);
        sum += texture(colortex3, clamp(at + px * x, vec2(0.0), most)).rgb * w;
        total += w;
    }
    outGlow = vec4(sum / total, 1.0);
}
