#version 330 compatibility
#include "/lib/common.glsl"
#include "/lib/shadow.glsl"
#include "/lib/sky.glsl"

// Wet ground and water show the world upside down; then the air itself, with whatever light finds its way through it.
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
        outColor = vec4(closeIn(c), 1.0);
        return;
    }
    if (isEyeInWater == 1) {
        float up = float(eyeBrightnessSmooth.y) / 240.0;
        vec3 deep = vec3(0.012, 0.045, 0.050) * (luma(h.sky) * 2.2 * up + 0.02);
        c = mix(deep, c * exp(-vec3(0.26, 0.11, 0.09) * min(dist, 60.0)), exp(-dist * 0.055));
        outColor = vec4(closeIn(c), 1.0);
        return;
    }
    if (isEyeInWater > 1) {
        c = mix(toLinear(fogColor), c, exp(-dist * 1.4));
        outColor = vec4(c, 1.0);
        return;
    }

    // the air
    float turn = gradientNoise(gl_FragCoord.xy + float(frameCounter % 16) * 5.588);
    float end = min(dist, 110.0), left = 1.0, up = float(eyeBrightnessSmooth.y) / 240.0;
    float toward = dot(dir, h.toLight), phase = 0.10 + 0.95 * pow(max(0.0, toward), 7.0) + 0.22 * sq(max(0.0, toward));
    vec3 sum = vec3(0.0), still = hasSkylight ? h.sky * mix(0.35, 0.85, up) : toLinear(fogColor) * 0.55;
    vec3 sun = normalize(mat3(gbufferModelViewInverse) * sunPosition);
    float dawn = 1.0 - smoothstep(0.0, 0.34, abs(sun.y));
    float thick = AIR_THICKNESS * (hasSkylight ? 0.0032 + 0.020 * (1.0 - h.day) + 0.020 * dawn + 0.014 * rainStrength : 0.010);
    vec3 wind = vec3(frameTimeCounter * 0.05, 0.0, frameTimeCounter * 0.03);
    for (int i = 0; i < AIR_STEPS; i++) {
        float a = (float(i) + turn) / float(AIR_STEPS), t = end * a * a, dt = end * 2.0 * a / float(AIR_STEPS);
        vec3 q = dir * t, at = q + cameraPosition;
        float low = hasSkylight ? exp(-max(0.0, at.y - 66.0) * 0.085) : 1.0;
        float wisps = noise3(at * vec3(0.075, 0.14, 0.075) + wind) * 0.65 + noise3(at * vec3(0.22, 0.36, 0.22) + wind * 2.1) * 0.35;
        float dens = thick * (0.10 + low * 1.7 * smoothstep(0.26, 0.84, wisps)) * dt;
        float s = hasSkylight ? airShadow(q) : 0.0;
        float gone = 1.0 - exp(-dens);
        sum += left * gone * (still + h.light * s * phase * 2.6);
        left *= 1.0 - gone;
    }
    c = c * left + sum;

    // how far you can see at all: the weather, the edge of the world
    float wall = fogEnd < 300.0 ? pow(unit((dist - fogStart * 0.5) / max(fogEnd - fogStart * 0.5, 1.0)), 1.15) : 0.0;
    wall = max(wall, d >= 1.0 && hasSkylight ? 0.0 : smoothstep(0.55, 0.98, dist / far));
    vec3 veil = hasSkylight ? haze(dir, h) * mix(0.55, 1.0, max(up, 0.25)) : toLinear(fogColor);
    c = mix(c, veil, wall);
    if (blindness > 0.0) c *= 1.0 - blindness * smoothstep(1.0, 6.0, dist);
    outColor = vec4(closeIn(c), 1.0);
}
