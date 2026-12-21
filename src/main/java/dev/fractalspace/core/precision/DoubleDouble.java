package dev.fractalspace.core.precision;

/**
 * A compact double-double number: value = hi + lo, with roughly 30 decimal digits
 * of precision for well-scaled finite values. This is not arbitrary precision.
 *
 * Arithmetic follows error-free transforms and uses Math.fma for product residuals.
 */
public record DoubleDouble(double hi, double lo) implements Comparable<DoubleDouble> {
    public static final DoubleDouble ZERO = new DoubleDouble(0.0, 0.0);
    public static final DoubleDouble ONE = new DoubleDouble(1.0, 0.0);
    public static final DoubleDouble TWO = new DoubleDouble(2.0, 0.0);
    public static final DoubleDouble PI = new DoubleDouble(
            3.14159265358979311600e+00, 1.22464679914735320717e-16);
    public static final DoubleDouble TWO_PI = PI.multiply(2.0);
    public static final DoubleDouble HALF_PI = PI.multiply(0.5);

    public DoubleDouble {
        if (!Double.isFinite(hi) || !Double.isFinite(lo)) {
            throw new IllegalArgumentException("DoubleDouble components must be finite.");
        }
        // Keep the pair renormalized without changing the represented value materially.
        double s = hi + lo;
        double e = lo - (s - hi);
        hi = s;
        lo = e;
    }

    public static DoubleDouble of(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Value must be finite.");
        return new DoubleDouble(value, 0.0);
    }

    public static DoubleDouble of(double high, double low) {
        return new DoubleDouble(high, low);
    }

    public double value() { return hi + lo; }
    public boolean isZero() { return hi == 0.0 && lo == 0.0; }

    public DoubleDouble add(DoubleDouble b) {
        double s = hi + b.hi;
        double v = s - hi;
        double e = (hi - (s - v)) + (b.hi - v) + lo + b.lo;
        double r = s + e;
        return new DoubleDouble(r, e - (r - s));
    }

    public DoubleDouble add(double b) { return add(of(b)); }
    public DoubleDouble subtract(DoubleDouble b) { return add(b.negate()); }
    public DoubleDouble subtract(double b) { return subtract(of(b)); }
    public DoubleDouble negate() { return new DoubleDouble(-hi, -lo); }
    public DoubleDouble abs() { return hi < 0.0 || (hi == 0.0 && lo < 0.0) ? negate() : this; }

    public DoubleDouble multiply(DoubleDouble b) {
        double p = hi * b.hi;
        double e = Math.fma(hi, b.hi, -p);
        e += hi * b.lo + lo * b.hi;
        e += lo * b.lo;
        double r = p + e;
        return new DoubleDouble(r, e - (r - p));
    }

    public DoubleDouble multiply(double b) { return multiply(of(b)); }

    public DoubleDouble divide(DoubleDouble b) {
        if (b.isZero()) throw new ArithmeticException("Division by zero.");
        double q1 = hi / b.hi;
        DoubleDouble rem = subtract(b.multiply(q1));
        double q2 = rem.hi / b.hi;
        DoubleDouble q = of(q1).add(q2);
        DoubleDouble rem2 = subtract(b.multiply(q));
        double q3 = rem2.hi / b.hi;
        return q.add(q3);
    }

    public DoubleDouble divide(double b) { return divide(of(b)); }

    public DoubleDouble reciprocal() { return ONE.divide(this); }

    public DoubleDouble square() { return multiply(this); }

    public DoubleDouble sqrt() {
        if (hi < 0.0 || (hi == 0.0 && lo < 0.0)) throw new ArithmeticException("sqrt of negative value.");
        if (isZero()) return ZERO;
        double x = Math.sqrt(hi);
        DoubleDouble xd = of(x);
        DoubleDouble residual = subtract(xd.square());
        return xd.add(residual.divide(2.0 * x));
    }

    public DoubleDouble pow(int exponent) {
        if (exponent < 0) return pow(-exponent).reciprocal();
        DoubleDouble base = this;
        DoubleDouble result = ONE;
        int n = exponent;
        while (n > 0) {
            if ((n & 1) != 0) result = result.multiply(base);
            n >>>= 1;
            if (n != 0) base = base.square();
        }
        return result;
    }

