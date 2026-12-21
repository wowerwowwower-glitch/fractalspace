package dev.fractalspace.render;

import dev.fractalspace.core.Vec3d;

/** Camera expressed in the unbounded internal coordinates (u,v,depth) of ZoomChart. */
public record FractalCamera(Vec3d position, Vec3d forward, Vec3d up, double verticalFovDegrees) {
    public FractalCamera {
        if (position == null || forward == null || up == null
                || !position.isFinite() || !forward.isFinite() || !up.isFinite()) {
            throw new IllegalArgumentException("Camera vectors must be finite.");
        }
        if (!(verticalFovDegrees > 1.0 && verticalFovDegrees < 170.0)) {
            throw new IllegalArgumentException("FOV must be in (1,170) degrees.");
        }
        forward = forward.normalized();
        up = up.subtract(forward.scale(up.dot(forward))).normalized();
        if (forward.lengthSquared() == 0.0 || up.lengthSquared() == 0.0) {
            throw new IllegalArgumentException("Camera basis is degenerate.");
        }
    }

    public static FractalCamera lookAt(Vec3d position, Vec3d target, Vec3d worldUp, double fov) {
        Vec3d forward = target.subtract(position).normalized();
        return new FractalCamera(position, forward, worldUp, fov);
    }

    public Vec3d right() { return forward.cross(up).normalized(); }
}
