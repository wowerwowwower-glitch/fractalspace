#version 150

/*
 * Fractal Space 0.5 — reference-orbit perturbation slice shader.
 *
 * Each RGBA32F texture is (orbitCount x 1). The companion .fsg payload is
 * written by MandelbulbReferenceOrbitGpuData. High/low pairs preserve roughly
 * 44–48 useful binary bits for well-scaled values. This shader renders a 2-D
 * parameter slice; it is not yet the 3-D Minecraft world raymarcher.
 */

uniform sampler2D uReferenceHi;
uniform sampler2D uReferenceLo;
uniform sampler2D uShapeHi;   // radius, rho, radius^power, unused
uniform sampler2D uShapeLo;
uniform sampler2D uAnglesHi;  // sin(p*theta), cos(p*theta), sin(p*phi), cos(p*phi)
uniform sampler2D uAnglesLo;
uniform sampler2D uMappedHi;
uniform sampler2D uMappedLo;

uniform int uReferenceCount;
uniform int uReferenceEscaped;
uniform int uMaxIterations;
uniform int uPower;
uniform int uSlicePlane; // 0=XY, 1=XZ, 2=YZ
uniform float uBailout;
uniform vec3 uReferenceCentreHi;
uniform vec3 uReferenceCentreLo;
// Normalized perturbation guard. The CPU 8x8 fixture validated 16.0 at 2^-48;
// other orbits/views must be checked independently. A magenta sentinel means
// the host must choose/build a nearer reference orbit.
uniform float uMaxRelativeDelta;
uniform vec2 uDeltaSpanX;  // (hi,lo), half-width of this reference tile in c-space
uniform vec2 uDeltaSpanY;  // (hi,lo), half-height of this reference tile in c-space

in vec2 vUv;
out vec4 fragColor;

vec2 dsNormalize(vec2 a) {
    float s = a.x + a.y;
    float e = a.y - (s - a.x);
    return vec2(s, e);
}
vec2 dsAdd(vec2 a, vec2 b) {
    float s = a.x + b.x;
    float v = s - a.x;
    float e = (a.x - (s - v)) + (b.x - v) + a.y + b.y;
    return dsNormalize(vec2(s, e));
}
vec2 dsNeg(vec2 a) { return vec2(-a.x, -a.y); }
vec2 dsSub(vec2 a, vec2 b) { return dsAdd(a, dsNeg(b)); }
vec2 dsMul(vec2 a, vec2 b) {
    const float SPLIT = 4097.0;
    float p = a.x * b.x;
    float ca = SPLIT * a.x; float ah = ca - (ca - a.x); float al = a.x - ah;
    float cb = SPLIT * b.x; float bh = cb - (cb - b.x); float bl = b.x - bh;
    float e = ((ah * bh - p) + ah * bl + al * bh) + al * bl;
    e += a.x * b.y + a.y * b.x;
    return dsNormalize(vec2(p, e));
}
vec2 dsMulFloat(vec2 a, float b) { return dsMul(a, vec2(b, 0.0)); }
vec2 dsDiv(vec2 a, vec2 b) {
    float q1 = a.x / b.x;
    vec2 r = dsSub(a, dsMul(b, vec2(q1, 0.0)));
    float q2 = (r.x + r.y) / b.x;
    vec2 q = dsAdd(vec2(q1, 0.0), vec2(q2, 0.0));
    r = dsSub(a, dsMul(b, q));
    float q3 = (r.x + r.y) / b.x;
    return dsAdd(q, vec2(q3, 0.0));
}
vec2 dsSqrt(vec2 a) {
    float x = sqrt(max(a.x, 0.0));
    if (x == 0.0) return vec2(sqrt(max(a.y, 0.0)), 0.0);
    vec2 xd = vec2(x, 0.0);
    vec2 residual = dsSub(a, dsMul(xd, xd));
    return dsAdd(xd, dsDiv(residual, vec2(2.0 * x, 0.0)));
}
vec2 dsPowInt(vec2 x, int n) {
    vec2 result = vec2(1.0, 0.0);
    vec2 base = x;
    int k = n;
    for (int j = 0; j < 16; ++j) {
        if (k <= 0) break;
        if ((k & 1) == 1) result = dsMul(result, base);
        k = k >> 1;
        if (k > 0) base = dsMul(base, base);
    }
    return result;
}
float dsValue(vec2 x) { return x.x + x.y; }
bool dsGreaterFloat(vec2 x, float y) { return x.x > y || (x.x == y && x.y > 0.0); }

