#version 330
#moj_import <doctor_nowhere:lens.glsl>

// The last step: glow, color, and how whoever is looking feels about it.
uniform sampler2D Picture;
uniform sampler2D Glow;
uniform sampler2D Depth;

in vec2 texCoord;
out vec4 fragColor;

vec3 look(vec2 uv) { return texture(Picture, clamp(uv, vec2(0.0005), vec2(0.9995))).rgb; }

// ---------------------------------------------------------------- an old tape

const mat3 FROM_YIQ = mat3(1.0, 1.0, 1.0, 0.956, -0.272, -1.106, 0.621, -0.647, 1.703);

float rowNoise(float row, float seed) { return hash12(vec2(row * 1.37 + 3.1, seed * 7.13 + 0.7)); }

float smoothRow(float y, float seed) {
    float i = floor(y), f = fract(y);
    return mix(rowNoise(i, seed), rowNoise(i + 1.0, seed), f * f * (3.0 - 2.0 * f));
}

// where the head reads this spot of the tape from
vec2 tapeAt(vec2 uv, float t, float bad, out float torn) {
    float field = floor(t * 30.0), row = floor(uv.y * 240.0);
    vec2 mid = uv - 0.5;
    // a cheap wide lens
    uv = 0.5 + mid * (0.955 + 0.105 * dot(mid, mid) * 2.0);
    // no line starts exactly where the one before it did
    float x = (rowNoise(row, field) - 0.5) * (0.0011 + 0.004 * bad);
    x += (smoothRow(uv.y * 5.0 + t * 0.9, 3.0) - 0.5) * (0.0022 + 0.010 * bad);
    // the band that wanders up the picture
    float band = fract(-t * 0.083 + 0.31 * sin(t * 0.11)), d = abs(uv.y - band);
    float in_ = smoothstep(0.035 + 0.05 * bad, 0.0, d);
    x += in_ * (smoothRow(uv.y * 90.0, field) - 0.35) * (0.010 + 0.05 * bad);
    // whole pieces of it slip
    float piece = floor(uv.y * (6.0 + 9.0 * rowNoise(2.0, floor(t * 7.0))));
    float slip = step(1.0 - 0.45 * bad * bad, rowNoise(piece, floor(t * 11.0)));
    x += slip * (rowNoise(piece, field) - 0.5) * 0.16 * bad;
    // where the two heads change over
    float foot = smoothstep(0.026, 0.0, uv.y);
    x += foot * (0.035 + 0.05 * rowNoise(row, field)) * (0.6 + 0.4 * sin(t * 3.0));
    // it loses the picture altogether for a moment
    uv.y += step(0.93, bad) * (rowNoise(9.0, floor(t * 9.0)) - 0.5) * 0.22;
    torn = clamp(in_ * (0.35 + 0.65 * bad) + slip * bad * 0.5 + foot, 0.0, 1.0);
    return vec2(uv.x + x, uv.y);
}

