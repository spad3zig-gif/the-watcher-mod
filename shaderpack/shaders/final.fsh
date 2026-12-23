#version 330 compatibility
#include "/lib/common.glsl"

// From light to picture. The mod adds the color of the film and the grain after this.
uniform sampler2D colortex0, colortex3;
in vec2 uv;
layout(location = 0) out vec4 outColor;

vec3 film(vec3 x) { return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0); }

void main() {
    vec3 c = texture(colortex0, uv).rgb;
    vec2 at = clamp(uv * 0.25, vec2(0.0), vec2(0.25) - 1.0 / vec2(viewWidth, viewHeight));
    vec3 g = texture(colortex3, at).rgb;
    c = c * (1.0 - 0.10 * GLOW_STRENGTH) + g * 0.34 * GLOW_STRENGTH;
    float l = luma(c);
    // eyes lose color before they lose shape
    c = mix(c, vec3(l) * vec3(0.72, 0.95, 1.30), 0.55 * (1.0 - smoothstep(0.002, 0.045, l)));
    float up = float(eyeBrightnessSmooth.y) / 240.0;
    // eyes get used to the light, but only so far
    vec3 sun = normalize(mat3(gbufferModelViewInverse) * sunPosition);
    float bright = smoothstep(-0.05, 0.25, sun.y) * up * (1.0 - 0.35 * rainStrength) * (hasSkylight ? 1.0 : 0.0);
    c = toScreen(film(c * mix(1.30, 0.66, bright)));
    c += (hash12(gl_FragCoord.xy + fract(frameTimeCounter) * 61.0) - 0.5) / 255.0;
    outColor = vec4(c, 1.0);
}
