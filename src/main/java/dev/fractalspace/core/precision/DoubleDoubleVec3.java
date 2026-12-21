package dev.fractalspace.core.precision;

/** Three-dimensional vector with double-double components. */
public record DoubleDoubleVec3(DoubleDouble x, DoubleDouble y, DoubleDouble z) {
    public static final DoubleDoubleVec3 ZERO = new DoubleDoubleVec3(
            DoubleDouble.ZERO, DoubleDouble.ZERO, DoubleDouble.ZERO);

    public static DoubleDoubleVec3 of(double x, double y, double z) {
        return new DoubleDoubleVec3(DoubleDouble.of(x), DoubleDouble.of(y), DoubleDouble.of(z));
    }

    public DoubleDoubleVec3 add(DoubleDoubleVec3 b) {
        return new DoubleDoubleVec3(x.add(b.x), y.add(b.y), z.add(b.z));
    }

    public DoubleDoubleVec3 subtract(DoubleDoubleVec3 b) {
        return new DoubleDoubleVec3(x.subtract(b.x), y.subtract(b.y), z.subtract(b.z));
    }

    public DoubleDoubleVec3 multiply(DoubleDouble s) {
        return new DoubleDoubleVec3(x.multiply(s), y.multiply(s), z.multiply(s));
    }

    public DoubleDoubleVec3 multiply(double s) {
        return new DoubleDoubleVec3(x.multiply(s), y.multiply(s), z.multiply(s));
    }

    public double lengthValue() { return length().value(); }

    public double maxAbsValue() {
        return Math.max(Math.abs(x.value()), Math.max(Math.abs(y.value()), Math.abs(z.value())));
    }

    public DoubleDouble dot(DoubleDoubleVec3 b) {
        return x.multiply(b.x).add(y.multiply(b.y)).add(z.multiply(b.z));
    }

    public DoubleDouble length() { return dot(this).sqrt(); }

    public double[] toDoubleArray() { return new double[]{x.value(), y.value(), z.value()}; }
}
