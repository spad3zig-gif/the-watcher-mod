#version 330

uniform sampler2D Picture;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 px = 1.0 / vec2(textureSize(Picture, 0));
    vec3 c = vec3(0.0);
    for (int i = 0; i < 4; i++) {
        vec2 o = vec2((i & 1) * 2 - 1, (i >> 1) * 2 - 1);
        c += texture(Picture, texCoord + o * px * 0.5).rgb * 2.0;
        c += texture(Picture, texCoord + vec2(o.x * float(1 - (i >> 1)), o.x * float(i >> 1)) * px).rgb;
    }
    fragColor = vec4(c / 12.0 * 0.85, 1.0);
}
