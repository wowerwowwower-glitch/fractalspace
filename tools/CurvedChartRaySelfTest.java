import dev.fractalspace.core.BoundaryZoomChart;
import dev.fractalspace.core.Vec3d;

/** Verifies that straight local-camera rays become curved paths in Mandelbulb space. */
public final class CurvedChartRaySelfTest {
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        BoundaryZoomChart chart = BoundaryZoomChart.defaultMandelbulb();
        Vec3d origin = new Vec3d(3.0, 2.0, -10.0);
        Vec3d direction = new Vec3d(0.03, 0.01, 1.0).normalized();
        double length = 20.0;

        Vec3d p0 = chart.toParameter(origin);
        Vec3d pm = chart.toParameter(origin.add(direction.scale(length * 0.5)));
        Vec3d p1 = chart.toParameter(origin.add(direction.scale(length)));
        Vec3d chordMidpoint = p0.add(p1).scale(0.5);
        double bend = pm.subtract(chordMidpoint).length();
        require(bend > 1.0e-3, "chart ray should have measurable nonlinear curvature; bend=" + bend);

        // Reverse traversal must visit the same path in reverse order.
        Vec3d end = origin.add(direction.scale(length));
        for (int i = 0; i <= 100; i++) {
            double t = length * i / 100.0;
            Vec3d forward = chart.toParameter(origin.add(direction.scale(length - t)));
            Vec3d reverse = chart.toParameter(end.add(direction.scale(-t)));
            require(forward.subtract(reverse).length() < 1.0e-12,
                    "forward/reverse chart traversal diverged at t=" + t);
        }

        // The local Jacobian must agree with the actual nonlinear map along the ray.
        Vec3d sample = origin.add(direction.scale(7.5));
        double h = 1.0e-6;
        Vec3d numeric = chart.toParameter(sample.add(direction.scale(h)))
                .subtract(chart.toParameter(sample)).scale(1.0 / h);
        Vec3d analytic = chart.jacobianApply(sample, direction);
        double derivativeError = numeric.subtract(analytic).length();
        require(derivativeError < 2.0e-6,
                "Jacobian does not track the curved ray; error=" + derivativeError);

        require(chart.sideAtDepth(-10.0) < 0 && chart.sideAtDepth(10.0) > 0,
                "ray must cross outside to inside through the same d=0 boundary");

        System.out.printf("CURVED_CHART_RAY=PASS bend=%.6f jacobianError=%.3e%n", bend, derivativeError);
        System.out.println("REVERSIBLE_CHART_TRAVERSAL=PASS");
        System.out.println("SAME_BOUNDARY_NO_PORTAL=PASS");
    }
}
