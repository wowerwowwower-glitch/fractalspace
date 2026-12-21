package dev.fractalspace.core;

/**
 * A finite world-space placement of the power-8 Mandelbulb field.
 * The axes are an orthonormal, right-handed frame and radius maps world blocks
 * to Mandelbulb parameter units. The anchor itself is deliberately separate:
 * it is a trigger/handle, while this volume is the actual implicit geometry.
 */
public record FractalVolume(Vec3d center, Vec3d right, Vec3d up, Vec3d forward,
                            double radius, double boundRadius) {
    public FractalVolume {
        if (center == null || right == null || up == null || forward == null
                || !center.isFinite() || !right.isFinite() || !up.isFinite() || !forward.isFinite()) {
            throw new IllegalArgumentException("Volume vectors must be finite.");
        }
        right = right.normalized();
        up = up.normalized();
        forward = forward.normalized();
        if (Math.abs(right.dot(up)) > 1e-6 || Math.abs(right.dot(forward)) > 1e-6
                || Math.abs(up.dot(forward)) > 1e-6
                || right.cross(up).dot(forward) < 1.0 - 1e-6) {
            throw new IllegalArgumentException("Volume basis must be right-handed and orthonormal.");
        }
        if (!(radius > 0.0) || !Double.isFinite(radius)) throw new IllegalArgumentException("radius must be positive.");
        if (!(boundRadius > 1.0) || !Double.isFinite(boundRadius)) throw new IllegalArgumentException("boundRadius must exceed one.");
    }

    /** Convert an absolute world position to dimensionless Mandelbulb coordinates. */
    public Vec3d toParameter(Vec3d world, double sizeFactor) {
        double r = effectiveRadius(sizeFactor);
        Vec3d d = world.subtract(center);
        return new Vec3d(d.dot(right) / r, d.dot(up) / r, d.dot(forward) / r);
    }

    /** Convert a world-space direction into the volume's local orthonormal frame. */
    public Vec3d directionToLocal(Vec3d worldDirection) {
        return new Vec3d(worldDirection.dot(right), worldDirection.dot(up), worldDirection.dot(forward));
    }

    public double effectiveRadius(double sizeFactor) {
        if (!(sizeFactor > 0.0) || !Double.isFinite(sizeFactor)) throw new IllegalArgumentException("sizeFactor must be positive.");
        return radius * sizeFactor;
    }

    public boolean intersectsBroadphase(Vec3d world, double sizeFactor, double padding) {
        double r = effectiveRadius(sizeFactor) * boundRadius + padding;
        return world.subtract(center).lengthSquared() <= r * r;
    }
}
