// Whatever you can see through is lit straight away, on top of a finished picture.
#include "/lib/common.glsl"
#include "/lib/lighting.glsl"

uniform sampler2D gtexture;
uniform vec4 entityColor;
uniform float alphaTestRef;

in vec2 uv, lm;
in vec4 tint;
in vec3 normal, world;
flat in int kind;

/* RENDERTARGETS: 0,1,2 */
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outLight;
layout(location = 2) out vec4 outNormal;

float wave(vec2 p) {
    float t = frameTimeCounter;
    return noise2(p * 0.9 + vec2(t * 0.55, t * 0.21)) * 0.55 + noise2(p * 2.3 - vec2(t * 0.42, -t * 0.65)) * 0.30 + noise2(p * 5.1 + vec2(-t * 0.8, t * 0.5)) * 0.15;
}

void main() {
    vec4 c = texture(gtexture, uv);
#ifdef TERRAIN
    c.rgb *= tint.rgb;
#else
    c *= tint;
#endif
    if (c.a < max(alphaTestRef * 0.5, 0.004)) discard;
#ifdef LIVING
    c.rgb = mix(c.rgb, entityColor.rgb, entityColor.a);
#endif
    vec3 n = normalize(normal);
    if (!gl_FrontFacing) n = -n;
    vec3 albedo = toLinear(c.rgb);
    float turn = gradientNoise(gl_FragCoord.xy) * 6.2831853;
    Heaven h = heaven();
    if (kind == KIND_WATER) {
        // dark water: you see the first half metre, and after that yourself
        albedo = mix(vec3(0.010, 0.026, 0.030), albedo * 0.10, 0.45);
        c.a = 0.80;
        if (n.y > 0.6) {
            vec2 p = (world + cameraPosition).xz;
            float e = 0.09, a = wave(p), fade = 1.0 / (1.0 + length(world) * 0.05);
            n = normalize(vec3((a - wave(p + vec2(e, 0))) / e * 0.10 * fade, 1.0, (a - wave(p + vec2(0, e))) / e * 0.10 * fade));
        }
    }
    vec3 light = lit(albedo, n, lm, world, 1.0, kind, h, turn);
#ifdef RAIN
    light = albedo * (h.sky * 1.4 + h.light * 0.25 + lampLight(lm.x) * 0.5) + h.sky * 0.05;
    c.a *= 0.42;
#endif
#ifdef SHINING
    light = albedo * 2.2;
#endif
    outColor = vec4(light, c.a);
    outLight = vec4(lm, float(kind) / 255.0, 1.0);
    outNormal = vec4(n * 0.5 + 0.5, 1.0);
}
