#version 330 compatibility
#include "/lib/common.glsl"
#include "/lib/lighting.glsl"
#include "/lib/sky.glsl"

// Light falls on everything solid, and the sky is painted behind it.
uniform sampler2D colortex0, colortex1, colortex2, colortex4, depthtex0;
in vec2 uv;
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 outColor;

float flat01(float d) { return near * far / (far - d * (far - near)); }

void main() {
    vec4 c = texture(colortex0, uv);
    float d = texture(depthtex0, uv).r;
    vec3 world = toWorld(viewAt(uv, d)), dir = normalize(world);
    Heaven h = heaven();
    if (d >= 1.0) {
        vec3 sky = toLinear(fogColor);
        if (hasSkylight) {
            sky = mix(haze(dir, h), h.sky * 0.62, smoothstep(-0.02, 0.55, dir.y));
            float shut = airShut();
            sky += c.rgb * (1.0 - h.gray * 0.92) * smoothstep(-0.04, 0.12, dir.y);
            sky = mix(withClouds(sky, dir, h), haze(dir, h), shut);
        }
        outColor = vec4(closeIn(sky), 1.0);
        return;
    }
    vec4 m = texture(colortex1, uv);
    int kind = int(m.z * 255.0 + 0.5);
    vec3 n = normalize(texture(colortex2, uv).xyz * 2.0 - 1.0);
    vec2 px = 1.0 / vec2(viewWidth, viewHeight);
    float z = flat01(d), sum = 0.0, total = 0.0;
    for (int x = -2; x < 2; x++) for (int y = -2; y < 2; y++) {
        vec2 q = uv + vec2(x, y) * px;
        float w = max(0.002, 1.0 - abs(flat01(texture(depthtex0, q).r) - z) / (0.08 + z * 0.03));
        sum += texture(colortex4, q).r * w;
        total += w;
    }
    float turn = gradientNoise(gl_FragCoord.xy) * 6.2831853;
    outColor = vec4(lit(c.rgb, n, m.xy, world, m.w * sum / total, kind, h, turn), 1.0);
}
