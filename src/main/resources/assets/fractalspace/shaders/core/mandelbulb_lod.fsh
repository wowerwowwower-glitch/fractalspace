#version 150 core

in vec3 vColor;
in vec3 vWorldPosition;
in float vDistance;

uniform float uDetailRadius;

out vec4 fragColor;

void main() {
    // Vanilla chunk meshes provide the full-resolution blocks inside this radius.
    if (vDistance < uDetailRadius) discard;

    // Coarse LOD cells retain a mineral surface instead of becoming flat,
    // concentric bands. The low-cost 3D vein/noise field is world anchored, so
    // it stays aligned while the camera moves between detailed and LOD meshes.
    vec3 p = vWorldPosition;
    float veinPhase = 0.041 * p.x + 0.037 * p.z
            + 0.62 * sin(0.053 * p.y + 0.021 * p.z)
            + 0.38 * sin(0.047 * p.x - 0.039 * p.y);
    float vein = pow(1.0 - abs(sin(veinPhase)), 10.0);
    float grain = sin(dot(floor(p * 0.31), vec3(1.7, 2.3, 2.9)));
    float lighting = 0.90 + 0.075 * grain + 0.19 * vein;
    vec3 color = vColor * lighting + vec3(0.055, 0.035, 0.12) * vein;
    fragColor = vec4(color, 1.0);
}
