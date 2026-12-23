#version 330 compatibility
uniform int renderStage;
in vec4 tint;
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 outColor;
void main() {
    // the sky itself is made later; here only the stars are kept
    if (renderStage != MC_RENDER_STAGE_STARS) discard;
    outColor = vec4(tint.rgb * tint.a * 0.55, 1.0);
}
