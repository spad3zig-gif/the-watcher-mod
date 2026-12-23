// Shared by every step. Colors are linear from here on.
#include "/lib/settings.glsl"

uniform mat4 gbufferModelView, gbufferModelViewInverse, gbufferProjection, gbufferProjectionInverse, shadowModelView, shadowProjection;
uniform vec3 cameraPosition, fogColor, skyColor, sunPosition, moonPosition, shadowLightPosition, upPosition;
uniform float viewWidth, viewHeight, near, far, frameTimeCounter, rainStrength, thunderStrength, wetness, fogStart, fogEnd, nightVision, blindness, darknessFactor, darknessLightFactor, ambientLight;
uniform int frameCounter, isEyeInWater, heldBlockLightValue, heldBlockLightValue2, moonPhase, worldTime, biome_precipitation;
uniform ivec2 eyeBrightnessSmooth;
uniform bool hasSkylight;

const float PI = 3.14159265;

float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
vec3 toLinear(vec3 c) { return c * (c * (c * 0.305306011 + 0.682171111) + 0.012522878); }
vec3 toScreen(vec3 c) { return mix(c * 12.92, 1.055 * pow(max(c, vec3(1e-6)), vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c)); }
float unit(float v) { return clamp(v, 0.0, 1.0); }
float sq(float v) { return v * v; }

float hash12(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float hash13(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}

float noise2(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash12(i), hash12(i + vec2(1, 0)), f.x), mix(hash12(i + vec2(0, 1)), hash12(i + vec2(1, 1)), f.x), f.y);
}

float noise3(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash13(i), hash13(i + vec3(1, 0, 0)), f.x), mix(hash13(i + vec3(0, 1, 0)), hash13(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(hash13(i + vec3(0, 0, 1)), hash13(i + vec3(1, 0, 1)), f.x), mix(hash13(i + vec3(0, 1, 1)), hash13(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}

float gradientNoise(vec2 pixel) { return fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715)))); }

vec3 viewAt(vec2 uv, float depth) {
    vec4 p = gbufferProjectionInverse * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

vec3 toWorld(vec3 view) { return mat3(gbufferModelViewInverse) * view + gbufferModelViewInverse[3].xyz; }

// ------------------------------------------------------------------ the sky and what it gives

struct Heaven {
    vec3 toLight;  // towards the sun or the moon, in the world
    vec3 light;    // what comes straight from it
    vec3 sky;      // what comes from everywhere else above
    float day;
    float gray;    // how closed the sky is
};

// The mod's weather is told through the air: when you can see less than 300 blocks, something is in it.
float airShut() { return 1.0 - smoothstep(24.0, 300.0, fogEnd); }

Heaven heaven() {
    Heaven h;
    vec3 sun = normalize(mat3(gbufferModelViewInverse) * sunPosition);
    h.day = smoothstep(-0.10, 0.22, sun.y);
    h.gray = max(rainStrength, airShut() * 0.95);
    h.toLight = normalize(mat3(gbufferModelViewInverse) * shadowLightPosition);
    float low = 1.0 - smoothstep(0.02, 0.42, abs(sun.y));
    vec3 sunLight = mix(vec3(2.05, 1.87, 1.56), vec3(2.25, 0.98, 0.38), low) * smoothstep(-0.03, 0.14, sun.y);
    float moonSize = 0.30 + 0.70 * abs(float(moonPhase) - 4.0) * 0.25;
    vec3 moonLight = vec3(0.060, 0.082, 0.125) * moonSize * NIGHT_LIGHT * smoothstep(-0.02, 0.16, -sun.y);
    h.light = (sun.y > 0.0 ? sunLight : moonLight) * (1.0 - h.gray * 0.93);
    vec3 daySky = mix(vec3(0.235, 0.315, 0.47), vec3(0.27, 0.19, 0.215), low * 0.85), nightSky = vec3(0.0085, 0.0120, 0.0205) * NIGHT_LIGHT * (0.7 + 0.6 * moonSize);
    vec3 shutSky = vec3(luma(daySky)) * vec3(0.92, 0.94, 0.98) * 1.05;
    h.sky = mix(nightSky, mix(daySky, shutSky, h.gray), h.day) * (1.0 - 0.45 * thunderStrength);
    h.sky = mix(h.sky, toLinear(fogColor) * 0.80, smoothstep(0.05, 0.75, airShut()));
    if (!hasSkylight) h.sky = h.light = vec3(0.0);
    return h;
}

// ------------------------------------------------------------------ lamps

vec3 lampLight(float level) {
    level = unit(level);
    float near2 = pow(level, 5.5) * 1.05 + sq(level) * 0.19 + level * 0.016;
    float flicker = 1.0 + 0.035 * sin(frameTimeCounter * 11.0) * sin(frameTimeCounter * 7.3 + 1.7);
    return mix(vec3(1.0, 0.40, 0.14), vec3(1.0, 0.62, 0.33), sq(level)) * near2 * flicker;
}

float inHand(float distance) { return max(0.0, float(max(heldBlockLightValue, heldBlockLightValue2)) - distance) / 15.0; }

vec3 floorLight() {
    vec3 c = vec3(0.0027, 0.0031, 0.0040) + vec3(0.0060, 0.0080, 0.0100) * nightVision;
    if (!hasSkylight) c += vec3(0.0075, 0.0070, 0.0062); // rooms with no outside
    return c + toLinear(max(fogColor, vec3(0.05))) * ambientLight * 1.1;
}

vec3 closeIn(vec3 c) { return c * (1.0 - 0.75 * darknessFactor); }
