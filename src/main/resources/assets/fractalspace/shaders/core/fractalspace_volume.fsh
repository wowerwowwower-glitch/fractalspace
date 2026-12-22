#version 150 core

in vec2 vUv;
out vec4 fragColor;

uniform vec2 uResolution;
uniform vec3 uCameraOrigin;   // volume-local Mandelbulb coordinates
uniform vec3 uCameraRight;    // camera basis expressed in volume-local coordinates
uniform vec3 uCameraUp;
uniform vec3 uCameraForward;
uniform float uAspect;
uniform float uTanHalfFov;
uniform float uVolumeRadius;  // world blocks per Mandelbulb parameter unit
uniform float uNearPlane;
uniform float uFarPlane;
uniform int uMaxSteps;
uniform int uIterations;
uniform float uStepSafety;

const float POWER = 8.0;
const float BAILOUT = 2.0;
const float BOUND_RADIUS = 1.90;
const float INSIDE_STEP = 0.006;
const float CHAMBER_RADIUS = 0.72;
const float TUNNEL_RADIUS = 0.44;

struct FieldSample {
    float escaped;
    float distanceEstimate;
    float iterations;
    float trap;
    float smoothPotential;
};

FieldSample mandelbulb(vec3 c) {
    vec3 z = vec3(0.0);
    float dr = 1.0;
    float r = 0.0;
    float trap = 1e6;
    float escaped = 0.0;
    float used = float(uIterations);

    for (int i = 0; i < 32; ++i) {
        if (i >= uIterations) break;
        r = length(z);
        if (i > 0) trap = min(trap, min(abs(z.x), min(abs(z.y), abs(z.z))));
        if (r > BAILOUT) {
            escaped = 1.0;
            float lr = log(max(r, 1.000001));
            used = float(i) + 1.0 - log(max(lr, 1e-7)) / log(POWER);
            break;
        }
        if (r < 1e-12) {
            z = c;
            dr = 1.0;
            continue;
        }
        float theta = acos(clamp(z.z / r, -1.0, 1.0));
        float phi = atan(z.y, z.x);
        dr = POWER * pow(r, POWER - 1.0) * dr + 1.0;
        float zr = pow(r, POWER);
        theta *= POWER;
        phi *= POWER;
        z = zr * vec3(sin(theta) * cos(phi), sin(theta) * sin(phi), cos(theta)) + c;
    }

    FieldSample s;
    s.escaped = escaped;
    s.distanceEstimate = escaped > 0.5
        ? 0.5 * log(max(r, 1.000001)) * r / max(dr, 1e-12)
        : 0.0;
    s.iterations = clamp(used, 0.0, float(uIterations));
    s.trap = trap < 1e5 ? trap : 0.0;
    s.smoothPotential = s.iterations;
    return s;
}

float potential(vec3 p) {
    FieldSample f = mandelbulb(p);
    if (f.escaped < 0.5) {
        float chamber = length(p) - CHAMBER_RADIUS;
        float z = clamp(p.z, 0.10, 2.10);
        float tunnel = length(p - vec3(0.0, 0.0, z)) - TUNNEL_RADIUS;
        float cavity = min(chamber, tunnel);
        if (cavity < 0.08) return cavity;
    }
    return f.smoothPotential;
}

float cavityDistance(vec3 p) {
    float chamber = length(p) - CHAMBER_RADIUS;
    float z = clamp(p.z, 0.10, 2.10);
    float tunnel = length(p - vec3(0.0, 0.0, z)) - TUNNEL_RADIUS;
    return min(chamber, tunnel);
}

bool solidAt(vec3 p, FieldSample f) {
    return f.escaped < 0.5 && cavityDistance(p) >= 0.0;
}

vec3 estimateNormal(vec3 p, float e) {
    vec3 e1 = vec3( 1.0, -1.0, -1.0);
    vec3 e2 = vec3(-1.0, -1.0,  1.0);
    vec3 e3 = vec3(-1.0,  1.0, -1.0);
    vec3 e4 = vec3( 1.0,  1.0,  1.0);
    vec3 g = potential(p + e1 * e) * e1
           + potential(p + e2 * e) * e2
           + potential(p + e3 * e) * e3
           + potential(p + e4 * e) * e4;
    vec3 n = -normalize(g + vec3(1e-12, 0.0, 0.0));
    return n;
}

