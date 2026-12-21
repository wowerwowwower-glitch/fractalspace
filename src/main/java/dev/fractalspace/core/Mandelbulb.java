package dev.fractalspace.core;

/**
 * CPU Mandelbulb escape-time sampler with a derivative-based distance estimate.
 * This is the first field evaluator; it is deliberately independent of Minecraft.
 */
public final class Mandelbulb {
    private Mandelbulb() {}

    public record Sample(boolean escaped, int iterations, double distanceEstimate, double orbitTrap,
                         double smoothIterations) {
        public Sample(boolean escaped, int iterations, double distanceEstimate, double orbitTrap) {
            this(escaped, iterations, distanceEstimate, orbitTrap, iterations);
        }
    }

    public static Sample sample(Vec3d c, int power, int maxIterations, double bailout) {
        if (power < 2) throw new IllegalArgumentException("Power must be >= 2.");
        if (maxIterations < 1) throw new IllegalArgumentException("maxIterations must be >= 1.");
        if (!(bailout > 1.0)) throw new IllegalArgumentException("Bailout must be > 1.");

        double x = 0.0;
        double y = 0.0;
        double z = 0.0;
        double derivative = 1.0;
        double radius = 0.0;
        double orbitTrap = Double.POSITIVE_INFINITY;
        int iteration = 0;
        boolean escaped = false;

        for (; iteration < maxIterations; iteration++) {
            radius = Math.sqrt(x * x + y * y + z * z);
            // Ignore z0 = (0,0,0), otherwise the trap is always exactly zero.
            if (iteration > 0) {
                orbitTrap = Math.min(orbitTrap,
                        Math.min(Math.abs(x), Math.min(Math.abs(y), Math.abs(z))));
            }

            if (radius > bailout) {
                escaped = true;
                break;
            }

            if (radius < 1.0e-12) {
                // The origin is a fixed point; avoid division by zero.
                x = c.x();
                y = c.y();
                z = c.z();
                derivative = 1.0;
                continue;
            }

            double theta = Math.acos(clamp(z / radius, -1.0, 1.0));
            double phi = Math.atan2(y, x);
            double radiusPower = Math.pow(radius, power);
            derivative = power * Math.pow(radius, power - 1.0) * derivative + 1.0;

            double sinTheta = Math.sin(theta * power);
            double cosTheta = Math.cos(theta * power);
            double phiPower = phi * power;

            x = radiusPower * sinTheta * Math.cos(phiPower) + c.x();
            y = radiusPower * sinTheta * Math.sin(phiPower) + c.y();
            z = radiusPower * cosTheta + c.z();
        }

        double estimate;
        double smoothIterations = iteration;
        if (!escaped) {
            estimate = 0.0;
        } else {
            radius = Math.sqrt(x * x + y * y + z * z);
            double safeRadius = Math.max(radius, 1.0 + 1.0e-12);
            estimate = 0.5 * Math.log(safeRadius) * safeRadius
                    / Math.max(derivative, 1.0e-12);
            if (!Double.isFinite(estimate)) estimate = 0.0;
            // Continuous escape count suppresses hard colour bands in the renderer.
            smoothIterations = iteration + 1.0 - Math.log(Math.log(safeRadius)) / Math.log(power);
            if (!Double.isFinite(smoothIterations)) smoothIterations = iteration;
        }

        return new Sample(escaped, iteration, Math.max(0.0, estimate),
                Double.isFinite(orbitTrap) ? orbitTrap : 0.0, smoothIterations);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
