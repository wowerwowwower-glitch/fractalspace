import dev.fractalspace.core.BoundaryZoomChart;
import dev.fractalspace.core.Mandelbulb;
import dev.fractalspace.core.RadialChart;
import dev.fractalspace.core.Vec3d;

/** Deterministic mathematical checks for the signed, reversible boundary chart. */
public final class BoundaryZoomChartSelfTest {
    private static void near(double actual, double expected, double tolerance, String label) {
        if (!(Math.abs(actual - expected) <= tolerance)) {
            throw new AssertionError(label + ": expected " + expected + ", got " + actual);
        }
    }

    private static void nearVec(Vec3d actual, Vec3d expected, double tolerance, String label) {
        double error = actual.subtract(expected).length();
        if (!(error <= tolerance)) {
            throw new AssertionError(label + ": error=" + error + ", actual=" + actual + ", expected=" + expected);
        }
    }

    public static void main(String[] args) {
        BoundaryZoomChart chart = BoundaryZoomChart.defaultMandelbulb();
        Vec3d[] samples = {
                new Vec3d(0, 0, 0),
                new Vec3d(1.25, -0.75, -33.2710646669),
                new Vec3d(-12.0, 8.5, 76.0),
                new Vec3d(0.001, -0.002, 120.0),
                new Vec3d(-0.0015, 0.0007, -120.0)
        };
        for (int i = 0; i < samples.length; i++) {
            Vec3d p = samples[i];
            Vec3d roundTrip = chart.toInternal(chart.toParameter(p));
            double tolerance = i >= 3 ? 5.0e-5 : 3.0e-9;
            nearVec(roundTrip, p, tolerance, "signed boundary chart roundtrip " + p);
        }

        // The boundary is d=0 and the chart is smooth and invertible on both sides.
        near(chart.normalOffsetAtDepth(0.0), 0.0, 0.0, "boundary normal offset");
        near(chart.scaleAtDepth(-12.0), chart.scaleAtDepth(12.0), 1.0e-14,
                "transverse scale is symmetric across boundary");
        if (chart.sideAtDepth(-1.0) != -1 || chart.sideAtDepth(0.0) != 0
                || chart.sideAtDepth(1.0) != 1) {
            throw new AssertionError("signed chart side classification failed");
        }
        if (!(chart.normalDerivativeAtDepth(-20.0) > 0.0)
                || !(chart.normalDerivativeAtDepth(20.0) > 0.0)) {
            throw new AssertionError("normal map must remain monotone on both sides");
        }
        near(chart.depthForOctaves(8.0), Math.abs(chart.depthForOctaves(-8.0)), 1.0e-12,
                "signed octave inversion symmetry");
        near(chart.zoomOctavesAtDepth(chart.depthForOctaves(8.0)), 8.0, 1.0e-11,
                "positive octave/depth conversion");
        near(chart.zoomOctavesAtDepth(chart.depthForOctaves(-8.0)), -8.0, 1.0e-11,
                "negative octave/depth conversion");
        near(chart.scaleAtDepth(chart.depthForScale(1.0e-6)), 1.0e-6, 1.0e-18,
                "depth for target scale");

        // Check the default normal really moves from escaped exterior into the set.
        Vec3d outside = chart.toParameter(new Vec3d(0, 0, -20));
        Vec3d inside = chart.toParameter(new Vec3d(0, 0, 20));
        Mandelbulb.Sample outsideSample = Mandelbulb.sample(outside, 8, 80, 2.0);
        Mandelbulb.Sample insideSample = Mandelbulb.sample(inside, 8, 80, 2.0);
        if (!outsideSample.escaped()) {
            throw new AssertionError("negative depth must lie outside the Mandelbulb: " + outsideSample);
        }
        if (insideSample.escaped()) {
            throw new AssertionError("positive depth must enter the Mandelbulb: " + insideSample);
        }

        Vec3d p = new Vec3d(2.4, -1.7, 18.0);
        Vec3d direction = new Vec3d(0.31, -0.22, 0.17);
        double h = 1.0e-6;
        Vec3d finiteDifference = chart.toParameter(p.add(direction.scale(h)))
                .subtract(chart.toParameter(p)).scale(1.0 / h);
        Vec3d analytic = chart.jacobianApply(p, direction);
        nearVec(finiteDifference, analytic, 2.0e-8, "signed chart Jacobian");

        // The oriented Jacobian determinant should match s^2*h'(d), and stay positive.
        Vec3d ex = chart.jacobianApply(p, new Vec3d(1, 0, 0));
        Vec3d ey = chart.jacobianApply(p, new Vec3d(0, 1, 0));
        Vec3d ez = chart.jacobianApply(p, new Vec3d(0, 0, 1));
        double determinant = ex.dot(ey.cross(ez));
        double expectedDeterminant = chart.scaleAtDepth(p.z()) * chart.scaleAtDepth(p.z())
                * chart.normalDerivativeAtDepth(p.z());
        if (!(determinant > 0.0)) throw new AssertionError("chart orientation reversed or singular");
        near(determinant, expectedDeterminant, expectedDeterminant * 1.0e-8,
                "signed chart Jacobian determinant");

        double upperBound = chart.maxStretchUpperBound(p);
        for (int i = 0; i < 500; i++) {
            double a = i * 0.17320508075688773;
            Vec3d v = new Vec3d(Math.cos(a), Math.sin(a * 1.7), Math.cos(a * 0.7)).normalized();
            if (chart.jacobianApply(p, v).length() > upperBound + 1.0e-12) {
                throw new AssertionError("boundary chart stretch bound violated");
            }
        }

        // The inverse differential must undo the compactification differential.
        Vec3d radialPosition = new Vec3d(12.0, -8.0, 17.0);
        Vec3d internalDelta = new Vec3d(0.013, -0.009, 0.021);
        Vec3d compactDelta = RadialChart.jacobianApply(radialPosition, internalDelta, 24.0);
        Vec3d recovered = RadialChart.inverseJacobianApply(radialPosition, compactDelta, 24.0);
        nearVec(recovered, internalDelta, 1.0e-12, "radial chart inverse Jacobian");

        if (!(RadialChart.maxStretch(radialPosition, 24.0) > 0.0)) {
            throw new AssertionError("radial chart stretch must be positive");
        }

        System.out.println("BOUNDARY_ZOOM_SIGNED_ROUNDTRIP=PASS");
        System.out.println("BOUNDARY_CROSSING_OUTSIDE_TO_INSIDE=PASS");
        System.out.println("BOUNDARY_ZOOM_JACOBIAN=PASS");
        System.out.println("BOUNDARY_ZOOM_ORIENTATION=PASS");
        System.out.println("RADIAL_CHART_DIFFERENTIAL=PASS");
    }
}
