#version 150 core

in vec2 vUv;
out vec4 fragColor;

uniform vec2 uResolution;
uniform vec3 uCameraOrigin;
uniform vec3 uCameraRight;
uniform vec3 uCameraUp;
uniform vec3 uCameraForward;
uniform float uAspect;
uniform float uTanHalfFov;
uniform float uScale;
uniform float uTime;
uniform int uMaxSteps;
uniform int uIterations;
uniform float uStepSafety;

const float POWER = 8.0;
const float ESCAPE_RADIUS = 2.0;
const float MAX_DISTANCE = 5.0;

struct FieldSample {
    float distanceEstimate;
    float trap0;
    float trap1;
    float trap2;
    float iterations;
    float escapePotential;
    float escaped;
};

FieldSample mandelbulbDE(vec3 c) {
    vec3 z = vec3(0.0);
    float dr = 1.0;
    float r = 0.0;
    vec3 trap = vec3(1e6);
    float escaped = 0.0;
    float usedIterations = float(uIterations);
    float escapePotential = float(uIterations);

    for (int i = 0; i < 32; ++i) {
        if (i >= uIterations) break;
        r = length(z);
        trap.x = min(trap.x, r);
        trap.y = min(trap.y, abs(z.y));
        trap.z = min(trap.z, abs(z.x * z.z));

        if (r > ESCAPE_RADIUS) {
            escaped = 1.0;
            float logRadius = log(max(r, 1.000001));
            float smoothIteration = float(i) + 1.0
                - log(max(logRadius, 1.0e-6)) / log(POWER);
            usedIterations = clamp(smoothIteration, 0.0, float(uIterations));
            escapePotential = usedIterations;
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

    FieldSample result;
    result.distanceEstimate = escaped > 0.5
        ? 0.5 * log(max(r, 1.000001)) * r / max(dr, 1e-12)
        : 1e5;
    result.trap0 = trap.x;
    result.trap1 = trap.y;
    result.trap2 = trap.z;
    result.iterations = usedIterations;
    // Smooth escape potential is used for normals. The DE itself is not a signed SDF.
    result.escapePotential = escaped > 0.5 ? escapePotential : float(uIterations);
    result.escaped = escaped;
    return result;
}

float escapePotentialAt(vec3 p) {
    FieldSample f = mandelbulbDE(p);
    return f.escapePotential;
}

vec3 estimateNormal(vec3 p, float e) {
    vec3 e1 = vec3( 1.0, -1.0, -1.0);
    vec3 e2 = vec3(-1.0, -1.0,  1.0);
    vec3 e3 = vec3(-1.0,  1.0, -1.0);
    vec3 e4 = vec3( 1.0,  1.0,  1.0);
    float f1 = escapePotentialAt(p + e1 * e);
    float f2 = escapePotentialAt(p + e2 * e);
    float f3 = escapePotentialAt(p + e3 * e);
    float f4 = escapePotentialAt(p + e4 * e);
    // Four tetrahedron samples form a symmetric first-order gradient estimate.
    // Keep the sign convention used by the lighting code: invert the potential
    // gradient so the normal points from the bounded set toward its exterior.
    vec3 gradient = f1 * e1 + f2 * e2 + f3 * e3 + f4 * e4;
    return normalize(-gradient + vec3(1.0e-12, 0.0, 0.0));
}

float softShadow(vec3 ro, vec3 rd, float minT, float maxT) {
    float result = 1.0;
    float t = minT;
    for (int i = 0; i < 12; ++i) {
        if (t >= maxT) break;
        float h = mandelbulbDE(ro + rd * t).distanceEstimate;
        if (h < 0.00015) return 0.18;
        result = min(result, 9.0 * h / max(t, 0.02));
        t += clamp(h, 0.015, 0.22);
    }
    return clamp(result, 0.18, 1.0);
}

vec3 fractalColor(FieldSample f, vec3 p, vec3 n, vec3 rd, float ao) {
    float iterTone = clamp(f.iterations / max(float(uIterations), 1.0), 0.0, 1.0);
    float trap0 = exp(-f.trap0 * 1.65);
    float trap1 = exp(-f.trap1 * 3.2);
    float trap2 = exp(-f.trap2 * 2.0);

    // Broad, continuous bands avoid the noisy stippling of a raw iteration palette.
    float band = 0.5 + 0.5 * sin(f.iterations * 0.42 + trap0 * 2.4 - trap1 * 1.7);
    vec3 deepBlue = vec3(0.018, 0.045, 0.15);
    vec3 cyan = vec3(0.035, 0.48, 0.70);
    vec3 violet = vec3(0.34, 0.16, 0.66);
    vec3 amber = vec3(0.82, 0.34, 0.095);
    vec3 base = mix(deepBlue, cyan, smoothstep(0.12, 0.82, trap0));
    base = mix(base, violet, smoothstep(0.15, 0.78, trap1) * 0.66);
    base = mix(base, amber, smoothstep(0.24, 0.88, trap2) * 0.38);
    base *= 0.78 + 0.26 * band + 0.14 * iterTone;

    vec3 lightDir = normalize(vec3(-0.45, 0.82, -0.36));
    float diffuse = max(dot(n, lightDir), 0.0);
    float back = max(dot(n, -lightDir), 0.0);
    vec3 halfVector = normalize(lightDir - rd);
    float specular = pow(max(dot(n, halfVector), 0.0), 52.0);
    float rim = pow(1.0 - max(dot(n, -rd), 0.0), 2.6);
    vec3 lit = base * (0.32 + 0.98 * diffuse + 0.18 * back);
    lit += vec3(0.28, 0.66, 0.90) * specular * 0.44;
    lit += vec3(0.12, 0.36, 0.75) * rim * 0.32;
    return lit * ao;
}

vec3 backgroundColor(vec2 uv) {
    float horizon = smoothstep(0.0, 1.0, uv.y);
    vec3 col = mix(vec3(0.004, 0.006, 0.020), vec3(0.018, 0.035, 0.095), horizon);
    vec2 p = uv * uResolution / max(uResolution.y, 1.0);
    float star = step(0.9988, fract(sin(dot(floor(p * 190.0), vec2(127.1, 311.7))) * 43758.5453));
    col += star * vec3(0.36, 0.55, 0.92) * 0.65;
    float halo = exp(-length((uv - vec2(0.5, 0.48)) * vec2(uAspect, 1.0)) * 3.6);
    col += vec3(0.015, 0.045, 0.12) * halo;
    return col;
}

void main() {
    vec2 ndc = vUv * 2.0 - 1.0;
    ndc.y = -ndc.y;
    vec3 rd = normalize(uCameraForward
        + uCameraRight * (ndc.x * uAspect * uTanHalfFov)
        + uCameraUp * (ndc.y * uTanHalfFov));
    vec3 ro = uCameraOrigin;

    // Intersect a conservative bounding sphere before evaluating the expensive field.
    float b = dot(ro, rd);
    float c = dot(ro, ro) - 4.0;
    float discriminant = b * b - c;
    vec3 color = backgroundColor(vUv);

    if (discriminant >= 0.0) {
        float root = sqrt(discriminant);
        float t = max(0.0, -b - root);
        float tEnd = min(MAX_DISTANCE, -b + root);
        float hit = 0.0;
        vec3 hitPoint = ro;
        FieldSample hitField;
        float epsilon = max(2.0e-6, uScale * 8.0e-5);
        float previousOutsideT = t;
        bool havePreviousOutside = false;

        for (int i = 0; i < 256; ++i) {
            if (i >= uMaxSteps || t > tEnd) break;
            vec3 p = ro + rd * t;
            FieldSample f = mandelbulbDE(p);

            // Entering the bounded set means a conservative DE step crossed the boundary.
            // Refine that transition instead of marching blindly through the interior.
            if (f.escaped < 0.5 && havePreviousOutside) {
                float lo = previousOutsideT;
                float hi = t;
                for (int refine = 0; refine < 9; ++refine) {
                    float mid = 0.5 * (lo + hi);
                    FieldSample fm = mandelbulbDE(ro + rd * mid);
                    if (fm.escaped > 0.5) lo = mid; else hi = mid;
                }
                hit = 1.0;
                hitPoint = ro + rd * lo;
                hitField = mandelbulbDE(hitPoint);
                break;
            }

            if (f.escaped > 0.5 && f.distanceEstimate < epsilon) {
                hit = 1.0;
                hitPoint = p;
                hitField = f;
                break;
            }

            if (f.escaped > 0.5) previousOutsideT = t;
            havePreviousOutside = f.escaped > 0.5;
            // DE is approximate. Keep a conservative safety factor and scale-aware floor.
            float stepSize = max(f.distanceEstimate * uStepSafety, epsilon * 0.22);
            t += stepSize;
        }

        if (hit > 0.5) {
            float normalEpsilon = max(3.0e-5, uScale * 2.0e-4);
            vec3 n = estimateNormal(hitPoint, normalEpsilon);
            float ao = 1.0;
            for (int j = 1; j <= 3; ++j) {
                float h = float(j) * normalEpsilon * 4.0;
                float d = mandelbulbDE(hitPoint + n * h).distanceEstimate;
                if (d < 1e4) ao -= max(h - d, 0.0) * 1.8;
            }
            ao = clamp(ao, 0.70, 1.0);
            vec3 lit = fractalColor(hitField, hitPoint, n, rd, ao);
            float fog = exp(-t * 0.018);
            color = mix(vec3(0.010, 0.018, 0.055), lit, fog);
            color = pow(max(color, vec3(0.0)), vec3(0.88));
        }
    }

    // Intentionally opaque: V enters the dedicated fractal-view mode and replaces the world view.
    fragColor = vec4(color, 1.0);
}
