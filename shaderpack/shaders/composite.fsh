#version 330 compatibility
#include "/lib/common.glsl"
#include "/lib/shadow.glsl"
#include "/lib/sky.glsl"

// Wet ground and water show the world upside down; the air comes after this.
uniform sampler2D colortex0, colortex1, colortex2, depthtex0, depthtex1;
in vec2 uv;
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 outColor;

vec3 mirror(vec3 view, vec3 n, float rough, float up, Heaven h) {
    vec3 r = reflect(normalize(view), n), dir = mat3(gbufferModelViewInverse) * r;
    vec3 back = mix(haze(dir, h), h.sky * 0.62, smoothstep(0.0, 0.6, dir.y));
    back = withClouds(back, dir, h) * up;
    vec3 p = view + n * (0.02 + length(view) * 0.002);
    float len = 0.12 + length(view) * 0.03, jitter = gradientNoise(gl_FragCoord.xy);
    p += r * len * jitter;
    for (int i = 0; i < 26; i++) {
        p += r * len;
        len *= 1.17;
        vec4 q = gbufferProjection * vec4(p, 1.0);
        if (q.w <= 0.0) break;
        vec3 s = q.xyz / q.w * 0.5 + 0.5;
        if (s.x < 0.0 || s.y < 0.0 || s.x > 1.0 || s.y > 1.0 || s.z > 1.0) break;
        float d = texture(depthtex1, s.xy).r;
        if (d < 0.56) continue;
        float there = viewAt(s.xy, d).z;
        if (there > p.z && there - p.z < len * 2.2 + 0.3) {
            vec3 a = p - r * len / 1.17, b = p; // once more, slower
            for (int j = 0; j < 5; j++) {
                vec3 m = (a + b) * 0.5;
                q = gbufferProjection * vec4(m, 1.0);
                s = q.xyz / q.w * 0.5 + 0.5;
                if (viewAt(s.xy, texture(depthtex1, s.xy).r).z > m.z) b = m; else a = m;
            }
            vec2 e = smoothstep(vec2(0.0), vec2(0.12), s.xy) * smoothstep(vec2(0.0), vec2(0.12), 1.0 - s.xy);
            return mix(back, texture(colortex0, s.xy).rgb, d >= 1.0 ? 0.0 : e.x * e.y);
        }
    }
    return back;
}

void main() {
    vec3 c = texture(colortex0, uv).rgb;
    float d = texture(depthtex0, uv).r;
    vec3 view = viewAt(uv, d), world = toWorld(view), dir = normalize(world);
    float dist = d >= 1.0 ? far * 1.2 : length(world);
    Heaven h = heaven();
    vec4 m = texture(colortex1, uv);
    int kind = int(m.z * 255.0 + 0.5);
    bool hand = d < 0.56;

#ifdef REFLECTIONS
    if (d < 1.0 && !hand && isEyeInWater == 0) {
        vec3 n = normalize(texture(colortex2, uv).xyz * 2.0 - 1.0);
        float wet = 0.0;
        if (kind == 21) wet = 1.0;
        else if (wetness > 0.02 && biome_precipitation == 1 && n.y > 0.7 && kind < 10) {
            vec2 p = (world + cameraPosition).xz;
            float pool = noise2(p * 0.31) * 0.62 + noise2(p * 0.93 + 9.0) * 0.38;
            float open = smoothstep(0.86, 0.95, m.y) * wetness;
            c *= 1.0 - 0.38 * open; // wet things are darker
            wet = open * (0.12 + 0.88 * smoothstep(0.46, 0.60, pool));
            float t = frameTimeCounter * 3.0;
            vec2 cell = floor(p * 2.2), f = fract(p * 2.2) - 0.5; // drops
            float age = fract(t * 0.35 + hash12(cell)), ring = length(f - (vec2(hash12(cell + 3.1), hash12(cell + 7.7)) - 0.5) * 0.5) - age * 0.45;
            n = normalize(n + vec3(f.x, 0.0, f.y) * sin(ring * 42.0) * exp(-abs(ring) * 18.0) * (1.0 - age) * 0.42 * rainStrength);
        }
        if (wet > 0.01) {
            vec3 vn = normalize(mat3(gbufferModelView) * n);
            float f = 0.025 + 0.975 * pow(1.0 - max(0.0, dot(-normalize(view), vn)), 5.0);
            f = kind == 21 ? f : min(1.0, f * 1.6 + 0.03);
            vec3 r = mirror(view, vn, 0.0, sq(m.y), h);
            float glint = pow(max(0.0, dot(reflect(dir, n), h.toLight)), kind == 21 ? 380.0 : 160.0);
            c = mix(c, r, unit(f * wet)) + h.light * glint * wet * m.y * airShadow(world) * 2.4;
        }
    }
#endif

    if (hand) {
        outColor = vec4(c, 1.0);
        return;
    }
    if (isEyeInWater == 1) {
        float up = float(eyeBrightnessSmooth.y) / 240.0;
        vec3 deep = vec3(0.012, 0.045, 0.050) * (luma(h.sky) * 2.2 * up + 0.02);
        c = mix(deep, c * exp(-vec3(0.26, 0.11, 0.09) * min(dist, 60.0)), exp(-dist * 0.055));
        outColor = vec4(c, 1.0);
        return;
    }
    if (isEyeInWater > 1) {
        c = mix(toLinear(fogColor), c, exp(-dist * 1.4));
        outColor = vec4(c, 1.0);
        return;
    }

    outColor = vec4(c, 1.0);
}
