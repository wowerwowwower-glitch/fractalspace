package dev.fractalspace.core.precision;

/** High-precision power-p spherical Mandelbulb map and its Cartesian Jacobian. */
public final class MandelbulbMap {
    private MandelbulbMap() {}

    public static DoubleDoubleVec3 map(DoubleDoubleVec3 z, int power) {
        if (z == null || power < 2) throw new IllegalArgumentException("Invalid Mandelbulb map input.");
        DoubleDouble r = z.length();
        if (r.isZero()) return DoubleDoubleVec3.ZERO;
        DoubleDouble rho = z.x().square().add(z.y().square()).sqrt();
        DoubleDouble theta = DoubleDouble.atan2(rho, z.z());
        DoubleDouble phi = DoubleDouble.atan2(z.y(), z.x());
        DoubleDouble rp = r.pow(power);
        DoubleDouble pTheta = theta.multiply(power);
        DoubleDouble pPhi = phi.multiply(power);
        DoubleDouble st = pTheta.sin(), ct = pTheta.cos();
        DoubleDouble sp = pPhi.sin(), cp = pPhi.cos();
        return new DoubleDoubleVec3(rp.multiply(st).multiply(cp),
                rp.multiply(st).multiply(sp), rp.multiply(ct));
    }

    /**
     * Cartesian Jacobian of B_p(z). It is stored as doubles because it is used
     * as a GPU/rebase aid; the reference orbit itself remains double-double.
     * At the polar axis the transverse derivative is set to its limiting value 0.
     */
    public static Jacobian3 jacobian(DoubleDoubleVec3 point, int power) {
        if (point == null || power < 2) throw new IllegalArgumentException("Invalid Jacobian input.");
        double x = point.x().value(), y = point.y().value(), z = point.z().value();
        double r2 = x*x + y*y + z*z;
        if (!(r2 > 0.0) || !Double.isFinite(r2)) return Jacobian3.zero();
        double r = Math.sqrt(r2);
        double rho2 = x*x + y*y;
        double rho = Math.sqrt(rho2);
        double theta = Math.atan2(rho, z);
        double phi = Math.atan2(y, x);
        double p = power;
        double rp = Math.pow(r, p);
        double a = Math.sin(p * theta), c = Math.cos(p * theta);
        double cp = Math.cos(p * phi), sp = Math.sin(p * phi);

        double[] dr = {p * Math.pow(r, p - 2.0) * x,
                p * Math.pow(r, p - 2.0) * y,
                p * Math.pow(r, p - 2.0) * z};
        double[] dTheta = new double[3];
        double[] dPhi = new double[3];
        if (rho > 1.0e-14 * r) {
            dTheta[0] = z * x / (r2 * rho);
            dTheta[1] = z * y / (r2 * rho);
            dTheta[2] = -rho / r2;
            dPhi[0] = -y / rho2;
            dPhi[1] = x / rho2;
        } else {
            // The spherical azimuth is undefined on the axis. For p >= 2 the
            // transverse derivative of the power-p map tends to zero there.
            dTheta[2] = 0.0;
        }

        double[] row0 = new double[3], row1 = new double[3], row2 = new double[3];
        for (int j = 0; j < 3; j++) {
            row0[j] = dr[j] * a * cp + rp * p * c * dTheta[j] * cp - rp * a * p * sp * dPhi[j];
            row1[j] = dr[j] * a * sp + rp * p * c * dTheta[j] * sp + rp * a * p * cp * dPhi[j];
            row2[j] = dr[j] * c - rp * p * a * dTheta[j];
        }
        return new Jacobian3(row0[0],row0[1],row0[2], row1[0],row1[1],row1[2],
                row2[0],row2[1],row2[2]);
    }
}
