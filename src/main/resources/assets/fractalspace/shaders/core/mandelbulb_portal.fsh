#version 150 core

in vec2 vUv;
in vec3 vWorldPosition;
in float vDistance;
in float vFacing;

uniform int uDepth;
uniform float uTime;
uniform sampler2D uPortalScene;
uniform int uHasPortalScene;

out vec4 fragColor;

vec3 powerEight(vec3 z, float radius) {
    float theta = acos(clamp(z.z / max(radius, 1.0e-6), -1.0, 1.0));
    float phi = atan(z.y, z.x);
    float r8 = pow(radius, 8.0);
    float theta8 = theta * 8.0;
    float phi8 = phi * 8.0;
    return r8 * vec3(sin(theta8) * cos(phi8), sin(theta8) * sin(phi8), cos(theta8));
}

void main() {
    float level = float(uDepth);
    float zoom = pow(2.15, mod(level, 6.0));
    vec2 worldPhase = vWorldPosition.xz * 0.013 + vWorldPosition.y * vec2(0.007, -0.009);
    vec2 c2 = (vUv - 0.5) * (2.65 / zoom) + 0.24 * vec2(cos(level * 0.61), sin(level * 0.61));
    c2 += 0.045 * vec2(sin(worldPhase.x), cos(worldPhase.y));
    vec3 c = vec3(c2, 0.20 + 0.16 * sin(uTime * 0.22 + level * 0.7));
    vec3 z = vec3(0.0);
    float orbit = 4.0;
    int escapedAt = 10;

    for (int i = 0; i < 10; i++) {
        float radius = length(z);
        if (radius > 2.0) {
            escapedAt = i;
            break;
        }
        if (radius < 1.0e-5) {
            z = c;
        } else {
            z = powerEight(z, radius) + c;
        }
        orbit = min(orbit, min(abs(z.x), min(abs(z.y), abs(z.z))));
    }

    float smoothValue = float(escapedAt) / 10.0;
    float vein = exp(-42.0 * orbit);
    vec3 deepBlue = vec3(0.025, 0.045, 0.18);
    vec3 amethyst = vec3(0.52, 0.12, 0.86);
    vec3 cyan = vec3(0.08, 0.78, 0.84);
    vec3 gold = vec3(1.0, 0.58, 0.19);
    vec3 fractalColor = mix(deepBlue, amethyst, smoothstep(0.12, 0.52, smoothValue));
    fractalColor = mix(fractalColor, cyan, smoothstep(0.48, 0.84, smoothValue));
    fractalColor = mix(fractalColor, gold, vein * (0.30 + 0.20 * sin(level)));
    vec3 sceneColor = uHasPortalScene != 0 ? texture(uPortalScene, clamp(vUv, 0.001, 0.999)).rgb
            : fractalColor;
    float patternMix = clamp(0.12 + vein * 0.38, 0.12, 0.58);
    vec3 color = mix(sceneColor, fractalColor, patternMix);
    color *= 0.72 + 0.28 * vFacing;
    color *= 0.90 + 0.10 * sin(uTime * 0.8 + vWorldPosition.y * 0.035);
    fragColor = vec4(color, 0.96);
}
