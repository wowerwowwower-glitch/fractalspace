/*
 * Double-single arithmetic helpers for GLSL 1.50.
 * A vec2 stores x = hi + lo (approximately 44-48 useful decimal? no: about 48 binary bits).
 * These helpers are provided for the upcoming perturbation kernel; the current
 * mandelbulb_raymarch.frag still evaluates its orbit in float.
 */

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
    float ca = SPLIT * a.x;
    float ah = ca - (ca - a.x);
    float al = a.x - ah;
    float cb = SPLIT * b.x;
    float bh = cb - (cb - b.x);
    float bl = b.x - bh;
    float e = ((ah * bh - p) + ah * bl + al * bh) + al * bl;
    e += a.x * b.y + a.y * b.x;
    return dsNormalize(vec2(p, e));
}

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
    vec2 xd = vec2(x, 0.0);
    vec2 residual = dsSub(a, dsMul(xd, xd));
    return dsAdd(xd, dsDiv(residual, vec2(2.0 * x, 0.0)));
}

vec3 dsVecAdd(vec3 aHi, vec3 aLo, vec3 bHi, vec3 bLo, out vec3 resultLo) {
    vec3 s = aHi + bHi;
    vec3 v = s - aHi;
    resultLo = (aHi - (s - v)) + (bHi - v) + aLo + bLo;
    vec3 hi = s + resultLo;
    resultLo = resultLo - (hi - s);
    return hi;
}
