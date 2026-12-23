#version 330 compatibility
#include "/lib/common.glsl"

// What is bright enough to glow.
uniform sampler2D colortex0;
const bool colortex0MipmapEnabled = true;
in vec2 uv;
/* RENDERTARGETS: 3 */
layout(location = 0) out vec4 outGlow;

void main() {
    vec3 c = min(textureLod(colortex0, uv, 2.0).rgb, vec3(16.0));
    outGlow = vec4(c * smoothstep(0.45, 2.2, max(c.r, max(c.g, c.b))) + c * 0.04, 1.0);
}
