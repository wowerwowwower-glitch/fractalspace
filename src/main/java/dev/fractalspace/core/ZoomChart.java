package dev.fractalspace.core;

/**
 * A reversible, continuously zooming chart into one chosen Mandelbulb boundary point.
 *
 * Internal coordinates are (u, v, depth). The positive depth direction approaches
 * the focus point while each horizontal unit covers an exponentially smaller region.
 *
 * scale(depth) = initialScale * exp(-depth / depthScale)
 * c = focus + scale * (u * right + v * up + forward)
 *
 * Over exact real numbers this is a diffeomorphism from R^3 to the oriented
 * open half-space (c - focus) dot forward > 0. The implementation rejects depths
 * beyond its configured double-precision range instead of clamping, so it never
 * silently breaks invertibility. It is not a claim that the Mandelbulb is exactly
 * self-similar; it is a continuous deep-zoom chart into the selected boundary point.
 */
public final class ZoomChart {
    private final Vec3d focus;
    private final Vec3d right;
    private final Vec3d up;
    private final Vec3d forward;
    private final double initialScale;
    private final double depthScale;
    private final double minScale;
    private final double maxScale;

    /** Convenience chart looking in the +Z parameter-space direction. */
    public ZoomChart(Vec3d focus, double initialScale, double depthScale) {
        this(focus, new Vec3d(1, 0, 0), new Vec3d(0, 1, 0), new Vec3d(0, 0, 1),
                initialScale, depthScale, 1.0e-14, 1.0e6);
    }

    public ZoomChart(Vec3d focus, Vec3d right, Vec3d up, Vec3d forward,
                     double initialScale, double depthScale) {
        this(focus, right, up, forward, initialScale, depthScale, 1.0e-14, 1.0e6);
    }

    public ZoomChart(Vec3d focus, Vec3d right, Vec3d up, Vec3d forward,
                     double initialScale, double depthScale, double minScale, double maxScale) {
        if (focus == null || !focus.isFinite()) throw new IllegalArgumentException("Focus must be finite.");
        if (right == null || up == null || forward == null
                || !right.isFinite() || !up.isFinite() || !forward.isFinite())
            throw new IllegalArgumentException("Basis vectors must be finite.");
        this.focus = focus;
        this.right = right.normalized();
        this.up = up.normalized();
        this.forward = forward.normalized();
        validateBasis(this.right, this.up, this.forward);
        if (!(initialScale > 0.0) || !Double.isFinite(initialScale))
            throw new IllegalArgumentException("initialScale must be positive and finite.");
        if (!(depthScale > 0.0) || !Double.isFinite(depthScale))
            throw new IllegalArgumentException("depthScale must be positive and finite.");
        if (!(minScale > 0.0) || !(maxScale >= minScale) || !Double.isFinite(maxScale))
            throw new IllegalArgumentException("Invalid scale range.");
        this.initialScale = initialScale;
        this.depthScale = depthScale;
        this.minScale = minScale;
        this.maxScale = maxScale;
    }

    public static ZoomChart defaultMandelbulb() {
        // Numerically selected boundary point of the power-8 Mandelbulb.
        // The forward axis points inward, so increasing depth approaches the boundary.
        Vec3d focus = new Vec3d(0.382813136205154, 0.672755802692745, 0.254081989501331);
        Vec3d outward = new Vec3d(0.469893718292198, 0.825791216998709, 0.311879398866492);
        Vec3d forward = outward.scale(-1.0);
        Vec3d reference = Math.abs(forward.z()) > 0.9
                ? new Vec3d(0, 1, 0) : new Vec3d(0, 0, 1);
        Vec3d right = reference.cross(forward).normalized();
        Vec3d up = forward.cross(right).normalized();
        return new ZoomChart(focus, right, up, forward, 0.12, 48.0);
    }

    public Vec3d toFractal(Vec3d internal) {
        double scale = scaleAtDepth(internal.z());
        Vec3d plane = right.scale(internal.x()).add(up.scale(internal.y()));
        return focus.add(plane.add(forward).scale(scale));
    }

