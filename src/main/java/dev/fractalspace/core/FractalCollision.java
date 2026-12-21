package dev.fractalspace.core;

/**
 * Conservative prototype collision against the same Mandelbulb field used by the mesher.
 *
 * The Mandelbulb DE is not an exact signed-distance field. We therefore use the zoom-chart
 * Jacobian's Frobenius bound to make exterior sphere-tracing steps conservative, stop on
 * uncertainty, and expose iteration limits rather than silently tunnelling through geometry.
 */
public final class FractalCollision {
    private final FractalField field;
    private final double skin;
    private final double maxStep;
    private final int maxIterations;

    public FractalCollision(FractalField field, double skin, double maxStep, int maxIterations) {
        if (field == null) throw new IllegalArgumentException("field is required.");
        if (field.mode() != FractalField.Mode.SOLID) {
            throw new IllegalArgumentException("The first collider supports SOLID fields only.");
        }
        if (!(skin > 0.0) || !Double.isFinite(skin)) throw new IllegalArgumentException("skin must be positive.");
        if (!(maxStep > 0.0) || !Double.isFinite(maxStep)) throw new IllegalArgumentException("maxStep must be positive.");
        if (maxIterations < 1) throw new IllegalArgumentException("maxIterations must be >= 1.");
        this.field = field;
        this.skin = skin;
        this.maxStep = maxStep;
        this.maxIterations = maxIterations;
    }

    /** A capsule is sampled with overlapping spheres along its axis. */
    public record Capsule(double radius, double halfSegment, Vec3d up, int samples) {
        public Capsule {
            if (!(radius > 0.0) || !Double.isFinite(radius)) throw new IllegalArgumentException("radius must be positive.");
            if (!(halfSegment >= 0.0) || !Double.isFinite(halfSegment)) throw new IllegalArgumentException("halfSegment must be >= 0.");
            if (up == null || !up.isFinite() || up.lengthSquared() < 1.0e-20) throw new IllegalArgumentException("up must be nonzero.");
            if (samples < 2 || samples > 17) throw new IllegalArgumentException("samples must be in [2,17].");
            up = up.normalized();
        }

        public static Capsule playerLike(double radius, double halfSegment, Vec3d up) {
            return new Capsule(radius, halfSegment, up, 5);
        }
    }

    public record MoveResult(Vec3d position, Vec3d appliedDisplacement, boolean collided,
                             boolean iterationLimitReached, Vec3d collisionNormal, int iterations) {}

    private record Clearance(double value, Vec3d worstCentre) {}
    private record SweepResult(Vec3d position, boolean collided, boolean limited,
                               double fraction, Vec3d normal, int iterations) {}

    /** Signed conservative clearance for a sphere: positive is clear, zero is contact. */
    public double sphereClearance(Vec3d centre, double radius) {
        if (!(radius >= 0.0) || !Double.isFinite(radius)) throw new IllegalArgumentException("radius must be finite and >= 0.");
        FractalField.FieldSample sample = field.sampleInternal(centre);
        if (!sample.escaped()) return -Math.max(radius + field.shellThickness(), skin);
        double localLowerBound = sample.distanceEstimateInInternalSpace();
        return localLowerBound - radius - field.shellThickness();
    }

    public boolean isCapsuleClear(Vec3d position, Capsule capsule) {
        return capsuleClearance(position, capsule).value > 0.0;
    }

    /** Sweep a capsule along displacement and slide along up to three contact surfaces. */
    public MoveResult moveCapsule(Vec3d start, Vec3d displacement, Capsule capsule) {
        if (start == null || displacement == null || capsule == null
                || !start.isFinite() || !displacement.isFinite()) {
            throw new IllegalArgumentException("start, displacement and capsule must be finite/non-null.");
        }
        Vec3d position = start;
        Vec3d remaining = displacement;
        Vec3d lastNormal = Vec3d.ZERO;
        boolean collided = false;
        boolean limited = false;
        int totalIterations = 0;

        for (int pass = 0; pass < 3 && remaining.lengthSquared() > 1.0e-16; pass++) {
            SweepResult sweep = sweepOne(position, remaining, capsule);
            totalIterations += sweep.iterations;
            position = sweep.position;
            limited |= sweep.limited;
            if (!sweep.collided) {
                remaining = Vec3d.ZERO;
                break;
            }
            collided = true;
            lastNormal = sweep.normal;
            Vec3d leftover = remaining.scale(Math.max(0.0, 1.0 - sweep.fraction));
            double intoSurface = leftover.dot(lastNormal);
            if (intoSurface < 0.0) leftover = leftover.subtract(lastNormal.scale(intoSurface));
            remaining = leftover;
            if (remaining.lengthSquared() < 1.0e-12) break;
            position = position.add(lastNormal.scale(skin * 1.5));
        }

        return new MoveResult(position, position.subtract(start), collided, limited,
                lastNormal, totalIterations);
    }

