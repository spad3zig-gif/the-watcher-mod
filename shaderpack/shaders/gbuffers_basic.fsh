#version 330 compatibility
in vec4 tint;
/* RENDERTARGETS: 0,1 */
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outLight;
void main() {
    outColor = vec4(pow(tint.rgb, vec3(2.2)), tint.a);
    outLight = vec4(0.0, 0.0, 31.0 / 255.0, 1.0);
}
