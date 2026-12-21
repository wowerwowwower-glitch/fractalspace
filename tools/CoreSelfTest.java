import dev.fractalspace.core.Mandelbulb;
import dev.fractalspace.core.RadialChart;
import dev.fractalspace.core.Vec3d;

public final class CoreSelfTest {
    public static void main(String[] args) {
        roundTripChecks();
        boundaryChecks();
        mandelbulbChecks();
        System.out.println("CORE TESTS PASSED");
    }

    private static void roundTripChecks() {
        double radius = 24.0;
        Vec3d[] vectors = {
                Vec3d.ZERO,
                new Vec3d(0.1, -0.2, 0.3),
                new Vec3d(2.0, 3.0, -4.0),
                new Vec3d(100.0, -25.0, 12.0),
                new Vec3d(1000.0, 400.0, -50.0),
                new Vec3d(100_000.0, -200_000.0, 50_000.0)
        };

        for (Vec3d original : vectors) {
            Vec3d compact = RadialChart.toCompact(original, radius);
            Vec3d restored = RadialChart.toInternal(compact, radius);
            double error = restored.subtract(original).length();
            double tolerance = 1.0e-7 * Math.max(1.0, original.length());
            require(error <= tolerance, "round-trip error " + error + " for " + original);
            require(compact.length() < radius, "compact coordinate touched the boundary");
        }
    }

    private static void boundaryChecks() {
        double radius = 24.0;
        double previous = 0.0;
        for (double r : new double[]{0.0, 1.0, 10.0, 100.0, 1_000.0, 100_000.0, 10_000_000.0}) {
            double fraction = RadialChart.boundaryFraction(new Vec3d(r, 0.0, 0.0), radius);
            require(fraction >= previous, "boundary fraction must be monotonic");
            require(fraction < 1.0, "finite internal coordinate reached boundary");
            previous = fraction;
        }
        require(RadialChart.radialScale(new Vec3d(100.0, 0.0, 0.0), radius)
                < RadialChart.radialScale(Vec3d.ZERO, radius), "radial scale must shrink toward boundary");
    }

    private static void mandelbulbChecks() {
        Mandelbulb.Sample inside = Mandelbulb.sample(new Vec3d(0.0, 0.0, 0.0), 8, 12, 2.0);
        Mandelbulb.Sample outside = Mandelbulb.sample(new Vec3d(3.0, 0.0, 0.0), 8, 12, 2.0);
        require(!inside.escaped(), "origin should remain bounded for this iteration test");
        require(outside.escaped(), "far point should escape");
        require(Double.isFinite(outside.distanceEstimate()), "distance estimate must be finite");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
