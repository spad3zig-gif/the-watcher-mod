uniform sampler2D shadowtex0, shadowtex1, shadowcolor0;

vec3 bend(vec3 p) {
    float k = length(p.xy) * 0.88 + 0.12;
    return vec3(p.xy / k, p.z * 0.25);
}

vec3 shadowSpace(vec3 world) {
    vec4 p = shadowProjection * vec4((shadowModelView * vec4(world, 1.0)).xyz, 1.0);
    return p.xyz;
}

vec3 oneShadow(vec3 q) {
    if (texture(shadowtex0, q.xy).r >= q.z) return vec3(1.0);
    if (texture(shadowtex1, q.xy).r < q.z) return vec3(0.0);
    vec4 glass = texture(shadowcolor0, q.xy); // stained glass and water let their own color through
    return toLinear(glass.rgb) * (1.0 - glass.a * 0.6);
}

// Soft where it is far from what casts it. n is the way the surface faces.
vec3 shadowAt(vec3 world, vec3 n, float turn) {
    float dist = length(world.xz);
    if (dist > shadowDistance) return vec3(1.0);
    vec3 p = shadowSpace(world + n * (0.05 + dist * 0.0022));
    float k = length(p.xy) * 0.88 + 0.12;
    vec3 q = bend(p) * 0.5 + 0.5;
    q.z -= 0.00035 * k + 0.6 / float(shadowMapResolution) * k * 0.25;
    float blocker = 0.0, found = 0.0;
    for (int i = 0; i < 4; i++) {
        float a = turn + float(i) * 1.5708;
        float d = texture(shadowtex1, q.xy + vec2(cos(a), sin(a)) * 0.0022 / k).r;
        if (d < q.z) { blocker += q.z - d; found += 1.0; }
    }
    float soft = found > 0.0 ? clamp(blocker / found * 0.09, 0.00035, 0.0036) : 0.0004;
    vec3 sum = vec3(0.0);
    for (int i = 0; i < SHADOW_SAMPLES; i++) {
        float r = sqrt((float(i) + 0.5) / float(SHADOW_SAMPLES)), a = turn + float(i) * 2.39996;
        sum += oneShadow(vec3(q.xy + vec2(cos(a), sin(a)) * r * soft / k, q.z));
    }
    return mix(sum / float(SHADOW_SAMPLES), vec3(1.0), smoothstep(shadowDistance * 0.82, shadowDistance, dist));
}

float airShadow(vec3 world) {
    vec3 q = bend(shadowSpace(world)) * 0.5 + 0.5;
    if (any(lessThan(q.xy, vec2(0.0))) || any(greaterThan(q.xy, vec2(1.0)))) return 1.0;
    return step(q.z - 0.0003, texture(shadowtex1, q.xy).r);
}
