#version 330
#moj_import <doctor_nowhere:lens.glsl>

// Darkness that collects in corners, and the small shadows things throw where they touch the ground. Half size.
uniform sampler2D Depth;

in vec2 texCoord;
out vec4 fragColor;

vec2 ViewProjScale() { return vec2(length(vec3(ViewProj[0][0], ViewProj[1][0], ViewProj[2][0])), length(vec3(ViewProj[0][1], ViewProj[1][1], ViewProj[2][1]))) * 0.5; }

vec3 normalAt(vec2 uv, float d, vec3 p) {
    vec2 px = Size.zw;
    float l = texture(Depth, uv - vec2(px.x, 0)).r, r = texture(Depth, uv + vec2(px.x, 0)).r, b = texture(Depth, uv - vec2(0, px.y)).r, t = texture(Depth, uv + vec2(0, px.y)).r;
    vec3 dx = abs(l - d) < abs(r - d) ? p - worldAt(uv - vec2(px.x, 0), l) : worldAt(uv + vec2(px.x, 0), r) - p;
    vec3 dy = abs(b - d) < abs(t - d) ? p - worldAt(uv - vec2(0, px.y), b) : worldAt(uv + vec2(0, px.y), t) - p;
    vec3 n = normalize(cross(dx, dy));
    return dot(n, p) > 0.0 ? -n : n;
}

void main() {
    vec2 uv = (floor(texCoord * Size.xy * 0.5) * 2.0 + 0.5) * Size.zw;
    float d = texture(Depth, uv).r;
    vec3 p = worldAt(uv, d);
    float far = length(p), packed = clamp(log2(far + 1.0) / 10.0, 0.0, 1.0) * 255.0;
    fragColor = vec4(1.0, 1.0, floor(packed) / 255.0, fract(packed));
    if (d >= 1.0 || far > 90.0) return;
    vec3 n = normalAt(uv, d, p);
    p += n * (0.004 + far * 0.0012);
    float turn = gradientNoise(gl_FragCoord.xy) * 6.2831853, step0 = gradientNoise(gl_FragCoord.yx + 17.0);
    int count = int(Misc.x);
    const float R = 1.35;
    vec2 reach = R * vec2(ViewProjScale()) / max(far, 0.6);
    reach = min(reach, vec2(0.22, 0.32));
    float sum = 0.0;
    for (int i = 0; i < count; i++) {
        float t = (float(i) + step0) / float(count), a = turn + float(i) * 2.39996;
        vec2 q = uv + vec2(cos(a), sin(a)) * reach * (0.06 + 0.94 * t);
        if (q.x < 0.0 || q.y < 0.0 || q.x > 1.0 || q.y > 1.0) continue;
        vec3 v = worldAt(q, texture(Depth, q).r) - p;
        float vv = dot(v, v), f = max(0.0, 1.0 - vv / (R * R));
        sum += f * f * max(0.0, dot(v, n) - 0.012 * far * 0.1) / (vv + 0.02);
    }
    float open = clamp(1.0 - sum * 1.25 / float(count), 0.0, 1.0);
    // a short walk towards the light
    float lit = 1.0;
    if (Sun.w > 0.02 && far < 48.0 && dot(n, Sun.xyz) > 0.05) {
        float len = 0.55 + far * 0.02;
        for (int i = 0; i < 9; i++) {
            vec3 q = p + Sun.xyz * len * (float(i) + step0 + 0.15) / 9.0;
            vec4 c = ViewProj * vec4(q, 1.0);
            vec3 s = c.xyz / c.w * 0.5 + 0.5;
            if (c.w <= 0.0 || s.x < 0.0 || s.x > 1.0 || s.y < 0.0 || s.y > 1.0) break;
            float there = length(worldAt(s.xy, texture(Depth, s.xy).r)), here = length(q);
            if (there < here - 0.02 && here - there < 0.5) { lit = 0.0; break; }
        }
        lit = mix(lit, 1.0, smoothstep(30.0, 48.0, far));
    }
    float gone = smoothstep(60.0, 90.0, far);
    fragColor.rg = vec2(mix(open, 1.0, gone), lit);
}
