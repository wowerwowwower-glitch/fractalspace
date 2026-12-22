package dev.fractalspace.core;

/**
 * Continuous capsule collision against the same implicit Mandelbulb set as the renderer.
 *
 * The derivative estimator is only a conservative lower-bound step hint, not an exact SDF.
 * To avoid treating the player's radius as an artificial DE subtraction (which made the
 * collider stop several blocks before the rendered surface), this solver samples the actual
 * capsule boundary: seven axial rings, with sixteen azimuth samples per non-zero ring. It then
 * sweeps those samples through the field with a strict world-space step cap and bisects the
 * first penetration. If the step budget is exhausted, movement fails closed.
 */
public final class WorldFractalCollider {
    private static final int POWER = 8;
    /** Keep this equal to the renderer's uIterations so both sides classify the same field. */
    public static final int FIELD_ITERATIONS = 18;
    private static final double BAILOUT = 2.0;
    private static final int RING_SAMPLES = 16;
    private static final int MAX_SWEEP_STEPS = 128;
    private static final int BISECTION_STEPS = 14;
    /** A spherical free chamber joined to the +local-Z entrance by a carved capsule. */
    public static final double CHAMBER_RADIUS = 0.72;
    public static final double TUNNEL_RADIUS = 0.44;
    private static final double TUNNEL_START_Z = 0.10;
    private static final double TUNNEL_END_Z = 2.10;

    private final FractalVolume volume;
    private final double sizeFactor;
    private final double skin;
    private final double maxStep;

    public WorldFractalCollider(FractalVolume volume, double sizeFactor, double skin, double maxStep) {
        if (volume == null) throw new IllegalArgumentException("volume is required.");
        if (!(sizeFactor > 0.0) || !Double.isFinite(sizeFactor)) throw new IllegalArgumentException("sizeFactor must be positive.");
        if (!(skin > 0.0) || !Double.isFinite(skin)) throw new IllegalArgumentException("skin must be positive.");
        if (!(maxStep > 0.0) || !Double.isFinite(maxStep)) throw new IllegalArgumentException("maxStep must be positive.");
        this.volume = volume;
        this.sizeFactor = sizeFactor;
        this.skin = skin;
        this.maxStep = Math.min(maxStep, 0.10);
    }

    public record MoveResult(Vec3d displacement, boolean collided, boolean iterationLimited,
                             Vec3d normal, int fieldSamples) {}

    private record Clearance(double value, Vec3d worstPoint, int samples) {}
    private record Recovery(Vec3d position, boolean limited, int samples, Vec3d normal) {}
    private record Sweep(Vec3d position, boolean hit, boolean limited, double fraction,
                         Vec3d normal, int samples) {}

    public MoveResult moveCapsule(Vec3d feet, Vec3d requested, double radius, double height) {
        if (feet == null || requested == null || !feet.isFinite() || !requested.isFinite())
            throw new IllegalArgumentException("Positions must be finite.");
        if (!(radius > 0.0) || !(height > radius * 2.0) || !Double.isFinite(height))
            throw new IllegalArgumentException("Invalid capsule dimensions.");
        if (requested.lengthSquared() < 1e-14 || !volume.intersectsBroadphase(
                feet.add(new Vec3d(0, height * 0.5, 0)), sizeFactor, height + requested.length() + 1.0)) {
            return new MoveResult(requested, false, false, Vec3d.ZERO, 0);
        }

        Recovery recovery = recoverInitialPenetration(feet, radius, height);
        Vec3d position = recovery.position;
        Vec3d remaining = requested;
        Vec3d lastNormal = recovery.normal;
        boolean collided = !position.equals(feet);
        boolean limited = recovery.limited;
        int samples = recovery.samples;
        if (recovery.limited) {
            // Penetration recovery failed to find a free capsule position. Do not apply
            // any requested movement from an unresolved embedded state.
            return new MoveResult(Vec3d.ZERO, true, true, lastNormal, samples);
        }

        // Two passes allow the player to slide tangentially after the first contact.
        for (int pass = 0; pass < 2 && remaining.lengthSquared() > 1e-14; pass++) {
            Sweep sweep = sweepCapsule(position, remaining, radius, height);
            samples += sweep.samples;
            position = sweep.position;
            limited |= sweep.limited;
            if (!sweep.hit) {
                remaining = Vec3d.ZERO;
                break;
            }

            collided = true;
            lastNormal = sweep.normal;
            Vec3d rest = remaining.scale(Math.max(0.0, 1.0 - sweep.fraction));
            double into = rest.dot(lastNormal);
            if (into < 0.0) rest = rest.subtract(lastNormal.scale(into));
            remaining = rest;
            // Nudge only to the free side; this is smaller than a visible movement step.
            position = position.add(lastNormal.scale(skin * 1.1));
        }

        return new MoveResult(position.subtract(feet), collided, limited, lastNormal, samples);
    }