    /** Accurate sine using range reduction and a Taylor series on [-pi/2, pi/2]. */
    public DoubleDouble sin() {
        DoubleDouble x = reduceAngle(this);
        if (x.compareTo(HALF_PI) > 0) x = PI.subtract(x);
        else if (x.compareTo(HALF_PI.negate()) < 0) x = PI.negate().subtract(x);
        DoubleDouble x2 = x.square().negate();
        DoubleDouble term = x;
        DoubleDouble sum = x;
        for (int n = 1; n <= 40; n++) {
            term = term.multiply(x2).divide((2.0 * n) * (2.0 * n + 1.0));
            sum = sum.add(term);
            if (Math.abs(term.hi) < 1.0e-60) break;
        }
        return sum;
    }

    /** Accurate cosine using range reduction and a Taylor series on [-pi/2, pi/2]. */
    public DoubleDouble cos() {
        DoubleDouble x = reduceAngle(this);
        boolean negate = false;
        if (x.compareTo(HALF_PI) > 0) { x = PI.subtract(x); negate = true; }
        else if (x.compareTo(HALF_PI.negate()) < 0) { x = PI.negate().subtract(x); negate = true; }
        DoubleDouble x2 = x.square().negate();
        DoubleDouble term = ONE;
        DoubleDouble sum = ONE;
        for (int n = 1; n <= 40; n++) {
            term = term.multiply(x2).divide((2.0 * n - 1.0) * (2.0 * n));
            sum = sum.add(term);
            if (Math.abs(term.hi) < 1.0e-60) break;
        }
        return negate ? sum.negate() : sum;
    }

    /** atan2(y,x), using a transformed alternating series with fast convergence. */
    public static DoubleDouble atan2(DoubleDouble y, DoubleDouble x) {
        if (x.isZero()) {
            if (y.isZero()) return ZERO;
            return y.hi > 0 ? HALF_PI : HALF_PI.negate();
        }
        if (y.isZero()) return x.hi < 0 ? (y.hi < 0 ? PI.negate() : PI) : ZERO;
        DoubleDouble ax = x.abs();
        DoubleDouble ay = y.abs();
        DoubleDouble angle;
        if (ay.compareTo(ax) <= 0) {
            angle = atanUnit(ay.divide(ax));
        } else {
            angle = HALF_PI.subtract(atanUnit(ax.divide(ay)));
        }
        if (x.hi < 0.0) angle = PI.subtract(angle);
        if (y.hi < 0.0) angle = angle.negate();
        return angle;
    }

    private static DoubleDouble atanUnit(DoubleDouble value) {
        // value is in [0,1]. Move values above tan(pi/8) to a rapidly convergent series.
        DoubleDouble x = value;
        DoubleDouble base = ZERO;
        if (x.compareTo(of(0.4142135623730951)) > 0) {
            x = x.subtract(ONE).divide(x.add(ONE));
            base = PI.multiply(0.25);
        }
        DoubleDouble x2 = x.square().negate();
        DoubleDouble term = x;
        DoubleDouble sum = x;
        for (int n = 1; n <= 120; n++) {
            term = term.multiply(x2);
            DoubleDouble add = term.divide(2.0 * n + 1.0);
            sum = sum.add(add);
            if (Math.abs(add.hi) < 1.0e-60) break;
        }
        return base.add(sum);
    }

    private static DoubleDouble reduceAngle(DoubleDouble x) {
        // All angles used by the power-8 Mandelbulb are moderate; use a nearest-turn reduction.
        double turns = Math.rint(x.value() / TWO_PI.value());
        return x.subtract(TWO_PI.multiply(turns));
    }

    @Override public int compareTo(DoubleDouble b) {
        if (hi < b.hi) return -1;
        if (hi > b.hi) return 1;
        return Double.compare(lo, b.lo);
    }

    @Override public String toString() {
        return String.format(java.util.Locale.ROOT, "%.17g %+.17g (%.17g)", hi, lo, value());
    }
}
