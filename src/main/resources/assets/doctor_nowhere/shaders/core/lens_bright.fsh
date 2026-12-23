#version 330
#moj_import <doctor_nowhere:lens.glsl>

// What is bright enough to glow: fire, lamps, gunfire, the moon. A white wall in daylight is not.
uniform sampler2D Picture;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 px = Size.zw;
    vec3 sum = vec3(0.0);
    float total = 0.0;
    for (int i = 0; i < 4; i++) {
        vec2 q = texCoord + vec2((i & 1) * 2 - 1, (i >> 1) * 2 - 1) * px;
        vec4 seen = texture(Picture, q);
        vec3 c = seen.rgb;
        float l = max(c.r, max(c.g, c.b)), floor0 = mix(mix(0.46, 0.80, Place.x), 0.90, Misc.z * (1.0 - Place.x * 0.1));
        float warm = clamp((c.r - c.b) * 2.2, 0.0, 1.0);
        float k = smoothstep(floor0 - warm * 0.10, floor0 + 0.34, l);
        k *= mix(mix(0.8, 0.12, Misc.z), 1.0, seen.a); // the mist step marks the sky in the last channel
        k *= 1.0 + warm * 0.9 * (1.0 - Misc.z * 0.7); // fire reaches further than anything else
        float w = 1.0 / (1.0 + l * k);
        sum += c * k * w;
        total += w;
    }
    fragColor = vec4(sum / total, 1.0);
}