    /** Inverse chart. Returns (u, v, depth), or rejects points outside the supported numeric range. */
    public Vec3d toInternal(Vec3d fractalCoordinate) {
        Vec3d delta = fractalCoordinate.subtract(focus);
        double scale = delta.dot(forward);
        if (!(scale >= minScale && scale <= maxScale)) {
            throw new IllegalArgumentException("Fractal coordinate is outside the representable zoom-chart range.");
        }
        double depth = -depthScale * Math.log(scale / initialScale);
        return new Vec3d(delta.dot(right) / scale, delta.dot(up) / scale, depth);
    }

    public double scaleAtDepth(double depth) {
        if (!Double.isFinite(depth)) throw new IllegalArgumentException("depth must be finite.");
        double exponent = -depth / depthScale;
        double minExponent = Math.log(minScale / initialScale);
        double maxExponent = Math.log(maxScale / initialScale);
        if (exponent < minExponent || exponent > maxExponent) {
            throw new IllegalArgumentException("Depth exceeds the configured double-precision zoom range.");
        }
        double scale = initialScale * Math.exp(exponent);
        if (!(scale > 0.0) || !Double.isFinite(scale)) {
            throw new IllegalArgumentException("Zoom scale is not representable as a finite double.");
        }
        return scale;
    }


    /**
     * Applies the Jacobian of the zoom chart to a local internal-space direction.
     * The returned vector is the first-order displacement in Mandelbulb parameter space.
     */
    public Vec3d jacobianApply(Vec3d internal, Vec3d direction) {
        double scale = scaleAtDepth(internal.z());
        double du = direction.x() - internal.x() * direction.z() / depthScale;
        double dv = direction.y() - internal.y() * direction.z() / depthScale;
        double dd = -direction.z() / depthScale;
        return right.scale(scale * du)
                .add(up.scale(scale * dv))
                .add(forward.scale(scale * dd));
    }

    /** Exact first-order stretch of one direction under the chart Jacobian. */
    public double directionalStretch(Vec3d internal, Vec3d direction) {
        return jacobianApply(internal, direction).length();
    }

    /**
     * Frobenius-norm upper bound for the largest singular value of the Jacobian.
     * It is deliberately conservative and is suitable for safe sphere-tracing steps.
     */
    public double maxStretchUpperBound(Vec3d internal) {
        double scale = scaleAtDepth(internal.z());
        double d2 = depthScale * depthScale;
        double factor = Math.sqrt(2.0 + (internal.x() * internal.x()
                + internal.y() * internal.y() + 1.0) / d2);
        return scale * factor;
    }

    /** Conservative local-distance lower bound: d_internal >= d_parameter / ||J||. */
    public double distanceLowerBoundInInternal(Vec3d internal, double distanceInParameterSpace) {
        if (!(distanceInParameterSpace >= 0.0) || !Double.isFinite(distanceInParameterSpace)) {
            return distanceInParameterSpace == Double.POSITIVE_INFINITY
                    ? Double.POSITIVE_INFINITY : 0.0;
        }
        return distanceInParameterSpace / maxStretchUpperBound(internal);
    }

    public double zoomLevelsAtDepth(double depth) {
        return depth / depthScale / Math.log(2.0);
    }

    private static void validateBasis(Vec3d right, Vec3d up, Vec3d forward) {
        double tolerance = 1.0e-6;
        if (Math.abs(right.length() - 1.0) > tolerance
                || Math.abs(up.length() - 1.0) > tolerance
                || Math.abs(forward.length() - 1.0) > tolerance
                || Math.abs(right.dot(up)) > tolerance
                || Math.abs(right.dot(forward)) > tolerance
                || Math.abs(up.dot(forward)) > tolerance
                || right.cross(up).dot(forward) < 1.0 - tolerance) {
            throw new IllegalArgumentException("Basis must be right-handed and orthonormal.");
        }
    }

    public Vec3d focus() { return focus; }
    public Vec3d right() { return right; }
    public Vec3d up() { return up; }
    public Vec3d forward() { return forward; }
    public double initialScale() { return initialScale; }
    public double depthScale() { return depthScale; }
    public double minScale() { return minScale; }
    public double maxScale() { return maxScale; }
}