vec3 tape(vec2 screen, float t) {
    float bad = Tape.y, torn, much = Tape.x;
    vec2 uv = mix(screen, tapeAt(screen, t, bad, torn), much);
    if (uv.y < 0.0 || uv.y > 1.0) uv.y = fract(uv.y);
    // sharp enough for shapes, never for letters: about 300 lines, and less while it looks for the focus
    float soft = 1.0 / 460.0 + Tape.w * 0.0075, up = 1.0 / 420.0 * 0.5 + Tape.w * 0.0095;
    float y = 0.0;
    for (int i = -2; i <= 2; i++) {
        float w = i == 0 ? 0.34 : abs(i) == 1 ? 0.22 : 0.11;
        vec3 a = look(uv + vec2(float(i) * soft * 0.62, (i & 1) == 0 ? up : -up));
        y += dot(a, vec3(0.299, 0.587, 0.114)) * w;
    }
    // the edges it has drawn itself, to look sharper in the shop
    float left = dot(look(uv - vec2(0.0052, 0.0)), vec3(0.299, 0.587, 0.114));
    y += (y - left) * 0.34 * (1.0 - Tape.w);
    // the color comes late and runs
    vec3 late = vec3(0.0);
    for (int i = 0; i < 6; i++) late += look(uv + vec2(-0.0125 + float(i) * 0.0034, 0.0016 * float((i & 1) * 2 - 1)));
    late /= 6.0;
    vec2 iq = vec2(dot(late, vec3(0.596, -0.274, -0.322)), dot(late, vec3(0.211, -0.523, 0.312)));
    // what is bright burns out and leaks
    vec3 g = texture(Glow, uv).rgb;
    y += dot(g, vec3(0.299, 0.587, 0.114)) * 0.42;
    // the automatic exposure is never quite there
    y *= 1.0 + 0.07 * sin(t * 0.63) * sin(t * 0.41 + 1.0) + 0.05 * (hash12(vec2(floor(t * 30.0), 5.0)) - 0.5);
    y = pow(max(y, 0.0), 0.80) * 1.06 + 0.040; // turned up as far as it goes, like all of them
    y = y > 0.72 ? 0.72 + (y - 0.72) * 0.62 : y;
    // noise: big soft grains in the brightness, bigger ones in the color
    float field = floor(t * 30.0);
    vec2 cell = floor(screen * vec2(Size.x / Size.y * 300.0, 300.0));
    float n = hash12(cell + fract(field * 0.618) * 811.0) + hash12(cell * vec2(0.5, 1.0) + fract(field * 0.754) * 433.0) - 1.0;
    y += n * (0.040 + 0.045 * (1.0 - smoothstep(0.0, 0.35, y)) + 0.16 * bad + 0.35 * torn) * Use.w;
    vec2 blot = floor(screen * vec2(Size.x / Size.y * 60.0, 90.0));
    iq += (vec2(hash12(blot + fract(field * 0.37) * 97.0), hash12(blot + fract(field * 0.73) * 61.0)) - 0.5) * (0.035 + 0.12 * bad) * Use.w;
    iq = mix(iq, iq * 0.2, clamp(torn * 0.9 + bad * 0.35, 0.0, 1.0));
    vec3 c = FROM_YIQ * vec3(y, iq * 0.86 + vec2(0.020, -0.012)); // yellow, and a little green
    // dust on the tape: short white scratches
    float line = floor(screen.y * 240.0), at = hash12(vec2(line, field * 1.7)), len = 0.02 + 0.09 * hash12(vec2(line, field * 2.3));
    if (at > 0.9975 - 0.02 * bad - 0.03 * torn) {
        float x0 = hash12(vec2(line * 3.1, field)), k = (screen.x - x0) / len;
        if (k > 0.0 && k < 1.0) c += (1.0 - k) * 0.65;
    }
    // two half pictures, one after the other
    c *= 1.0 - 0.075 * step(0.5, fract(gl_FragCoord.y / Size.y * 240.0 + 0.5 * mod(field, 2.0)));
    // nothing but snow
    float snow = smoothstep(0.80, 1.0, bad);
    c = mix(c, vec3(hash12(cell * 1.3 + fract(field * 0.91) * 377.0)) * 0.75, snow * 0.8);
    float e = dot(screen - 0.5, screen - 0.5) * 2.0;
    c *= 1.0 - smoothstep(0.30, 1.05, e) * 0.62;
    if (Tape.z > 0.5) { // as wide as televisions used to be
        float wide = Size.y * 4.0 / 3.0 / Size.x * 0.5, off = abs(screen.x - 0.5);
        c *= 1.0 - smoothstep(wide - 0.002, wide + 0.001, off);
    }
    return c;
}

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
    if (Tape.x > 0.98) {
        vec3 c = tape(texCoord, t);
        vec2 m = texCoord - 0.5;
        c += vec3(0.16, 0.0, 0.0) * hurt * hurt * smoothstep(0.35, 1.0, dot(m, m) * 2.0);
        fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
        return;
    }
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

    if (abs(Eyes.x - 1.0) > 0.004) { // not used to it yet
        float over = max(0.0, Eyes.x - 1.0);
        c = c * Eyes.x + over * 0.02 * smoothstep(0.02, 0.25, luma(c));
        c = c / (1.0 + over * 0.45 * luma(c));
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
    // the hour and the weather
    float shade = 1.0 - smoothstep(0.04, 0.55, l);
    c = mix(c, c * mix(vec3(1.05, 1.0, 0.95), vec3(0.80, 0.96, 1.24), shade) + vec3(0.004, 0.010, 0.020), Hour.x * 0.85);
    c = mix(c, c * mix(vec3(1.13, 1.01, 0.82), vec3(1.02, 0.97, 0.93), shade) + vec3(0.018, 0.011, 0.002), Hour.y * 0.75);
    c = mix(c, mix(vec3(luma(c)), c, 0.55) * vec3(0.90, 0.985, 1.06), Hour.z * 0.8);
    c *= mix(vec3(1.0), vec3(0.76, 0.86, 0.84), Hour.w * 0.8);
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