const vec2 DS_PI = vec2(3.1415927410125732, -8.742278000372485e-8);
const vec2 DS_HALF_PI = vec2(1.5707963705062866, -4.371139000186242e-8);
const vec2 DS_QUARTER_PI = vec2(0.7853981852531433, -2.185569500093121e-8);
const vec2 DS_TWO_PI = vec2(6.2831854820251465, -1.748455600074497e-7);

vec2 dsAtanSeries(vec2 x) {
    vec2 x2 = dsMul(x,x);
    vec2 term = x;
    vec2 sum = x;
    for (int n=1; n<=20; ++n) {
        term = dsNeg(dsMul(term,x2));
        sum = dsAdd(sum,dsDiv(term,vec2(float(2*n+1),0.0)));
    }
    return sum;
}
vec2 dsAtanReduced(vec2 positiveUnit) {
    if (dsValue(positiveUnit) > 0.4142135623730951) {
        vec2 t = dsDiv(dsSub(positiveUnit,vec2(1.0,0.0)),dsAdd(positiveUnit,vec2(1.0,0.0)));
        return dsAdd(DS_QUARTER_PI,dsAtanSeries(t));
    }
    return dsAtanSeries(positiveUnit);
}
vec2 dsAtanUnit(vec2 x) {
    float signValue = x.x < 0.0 ? -1.0 : 1.0;
    vec2 ax = x.x < 0.0 ? dsNeg(x) : x;
    vec2 result;
    if (dsValue(ax) > 1.0) {
        vec2 inv = dsDiv(vec2(1.0,0.0),ax);
        result = dsSub(DS_HALF_PI,dsAtanReduced(inv));
    } else {
        result = dsAtanReduced(ax);
    }
    return dsMulFloat(result,signValue);
}
vec2 dsAtan2PositiveX(vec2 y, vec2 x) {
    // Used only when x > 0 (the reference and perturbed vectors remain in
    // the same local angular half-plane); otherwise the pixel is rebased.
    return dsAtanUnit(dsDiv(y,x));
}
void dsSinCos(vec2 angle, out vec2 s, out vec2 c) {
    float turns = floor(dsValue(angle) / 6.283185307179586 + 0.5);
    vec2 x = dsSub(angle,dsMulFloat(DS_TWO_PI,turns));
    float cosSign = 1.0;
    if (dsValue(x) > dsValue(DS_HALF_PI)) {
        x = dsSub(DS_PI,x); cosSign = -1.0;
    } else if (dsValue(x) < -dsValue(DS_HALF_PI)) {
        x = dsSub(dsNeg(DS_PI),x); cosSign = -1.0;
    }
    vec2 x2 = dsMul(x,x);
    vec2 st = x, ss = x;
    vec2 ct = vec2(1.0,0.0), cc = ct;
    for (int n=1; n<=14; ++n) {
        st = dsDiv(dsNeg(dsMul(st,x2)),vec2(float((2*n)*(2*n+1)),0.0));
        ss = dsAdd(ss,st);
        ct = dsDiv(dsNeg(dsMul(ct,x2)),vec2(float((2*n-1)*(2*n)),0.0));
        cc = dsAdd(cc,ct);
    }
    s = ss;
    c = dsMulFloat(cc,cosSign);
}

struct DS3 { vec2 x; vec2 y; vec2 z; };
DS3 ds3Add(DS3 a, DS3 b) { DS3 r; r.x=dsAdd(a.x,b.x); r.y=dsAdd(a.y,b.y); r.z=dsAdd(a.z,b.z); return r; }
DS3 ds3Sub(DS3 a, DS3 b) { DS3 r; r.x=dsSub(a.x,b.x); r.y=dsSub(a.y,b.y); r.z=dsSub(a.z,b.z); return r; }
vec2 ds3Length2(DS3 a) { return dsAdd(dsAdd(dsMul(a.x,a.x),dsMul(a.y,a.y)),dsMul(a.z,a.z)); }
float maxAbs3(DS3 a) { return max(abs(dsValue(a.x)),max(abs(dsValue(a.y)),abs(dsValue(a.z)))); }

