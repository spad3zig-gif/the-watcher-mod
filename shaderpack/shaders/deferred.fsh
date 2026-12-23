#version 330 compatibility
#include "/lib/common.glsl"

// How much of the open air each spot can see.
uniform sampler2D depthtex0, colortex2;
in vec2 uv;
/* RENDERTARGETS: 4 */
layout(location = 0) out vec4 outOpen;

void main() {
    outOpen = vec4(1.0);
    float d = texture(depthtex0, uv).r;
    if (d >= 1.0 || d < 0.56) return;
    vec3 p = viewAt(uv, d), n = normalize(mat3(gbufferModelView) * (texture(colortex2, uv).xyz * 2.0 - 1.0));
    float dist = length(p), turn = gradientNoise(gl_FragCoord.xy) * 6.2831853, start = gradientNoise(gl_FragCoord.yx + 17.0);
    if (dist > 110.0) return;
    p += n * (0.006 + dist * 0.0012);
    const float R = 1.5;
    vec2 reach = min(R * vec2(gbufferProjection[0][0], gbufferProjection[1][1]) * 0.5 / max(dist, 0.5), vec2(0.20, 0.30));
    float sum = 0.0;
    for (int i = 0; i < 14; i++) {
        float t = (float(i) + start) / 14.0, a = turn + float(i) * 2.39996;
        vec2 q = uv + vec2(cos(a), sin(a)) * reach * (0.05 + 0.95 * t * t);
        if (q.x < 0.0 || q.y < 0.0 || q.x > 1.0 || q.y > 1.0) continue;
        vec3 v = viewAt(q, texture(depthtex0, q).r) - p;
        float vv = dot(v, v), f = max(0.0, 1.0 - vv / (R * R));
        sum += f * f * max(0.0, dot(v, n) - 0.0015 * dist) / (vv + 0.03);
    }
    outOpen = vec4(mix(pow(unit(1.0 - sum * 1.35 / 14.0), 1.4), 1.0, smoothstep(80.0, 110.0, dist)));
}
