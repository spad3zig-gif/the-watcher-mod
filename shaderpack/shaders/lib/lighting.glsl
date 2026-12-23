#include "/lib/shadow.glsl"

// what a surface is made of, written into the picture so that later steps know
#define KIND_LAMP 1
#define KIND_FIRE 2
#define KIND_COLD 3
#define KIND_PLANT 11
#define KIND_LEAVES 12
#define KIND_WATER 21
#define KIND_AIRBORNE 30
#define KIND_BARE 31
#define KIND_HAND 40

vec3 lit(vec3 albedo, vec3 n, vec2 lm, vec3 world, float open, int kind, Heaven h, float turn) {
    if (kind == KIND_BARE) return albedo;
    float up = lm.y * lm.y * (0.35 + 0.65 * lm.y);
    vec3 above = h.sky * up * (0.66 + 0.34 * n.y);
    float face = dot(n, h.toLight);
    float nl = kind == KIND_AIRBORNE ? 0.45 : kind == KIND_PLANT ? 0.55 : kind == KIND_LEAVES ? max(face, 0.0) * 0.65 + 0.30 * max(0.0, -face) + 0.12 : max(face, 0.0);
    vec3 straight = vec3(0.0);
    if (nl > 0.0 && lm.y > 0.03 && luma(h.light) > 0.0005) {
        vec3 aside = kind == KIND_AIRBORNE || kind == KIND_PLANT || kind == KIND_LEAVES ? h.toLight : n;
        straight = h.light * nl * shadowAt(world, aside, turn) * smoothstep(0.03, 0.20, lm.y);
    }
    vec3 bounced = h.light * 0.045 * up * (0.7 - 0.3 * n.y);
    float lamp = max(lm.x, inHand(length(world)) * 0.94);
    vec3 light = (above + bounced + floorLight()) * open + straight * mix(1.0, open, 0.25) + lampLight(lamp) * mix(1.0, open, 0.7);
    vec3 c = albedo * light;
    float bright = max(albedo.r, max(albedo.g, albedo.b));
    if (kind == KIND_LAMP) c += albedo * smoothstep(0.16, 0.75, bright) * 3.0;
    if (kind == KIND_FIRE) c += albedo * (0.5 + 2.8 * bright);
    if (kind == KIND_COLD) c += albedo * smoothstep(0.10, 0.7, bright) * 2.1;
    return c;
}
