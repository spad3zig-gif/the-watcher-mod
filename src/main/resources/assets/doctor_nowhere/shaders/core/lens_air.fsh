#version 330
#moj_import <doctor_nowhere:lens.glsl>

// The world before the hand is drawn: corner shadows, mist lying on the ground, light coming through it.
uniform sampler2D Picture;
uniform sampler2D Depth;
uniform sampler2D Corners;
uniform sampler2D Haze;

in vec2 texCoord;
out vec4 fragColor;

// The four nearest pixels of a picture of half the size, as far as they belong to something just as far away.
vec2 spread(sampler2D from, float far) {
    vec2 half2 = Size.xy * 0.5, px = 1.0 / half2, base = (floor(texCoord * half2 - 0.5) + 0.5) * px, f = fract(texCoord * half2 - 0.5);
    float z = clamp(log2(far + 1.0) / 10.0, 0.0, 1.0) * 255.0, total = 0.0;
    vec2 sum = vec2(0.0);
    for (int i = 0; i < 4; i++) {
        vec2 o = vec2(i & 1, i >> 1);
        vec4 s = texture(from, base + o * px);
        float w = (0.02 + mix(1.0 - f.x, f.x, o.x) * mix(1.0 - f.y, f.y, o.y)) * max(0.002, 1.0 - abs(s.b * 255.0 + s.a - z) * 1.6);
        sum += s.rg * w;
        total += w;
    }
    return sum / total;
}

void main() {
    vec3 c = texture(Picture, texCoord).rgb;
    float d = texture(Depth, texCoord).r;
    vec3 p = worldAt(texCoord, d);
    float far = length(p);
    vec3 dir = p / max(far, 1e-4);
    bool sky = d >= 1.0;
    float clear = sky ? 0.0 : exp(-pow(far / max(Fog.w * 0.8, 1.0), 2.0));

    if (Use.x > 0.0 && !sky) {
        vec2 sum = spread(Corners, far);
        float open = mix(1.0, pow(sum.x, 1.35), Use.x * clear);
        // bright things bounce a little light back into their own corners
        c *= mix(vec3(open), vec3(1.0), c * 0.35 * (1.0 - open));
        c *= 1.0 - (1.0 - sum.y) * 0.34 * clamp(Sun.w, 0.0, 1.0) * clear * (1.0 - Place.w * 0.7);
    }

    if (sky && Far.z + Far.w > 0.01) {
        // somebody else's war, on the underside of the sky
        float to = dot(normalize(dir.xz + vec2(1e-5)), Far.xy), low = exp(-max(0.0, dir.y) * 7.5) * smoothstep(-0.25, 0.02, dir.y);
        c += (vec3(1.0, 0.70, 0.42) * Far.z * 0.42 * exp(-(1.0 - to) * 9.0) + vec3(1.0, 0.42, 0.16) * Far.w * 0.17 * exp(-(1.0 - to) * 26.0)) * low * (1.0 - 0.82 * Misc.z);
    }
    if (Mist.x > 0.0 || Use.z > 0.0) {
        vec2 h = spread(Haze, far);
        vec3 glow = SunColor.rgb * Sun.w * (0.10 + 0.55 * pow(max(0.0, dot(dir, Sun.xyz)), 8.0));
        c = mix(c, Fog.rgb * 1.12 + glow * 0.35 + vec3(0.017, 0.022, 0.030) * (1.0 - Misc.z), h.x);
        c += SunColor.rgb * h.y * Sun.w * (1.0 - c * 0.7) * 0.60;
    }
    fragColor = vec4(c, sky ? 0.0 : 1.0);
}
