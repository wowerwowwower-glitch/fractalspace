package dev.fractalspace.core.precision;

/** A compact 3x3 Jacobian matrix stored row-major in double precision. */
public record Jacobian3(
        double m00, double m01, double m02,
        double m10, double m11, double m12,
        double m20, double m21, double m22) {

    public static Jacobian3 zero() {
        return new Jacobian3(0,0,0, 0,0,0, 0,0,0);
    }

    public DoubleDoubleVec3 multiply(DoubleDoubleVec3 v) {
        return new DoubleDoubleVec3(
                v.x().multiply(m00).add(v.y().multiply(m01)).add(v.z().multiply(m02)),
                v.x().multiply(m10).add(v.y().multiply(m11)).add(v.z().multiply(m12)),
                v.x().multiply(m20).add(v.y().multiply(m21)).add(v.z().multiply(m22)));
    }

    public double maxAbsEntry() {
        return Math.max(Math.max(Math.max(Math.abs(m00), Math.abs(m01)), Math.abs(m02)),
                Math.max(Math.max(Math.max(Math.abs(m10), Math.abs(m11)), Math.abs(m12)),
                        Math.max(Math.max(Math.abs(m20), Math.abs(m21)), Math.abs(m22))));
    }

    public double[] toArray() {
        return new double[]{m00,m01,m02,m10,m11,m12,m20,m21,m22};
    }

    public static Jacobian3 fromArray(double[] a, int offset) {
        if (a == null || offset < 0 || offset + 9 > a.length) throw new IllegalArgumentException("Invalid Jacobian array.");
        return new Jacobian3(a[offset],a[offset+1],a[offset+2], a[offset+3],a[offset+4],a[offset+5],
                a[offset+6],a[offset+7],a[offset+8]);
    }
}
