#version 330
#moj_import <doctor_nowhere:lens.glsl>

// The world before the hand is drawn: corner shadows, mist lying on the ground, light coming through it.
uniform sampler2D Picture;
uniform sampler2D Depth;
uniform sampler2D Corners;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec3 c = texture(Picture, texCoord).rgb;
    float d = texture(Depth, texCoord).r;
    vec3 p = worldAt(texCoord, d);
    float far = length(p);
    vec3 dir = p / max(far, 1e-4);
    bool sky = d >= 1.0;
    float clear = sky ? 0.0 : exp(-pow(far / max(Fog.w * 0.8, 1.0), 2.0));

    if (Use.x > 0.0 && !sky) {
        vec2 half2 = Size.xy * 0.5, px = 1.0 / half2, base = (floor(texCoord * half2 - 0.5) + 0.5) * px, f = fract(texCoord * half2 - 0.5);
        float z = log2(far + 1.0) / 10.0 * 255.0, total = 0.0;
        vec2 sum = vec2(0.0);
        for (int i = 0; i < 4; i++) {
            vec2 o = vec2(i & 1, i >> 1);
            vec4 s = texture(Corners, base + o * px);
            float w = (0.02 + mix(1.0 - f.x, f.x, o.x) * mix(1.0 - f.y, f.y, o.y)) * max(0.002, 1.0 - abs(s.b * 255.0 + s.a - z) * 1.6);
            sum += s.rg * w;
            total += w;
        }
        sum /= total;
        float open = mix(1.0, pow(sum.x, 1.35), Use.x * clear);
        // bright things bounce a little light back into their own corners
        c *= mix(vec3(open), vec3(1.0), c * 0.35 * (1.0 - open));
        c *= 1.0 - (1.0 - sum.y) * 0.34 * clamp(Sun.w, 0.0, 1.0) * clear * (1.0 - Place.w * 0.7);
    }

    float grain = gradientNoise(gl_FragCoord.xy + fract(Cam.w * 7.0) * 61.0);
    float toward = max(0.0, dot(dir, Sun.xyz));
    vec3 glow = SunColor.rgb * Sun.w * (0.10 + 0.55 * pow(toward, 8.0));

    if (Mist.x > 0.0) {
        float end = min(sky ? 72.0 : far, 72.0), thick = 0.0, left = 1.0;
        const int STEPS = 11;
        vec3 wind = vec3(Mist.w, 0.0, Mist.w * 0.6);
        for (int i = 0; i < STEPS; i++) {
            // steps grow with distance, so the mist round your feet is as detailed as it needs to be
            float a = (float(i) + grain) / float(STEPS), t = end * a * a, dt = end * 2.0 * a / float(STEPS);
            vec3 q = Cam.xyz + dir * t;
            float up = q.y - Mist.y;
            float low = up > 0.0 ? exp(-up * Mist.z) : exp(up * 0.10);
            float wisps = noise3(q * vec3(0.085, 0.16, 0.085) + wind) * 0.65 + noise3(q * vec3(0.27, 0.42, 0.27) + wind * 1.9) * 0.35;
            left *= exp(-Mist.x * low * smoothstep(0.24, 0.86, wisps) * smoothstep(0.6, 3.5, t) * dt);
        }
        thick = min(1.0 - left, 0.86);
        c = mix(c, Fog.rgb * 1.12 + glow * 0.35 + vec3(0.017, 0.022, 0.030) * (1.0 - Misc.z), thick);
    }

    if (Use.z > 0.0 && Sun.w > 0.02) {
        vec4 s = ViewProj * vec4(Sun.xyz * 500.0, 1.0);
        if (s.w > 0.0) {
            vec2 at = s.xy / s.w * 0.5 + 0.5, stepTo = (at - texCoord) / 26.0;
            float near = exp(-dot((texCoord - at) * vec2(Size.x / Size.y, 1.0), (texCoord - at) * vec2(Size.x / Size.y, 1.0)) * 1.7);
            if (near > 0.01) {
                float open = 0.0;
                vec2 q = texCoord + stepTo * grain;
                for (int i = 0; i < 25; i++) {
                    if (q.x > 0.0 && q.y > 0.0 && q.x < 1.0 && q.y < 1.0 && texture(Depth, q).r >= 1.0) open += 1.0 - float(i) / 40.0;
                    q += stepTo;
                }
                c += SunColor.rgb * (open / 18.0) * near * Use.z * Sun.w * (1.0 - c * 0.7) * 0.42;
            }
        }
    }
    fragColor = vec4(c, sky ? 0.0 : 1.0);
}
