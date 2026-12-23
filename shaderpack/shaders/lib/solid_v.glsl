#include "/lib/common.glsl"

out vec2 uv, lm;
out vec4 tint;
out vec3 normal, world;
flat out int kind;
#ifdef TERRAIN
in vec2 mc_Entity;
in vec2 mc_midTexCoord;
#endif

void main() {
    uv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    lm = clamp((gl_TextureMatrix[1] * gl_MultiTexCoord1).xy * 1.0323 - 0.0323, 0.0, 1.0);
    tint = gl_Color;
    normal = normalize(mat3(gbufferModelViewInverse) * (gl_NormalMatrix * gl_Normal));
    world = (gbufferModelViewInverse * (gl_ModelViewMatrix * gl_Vertex)).xyz;
    kind = KIND;
#ifdef TERRAIN
    int id = int(mc_Entity.x + 0.5);
    if (id > 10000) kind = id - 10000;
#ifdef WAVING
    if (kind == 11 || kind == 12) {
        vec3 at = world + cameraPosition;
        float gust = 0.35 + 0.65 * noise2(at.xz * 0.045 + frameTimeCounter * 0.35) + 0.8 * rainStrength;
        float k = (kind == 11 ? (uv.y < mc_midTexCoord.y ? 0.10 : 0.0) : 0.028) * gust * lm.y;
        world.xz += vec2(sin(frameTimeCounter * 2.1 + at.x * 1.3 + at.z * 0.7), cos(frameTimeCounter * 1.7 + at.z * 1.1 + at.y * 0.6)) * k;
    }
#endif
    gl_Position = gl_ProjectionMatrix * (gbufferModelView * vec4(world, 1.0));
#else
    gl_Position = ftransform();
#endif
}
