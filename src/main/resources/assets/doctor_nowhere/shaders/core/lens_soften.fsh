#version 330
#moj_import <doctor_nowhere:lens.glsl>

// Takes the grain out of the corner shadows without letting them run over edges.
uniform sampler2D Corners;

in vec2 texCoord;
out vec4 fragColor;

float farOf(vec4 c) { return c.b * 255.0 + c.a; }

void main() {
    vec2 px = Size.zw * 2.0;
    vec4 mid = texture(Corners, texCoord);
    float z = farOf(mid), total = 0.0;
    vec2 sum = vec2(0.0);
    for (int x = -2; x < 2; x++) for (int y = -2; y < 2; y++) {
        vec4 c = texture(Corners, texCoord + vec2(x, y) * px);
        float w = max(0.001, 1.0 - abs(farOf(c) - z) * 1.4);
        sum += c.rg * w;
        total += w;
    }
    fragColor = vec4(sum / total, mid.ba);
}
