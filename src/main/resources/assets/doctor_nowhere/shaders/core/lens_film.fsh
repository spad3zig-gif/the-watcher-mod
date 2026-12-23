#version 330
#moj_import <doctor_nowhere:lens.glsl>

// The last step: glow, color, and how whoever is looking feels about it.
uniform sampler2D Picture;
uniform sampler2D Glow;
uniform sampler2D Depth;

in vec2 texCoord;
out vec4 fragColor;

vec3 look(vec2 uv) { return texture(Picture, clamp(uv, vec2(0.0005), vec2(0.9995))).rgb; }

void main() {
    if (Misc.y > 1.5) { // for building this: the depth of the picture, packed into its colors
        float d = texture(Depth, texCoord).r * 16777215.0;
        fragColor = vec4(floor(d / 65536.0), floor(mod(d, 65536.0) / 256.0), floor(mod(d, 256.0)), 255.0) / 255.0;
        return;
    }
    if (Misc.y > 0.5) {
        fragColor = texture(Picture, texCoord);
        return;
    }
    float t = Cam.w, mad = Mind.x, hurt = Mind.y;
    vec2 uv = texCoord, mid = uv - 0.5;
    float edge = dot(mid, mid) * 2.0;
    if (More.y > 0.0) {
        // walls that breathe
        uv += vec2(sin(uv.y * 9.0 + t * 0.7) + sin(uv.y * 23.0 - t * 1.1) * 0.4, cos(uv.x * 7.0 + t * 0.6)) * 0.0035 * mad * mad * More.y;
        uv -= mid * (0.012 * mad * (0.5 + 0.5 * sin(t * 1.3))) * More.y;
        if (Misc.w > 0.5) uv += vec2(sin(uv.y * 14.0 + t * 1.7), cos(uv.x * 11.0 + t * 1.4)) * 0.0022 * More.y;
    }
    float split = (0.0007 + 0.0055 * mad * mad + 0.002 * hurt + 0.0012 * Place.x) * More.y;
    vec3 c = look(uv);
    if (More.z > 0.0) {
        // brings out the pixels in the textures, and only there
        vec2 px = Size.zw;
        vec3 n = look(uv + vec2(0, px.y)), s = look(uv - vec2(0, px.y)), e = look(uv + vec2(px.x, 0)), w = look(uv - vec2(px.x, 0));
        vec3 lo = min(c, min(min(n, s), min(e, w))), hi = max(c, max(max(n, s), max(e, w)));
        vec3 k = sqrt(clamp(min(lo, 1.0 - hi) / max(hi, vec3(1e-3)), 0.0, 1.0)) * -0.17 * More.z;
        c = clamp((c + (n + s + e + w) * k) / (1.0 + 4.0 * k), 0.0, 1.0);
    }
    if (split > 0.00002) {
        vec2 o = mid * edge * split * 8.0;
        c.r = mix(c.r, look(uv + o).r, 0.9);
        c.b = mix(c.b, look(uv - o).b, 0.9);
    }
    if (Use.y > 0.0) {
        vec3 g = texture(Glow, uv).rgb * Use.y * (1.0 + 0.15 * Place.x + 0.25 * Place.y);
        c = 1.0 - (1.0 - c) * (1.0 - min(g, vec3(1.0)));
    }

    float l = luma(c);
    // everything has lost its color except blood and fire
    float red = smoothstep(0.03, 0.26, c.r - max(c.g, c.b)), warm = smoothstep(0.10, 0.45, c.r - c.b);
    float keep = mix(0.68, 1.22, max(red, warm * 0.9));
    keep = mix(keep, 0.95, Misc.z * 0.25);
    keep -= 0.30 * mad * (1.0 - red) + 0.25 * hurt * (1.0 - red);
    c = mix(vec3(l), c, clamp(keep, 0.0, 1.2));
    // cold where it is dark, dirty yellow where it is not
    c *= mix(vec3(0.93, 1.00, 1.09), vec3(1.05, 1.0, 0.90), smoothstep(0.04, 0.55, l + warm * 0.3));
    // a film curve: deep blacks, a soft shoulder
    c = clamp(c, 0.0, 1.0);
    c = mix(c, c * c * (3.0 - 2.0 * c), 0.34);
    c += c * (1.0 - c) * 0.30 * (1.0 - smoothstep(0.0, 0.30, l)); // but never so deep that you cannot tell a wall from a door
    c *= 1.0 - 0.14 * Mind.z * (1.0 - smoothstep(0.1, 0.6, l));
    c = mix(c, c * vec3(1.10, 0.80, 0.78), Mind.w * 0.55);
    // the places you wake up in are too bright, too soft and slightly pink
    c = mix(c, pow(c, vec3(0.86)) * vec3(1.05, 0.985, 0.93) + vec3(0.028, 0.018, 0.026), Place.x * 0.75);
    c = mix(c, c * vec3(1.12, 0.93, 0.80), Place.y * 0.7);
    c = mix(c, mix(vec3(luma(c)), c, 0.72) * vec3(0.93, 1.05, 0.95), Place.z * 0.8);

    float pulse = 0.5 + 0.5 * sin(t * 5.2) * sin(t * 2.6);
    float dark = smoothstep(0.12, 1.05, edge * (1.0 + 0.35 * mad + 0.35 * hurt * (0.7 + 0.3 * pulse)));
    c *= 1.0 - dark * More.x * (0.50 + 0.25 * Mind.z) * (1.0 - 0.55 * Place.x);
    c += vec3(0.16, 0.0, 0.0) * hurt * hurt * smoothstep(0.35, 1.0, edge) * (0.55 + 0.45 * pulse);

    // grain, strongest in the middle greys, the way film does it; and a last speck of noise so dark fog has no bands
    float frame = floor(t * 24.0);
    float g = hash12(gl_FragCoord.xy + fract(frame * 0.6180339) * 913.7) + hash12(gl_FragCoord.yx + fract(frame * 0.7548776) * 517.3) - 1.0;
    l = luma(c);
    c += g * Use.w * (0.008 + 0.034 * sqrt(clamp(l * (1.0 - l), 0.0, 1.0)) * (1.0 + 0.8 * mad + 0.7 * Place.x));
    c += (hash12(gl_FragCoord.xy + 71.0) - 0.5) / 255.0;
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
