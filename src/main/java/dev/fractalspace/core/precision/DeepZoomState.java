package dev.fractalspace.core.precision;

/**
 * High/low coordinate state for deep zoom.
 *
 * The reference is stored in double-double precision; local camera offsets are scaled
 * by 2^log2Scale before being added. log2Scale remains finite even when its represented
 * scale would underflow ordinary double precision. This is a coordinate container,
 * not yet a full perturbation renderer for the Mandelbulb recurrence.
 */
public final class DeepZoomState {
    private DoubleDoubleVec3 reference;
    private double log2Scale;

    public DeepZoomState(DoubleDoubleVec3 reference, double log2Scale) {
        if (reference == null || !Double.isFinite(log2Scale)) throw new IllegalArgumentException("Invalid deep zoom state.");
        this.reference = reference;
        this.log2Scale = log2Scale;
    }

    public DoubleDoubleVec3 reference() { return reference; }
    public double log2Scale() { return log2Scale; }

    public void setReference(DoubleDoubleVec3 reference) {
        if (reference == null) throw new IllegalArgumentException("reference is required.");
        this.reference = reference;
    }

    public void setLog2Scale(double log2Scale) {
        if (!Double.isFinite(log2Scale)) throw new IllegalArgumentException("log2Scale must be finite.");
        this.log2Scale = log2Scale;
    }

    public void deepenByOctaves(double octaves) {
        if (!Double.isFinite(octaves)) throw new IllegalArgumentException("octaves must be finite.");
        log2Scale -= octaves;
    }

    /** Returns reference + localOffset * 2^log2Scale, preserving low-order coordinate bits. */
    public DoubleDoubleVec3 resolve(DoubleDoubleVec3 localOffset) {
        if (localOffset == null) throw new IllegalArgumentException("localOffset is required.");
        DoubleDouble factor = pow2AsDoubleDouble(log2Scale);
        return reference.add(localOffset.multiply(factor));
    }

    private static DoubleDouble pow2AsDoubleDouble(double exponent) {
        if (exponent > 1023.0 || exponent < -1074.0) {
            // Avoid silent underflow. The log-scale itself remains representable, but this
            // two-component coordinate backend cannot materialize the corresponding delta.
            throw new ArithmeticException("Scale outside materializable double-double range: 2^" + exponent);
        }
        double hi = Math.scalb(1.0, (int) Math.floor(exponent));
        double fractional = exponent - Math.floor(exponent);
        double lo = hi * Math.expm1(fractional * Math.log(2.0));
        return DoubleDouble.of(hi, lo);
    }
}
