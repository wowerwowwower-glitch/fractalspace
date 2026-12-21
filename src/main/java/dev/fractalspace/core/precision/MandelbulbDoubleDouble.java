package dev.fractalspace.core.precision;

/**
 * Double-double escape-time evaluator for the spherical power-p Mandelbulb.
 *
 * Intended for reference/orbit validation and small deep-zoom samples. It is slower
 * than the ordinary double evaluator and does not replace a GPU perturbation renderer.
 */
public final class MandelbulbDoubleDouble {
    private MandelbulbDoubleDouble() {}

    /** Exact double-double evaluation of the spherical power-p map B_p(z). */
    public static DoubleDoubleVec3 map(DoubleDoubleVec3 z, int power) {
        return MandelbulbMap.map(z, power);
    }

    public record Sample(boolean escaped, int iterations, double distanceEstimate,
                         double orbitTrap, DoubleDoubleVec3 finalOrbit) {}

    public static Sample sample(DoubleDoubleVec3 c, int power, int maxIterations, double bailout) {
        if (c == null) throw new IllegalArgumentException("c is required.");
        if (power < 2) throw new IllegalArgumentException("power must be >= 2.");
        if (maxIterations < 1) throw new IllegalArgumentException("maxIterations must be >= 1.");
        if (!(bailout > 1.0) || !Double.isFinite(bailout)) throw new IllegalArgumentException("bailout must be finite and > 1.");

        DoubleDoubleVec3 z = DoubleDoubleVec3.ZERO;
        DoubleDouble derivative = DoubleDouble.ONE;
        double orbitTrap = Double.POSITIVE_INFINITY;
        boolean escaped = false;
        int iteration = 0;
        DoubleDouble radius = DoubleDouble.ZERO;
        DoubleDouble bailoutDd = DoubleDouble.of(bailout);

        for (; iteration < maxIterations; iteration++) {
            DoubleDouble x = z.x(), y = z.y(), zz = z.z();
            radius = z.length();
            double radiusValue = radius.value();
            if (iteration > 0) {
                orbitTrap = Math.min(orbitTrap, Math.min(Math.abs(x.value()),
                        Math.min(Math.abs(y.value()), Math.abs(zz.value()))));
            }
            if (radius.compareTo(bailoutDd) > 0) {
                escaped = true;
                break;
            }

            if (radiusValue < 1.0e-28) {
                // B_p(0)=0; the next orbit value is exactly c.
                z = c;
                derivative = DoubleDouble.ONE;
                continue;
            }

            DoubleDouble radialXY = x.square().add(y.square()).sqrt();
            DoubleDouble theta = DoubleDouble.atan2(radialXY, zz);
            DoubleDouble phi = DoubleDouble.atan2(y, x);
            DoubleDouble radiusPower = radius.pow(power);
            DoubleDouble derivativeFactor = radius.pow(power - 1).multiply(power);
            derivative = derivativeFactor.multiply(derivative).add(DoubleDouble.ONE);

            DoubleDouble powerTheta = theta.multiply(power);
            DoubleDouble powerPhi = phi.multiply(power);
            DoubleDouble sinTheta = powerTheta.sin();
            DoubleDouble cosTheta = powerTheta.cos();
            DoubleDouble sinPhi = powerPhi.sin();
            DoubleDouble cosPhi = powerPhi.cos();

            DoubleDouble nextX = radiusPower.multiply(sinTheta).multiply(cosPhi).add(c.x());
            DoubleDouble nextY = radiusPower.multiply(sinTheta).multiply(sinPhi).add(c.y());
            DoubleDouble nextZ = radiusPower.multiply(cosTheta).add(c.z());
            z = new DoubleDoubleVec3(nextX, nextY, nextZ);
        }

        double estimate = 0.0;
        if (escaped) {
            radius = z.length();
            double r = Math.max(radius.value(), 1.0e-300);
            double dr = Math.max(derivative.value(), 1.0e-300);
            estimate = 0.5 * Math.log(r) * r / dr;
            if (!Double.isFinite(estimate) || estimate < 0.0) estimate = 0.0;
        }
        return new Sample(escaped, iteration, estimate,
                Double.isFinite(orbitTrap) ? orbitTrap : 0.0, z);
    }
}
