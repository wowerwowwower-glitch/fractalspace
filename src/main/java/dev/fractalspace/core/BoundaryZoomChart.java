package dev.fractalspace.core;

/**
 * A smooth, reversible coordinate chart centred on a selected Mandelbulb
 * boundary point.
 *
 * Internal coordinates (u,v,d) are unbounded. The signed depth d crosses the
 * boundary at d=0: d<0 approaches from the exterior and d>0 proceeds into the
 * interior along the selected inward normal. The transverse scale decreases
 * on BOTH sides as |d| grows, so the same local fractal pattern is continually
 * magnified without a portal, teleport, or one-way state transition.
 *
 * C(u,v,d) = focus + s(d) * (u*right + v*up) + h(d) * inward
 *
 * s(d) = s0 * exp(-(sqrt(d*d + a*a) - a) / L)
 * h(d) = H * tanh(d / N)
 *
 * For every finite d, s(d)>0 and h'(d)>0. The Jacobian determinant is
 * s(d)^2*h'(d)>0, so the map is locally invertible and orientation-preserving.
 * The inverse is analytic inside the open slab |dot(p-focus,inward)|<H.
 *
 * The chart is a local geometric model around one boundary patch. It does not
 * claim the entire Mandelbulb is globally self-similar or that the selected
 * normal remains inside the set for arbitrary H; the default parameters are
 * calibrated against the power-8, bailout-2 Mandelbulb evaluator.
 */
public final class BoundaryZoomChart {
    private final Vec3d focus;
    private final Vec3d right;
    private final Vec3d up;
    private final Vec3d inward;
    private final double initialScale;
    private final double scaleDepth;
    private final double smoothing;
    private final double inwardExtent;
    private final double normalDepthScale;
    private final double minScale;

    public BoundaryZoomChart(Vec3d focus, Vec3d right, Vec3d up, Vec3d inward,
                             double initialScale, double scaleDepth, double smoothing,
                             double inwardExtent, double normalDepthScale, double minScale) {
        if (focus == null || !focus.isFinite()) {
            throw new IllegalArgumentException("focus must be finite");
        }
        if (right == null || up == null || inward == null
                || !right.isFinite() || !up.isFinite() || !inward.isFinite()) {
            throw new IllegalArgumentException("basis vectors must be finite");
        }
        this.focus = focus;
        this.right = right.normalized();
        this.up = up.normalized();
        this.inward = inward.normalized();
        validateBasis(this.right, this.up, this.inward);
        if (!(initialScale > 0.0) || !Double.isFinite(initialScale)) {
            throw new IllegalArgumentException("initialScale must be positive and finite");
        }
        if (!(scaleDepth > 0.0) || !Double.isFinite(scaleDepth)) {
            throw new IllegalArgumentException("scaleDepth must be positive and finite");
        }
        if (!(smoothing > 0.0) || !Double.isFinite(smoothing)) {
            throw new IllegalArgumentException("smoothing must be positive and finite");
        }
        if (!(inwardExtent > 0.0) || !Double.isFinite(inwardExtent)) {
            throw new IllegalArgumentException("inwardExtent must be positive and finite");
        }
        if (!(normalDepthScale > 0.0) || !Double.isFinite(normalDepthScale)) {
            throw new IllegalArgumentException("normalDepthScale must be positive and finite");
        }
        if (!(minScale > 0.0) || !(minScale < initialScale) || !Double.isFinite(minScale)) {
            throw new IllegalArgumentException("minScale must be positive and smaller than initialScale");
        }
        this.initialScale = initialScale;
        this.scaleDepth = scaleDepth;
        this.smoothing = smoothing;
        this.inwardExtent = inwardExtent;
        this.normalDepthScale = normalDepthScale;
        this.minScale = minScale;
    }

