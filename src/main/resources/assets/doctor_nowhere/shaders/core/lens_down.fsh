#version 330

uniform sampler2D Picture;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 px = 1.0 / vec2(textureSize(Picture, 0));
    vec3 c = texture(Picture, texCoord).rgb * 4.0;
    for (int i = 0; i < 4; i++) c += texture(Picture, texCoord + vec2((i & 1) * 2 - 1, (i >> 1) * 2 - 1) * px).rgb;
    fragColor = vec4(c / 8.0, 1.0);
}
