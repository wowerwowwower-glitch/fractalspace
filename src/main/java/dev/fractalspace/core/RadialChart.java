package dev.fractalspace.core;

/**
 * A smooth, reversible compactification R^3 -> open ball of radius R.
 *
 * Internal coordinates remain unbounded. Their visible Minecraft/chart
 * coordinates approach (but never mathematically reach) the sphere boundary.
 *
 * forward(s) = R * s / sqrt(R^2 + |s|^2)
 * inverse(p) = R * p / sqrt(R^2 - |p|^2)
 *
 * This is a coordinate chart, not a portal and not a teleport between worlds.
 */
public final class RadialChart {
    private RadialChart() {}

    public static Vec3d toCompact(Vec3d internal, double radius) {
        requireRadius(radius);
        double r2 = internal.lengthSquared();
        if (r2 == 0.0) return Vec3d.ZERO;

        double denominator = Math.sqrt(radius * radius + r2);
        return internal.scale(radius / denominator);
    }

    /**
     * Inverse of toCompact. Points must lie strictly inside the open ball.
     * A tiny epsilon is used to avoid division by zero from floating-point
     * rounding when a caller supplies a point numerically on the boundary.
     */
    public static Vec3d toInternal(Vec3d compact, double radius) {
        requireRadius(radius);
        double compactRadius = compact.length();
        if (compactRadius == 0.0) return Vec3d.ZERO;

        double normalized = compactRadius / radius;
        if (!(normalized < 1.0)) {
            throw new IllegalArgumentException("Compact coordinate must be strictly inside the chart ball.");
        }

        double denominator = Math.sqrt(Math.max(0.0, radius * radius - compactRadius * compactRadius));
        return compact.scale(radius / denominator);
    }

    /** Radial differential scale d(compact radius)/d(internal radius). */
    public static double radialScale(Vec3d internal, double radius) {
        requireRadius(radius);
        double q = internal.length() / radius;
        return 1.0 / Math.pow(1.0 + q * q, 1.5);
    }

    /** Tangential differential scale for directions perpendicular to radius. */
    public static double tangentialScale(Vec3d internal, double radius) {
        requireRadius(radius);
        double q = internal.length() / radius;
        return 1.0 / Math.sqrt(1.0 + q * q);
    }

    /** Returns the visible radius as a fraction of the finite chart radius. */
    public static double boundaryFraction(Vec3d internal, double radius) {
        requireRadius(radius);
        double q = internal.length() / radius;
        return q / Math.sqrt(1.0 + q * q);
    }


    /** Apply the exact Jacobian of the compactification to an internal-space direction. */
    public static Vec3d jacobianApply(Vec3d internal, Vec3d direction, double radius) {
        requireRadius(radius);
        double denominatorSquared = radius * radius + internal.lengthSquared();
        double denominator = Math.sqrt(denominatorSquared);
        double projection = internal.dot(direction);
        return direction.scale(radius / denominator)
                .subtract(internal.scale(radius * projection / (denominatorSquared * denominator)));
    }

    /**
     * Invert the local Jacobian of the radial compactification. This converts
     * a small displacement measured in compact Minecraft coordinates back to
     * the corresponding first-order displacement in the unbounded chart.
     */
    public static Vec3d inverseJacobianApply(Vec3d internal, Vec3d compactDirection, double radius) {
        requireRadius(radius);
        double internalLength = internal.length();
        if (internalLength < 1.0e-14) return compactDirection;

        Vec3d radial = internal.scale(1.0 / internalLength);
        Vec3d radialPart = radial.scale(compactDirection.dot(radial));
        Vec3d tangentialPart = compactDirection.subtract(radialPart);

        double q2 = radius * radius + internalLength * internalLength;
        double tangentialStretch = radius / Math.sqrt(q2);
        double radialStretch = radius * radius * radius / (q2 * Math.sqrt(q2));
        return radialPart.scale(1.0 / radialStretch)
                .add(tangentialPart.scale(1.0 / tangentialStretch));
    }

    /** Largest local stretch of the radial compactification at an internal point. */
    public static double maxStretch(Vec3d internal, double radius) {
        requireRadius(radius);
        double r2 = internal.lengthSquared();
        double tangential = radius / Math.sqrt(radius * radius + r2);
        double radial = radius * radius * radius
                / Math.pow(radius * radius + r2, 1.5);
        return Math.max(tangential, radial);
    }

    private static void requireRadius(double radius) {
        if (!(radius > 0.0) || !Double.isFinite(radius)) {
            throw new IllegalArgumentException("Chart radius must be positive and finite.");
        }
    }
}