    public static BoundaryZoomChart defaultMandelbulb() {
        // Numerically calibrated power-8/bailout-2 boundary point. The normal
        // points into the non-escaped set for a useful local interior interval.
        Vec3d focus = new Vec3d(0.3842545088136888, 0.6735291169556537, 0.2544179988264286);
        Vec3d inward = new Vec3d(0.1916793541363932, -0.9281840885988932, -0.3189566159679042);
        Vec3d reference = new Vec3d(0, 0, 1);
        Vec3d right = reference.cross(inward).normalized();
        Vec3d up = inward.cross(right).normalized();
        return new BoundaryZoomChart(focus, right, up, inward,
                0.12, 6.0, 1.0, 0.45, 128.0, 1.0e-14);
    }

    /** Local transverse scale. It is even in d and strictly positive. */
    public double scaleAtDepth(double depth) {
        requireFiniteDepth(depth);
        double smoothAbs = Math.sqrt(depth * depth + smoothing * smoothing) - smoothing;
        double scale = initialScale * Math.exp(-smoothAbs / scaleDepth);
        if (!(scale >= minScale) || !Double.isFinite(scale)) {
            throw new IllegalArgumentException("depth exceeds the configured chart scale range");
        }
        return scale;
    }

    /** Derivative ds/dd. */
    public double scaleDerivativeAtDepth(double depth) {
        double root = Math.sqrt(depth * depth + smoothing * smoothing);
        return -scaleAtDepth(depth) * depth / (scaleDepth * root);
    }

    /** Signed displacement along the inward normal; zero is the boundary. */
    public double normalOffsetAtDepth(double depth) {
        requireFiniteDepth(depth);
        return inwardExtent * Math.tanh(depth / normalDepthScale);
    }

    /** Derivative dh/dd, strictly positive for every finite depth. */
    public double normalDerivativeAtDepth(double depth) {
        double t = Math.tanh(depth / normalDepthScale);
        return (inwardExtent / normalDepthScale) * (1.0 - t * t);
    }

    /** Map an internal position to Mandelbulb parameter space. */
    public Vec3d toParameter(Vec3d internal) {
        if (internal == null || !internal.isFinite()) {
            throw new IllegalArgumentException("internal point must be finite");
        }
        double scale = scaleAtDepth(internal.z());
        return focus
                .add(right.scale(internal.x() * scale))
                .add(up.scale(internal.y() * scale))
                .add(inward.scale(normalOffsetAtDepth(internal.z())));
    }

    /**
     * Exact inverse for points in the chart's open slab. A point on either
     * limiting plane is at infinite internal depth and is intentionally not
     * representable.
     */
    public Vec3d toInternal(Vec3d parameter) {
        if (parameter == null || !parameter.isFinite()) {
            throw new IllegalArgumentException("parameter point must be finite");
        }
        Vec3d delta = parameter.subtract(focus);
        double normal = delta.dot(inward);
        double ratio = normal / inwardExtent;
        if (!(Math.abs(ratio) < 1.0)) {
            throw new IllegalArgumentException("point is outside the chart's open normal slab");
        }
        double depth = normalDepthScale * atanh(ratio);
        double scale = scaleAtDepth(depth);
        return new Vec3d(delta.dot(right) / scale, delta.dot(up) / scale, depth);
    }

    /** Apply the exact Jacobian J(u,v,d) to an internal-space direction. */
    public Vec3d jacobianApply(Vec3d internal, Vec3d direction) {
        if (internal == null || direction == null || !internal.isFinite() || !direction.isFinite()) {
            throw new IllegalArgumentException("internal point and direction must be finite");
        }
        double depth = internal.z();
        double scale = scaleAtDepth(depth);
        double scaleDerivative = scaleDerivativeAtDepth(depth);
        double normalDerivative = normalDerivativeAtDepth(depth);
        double dd = direction.z();
        return right.scale(scale * direction.x() + scaleDerivative * internal.x() * dd)
                .add(up.scale(scale * direction.y() + scaleDerivative * internal.y() * dd))
                .add(inward.scale(normalDerivative * dd));
    }

