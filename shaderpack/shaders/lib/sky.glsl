// The parts of the sky the game does not draw: low clouds, and the haze where it meets the land.
float cloudShape(vec2 p, float closed) {
    vec2 w = vec2(frameTimeCounter * 0.010, frameTimeCounter * 0.004);
    float n = noise2(p + w) * 0.5 + noise2(p * 2.1 + w * 1.7 + 7.0) * 0.27 + noise2(p * 4.6 + w * 2.6) * 0.15 + noise2(p * 9.7 + w * 3.9) * 0.08;
    return smoothstep(mix(0.50, 0.24, closed), mix(0.86, 0.62, closed), n);
}

vec3 withClouds(vec3 sky, vec3 dir, Heaven h) {
    if (!hasSkylight || dir.y < 0.015) return sky;
    float closed = max(0.42, h.gray);
    vec2 p = dir.xz / (dir.y + 0.10) * 1.5 + cameraPosition.xz * 0.0009;
    float c = cloudShape(p, closed), under = cloudShape(p + h.toLight.xz * 0.16, closed);
    float toward = pow(max(0.0, dot(dir, h.toLight)), 6.0);
    vec3 color = h.sky * mix(1.05, 0.42, under) + h.light * (0.16 + 0.55 * toward) * exp(-under * 2.4);
    return mix(sky, color, c * smoothstep(0.015, 0.22, dir.y) * 0.93);
}

vec3 haze(vec3 dir, Heaven h) {
    float toward = pow(max(0.0, dot(dir, h.toLight)), 5.0);
    return h.sky * 0.92 + h.light * (0.020 + 0.24 * toward);
}
