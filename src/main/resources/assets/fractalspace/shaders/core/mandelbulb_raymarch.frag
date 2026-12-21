#version 150

/*
 * Fractal Space 0.4 reference raymarch shader.
 *
 * Coordinates and camera rays are expressed in the continuous internal chart
 * (u, v, depth). The shader evaluates the power-p Mandelbulb through ZoomChart.
 * It is GLSL 150-compatible and intentionally keeps Minecraft-specific pipeline
 * registration out of this standalone milestone.
 *
 * Precision note: this first GPU path uses float arithmetic. DeepZoomState and
 * DoubleDouble provide a high-precision CPU reference; a full perturbation-based
 * double-single Mandelbulb recurrence is a separate follow-up milestone.
 */

uniform vec2 uViewport;
uniform mat4 uInverseProjection;
uniform mat4 uInverseView;
uniform mat4 uViewProjection;

uniform vec3 uFractalFocus;
uniform vec3 uChartRight;
uniform vec3 uChartUp;
uniform vec3 uChartForward;
uniform float uInitialScale;
uniform float uDepthScale;

uniform int uPower;
uniform int uMaxIterations;
uniform int uMaxSteps;
uniform float uBailout;
uniform float uHitEpsilon;
uniform float uMaxDistance;
uniform float uStepSafety;
uniform float uMaxStep;
uniform float uInsideStep;
uniform float uTime;
uniform int uWriteDepth;
uniform int uCoordinateMode; // 0 = direct Mandelbulb parameter space, 1 = continuous ZoomChart

in vec2 vUv;
out vec4 fragColor;

const vec3 PALETTE[16] = vec3[16](
    vec3(112,44,140), vec3(45,50,140), vec3(65,160,210), vec3(21,150,150),
    vec3(90,170,45), vec3(210,190,35), vec3(220,105,25), vec3(170,40,45),
    vec3(175,55,170), vec3(133,79,91), vec3(74,59,91), vec3(113,108,137),
    vec3(76,83,87), vec3(76,130,42), vec3(142,119,68), vec3(161,83,37)
);

struct FieldSample {
    float distance;
    float iterations;
    float orbitTrap;
    bool escaped;
    float smoothIterations;
};

vec3 chartToFractal(vec3 p) {
    if (uCoordinateMode == 0) return p;
    float scale = uInitialScale * exp(-p.z / uDepthScale);
    vec3 plane = p.x * uChartRight + p.y * uChartUp + uChartForward;
    return uFractalFocus + scale * plane;
}

float chartJacobianBound(vec3 p) {
    if (uCoordinateMode == 0) return 1.0;
    float scale = uInitialScale * exp(-p.z / uDepthScale);
    float depth2 = uDepthScale * uDepthScale;
    float factor = sqrt(2.0 + (dot(p.xy, p.xy) + 1.0) / depth2);
    return max(1.0e-20, scale * factor);
}

FieldSample mandelbulbField(vec3 c) {
    vec3 z = vec3(0.0);
    float dr = 1.0;
    float r = 0.0;
    float trap = 1.0e20;
    int i = 0;
    bool escaped = false;

    for (i = 0; i < uMaxIterations; ++i) {
        r = length(z);
        if (i > 0) trap = min(trap, min(abs(z.x), min(abs(z.y), abs(z.z))));
        if (r > uBailout) {
            escaped = true;
            break;
        }
        if (r < 1.0e-8) {
            z = c;
            dr = 1.0;
            continue;
        }

        float theta = atan(length(z.xy), z.z);
        float phi = atan(z.y, z.x);
        float rp = pow(r, float(uPower));
        dr = float(uPower) * pow(r, float(uPower - 1)) * dr + 1.0;
        float st = sin(float(uPower) * theta);
        float ct = cos(float(uPower) * theta);
        float pp = float(uPower) * phi;
        z = rp * vec3(st * cos(pp), st * sin(pp), ct) + c;
    }

    float de = 0.0;
    float smoothIterations = float(i);
    if (escaped) {
        r = max(length(z), 1.000001);
        de = 0.5 * log(r) * r / max(dr, 1.0e-20);
        de = max(0.0, de);
        smoothIterations = float(i) + 1.0 - log(log(r)) / log(float(uPower));
    }

    FieldSample result;
    result.distance = de;
    result.iterations = float(i);
    result.orbitTrap = trap;
    result.escaped = escaped;
    result.smoothIterations = smoothIterations;
    return result;
}

FieldSample sampleInternal(vec3 p) {
    FieldSample s = mandelbulbField(chartToFractal(p));
    s.distance /= chartJacobianBound(p);
    return s;
}

float signedProbe(vec3 p, float e) {
    FieldSample s = sampleInternal(p);
    return s.escaped ? max(s.distance, e * 0.02) : -e;
}

vec3 estimateNormal(vec3 p) {
    float e = max(0.004, uHitEpsilon * 2.5);
    vec3 n = vec3(
        signedProbe(p + vec3(e,0,0),e) - signedProbe(p - vec3(e,0,0),e),
        signedProbe(p + vec3(0,e,0),e) - signedProbe(p - vec3(0,e,0),e),
        signedProbe(p + vec3(0,0,e),e) - signedProbe(p - vec3(0,0,e),e)
    );
    return normalize(n);
}

