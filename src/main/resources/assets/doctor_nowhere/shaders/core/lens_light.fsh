#version 330

// The light itself: 16 steps of lamp light across, 16 steps of sky light up. Written from nothing every frame, so the
// brightness slider and anything else that turns the dark off has nothing to hold on to.
layout(std140) uniform Light {
    vec4 Lamp;    // color of lamps and fire, strength
    vec4 SkyLight;// color of the sky, strength
    vec4 Floor;   // what is left with no light at all, how much the place glows by itself
    vec4 Extra;   // night vision, the darkness effect, the eye is open, brightness slider
};

in vec2 texCoord;
out vec4 fragColor;

float luma3(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

float curve(float level) { return level / (4.0 - 3.0 * level); }

void main() {
    float lampLevel = clamp(floor(texCoord.x * 16.0) / 15.0, 0.0, 1.0), skyLevel = clamp(floor(texCoord.y * 16.0) / 15.0, 0.0, 1.0);
    float lamp = curve(lampLevel) * Lamp.w, sky = curve(skyLevel) * SkyLight.w;
    // near a flame nearly white, at the edge of its reach a deep dirty orange
    vec3 lampColor = mix(Lamp.rgb * vec3(1.0, 0.66, 0.40), mix(Lamp.rgb, vec3(1.0), 0.18), smoothstep(0.15, 1.0, lampLevel));
    vec3 c = Floor.rgb + lampColor * lamp + SkyLight.rgb * sky;
    c = mix(c, vec3(1.0), Floor.w);
    c = mix(c, c * vec3(1.0, 0.30, 0.26), Extra.z * 0.55 * skyLevel * (1.0 - min(1.0, lamp)));
    // eyes that have been in the dark a while: a little more shape, never daylight
    c += (vec3(0.05, 0.062, 0.075) * Extra.x + vec3(0.016) * Extra.w) * (1.0 - min(1.0, luma3(c) * 3.0));
    c = max(vec3(0.0), c - Extra.y);
    // soft shoulder instead of a hard cut where lamp and sky meet
    c = c / (1.0 + max(vec3(0.0), c - 0.85) * 0.75);
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