    private Sweep sweepCapsule(Vec3d start, Vec3d displacement, double radius, double height) {
        double length = displacement.length();
        if (length < 1e-12) return new Sweep(start, false, false, 1.0, Vec3d.ZERO, 0);
        Vec3d direction = displacement.scale(1.0 / length);
        double travelled = 0.0;
        double safe = 0.0;
        int samples = 0;

        Clearance initial = capsuleClearance(start, radius, height);
        samples += initial == null ? 0 : initial.samples;
        if (initial != null && initial.value <= 0.0) {
            Vec3d normal = estimateNormal(initial.worstPoint);
            return new Sweep(start, true, false, 0.0, normal, samples + 6);
        }

        for (int i = 0; i < MAX_SWEEP_STEPS && travelled < length; i++) {
            Vec3d candidate = start.add(direction.scale(travelled));
            Clearance current = capsuleClearance(candidate, radius, height);
            samples += current == null ? 0 : current.samples;
            if (current != null && current.value <= 0.0) {
                double low = safe;
                double high = travelled;
                Vec3d worst = current.worstPoint;
                for (int b = 0; b < BISECTION_STEPS; b++) {
                    double mid = (low + high) * 0.5;
                    Clearance test = capsuleClearance(start.add(direction.scale(mid)), radius, height);
                    samples += test == null ? 0 : test.samples;
                    if (test == null || test.value > 0.0) {
                        low = mid;
                    } else {
                        high = mid;
                        worst = test.worstPoint;
                    }
                }
                double safeT = Math.max(0.0, low - skin * 0.15);
                Vec3d safePosition = start.add(direction.scale(safeT));
                return new Sweep(safePosition, true, false, safeT / length,
                        estimateNormal(worst), samples + 6);
            }

            safe = travelled;
            double clearance = current == null ? maxStep : current.value;
            // DE is a conservative step hint. A hard world-space cap prevents tunnelling
            // even when the distance estimate is optimistic in a highly folded region.
            double advance = Math.max(0.012, Math.min(maxStep, clearance * 0.65));
            travelled = Math.min(length, travelled + advance);
        }

        if (travelled >= length) {
            // The loop samples the last point before each advance. Always inspect the exact
            // endpoint as well: otherwise a short final interval could end inside a thin wall.
            Vec3d endPosition = start.add(displacement);
            Clearance endpoint = capsuleClearance(endPosition, radius, height);
            samples += endpoint == null ? 0 : endpoint.samples;
            if (endpoint == null || endpoint.value > 0.0) {
                return new Sweep(endPosition, false, false, 1.0, Vec3d.ZERO, samples);
            }

            double low = safe;
            double high = length;
            Vec3d worst = endpoint.worstPoint;
            for (int b = 0; b < BISECTION_STEPS; b++) {
                double mid = (low + high) * 0.5;
                Clearance test = capsuleClearance(start.add(direction.scale(mid)), radius, height);
                samples += test == null ? 0 : test.samples;
                if (test == null || test.value > 0.0) {
                    low = mid;
                } else {
                    high = mid;
                    worst = test.worstPoint;
                }
            }
            double safeT = Math.max(0.0, low - skin * 0.15);
            return new Sweep(start.add(direction.scale(safeT)), true, false,
                    safeT / length, estimateNormal(worst), samples + 6);
        }

        // Unknown remainder is treated as blocked. Never allow movement through an untested wall.
        Vec3d safePosition = start.add(direction.scale(safe));
        Clearance safeClearance = capsuleClearance(safePosition, radius, height);
        Vec3d normal = safeClearance == null ? direction.scale(-1.0) : estimateNormal(safeClearance.worstPoint);
        return new Sweep(safePosition, true, true, safe / length, normal, samples + (safeClearance == null ? 0 : safeClearance.samples) + 6);
    }

    private Clearance capsuleClearance(Vec3d feet, double radius, double height) {
        // A vertical capsule is a cylinder between its cap centres plus two hemispheres.
        // Sample the true radial profile at seven heights, not points on its centreline.
        double minimum = Double.POSITIVE_INFINITY;
        Vec3d worst = null;
        int samples = 0;
        double halfR = radius * radius;
        for (int yi = 0; yi < 7; yi++) {
            double y = switch (yi) {
                case 0 -> 0.0;
                case 1 -> radius * 0.5;
                case 2 -> radius;
                case 3 -> height * 0.5;
                case 4 -> height - radius;
                case 5 -> height - radius * 0.5;
                default -> height;
            };
            double radial;
            if (y < radius) {
                double dy = radius - y;
                radial = Math.sqrt(Math.max(0.0, halfR - dy * dy));
            } else if (y > height - radius) {
                double dy = y - (height - radius);
                radial = Math.sqrt(Math.max(0.0, halfR - dy * dy));
            } else {
                radial = radius;
            }
            int count = radial < 1e-8 ? 1 : RING_SAMPLES;
            for (int i = 0; i < count; i++) {
                double angle = 2.0 * Math.PI * i / count;
                Vec3d point = feet.add(new Vec3d(Math.cos(angle) * radial, y, Math.sin(angle) * radial));
                double value = pointClearance(point);
                samples++;
                if (value < minimum) {
                    minimum = value;
                    worst = point;
                }
            }
        }
        return worst == null || minimum == Double.POSITIVE_INFINITY ? null : new Clearance(minimum, worst, samples);
    }

