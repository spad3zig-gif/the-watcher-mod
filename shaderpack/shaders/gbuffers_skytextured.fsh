#version 330 compatibility
uniform sampler2D gtexture;
uniform int renderStage;
in vec2 uv;
in vec4 tint;
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 outColor;
void main() {
    vec4 c = texture(gtexture, uv) * tint;
    outColor = vec4(pow(c.rgb, vec3(2.2)) * (renderStage == MC_RENDER_STAGE_SUN ? 9.0 : 1.5), c.a);
}