    private SweepResult sweepOne(Vec3d start, Vec3d displacement, Capsule capsule) {
        double length = displacement.length();
        if (length < 1.0e-12) return new SweepResult(start, false, false, 1.0, Vec3d.ZERO, 0);
        Vec3d direction = displacement.scale(1.0 / length);
        Clearance initial = capsuleClearance(start, capsule);
        if (initial.value <= skin) {
            Vec3d normal = estimateNormal(initial.worstCentre, direction);
            return new SweepResult(start, true, false, 0.0, normal, 1);
        }

        double travelled = 0.0;
        double previousSafe = 0.0;
        for (int i = 0; i < maxIterations; i++) {
            Vec3d candidate = start.add(direction.scale(travelled));
            Clearance clearance = capsuleClearance(candidate, capsule);
            if (clearance.value <= skin) {
                double low = previousSafe;
                double high = travelled;
                Vec3d worst = clearance.worstCentre;
                for (int b = 0; b < 18; b++) {
                    double mid = (low + high) * 0.5;
                    Clearance c = capsuleClearance(start.add(direction.scale(mid)), capsule);
                    if (c.value > skin) low = mid;
                    else { high = mid; worst = c.worstCentre; }
                }
                double safeT = Math.max(0.0, low - skin * 0.25);
                Vec3d safePosition = start.add(direction.scale(safeT));
                Vec3d normal = estimateNormal(worst, direction);
                return new SweepResult(safePosition, true, false, safeT / length, normal, i + 19);
            }

            previousSafe = travelled;
            double advance = Math.min(maxStep, Math.max(skin, clearance.value * 0.8));
            travelled += advance;
            if (travelled >= length) {
                return new SweepResult(start.add(displacement), false, false, 1.0, Vec3d.ZERO, i + 1);
            }
        }

        // Do not guess through untested space: stop at the last known-safe point.
        Vec3d safePosition = start.add(direction.scale(previousSafe));
        Vec3d normal = estimateNormal(capsuleClearance(safePosition, capsule).worstCentre, direction);
        return new SweepResult(safePosition, true, true, previousSafe / length, normal, maxIterations);
    }

    private Clearance capsuleClearance(Vec3d position, Capsule capsule) {
        double minimum = Double.POSITIVE_INFINITY;
        Vec3d worst = position;
        for (int i = 0; i < capsule.samples; i++) {
            double t = capsule.samples == 1 ? 0.0 : (i / (double) (capsule.samples - 1)) * 2.0 - 1.0;
            Vec3d centre = position.add(capsule.up.scale(t * capsule.halfSegment));
            double value = sphereClearance(centre, capsule.radius);
            if (value < minimum) {
                minimum = value;
                worst = centre;
            }
        }
        return new Clearance(minimum, worst);
    }

    private Vec3d estimateNormal(Vec3d point, Vec3d fallbackDirection) {
        double h = Math.max(0.002, skin * 0.75);
        double dx = pointClearance(point.add(new Vec3d(h, 0, 0))) - pointClearance(point.add(new Vec3d(-h, 0, 0)));
        double dy = pointClearance(point.add(new Vec3d(0, h, 0))) - pointClearance(point.add(new Vec3d(0, -h, 0)));
        double dz = pointClearance(point.add(new Vec3d(0, 0, h))) - pointClearance(point.add(new Vec3d(0, 0, -h)));
        Vec3d gradient = new Vec3d(dx, dy, dz).normalized();
        return gradient.lengthSquared() > 0.5 ? gradient : fallbackDirection.scale(-1.0).normalized();
    }

    private double pointClearance(Vec3d point) {
        FractalField.FieldSample sample = field.sampleInternal(point);
        if (!sample.escaped()) return -1.0;
        return sample.distanceEstimateInInternalSpace() - field.shellThickness();
    }
}