    private Recovery recoverInitialPenetration(Vec3d feet, double radius, double height) {
        Vec3d position = feet;
        Clearance clearance = capsuleClearance(position, radius, height);
        if (clearance == null || clearance.value > 0.0) {
            return new Recovery(position, false, clearance == null ? 0 : clearance.samples, Vec3d.ZERO);
        }
        int samples = clearance.samples;
        Vec3d normal = estimateNormal(clearance.worstPoint);
        for (int i = 0; i < 96; i++) {
            position = position.add(normal.scale(0.055));
            clearance = capsuleClearance(position, radius, height);
            if (clearance == null) return new Recovery(position, false, samples, normal);
            samples += clearance.samples;
            if (clearance.value > 0.0) return new Recovery(position, false, samples, normal);
            if ((i & 3) == 3) normal = estimateNormal(clearance.worstPoint);
        }
        return new Recovery(position, true, samples, normal);
    }

    private double pointClearance(Vec3d world) {
        Vec3d p = volume.toParameter(world, sizeFactor);
        if (p.lengthSquared() > volume.boundRadius() * volume.boundRadius()) return Double.POSITIVE_INFINITY;
        Mandelbulb.Sample sample = Mandelbulb.sample(p, POWER, FIELD_ITERATIONS, BAILOUT);
        double cavityDistance = cavityDistance(p);
        if (cavityDistance < 0.0) {
            // The carved free region overrides bulb membership and its exterior DE
            // on both sides of the escape boundary, keeping the rendered opening open.
            return -cavityDistance * volume.effectiveRadius(sizeFactor) - skin;
        }
        if (!sample.escaped()) {
            // Occupied is negative. The cavity is a smooth union of a sphere and
            // a capsule, subtracted from the Mandelbulb membership set.
            return -skin;
        }
        // Surface samples already lie on the player's capsule hull: do not subtract its radius again.
        return sample.distanceEstimate() * volume.effectiveRadius(sizeFactor) * 0.55 - skin;
    }

    private Vec3d estimateNormal(Vec3d worldPoint) {
        Vec3d p = volume.toParameter(worldPoint, sizeFactor);
        double e = 0.0025;
        double dx = signedPotential(p.add(new Vec3d(e, 0, 0))) - signedPotential(p.subtract(new Vec3d(e, 0, 0)));
        double dy = signedPotential(p.add(new Vec3d(0, e, 0))) - signedPotential(p.subtract(new Vec3d(0, e, 0)));
        double dz = signedPotential(p.add(new Vec3d(0, 0, e))) - signedPotential(p.subtract(new Vec3d(0, 0, e)));
        // Smooth escape potential increases toward the filled set, so negate its gradient.
        Vec3d local = new Vec3d(-dx, -dy, -dz).normalized();
        if (local.lengthSquared() < 0.5) local = p.normalized();
        Vec3d world = volume.right().scale(local.x())
                .add(volume.up().scale(local.y()))
                .add(volume.forward().scale(local.z())).normalized();
        return world.lengthSquared() > 0.5 ? world : volume.forward();
    }

    private double signedPotential(Vec3d p) {
        if (p.lengthSquared() > volume.boundRadius() * volume.boundRadius()) return 0.0;
        Mandelbulb.Sample sample = Mandelbulb.sample(p, POWER, FIELD_ITERATIONS, BAILOUT);
        if (!sample.escaped()) {
            double cavity = cavityDistance(p);
            if (cavity < 0.08) return cavity;
            return 1.0;
        }
        return sample.smoothIterations();
    }

    /** Signed distance to the union of the chamber sphere and entrance capsule. */
    public static double cavityDistance(Vec3d p) {
        double chamber = p.length() - CHAMBER_RADIUS;
        double z = Math.max(TUNNEL_START_Z, Math.min(TUNNEL_END_Z, p.z()));
        double dx = p.x();
        double dy = p.y();
        double dz = p.z() - z;
        double tunnel = Math.sqrt(dx * dx + dy * dy + dz * dz) - TUNNEL_RADIUS;
        return Math.min(chamber, tunnel);
    }
}