    /**
     * Frobenius norm of J, an upper bound for the largest singular value.
     * This is a local first-order bound; a sphere-tracing implementation still
     * applies a safety factor for finite steps and the approximate Mandelbulb DE.
     */
    public double maxStretchUpperBound(Vec3d internal) {
        double scale = scaleAtDepth(internal.z());
        double ds = scaleDerivativeAtDepth(internal.z());
        double dh = normalDerivativeAtDepth(internal.z());
        return Math.sqrt(2.0 * scale * scale
                + ds * ds * (internal.x() * internal.x() + internal.y() * internal.y())
                + dh * dh);
    }

    public double distanceLowerBoundInternal(Vec3d internal, double parameterDistance) {
        if (!(parameterDistance >= 0.0) || Double.isNaN(parameterDistance)) return 0.0;
        if (parameterDistance == Double.POSITIVE_INFINITY) return Double.POSITIVE_INFINITY;
        return parameterDistance / maxStretchUpperBound(internal);
    }

    /** Signed number of transverse zoom octaves relative to the boundary. */
    public double zoomOctavesAtDepth(double depth) {
        double octaves = Math.log(initialScale / scaleAtDepth(depth)) / Math.log(2.0);
        return Math.copySign(octaves, depth);
    }

    /** Signed internal depth corresponding to a requested signed octave count. */
    public double depthForOctaves(double octaves) {
        if (!Double.isFinite(octaves)) throw new IllegalArgumentException("octaves must be finite");
        double smoothAbs = smoothing + scaleDepth * Math.log(2.0) * Math.abs(octaves);
        double depth = Math.sqrt(Math.max(0.0, smoothAbs * smoothAbs - smoothing * smoothing));
        return Math.copySign(depth, octaves);
    }

    /** Positive depth at which the requested transverse scale is reached. */
    public double depthForScale(double targetScale) {
        if (!(targetScale > 0.0) || targetScale > initialScale || !Double.isFinite(targetScale)) {
            throw new IllegalArgumentException("targetScale must be in (0, initialScale]");
        }
        double smoothAbs = smoothing + scaleDepth * Math.log(initialScale / targetScale);
        return Math.sqrt(Math.max(0.0, smoothAbs * smoothAbs - smoothing * smoothing));
    }

    public int sideAtDepth(double depth) {
        if (depth < 0.0) return -1;
        if (depth > 0.0) return 1;
        return 0;
    }

    public Vec3d focus() { return focus; }
    public Vec3d right() { return right; }
    public Vec3d up() { return up; }
    public Vec3d inward() { return inward; }
    /** Kept as an alias for 0.6 renderer integrations. */
    public Vec3d forward() { return inward; }
    public double initialScale() { return initialScale; }
    public double depthScale() { return scaleDepth; }
    public double smoothing() { return smoothing; }
    public double inwardExtent() { return inwardExtent; }
    public double normalDepthScale() { return normalDepthScale; }
    public double minScale() { return minScale; }

    private static double atanh(double value) {
        return 0.5 * Math.log((1.0 + value) / (1.0 - value));
    }

    private static void requireFiniteDepth(double depth) {
        if (!Double.isFinite(depth)) throw new IllegalArgumentException("depth must be finite");
    }

    private static void validateBasis(Vec3d right, Vec3d up, Vec3d inward) {
        double eps = 1.0e-6;
        if (Math.abs(right.length() - 1.0) > eps || Math.abs(up.length() - 1.0) > eps
                || Math.abs(inward.length() - 1.0) > eps
                || Math.abs(right.dot(up)) > eps || Math.abs(right.dot(inward)) > eps
                || Math.abs(up.dot(inward)) > eps || right.cross(up).dot(inward) < 1.0 - eps) {
            throw new IllegalArgumentException("basis must be right-handed and orthonormal");
        }
    }
}
