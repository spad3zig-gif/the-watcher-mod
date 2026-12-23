#version 330 compatibility
uniform sampler2D gtexture;
in vec2 uv;
in vec4 tint;
flat in int water;
layout(location = 0) out vec4 outColor;
void main() {
    vec4 c = texture(gtexture, uv) * vec4(tint.rgb, 1.0);
    if (water == 1) c = vec4(0.45, 0.62, 0.66, 0.4);
    if (c.a < 0.1) discard;
    outColor = c;
}
