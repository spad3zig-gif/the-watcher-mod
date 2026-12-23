#include "/lib/common.glsl"

uniform sampler2D gtexture;
uniform vec4 entityColor;
uniform float alphaTestRef;

in vec2 uv, lm;
in vec4 tint;
in vec3 normal, world;
flat in int kind;

/* RENDERTARGETS: 0,1,2 */
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outLight;
layout(location = 2) out vec4 outNormal;

void main() {
#ifdef TERRAIN
    vec4 c = texture(gtexture, uv) * vec4(tint.rgb, 1.0);
    float open = pow(tint.a, 1.6);
#else
    vec4 c = texture(gtexture, uv) * tint;
    float open = 1.0;
#endif
    if (c.a < max(alphaTestRef, 0.02)) discard;
#ifdef LIVING
    c.rgb = mix(c.rgb, entityColor.rgb, entityColor.a);
#endif
    vec3 n = normalize(normal);
    if (!gl_FrontFacing) n = -n;
    outColor = vec4(toLinear(c.rgb), 1.0);
    outLight = vec4(lm, float(kind) / 255.0, open);
    outNormal = vec4(n * 0.5 + 0.5, 1.0);
}
