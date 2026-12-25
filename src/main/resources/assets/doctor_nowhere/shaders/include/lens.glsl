// What the picture is made from. Filled in once per frame by Lens.java.
layout(std140) uniform Lens {
    mat4 InvViewProj; // screen to world, seen from the camera
    mat4 ViewProj;
    vec4 Cam;         // where the camera is (x and z wrapped), seconds
    vec4 Sun;         // direction of the sun or moon, how strong it is
    vec4 SunColor;    // its color, 1 when it is the moon
    vec4 Fog;         // color of the air, how far you can see in blocks
    vec4 Mist;        // how thick, the height it lies on, how fast it thins above that, wind
    vec4 Size;        // width, height, 1/width, 1/height of the full picture
    vec4 Mind;        // sanity lost, hurt, gloom, the eye is open
    vec4 Sky;         // ash, black rain, fog, snow
    vec4 Use;         // corner shadows, glow, light shafts, grain
    vec4 More;        // vignette, distortion, sharpening, battle smoke
    vec4 Place;       // dreamcore, cult, intake, under a roof
    vec4 Misc;        // samples, debug view, daylight, under water
    vec4 Tape;        // how much of a tape this is, how badly it plays, square picture, out of focus
    vec4 Hour;        // cold morning, dusty afternoon, rain, storm
    vec4 Eyes;        // how much too bright or too dark it is until they are used to it
    vec4 Far;         // which way (x and z) there is light on the horizon, a flash, a fire
};

float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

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

float noise3(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash13(i), hash13(i + vec3(1, 0, 0)), f.x), mix(hash13(i + vec3(0, 1, 0)), hash13(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(hash13(i + vec3(0, 0, 1)), hash13(i + vec3(1, 0, 1)), f.x), mix(hash13(i + vec3(0, 1, 1)), hash13(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}

// even, screen-door like noise that a small blur removes completely
float gradientNoise(vec2 pixel) { return fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715)))); }

vec3 worldAt(vec2 uv, float depth) {
    vec4 p = InvViewProj * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}
