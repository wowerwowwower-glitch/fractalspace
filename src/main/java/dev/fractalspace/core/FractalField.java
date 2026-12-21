package dev.fractalspace.core;

/** Pulls the Mandelbulb distance/escape field back through the compact and zoom charts. */
public final class FractalField {
    public enum Mode { SOLID, SHELL }

    public record FieldSample(
            Vec3d internalCoordinate,
            Vec3d fractalCoordinate,
            boolean escaped,
            int iterations,
            double distanceEstimateInFractalSpace,
            double distanceEstimateInInternalSpace,
            double orbitTrap,
            double zoomScale,
            int paletteIndex,
            boolean occupied
    ) {}

    private final ZoomChart zoomChart;
    private final int power;
    private final int maxIterations;
    private final double bailout;
    private final double shellThickness;
    private final Mode mode;

    public FractalField(ZoomChart zoomChart, int power, int maxIterations,
                        double bailout, double shellThickness, Mode mode) {
        if (zoomChart == null) throw new IllegalArgumentException("zoomChart is required.");
        if (power < 2) throw new IllegalArgumentException("power must be >= 2.");
        if (maxIterations < 1) throw new IllegalArgumentException("maxIterations must be >= 1.");
        if (!(bailout > 1.0)) throw new IllegalArgumentException("bailout must be > 1.");
        if (!(shellThickness >= 0.0) || !Double.isFinite(shellThickness))
            throw new IllegalArgumentException("shellThickness must be finite and >= 0.");
        this.zoomChart = zoomChart;
        this.power = power;
        this.maxIterations = maxIterations;
        this.bailout = bailout;
        this.shellThickness = shellThickness;
        this.mode = mode;
    }

    public static FractalField defaultMandelbulb() {
        return new FractalField(ZoomChart.defaultMandelbulb(), 8, 80, 2.0,
                0.035, Mode.SOLID);
    }

    /** Sample directly in the unbounded internal coordinate system (u, v, depth). */
    public FieldSample sampleInternal(Vec3d internal) {
        Vec3d fractal = zoomChart.toFractal(internal);
        double scale = zoomChart.scaleAtDepth(internal.z());
        Mandelbulb.Sample raw = Mandelbulb.sample(fractal, power, maxIterations, bailout);

        // Conservative first-order conversion through the full zoom-chart Jacobian.
        // This is a local lower bound, not a globally certified signed-distance field.
        double internalDistance = zoomChart.distanceLowerBoundInInternal(internal, raw.distanceEstimate());
        if (!Double.isFinite(internalDistance)) internalDistance = Double.POSITIVE_INFINITY;

        int palette = BlockPalette.index(raw, maxIterations);
        boolean occupied = mode == Mode.SOLID
                ? (!raw.escaped() || internalDistance <= shellThickness)
                : (raw.escaped() && internalDistance <= shellThickness);

        return new FieldSample(internal, fractal, raw.escaped(), raw.iterations(),
                raw.distanceEstimate(), internalDistance, raw.orbitTrap(), scale,
                palette, occupied);
    }

    /** Sample a position in the finite Minecraft chart, relative to its anchor. */
    public FieldSample sampleVisible(Vec3d compactCoordinate, double chartRadius) {
        Vec3d internal = RadialChart.toInternal(compactCoordinate, chartRadius);
        return sampleInternal(internal);
    }

    public ZoomChart zoomChart() { return zoomChart; }
    public int power() { return power; }
    public int maxIterations() { return maxIterations; }
    public double shellThickness() { return shellThickness; }
    public Mode mode() { return mode; }
}
