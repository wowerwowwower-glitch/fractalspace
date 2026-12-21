import dev.fractalspace.core.FractalVolume;
import dev.fractalspace.core.Mandelbulb;
import dev.fractalspace.core.Vec3d;

public final class FractalVolumeSelfTest {
    public static void main(String[] args) {
        FractalVolume volume = new FractalVolume(
                new Vec3d(0.5, 0.5, -8.5),
                new Vec3d(1, 0, 0),
                new Vec3d(0, 1, 0),
                new Vec3d(0, 0, 1),
                4.2,
                1.9);

        assertNear(volume.toParameter(volume.center(), 1.0), Vec3d.ZERO, 1e-12, "center maps to origin");
        assertNear(volume.toParameter(volume.center().add(volume.right().scale(4.2)), 1.0),
                new Vec3d(1, 0, 0), 1e-12, "right basis maps to +X");
        assertNear(volume.toParameter(volume.center().add(volume.up().scale(4.2)), 1.0),
                new Vec3d(0, 1, 0), 1e-12, "up basis maps to +Y");
        assertNear(volume.toParameter(volume.center().add(volume.forward().scale(4.2)), 1.0),
                new Vec3d(0, 0, 1), 1e-12, "forward basis maps to +Z");

        Vec3d anchorCenter = new Vec3d(0.5, 0.5, 0.5);
        Vec3d anchorLocal = volume.toParameter(anchorCenter, 1.0);
        if (Math.abs(anchorLocal.z() - 9.0 / 4.2) > 1e-12) {
            throw new AssertionError("anchor-to-volume offset is not 9 world blocks: " + anchorLocal);
        }
        assertNear(volume.directionToLocal(new Vec3d(0, 0, -1)), new Vec3d(0, 0, -1), 1e-12,
                "camera forward direction transforms consistently");
        if (Mandelbulb.sample(new Vec3d(0.0, 0.267, 0.82), 8, 18, 2.0).escaped()) {
            throw new AssertionError("interior raymarch test point must lie in the filled Mandelbulb set");
        }

        if (!volume.intersectsBroadphase(anchorCenter, 1.0, 3.0)) {
            throw new AssertionError("anchor trigger/player broadphase should overlap active volume sweep range");
        }
        if (volume.intersectsBroadphase(new Vec3d(100, 100, 100), 1.0, 0.0)) {
            throw new AssertionError("distant point should be outside broadphase");
        }
        if (Math.abs(volume.effectiveRadius(2.0) - 8.4) > 1e-12
                || Math.abs(volume.effectiveRadius(0.25) - 1.05) > 1e-12
                || Math.abs(volume.effectiveRadius(4.0) - 16.8) > 1e-12) {
            throw new AssertionError("physical world scaling is incorrect");
        }

        boolean rejected = false;
        try {
            new FractalVolume(Vec3d.ZERO, new Vec3d(1, 0, 0), new Vec3d(0, 1, 0),
                    new Vec3d(0, 0, -1), 4.2, 1.9);
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        if (!rejected) throw new AssertionError("left-handed volume basis must be rejected");

        System.out.println("FRACTAL_VOLUME_FRAME=PASS");
        System.out.println("ANCHOR_TO_VOLUME_PLACEMENT=PASS");
        System.out.println("WORLD_SPACE_SCALE=PASS");
        System.out.println("RIGHT_HANDED_FRAME_VALIDATION=PASS");
        System.out.println("INTERIOR_TEST_ORIGIN_IS_NON_ESCAPED=PASS");
    }

    private static void assertNear(Vec3d actual, Vec3d expected, double epsilon, String label) {
        if (actual.subtract(expected).length() > epsilon) {
            throw new AssertionError(label + ": expected=" + expected + " actual=" + actual);
        }
    }
}