bool boundaryBisection(vec3 ro, vec3 rd, float a, float b, bool escapedAtA, out float hitT) {
    float lo = a;
    float hi = b;
    for (int k = 0; k < 14; ++k) {
        float mid = 0.5 * (lo + hi);
        bool escaped = sampleInternal(ro + rd * mid).escaped;
        if (escaped == escapedAtA) lo = mid; else hi = mid;
    }
    hitT = 0.5 * (lo + hi);
    return true;
}


float estimateAmbientOcclusion(vec3 p, vec3 n) {
    float occlusion = 0.0;
    float d0 = 0.006;
    float d1 = 0.014;
    float d2 = 0.030;
    float d3 = 0.060;
    FieldSample s0 = sampleInternal(p + n * d0);
    FieldSample s1 = sampleInternal(p + n * d1);
    FieldSample s2 = sampleInternal(p + n * d2);
    FieldSample s3 = sampleInternal(p + n * d3);
    occlusion += (!s0.escaped ? 0.22 : 0.22 * clamp(1.0 - s0.distance / (d0 * 2.2), 0.0, 1.0));
    occlusion += (!s1.escaped ? 0.16 : 0.16 * clamp(1.0 - s1.distance / (d1 * 2.2), 0.0, 1.0));
    occlusion += (!s2.escaped ? 0.11 : 0.11 * clamp(1.0 - s2.distance / (d2 * 2.2), 0.0, 1.0));
    occlusion += (!s3.escaped ? 0.07 : 0.07 * clamp(1.0 - s3.distance / (d3 * 2.2), 0.0, 1.0));
    return max(0.48, 1.0 - occlusion);
}

vec3 paletteColor(int index) {
    return PALETTE[index & 15] / 255.0;
}

vec3 backgroundColor(vec3 rayDir) {
    float horizon = max(0.0, 1.0 - abs(rayDir.y));
    float glow = pow(max(0.0, dot(rayDir, normalize(vec3(-0.35,0.18,0.92)))), 32.0);
    return vec3(0.004,0.006,0.018) + horizon * vec3(0.012,0.018,0.045)
         + glow * vec3(0.055,0.025,0.11);
}

void main() {
    vec2 ndc = vUv * 2.0 - 1.0;
    vec4 viewRay = uInverseProjection * vec4(ndc, -1.0, 1.0);
    viewRay /= max(abs(viewRay.w), 1.0e-20);
    vec3 rayOrigin = (uInverseView * vec4(0.0,0.0,0.0,1.0)).xyz;
    vec3 rayDirection = normalize((uInverseView * vec4(normalize(viewRay.xyz),0.0)).xyz);

    float t = 0.0;
    float previousT = 0.0;
    bool initialized = false;
    bool previousEscaped = false;
    bool hit = false;
    bool startedInside = false;
    float hitT = 0.0;
    FieldSample hitSample;
    int insideSteps = 0;

    for (int stepIndex = 0; stepIndex < uMaxSteps; ++stepIndex) {
        if (t > uMaxDistance) break;
        vec3 p = rayOrigin + rayDirection * t;
        FieldSample s = sampleInternal(p);

        if (!initialized) {
            initialized = true;
            previousEscaped = s.escaped;
            previousT = t;
            startedInside = !s.escaped;
            if (startedInside) {
                t += uInsideStep;
                insideSteps++;
                continue;
            }
        } else if (s.escaped != previousEscaped) {
            boundaryBisection(rayOrigin, rayDirection, previousT, t, previousEscaped, hitT);
            hit = true;
            hitSample = sampleInternal(rayOrigin + rayDirection * hitT);
            break;
        }

        if (s.escaped) {
            if (s.distance <= uHitEpsilon) {
                hit = true;
                hitT = t;
                hitSample = s;
                break;
            }
            previousEscaped = true;
            previousT = t;
            float marchStep = clamp(s.distance * uStepSafety, uHitEpsilon * 0.35, uMaxStep);
            t += marchStep;
        } else {
            previousEscaped = false;
            previousT = t;
            t += uInsideStep;
            insideSteps++;
        }
    }

    if (!hit) {
        fragColor = vec4(backgroundColor(rayDirection), 1.0);
        return;
    }

    vec3 hitPoint = rayOrigin + rayDirection * hitT;
    vec3 normal = estimateNormal(hitPoint);
    if (dot(normal, rayDirection) > 0.0) normal = -normal;
    vec3 lightDir = normalize(vec3(-0.45,0.72,-0.55));
    float diffuse = max(0.0, dot(normal, lightDir));
    float rim = pow(1.0 - max(0.0, -dot(normal, rayDirection)), 2.0);
    float ao = estimateAmbientOcclusion(hitPoint, normal);
    float lighting = (0.18 + 0.76 * diffuse + 0.22 * rim) * ao;
    float trapBand = -log(max(hitSample.orbitTrap,1.0e-9)) / log(10.0);
    float colorPhase = fract(hitSample.smoothIterations * 0.105 + trapBand * 0.075);
    vec3 color = (0.5 + 0.5 * cos(6.2831853 * (colorPhase + vec3(0.00,0.33,0.67)))) * lighting;
    float fog = 1.0 - exp(-max(0.0, hitT - 5.0) * 0.012);
    color = mix(color, vec3(0.008,0.012,0.028), fog);

    if (uWriteDepth != 0) {
        vec4 clip = uViewProjection * vec4(hitPoint, 1.0);
        float depth = clip.z / max(abs(clip.w), 1.0e-20);
        gl_FragDepth = clamp(depth * 0.5 + 0.5, 0.0, 1.0);
    }
    fragColor = vec4(color, 1.0);
}
