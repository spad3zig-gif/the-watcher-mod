#version 330 compatibility
#include "/lib/common.glsl"
#include "/lib/shadow.glsl"

// The air itself, with whatever light finds its way through it. Half size; the next step smooths it.
uniform sampler2D colortex1, depthtex0;
in vec2 uv;
/* RENDERTARGETS: 5 */
layout(location = 0) out vec4 outAir;

void main() {
    outAir = vec4(0.0, 0.0, 0.0, 1.0);
    float d = texture(depthtex0, uv).r;
    if (d < 0.56 || isEyeInWater > 0) return;
    vec3 world = toWorld(viewAt(uv, d)), dir = normalize(world);
    float dist = d >= 1.0 ? far * 1.2 : length(world);
    Heaven h = heaven();

    // the air
    float turn = gradientNoise(gl_FragCoord.xy);
    float end = min(dist, 110.0), left = 1.0, up = float(eyeBrightnessSmooth.y) / 240.0;
    float toward = dot(dir, h.toLight), phase = 0.10 + 0.95 * pow(max(0.0, toward), 7.0) + 0.22 * sq(max(0.0, toward));
    vec3 sum = vec3(0.0);
    // air in a cellar gets no daylight, however bright it is outside
    float there = d >= 1.0 ? 1.0 : max(up, texture(colortex1, uv).y);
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
        float open = sq(mix(up, there, smoothstep(2.0, 20.0, t)));
        vec3 still = hasSkylight ? h.sky * 0.85 * open : toLinear(fogColor) * 0.55;
        float s = hasSkylight && open > 0.01 ? airShadow(q) * min(1.0, open * 4.0) : 0.0;
        float gone = 1.0 - exp(-dens);
        sum += left * gone * (still + h.light * s * phase * 2.6);
        left *= 1.0 - gone;
    }
    outAir = vec4(sum, left);
}
