#version 330 compatibility
#include "/lib/common.glsl"
#include "/lib/sky.glsl"

uniform sampler2D colortex0, colortex1, colortex5, depthtex0;
in vec2 uv;
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 outColor;

float flat01(float d) { return near * far / (far - d * (far - near)); }

void main() {
    vec3 c = texture(colortex0, uv).rgb;
    float d = texture(depthtex0, uv).r;
    if (d < 0.56 || isEyeInWater > 0) {
        outColor = vec4(closeIn(c), 1.0);
        return;
    }
    vec3 world = toWorld(viewAt(uv, d)), dir = normalize(world);
    float dist = d >= 1.0 ? far * 1.2 : length(world), up = float(eyeBrightnessSmooth.y) / 240.0;
    Heaven h = heaven();
    vec2 px = 1.0 / vec2(viewWidth, viewHeight), most = vec2(0.5) - px;
    vec4 sum = vec4(0.0);
    float z = min(flat01(d), 200.0), total = 0.0;
    for (int x = -2; x < 2; x++) for (int y = -2; y < 2; y++) {
        vec2 q = clamp(uv * 0.5 + (vec2(x, y) + 0.5) * px, px * 0.5, most);
        float w = max(0.004, 1.0 - abs(min(flat01(texture(depthtex0, q * 2.0).r), 200.0) - z) / (0.35 + z * 0.10));
        sum += texture(colortex5, q) * w;
        total += w;
    }
    sum /= total;
    c = c * sum.a + sum.rgb;

    // how far you can see at all: the weather, the edge of the world
    float wall = fogEnd < 300.0 ? pow(unit((dist - fogStart * 0.5) / max(fogEnd - fogStart * 0.5, 1.0)), 1.15) : 0.0;
    wall = max(wall, d >= 1.0 && hasSkylight ? 0.0 : smoothstep(0.55, 0.98, dist / far));
    vec3 veil = hasSkylight ? haze(dir, h) * mix(0.35, 1.0, max(up, texture(colortex1, uv).y)) : toLinear(fogColor);
    c = mix(c, veil, wall);
    if (blindness > 0.0) c *= 1.0 - blindness * smoothstep(1.0, 6.0, dist);
    outColor = vec4(closeIn(c), 1.0);
}
