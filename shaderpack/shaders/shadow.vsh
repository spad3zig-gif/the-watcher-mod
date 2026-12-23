#version 330 compatibility
#include "/lib/common.glsl"
in vec2 mc_Entity;
in vec2 mc_midTexCoord;
out vec2 uv;
out vec4 tint;
flat out int water;
void main() {
    uv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    tint = gl_Color;
    int id = int(mc_Entity.x + 0.5);
    water = id == 10021 ? 1 : 0;
    vec4 p = gl_ModelViewProjectionMatrix * gl_Vertex;
    float k = length(p.xy) * 0.88 + 0.12;
    gl_Position = vec4(p.xy / k, p.z * 0.25, 1.0);
}
