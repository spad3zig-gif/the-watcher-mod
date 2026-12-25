#version 330
#moj_import <doctor_nowhere:lens.glsl>

// How much mist is in the way and how much light comes through it. Half size, with how far away each pixel is next to it.
uniform sampler2D Depth;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 uv = (floor(texCoord * Size.xy * 0.5) * 2.0 + 0.5) * Size.zw;
    float d = texture(Depth, uv).r;
    vec3 p = worldAt(uv, d);
    float far = length(p), away = clamp(log2(far + 1.0) / 10.0, 0.0, 1.0) * 255.0, thick = 0.0, light = 0.0;
    vec3 dir = p / max(far, 1e-4);
    float grain = gradientNoise(gl_FragCoord.xy + fract(Cam.w * 7.0) * 61.0);

    if (Mist.x > 0.0) {
        float end = min(d >= 1.0 ? 72.0 : far, 72.0), left = 1.0;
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
    }

    if (Use.z > 0.0 && Sun.w > 0.02) {
        vec4 s = ViewProj * vec4(Sun.xyz * 500.0, 1.0);
        if (s.w > 0.0) {
            vec2 at = s.xy / s.w * 0.5 + 0.5, stepTo = (at - uv) / 26.0;
            float near = exp(-dot((uv - at) * vec2(Size.x / Size.y, 1.0), (uv - at) * vec2(Size.x / Size.y, 1.0)) * 1.7);
            if (near > 0.01) {
                float open = 0.0;
                vec2 q = uv + stepTo * grain;
                for (int i = 0; i < 25; i++) {
                    if (q.x > 0.0 && q.y > 0.0 && q.x < 1.0 && q.y < 1.0 && texture(Depth, q).r >= 1.0) open += 1.0 - float(i) / 40.0;
                    q += stepTo;
                }
                light = min(1.0, (open / 18.0) * near * Use.z * 0.70);
            }
        }
    }
    fragColor = vec4(thick, light, floor(away) / 255.0, fract(away));
}