vec3 background(vec2 uv) {
    float glow = 0.5 + 0.5 * sin(uv.x * 17.0 + uv.y * 11.0);
    return vec3(0.004,0.006,0.018) + glow * vec3(0.008,0.012,0.028);
}

void main() {
    vec2 ndc = vUv * 2.0 - 1.0;
    vec2 deltaX = dsMul(vec2(ndc.x * 0.5,0.0), uDeltaSpanX);
    vec2 deltaY = dsMul(vec2(ndc.y * 0.5,0.0), uDeltaSpanY);
    DS3 deltaC;
    if (uSlicePlane == 0) { deltaC.x=deltaX; deltaC.y=deltaY; deltaC.z=vec2(0.0); }
    else if (uSlicePlane == 1) { deltaC.x=deltaX; deltaC.y=vec2(0.0); deltaC.z=deltaY; }
    else { deltaC.x=vec2(0.0); deltaC.y=deltaX; deltaC.z=deltaY; }
    DS3 deltaZ; deltaZ.x=vec2(0.0); deltaZ.y=vec2(0.0); deltaZ.z=vec2(0.0);

    float trap = 1.0e20;
    int escapedAt = -1;
    bool needsRebase = false;
    float finalRadius = 0.0;

    for (int i = 0; i < 2048; ++i) {
        if (i >= uMaxIterations) break;
        if (i >= uReferenceCount) {
            // The CPU orbit stores Z[0]..Z[n-1] and the mapped B(Z[n-1]).
            // If the reference escaped exactly after its final stored map, test
            // Z[n] = B(Z[n-1]) + C_ref before asking the host to rebase.
            if (i == uReferenceCount && uReferenceEscaped != 0 && uReferenceCount > 0) {
                int lastIndex = uReferenceCount - 1;
                vec4 mhLast = texelFetch(uMappedHi, ivec2(lastIndex,0), 0);
                vec4 mlLast = texelFetch(uMappedLo, ivec2(lastIndex,0), 0);
                DS3 mappedLast; mappedLast.x=vec2(mhLast.x,mlLast.x);
                mappedLast.y=vec2(mhLast.y,mlLast.y); mappedLast.z=vec2(mhLast.z,mlLast.z);
                DS3 centre; centre.x=vec2(uReferenceCentreHi.x,uReferenceCentreLo.x);
                centre.y=vec2(uReferenceCentreHi.y,uReferenceCentreLo.y);
                centre.z=vec2(uReferenceCentreHi.z,uReferenceCentreLo.z);
                DS3 absoluteLast = ds3Add(ds3Add(mappedLast,centre),deltaZ);
                vec2 terminalRadius2 = ds3Length2(absoluteLast);
                if (dsGreaterFloat(terminalRadius2,uBailout*uBailout)) {
                    escapedAt = i;
                    finalRadius = dsValue(dsSqrt(terminalRadius2));
                    break;
                }
            }
            needsRebase = true;
            break;
        }

        vec4 rh = texelFetch(uReferenceHi, ivec2(i,0), 0);
        vec4 rl = texelFetch(uReferenceLo, ivec2(i,0), 0);
        vec4 sh = texelFetch(uShapeHi, ivec2(i,0), 0);
        vec4 sl = texelFetch(uShapeLo, ivec2(i,0), 0);
        vec4 ah = texelFetch(uAnglesHi, ivec2(i,0), 0);
        vec4 al = texelFetch(uAnglesLo, ivec2(i,0), 0);
        vec4 mh = texelFetch(uMappedHi, ivec2(i,0), 0);
        vec4 ml = texelFetch(uMappedLo, ivec2(i,0), 0);

        DS3 refZ; refZ.x=vec2(rh.x,rl.x); refZ.y=vec2(rh.y,rl.y); refZ.z=vec2(rh.z,rl.z);
        DS3 absolute = ds3Add(refZ,deltaZ);
        vec2 radius2 = ds3Length2(absolute);
        if (dsGreaterFloat(radius2,uBailout*uBailout)) {
            escapedAt = i;
            finalRadius = dsValue(dsSqrt(radius2));
            break;
        }
        trap = min(trap,min(abs(dsValue(absolute.x)),min(abs(dsValue(absolute.y)),abs(dsValue(absolute.z)))));

        vec2 refRadius = vec2(sh.x,sl.x);
        vec2 refRho = vec2(sh.y,sl.y);
        float relativeDeltaBefore = maxAbs3(deltaZ) / max(1.0,dsValue(refRadius));
        if (relativeDeltaBefore > uMaxRelativeDelta) { needsRebase=true; break; }
        if (dsValue(refRadius) < 1.0e-25) {
            deltaZ = deltaC;
            continue;
        }
        if (dsValue(refRho) < 1.0e-20) { needsRebase=true; break; }

        vec2 rhoNew = dsSqrt(dsAdd(dsMul(absolute.x,absolute.x),dsMul(absolute.y,absolute.y)));
        if (dsValue(rhoNew) < 1.0e-20) { needsRebase=true; break; }
        vec2 rNew = dsSqrt(radius2);
        vec2 thetaCross = dsSub(dsMul(rhoNew,refZ.z),dsMul(refRho,absolute.z));
        vec2 thetaDot = dsAdd(dsMul(refRho,rhoNew),dsMul(refZ.z,absolute.z));
        vec2 phiCross = dsSub(dsMul(absolute.y,refZ.x),dsMul(absolute.x,refZ.y));
        vec2 phiDot = dsAdd(dsMul(refZ.x,absolute.x),dsMul(refZ.y,absolute.y));
        if (dsValue(thetaDot) <= 0.0 || dsValue(phiDot) <= 0.0) { needsRebase=true; break; }

        vec2 dTheta = dsMulFloat(dsAtan2PositiveX(thetaCross,thetaDot),float(uPower));
        vec2 dPhi = dsMulFloat(dsAtan2PositiveX(phiCross,phiDot),float(uPower));
        if (abs(dsValue(dTheta)) > 0.5 || abs(dsValue(dPhi)) > 0.5) {
            needsRebase=true; break;
        }
        vec2 stDelta,ctDelta,spDelta,cpDelta;
        dsSinCos(dTheta,stDelta,ctDelta);
        dsSinCos(dPhi,spDelta,cpDelta);
        vec2 st=dsAdd(dsMul(vec2(ah.x,al.x),ctDelta),dsMul(vec2(ah.y,al.y),stDelta));
        vec2 ct=dsSub(dsMul(vec2(ah.y,al.y),ctDelta),dsMul(vec2(ah.x,al.x),stDelta));
        vec2 sp=dsAdd(dsMul(vec2(ah.z,al.z),cpDelta),dsMul(vec2(ah.w,al.w),spDelta));
        vec2 cp=dsSub(dsMul(vec2(ah.w,al.w),cpDelta),dsMul(vec2(ah.z,al.z),spDelta));
        vec2 rPower=dsPowInt(rNew,uPower);
        DS3 mappedNew;
        mappedNew.x=dsMul(dsMul(rPower,st),cp);
        mappedNew.y=dsMul(dsMul(rPower,st),sp);
        mappedNew.z=dsMul(rPower,ct);
        DS3 mappedReference; mappedReference.x=vec2(mh.x,ml.x); mappedReference.y=vec2(mh.y,ml.y); mappedReference.z=vec2(mh.z,ml.z);
        deltaZ=ds3Add(ds3Sub(mappedNew,mappedReference),deltaC);

        float relativeDelta = maxAbs3(deltaZ) / max(1.0,dsValue(refRadius));
        if (relativeDelta > uMaxRelativeDelta) { needsRebase=true; break; }
    }

    if (needsRebase) {
        fragColor = vec4(0.92,0.12,0.72,1.0); // sentinel: tile/pixel needs a nearer reference orbit
        return;
    }
    if (escapedAt < 0 && uReferenceEscaped != 0 && uReferenceCount < uMaxIterations) {
        fragColor = vec4(0.92,0.12,0.72,1.0);
        return;
    }
    if (escapedAt < 0) {
        fragColor = vec4(background(vUv) * (0.25 + 0.25 * sin(trap*19.0)),1.0);
        return;
    }

    float safeRadius=max(finalRadius,uBailout+1.0e-6);
    float smoothIt=float(escapedAt)+1.0-log(log(safeRadius))/log(float(uPower));
    float trapBand=-log(max(trap,1.0e-20))/log(10.0);
    float phase=fract(smoothIt*0.073+trapBand*0.11);
    vec3 col=0.5+0.5*cos(6.2831853*(phase+vec3(0.0,0.33,0.67)));
    fragColor=vec4(pow(max(col,vec3(0.0)),vec3(0.82)),1.0);
}
