#version 150 core

in vec2 vUv;
out vec4 fragColor;

uniform vec2 uResolution;
uniform vec3 uCameraOrigin;      // Internal chart coordinates (u, v, depth)
uniform vec3 uCameraRight;       // Camera basis expressed in internal chart coordinates
uniform vec3 uCameraUp;
uniform vec3 uCameraForward;
uniform vec3 uChartFocus;
uniform vec3 uChartRight;
uniform vec3 uChartUp;
uniform vec3 uChartForward;      // Points inward, toward the selected boundary point
uniform float uChartInitialScale;
uniform float uChartDepthScale;
uniform float uChartSmoothing;
uniform float uChartInwardExtent;
uniform float uChartNormalDepthScale;
uniform float uAspect;
uniform float uTanHalfFov;
uniform float uTime;
uniform int uMaxSteps;
uniform int uIterations;
uniform float uStepSafety;
uniform float uInsideStep;

const float POWER = 8.0;
const float ESCAPE_RADIUS = 2.0;
const float MAX_INTERNAL_DISTANCE = 96.0;
const float MAX_INSIDE_PARAMETER_STEP = 0.0030;
const float MAX_INSIDE_INTERNAL_STEP = 0.45;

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
        // Ignore z0=(0,0,0); otherwise the radial trap is always exactly zero.
        if (i > 0) {
            trap.x = min(trap.x, r);
            trap.y = min(trap.y, abs(z.y));
            trap.z = min(trap.z, abs(z.x * z.z));
        }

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
    result.escapePotential = escaped > 0.5 ? escapePotential : float(uIterations);
    result.escaped = escaped;
    return result;
}

float escapePotentialAt(vec3 p) {
    return mandelbulbDE(p).escapePotential;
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
    // Symmetric tetrahedral finite differences. The previous component
    // sign arrangement mixed two sample signs and produced skewed normals.
    vec3 gradient = f1 * e1 + f2 * e2 + f3 * e3 + f4 * e4;
    return normalize(-gradient + vec3(1.0e-12, 0.0, 0.0));
}

float chartScale(float depth) {
    // Smooth even scale: the transverse detail shrinks on both sides of d=0.
    float smoothAbs = sqrt(depth * depth + uChartSmoothing * uChartSmoothing)
                   - uChartSmoothing;
    return uChartInitialScale * exp(clamp(-smoothAbs / uChartDepthScale, -80.0, 0.0));
}

float chartScaleDerivative(float depth) {
    float root = sqrt(depth * depth + uChartSmoothing * uChartSmoothing);
    return -chartScale(depth) * depth / (uChartDepthScale * root);
}

float chartNormalOffset(float depth) {
    return uChartInwardExtent * tanh(depth / uChartNormalDepthScale);
}

float chartNormalDerivative(float depth) {
    float t = tanh(depth / uChartNormalDepthScale);
    return (uChartInwardExtent / uChartNormalDepthScale) * (1.0 - t * t);
}

// Signed chart: d<0 is outside, d=0 is the boundary, d>0 is inside.
// C(u,v,d) = focus + s(d)*(u*right + v*up) + h(d)*inward.
vec3 chartToParameter(vec3 p) {
    float s = chartScale(p.z);
    return uChartFocus + s * (p.x * uChartRight + p.y * uChartUp)
         + chartNormalOffset(p.z) * uChartForward;
}

// Exact Jacobian J(p) applied to a direction in internal chart coordinates.
vec3 chartDifferential(vec3 p, vec3 dp) {
    float s = chartScale(p.z);
    float ds = chartScaleDerivative(p.z) * dp.z;
    float dh = chartNormalDerivative(p.z) * dp.z;
    vec3 tangent = p.x * uChartRight + p.y * uChartUp;
    return s * (dp.x * uChartRight + dp.y * uChartUp) + ds * tangent
         + dh * uChartForward;
}

// Frobenius norm is an upper bound for the largest singular value of J.
float chartMaxStretch(vec3 p) {
    float s = chartScale(p.z);
    float ds = chartScaleDerivative(p.z);
    float dh = chartNormalDerivative(p.z);
    return sqrt(2.0 * s * s + ds * ds * (p.x * p.x + p.y * p.y) + dh * dh);
}

vec3 backgroundColor(vec2 uv) {
    float horizon = smoothstep(0.0, 1.0, uv.y);
    vec3 col = mix(vec3(0.002, 0.004, 0.018), vec3(0.014, 0.028, 0.082), horizon);
    vec2 p = uv * uResolution / max(uResolution.y, 1.0);
    float star = step(0.9988, fract(sin(dot(floor(p * 190.0), vec2(127.1, 311.7))) * 43758.5453));
    col += star * vec3(0.36, 0.55, 0.92) * 0.55;
    return col;
}

vec3 fractalColor(FieldSample f, vec3 p, vec3 normalParameter, vec3 rayParameter, float ao) {
    float iterTone = clamp(f.iterations / max(float(uIterations), 1.0), 0.0, 1.0);
    float trap0 = exp(-f.trap0 * 1.65);
    float trap1 = exp(-f.trap1 * 3.2);
    float trap2 = exp(-f.trap2 * 2.0);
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
    float diffuse = max(dot(normalParameter, lightDir), 0.0);
    float back = max(dot(normalParameter, -lightDir), 0.0);
    vec3 halfVector = normalize(lightDir - rayParameter);
    float specular = pow(max(dot(normalParameter, halfVector), 0.0), 52.0);
    float rim = pow(1.0 - max(dot(normalParameter, -rayParameter), 0.0), 2.6);
    vec3 lit = base * (0.32 + 0.98 * diffuse + 0.18 * back);
    lit += vec3(0.28, 0.66, 0.90) * specular * 0.44;
    lit += vec3(0.12, 0.36, 0.75) * rim * 0.32;
    return lit * ao;
}

