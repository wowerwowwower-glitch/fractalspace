import dev.fractalspace.core.RadialChart;
import dev.fractalspace.core.Vec3d;

/** Exercises the exact compact-coordinate input mapping used by FractalRuntime. */
public final class RadialChartMovementSelfTest {
    private static void near(Vec3d actual, Vec3d expected, double tolerance, String label) {
        double error = actual.subtract(expected).length();
        if (!(error <= tolerance)) {
            throw new AssertionError(label + ": error=" + error + ", actual=" + actual + ", expected=" + expected);
        }
    }

    private static Vec3d applyCompactInput(Vec3d internal, Vec3d input, double radius) {
        Vec3d compact = RadialChart.toCompact(internal, radius).add(input);
        double maxRadius = radius * (1.0 - 1.0e-8);
        if (compact.length() >= maxRadius) compact = compact.normalized().scale(maxRadius);
        return RadialChart.toInternal(compact, radius);
    }

    public static void main(String[] args) {
        double radius = 24.0;
        Vec3d start = new Vec3d(4.0, -2.0, 3.5);
        Vec3d[] path = {
                new Vec3d(0.20, 0.00, 0.00),
                new Vec3d(0.05, 0.13, 0.02),
                new Vec3d(-0.02, 0.00, 0.24),
                new Vec3d(0.00, -0.07, 0.04),
                new Vec3d(-0.12, -0.06, -0.15)
        };

        Vec3d current = start;
        for (Vec3d step : path) current = applyCompactInput(current, step, radius);
        for (int i = path.length - 1; i >= 0; i--) current = applyCompactInput(current, path[i].scale(-1.0), radius);
        near(current, start, 2.0e-9, "forward/back compact movement must be reversible");

        Vec3d far = new Vec3d(100_000.0, -30_000.0, 80_000.0);
        Vec3d compact = RadialChart.toCompact(far, radius);
        Vec3d restored = RadialChart.toInternal(compact, radius);
        near(restored, far, 2.0e-2, "large internal coordinate roundtrip");

        System.out.println("RADIAL_CHART_MOVEMENT_TESTS=PASS");
    }
}
