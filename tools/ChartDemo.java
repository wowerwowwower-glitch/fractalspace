import dev.fractalspace.core.RadialChart;
import dev.fractalspace.core.Vec3d;

public final class ChartDemo {
    public static void main(String[] args) {
        double radius = 24.0;
        for (double internalRadius : new double[]{0, 1, 10, 24, 100, 1000, 10000}) {
            Vec3d internal = new Vec3d(internalRadius, 0, 0);
            double chartRadius = RadialChart.toCompact(internal, radius).length();
            double scale = RadialChart.radialScale(internal, radius);
            System.out.printf("internal=%8.1f | chart=%10.6f/24 | radial_scale=%g%n",
                    internalRadius, chartRadius, scale);
        }
    }
}