void main() {
    vec2 ndc = vUv * 2.0 - 1.0;
    ndc.y = -ndc.y;
    vec3 rdInternal = normalize(uCameraForward
        + uCameraRight * (ndc.x * uAspect * uTanHalfFov)
        + uCameraUp * (ndc.y * uTanHalfFov));
    vec3 roInternal = uCameraOrigin;
    vec3 color = backgroundColor(vUv);

    // Crucial 0.7 change: march in the player's continuous chart coordinates.
    // Every sample is mapped through the nonlinear chart, so the visible ray
    // follows a curved parameter-space path instead of a one-time tangent ray.
    float t = 0.0;
    float previousT = 0.0;
    vec3 hitPoint = chartToParameter(roInternal);
    vec3 hitInternal = roInternal;
    FieldSample hitField;
    float hit = 0.0;
    vec3 initialParameter = chartToParameter(roInternal);
    bool previousEscaped = mandelbulbDE(initialParameter).escaped > 0.5;

    for (int i = 0; i < 256; ++i) {
        if (i >= uMaxSteps || t > MAX_INTERNAL_DISTANCE) break;
        vec3 pInternal = roInternal + rdInternal * t;
        vec3 pParameter = chartToParameter(pInternal);
        FieldSample f = mandelbulbDE(pParameter);
        bool escapedNow = f.escaped > 0.5;

        // Find either entry into or exit from the Mandelbulb by bisecting the
        // continuous internal-space path. Both directions use the same chart.
        if (escapedNow != previousEscaped) {
            float lo = previousT;
            float hi = t;
            bool loEscaped = previousEscaped;
            for (int refine = 0; refine < 14; ++refine) {
                float mid = 0.5 * (lo + hi);
                vec3 midInternal = roInternal + rdInternal * mid;
                FieldSample fm = mandelbulbDE(chartToParameter(midInternal));
                bool midEscaped = fm.escaped > 0.5;
                if (midEscaped == loEscaped) lo = mid; else hi = mid;
            }
            float boundaryT = 0.5 * (lo + hi);
            // Shade from the exterior side of the crossing so orbit traps and
            // the derivative-based estimate remain defined.
            float exteriorT = loEscaped ? lo : hi;
            vec3 exteriorInternal = roInternal + rdInternal * exteriorT;
            hitInternal = roInternal + rdInternal * boundaryT;
            hitPoint = chartToParameter(exteriorInternal);
            hitField = mandelbulbDE(hitPoint);
            // Use the converged chart point for the normal; shade from the
            // exterior sample because its DE and orbit trap remain defined.
            hitPoint = chartToParameter(hitInternal);
            hit = 1.0;
            break;
        }

        float localScale = chartScale(pInternal.z);
        float epsilonParameter = max(1.0e-8, 1.5e-5 * localScale);
        if (escapedNow && f.distanceEstimate < epsilonParameter) {
            hitPoint = pParameter;
            hitInternal = pInternal;
            hitField = f;
            hit = 1.0;
            break;
        }

        previousT = t;
        previousEscaped = escapedNow;
        if (!escapedNow) {
            // Interior DE is not a signed distance. March with a metric-aware
            // fixed step instead: cap the first-order parameter-space travel
            // per sample, allowing a deep camera to reach the same boundary
            // without thousands of tiny chart-space steps.
            float parameterSpeed = length(chartDifferential(pInternal, rdInternal));
            float interiorStep = clamp(
                MAX_INSIDE_PARAMETER_STEP / max(parameterSpeed, 1.0e-8),
                uInsideStep,
                MAX_INSIDE_INTERNAL_STEP
            );
            t += interiorStep;
        } else {
            // Convert parameter-space DE into a conservative first-order
            // internal-space step using an upper bound on the chart Jacobian.
            float internalDistance = f.distanceEstimate / max(chartMaxStretch(pInternal), 1.0e-12);
            float safeStep = max(internalDistance * uStepSafety, uInsideStep * 0.15);
            t += min(safeStep, 0.45);
        }
    }

    if (hit > 0.5) {
        float localScale = chartScale(hitInternal.z);
        float normalEpsilon = max(1.0e-7, 2.5e-5 * localScale);
        vec3 n = estimateNormal(hitPoint, normalEpsilon);
        vec3 rayParameter = normalize(chartDifferential(hitInternal, rdInternal));
        float ao = 1.0;
        for (int j = 1; j <= 3; ++j) {
            float h = float(j) * normalEpsilon * 5.0;
            float d = mandelbulbDE(hitPoint + n * h).distanceEstimate;
            if (d < 1e4) ao -= max(h - d, 0.0) * 1.6;
        }
        ao = clamp(ao, 0.62, 1.0);
        vec3 lit = fractalColor(hitField, hitPoint, n, rayParameter, ao);
        float fog = exp(-t * 0.025);
        color = mix(vec3(0.004, 0.009, 0.032), lit, fog);
        color = pow(max(color, vec3(0.0)), vec3(0.90));
    }

    fragColor = vec4(color, 1.0);
}