vec3 shade(FieldSample f, vec3 p, vec3 n, vec3 ray) {
    float a = exp(-f.trap * 1.8);
    float b = exp(-f.trap * 4.3);
    float bands = 0.5 + 0.5 * sin(f.iterations * 0.43 + a * 3.0);
    vec3 c0 = vec3(0.012, 0.035, 0.13);
    vec3 c1 = vec3(0.025, 0.48, 0.72);
    vec3 c2 = vec3(0.42, 0.12, 0.68);
    vec3 base = mix(c0, c1, smoothstep(0.05, 0.8, a));
    base = mix(base, c2, smoothstep(0.15, 0.85, b) * 0.62);
    base *= 0.75 + bands * 0.28;

    vec3 light = normalize(vec3(-0.42, 0.78, -0.45));
    float diffuse = max(dot(n, light), 0.0);
    float back = max(dot(n, -light), 0.0);
    float rim = pow(1.0 - max(dot(n, -ray), 0.0), 2.4);
    vec3 halfV = normalize(light - ray);
    float spec = pow(max(dot(n, halfV), 0.0), 48.0);
    return base * (0.28 + 0.95 * diffuse + 0.16 * back)
         + vec3(0.25, 0.68, 0.95) * spec * 0.45
         + vec3(0.12, 0.36, 0.82) * rim * 0.30;
}

void main() {
    vec2 ndc = vUv * 2.0 - 1.0;
    vec3 rd = normalize(uCameraForward
        + uCameraRight * (ndc.x * uAspect * uTanHalfFov)
        + uCameraUp * (ndc.y * uTanHalfFov));
    vec3 ro = uCameraOrigin;

    // The volume is a finite world-space sphere around the placed anchor.
    float b = dot(ro, rd);
    float c = dot(ro, ro) - BOUND_RADIUS * BOUND_RADIUS;
    float disc = b * b - c;
    if (disc < 0.0) discard;
    float root = sqrt(disc);
    float t = max(0.0, -b - root);
    float tEnd = -b + root;
    if (tEnd <= 0.0) discard;

    FieldSample first = mandelbulb(ro + rd * t);
    bool previousSolid = solidAt(ro + rd * t, first);
    float previousT = t;
    bool hit = false;
    float hitT = t;
    FieldSample hitField = first;
    float epsilon = 0.000035;

    for (int i = 0; i < 256; ++i) {
        if (i >= uMaxSteps || t > tEnd) break;
        vec3 p = ro + rd * t;
        FieldSample f = mandelbulb(p);
        bool solidNow = solidAt(p, f);

        // A change in escape classification is a real boundary crossing.
        // Refine it by bisection. This works from either side of the surface.
        if (solidNow != previousSolid) {
            float lo = previousT;
            float hi = t;
            bool loSolid = previousSolid;
            for (int j = 0; j < 12; ++j) {
                float mid = 0.5 * (lo + hi);
                vec3 midPoint = ro + rd * mid;
                FieldSample midField = mandelbulb(midPoint);
                if (solidAt(midPoint, midField) == loSolid) lo = mid; else hi = mid;
            }
            hitT = 0.5 * (lo + hi);
            hitField = mandelbulb(ro + rd * hitT);
            hit = true;
            break;
        }

        if (!solidNow && f.escaped > 0.5 && f.distanceEstimate < epsilon) {
            hitT = t;
            hitField = f;
            hit = true;
            break;
        }

        previousT = t;
        previousSolid = solidNow;
        if (f.escaped > 0.5) {
            float safeStep = max(f.distanceEstimate * uStepSafety, epsilon * 0.5);
            t += min(safeStep, 0.12);
        } else {
            // Interior points do not have an exterior DE. Step conservatively
            // until the ray exits the filled Mandelbulb and reaches a cavity.
            t += INSIDE_STEP;
        }
    }
    if (!hit) discard;

    vec3 hitPoint = ro + rd * hitT;
    vec3 normal = estimateNormal(hitPoint, 0.0007);
    vec3 color = shade(hitField, hitPoint, normal, rd);
    float fog = exp(-hitT * uVolumeRadius * 0.015);
    color = mix(vec3(0.004, 0.008, 0.026), color, fog);
    color = pow(max(color, vec3(0.0)), vec3(0.90));

    // Map camera-space forward distance to the same [0,1] perspective depth
    // convention used by Minecraft's main depth buffer (near=0, far=1).
    float viewDistance = hitT * uVolumeRadius * max(dot(rd, uCameraForward), 1e-5);
    if (viewDistance <= uNearPlane) discard;
    float depth = uFarPlane / (uFarPlane - uNearPlane)
        - (uFarPlane * uNearPlane) / ((uFarPlane - uNearPlane) * viewDistance);
    gl_FragDepth = clamp(depth, 0.0, 1.0);
    fragColor = vec4(color, 1.0);
}
