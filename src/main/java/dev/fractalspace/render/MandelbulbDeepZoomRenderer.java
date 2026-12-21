package dev.fractalspace.render;

import dev.fractalspace.core.precision.DoubleDouble;
import dev.fractalspace.core.precision.DoubleDoubleVec3;
import dev.fractalspace.core.precision.MandelbulbDoubleDouble;
import dev.fractalspace.core.precision.MandelbulbPerturbation;
import dev.fractalspace.core.precision.MandelbulbReferenceOrbit;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Deep-zoom 2-D parameter slice renderer based on a cached high-precision reference orbit
 * and nonlinear delta-orbit recurrence. Pixels that exceed the perturbation budget
 * are safely rebased to their own double-double orbit. This is a validation renderer,
 * not yet a 3-D GPU raymarcher; the matching GLSL slice kernel is packaged separately.
 */
public final class MandelbulbDeepZoomRenderer {
    public record Settings(int width, int height, int log2Span, int maxIterations,
                           double bailout, double maxRelativeDelta, int threads) {
        public Settings {
            if (width < 16 || height < 16 || maxIterations < 8 || threads < 1)
                throw new IllegalArgumentException("Invalid deep-zoom render settings.");
            if (!(bailout > 1.0) || !(maxRelativeDelta > 0.0) || !Double.isFinite(maxRelativeDelta))
                throw new IllegalArgumentException("Invalid bailout or perturbation limit.");
            if (log2Span > 0 || log2Span < -1000) throw new IllegalArgumentException("log2Span must be in [-1000,0].");
        }
        public static Settings preview(int width, int height, int log2Span) {
            return new Settings(width, height, log2Span, 600, 2.0, 16.0,
                    Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors())));
        }
    }

    public record Statistics(long pixels, long escaped, long bounded, long perturbationPixels,
                             long rebaseFallbacks, long iterations,
                             int minEscapeIteration, int maxEscapeIteration, double maxObservedDeltaRatio) {
        public double averageIterations() { return pixels == 0 ? 0.0 : iterations / (double) pixels; }
    }
    public record Result(BufferedImage image, Statistics statistics) {}
    public enum SlicePlane { XY, XZ, YZ }

    private MandelbulbDeepZoomRenderer() {}

    public static Result render(MandelbulbReferenceOrbit reference, Settings settings) {
        return render(reference, settings, SlicePlane.XY);
    }

    public static Result render(MandelbulbReferenceOrbit reference, Settings settings, SlicePlane plane) {
        if (reference == null || settings == null || plane == null) throw new IllegalArgumentException("reference, settings and plane are required.");
        if (reference.power() != 8) {
            // Power is supported by the reference evaluator, but this milestone's GPU kernel
            // and palette calibration target the canonical power-8 Mandelbulb.
            throw new IllegalArgumentException("The 0.5 deep-zoom reference renderer currently targets power 8.");
        }
        BufferedImage image = new BufferedImage(settings.width(), settings.height(), BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        int workers = Math.max(1, Math.min(settings.threads(), settings.height()));
        CountDownLatch latch = new CountDownLatch(workers);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        long[][] stats = new long[workers][10];

        for (int w = 0; w < workers; w++) {
            final int wi = w;
            final int y0 = w * settings.height() / workers;
            final int y1 = (w + 1) * settings.height() / workers;
            Thread thread = new Thread(() -> {
                try {
                    long escaped = 0, bounded = 0, perturb = 0, fallback = 0, iterationSum = 0;
                    int minIteration = Integer.MAX_VALUE, maxIteration = 0;
                    double maxRatio = 0.0;
                    for (int y = y0; y < y1; y++) {
                        for (int x = 0; x < settings.width(); x++) {
                            double nx = (2.0 * (x + 0.5) / settings.width() - 1.0) * 0.5;
                            double ny = (1.0 - 2.0 * (y + 0.5) / settings.height()) * 0.5;
                            DoubleDouble dx = DoubleDouble.of(Math.scalb(nx, settings.log2Span()));
                            DoubleDouble dy = DoubleDouble.of(Math.scalb(ny, settings.log2Span()));
                            DoubleDoubleVec3 deltaC = switch (plane) {
                                case XY -> new DoubleDoubleVec3(dx, dy, DoubleDouble.ZERO);
                                case XZ -> new DoubleDoubleVec3(dx, DoubleDouble.ZERO, dy);
                                case YZ -> new DoubleDoubleVec3(DoubleDouble.ZERO, dx, dy);
                            };
                            MandelbulbPerturbation.Sample sample = MandelbulbPerturbation.sample(
                                    reference, deltaC, settings.bailout(), settings.maxRelativeDelta());
                            perturb++;
                            maxRatio = Math.max(maxRatio, sample.maxRelativeDelta());

                            boolean isEscaped;
                            int iter;
                            double smooth;
                            double trap;
                            if (sample.status() == MandelbulbPerturbation.Status.REBASE_REQUIRED) {
                                // Exceptional arithmetic failure: restart from the pixel parameter.
                                fallback++;
                                DoubleDoubleVec3 c = reference.centre().add(deltaC);
                                MandelbulbDoubleDouble.Sample direct = MandelbulbDoubleDouble.sample(
                                        c, reference.power(), settings.maxIterations(), settings.bailout());
                                isEscaped = direct.escaped();
                                iter = direct.iterations();
                                trap = direct.orbitTrap();
                                smooth = smoothIterations(iter, isEscaped, direct.finalOrbit().lengthValue(),
                                        settings.bailout(), reference.power());
                            } else {
                                isEscaped = sample.status() == MandelbulbPerturbation.Status.ESCAPED;
                                iter = sample.iterations();
                                trap = sample.orbitTrap();
                                smooth = sample.smoothIterations();
                            }
                            if (isEscaped) escaped++; else bounded++;
                            iterationSum += iter;
                            minIteration = Math.min(minIteration, iter);
                            maxIteration = Math.max(maxIteration, iter);
                            pixels[y * settings.width() + x] = colour(isEscaped, smooth, trap, iter, settings.maxIterations());
                        }
                    }
                    stats[wi][0] = (long) (y1 - y0) * settings.width();
                    stats[wi][1] = escaped; stats[wi][2] = bounded; stats[wi][3] = perturb;
                    stats[wi][4] = fallback; stats[wi][5] = iterationSum;
                    stats[wi][6] = minIteration == Integer.MAX_VALUE ? 0 : minIteration;
                    stats[wi][7] = maxIteration;
                    stats[wi][8] = Double.doubleToRawLongBits(maxRatio);
                } catch (Throwable t) {
                    failure.compareAndSet(null, t);
                } finally { latch.countDown(); }
            }, "fractalspace-deep-zoom-" + w);
            thread.setDaemon(true);
            thread.start();
        }
        try { latch.await(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException("Deep-zoom render interrupted.", e); }
        if (failure.get() != null) throw new IllegalStateException("Deep-zoom render failed.", failure.get());

        long count=0, escaped=0, bounded=0, perturb=0, fallback=0, iterations=0;
        int minIteration=Integer.MAX_VALUE, maxIteration=0;
        double maxRatio=0.0;
        for (long[] s : stats) {
            count += s[0]; escaped += s[1]; bounded += s[2]; perturb += s[3];
            fallback += s[4]; iterations += s[5];
            if (s[6] > 0) minIteration = Math.min(minIteration, (int) s[6]);
            maxIteration = Math.max(maxIteration, (int) s[7]);
            maxRatio = Math.max(maxRatio, Double.longBitsToDouble(s[8]));
        }
        return new Result(image, new Statistics(count, escaped, bounded, perturb, fallback, iterations,
                minIteration == Integer.MAX_VALUE ? 0 : minIteration, maxIteration, maxRatio));
    }

    static double smoothIterations(int iterations, boolean escaped, double radius, double bailout, int power) {
        if (!escaped) return iterations;
        double safe = Math.max(radius, bailout + 1.0e-15);
        double value = iterations + 1.0 - Math.log(Math.log(safe)) / Math.log(power);
        return Double.isFinite(value) ? value : iterations;
    }

    static int colour(boolean escaped, double smooth, double trap, int iterations, int maxIterations) {
        if (!escaped) {
            double glow = 0.5 + 0.5 * Math.sin(trap * 42.0 + iterations * 0.07);
            int r = (int) (5 + 10 * glow), g = (int) (4 + 8 * glow), b = (int) (16 + 34 * glow);
            return 0xff000000 | (r << 16) | (g << 8) | b;
        }
        double trapBand = -Math.log(Math.max(trap, 1.0e-28)) / Math.log(10.0);
        double t = smooth * 0.073 + trapBand * 0.11;
        double r = 0.5 + 0.5 * Math.cos(t * 6.28318530718 + 0.15);
        double g = 0.5 + 0.5 * Math.cos(t * 6.28318530718 + 2.25);
        double b = 0.5 + 0.5 * Math.cos(t * 6.28318530718 + 4.35);
        double brightness = 0.52 + 0.48 * Math.min(1.0, Math.max(0.0, (maxIterations - smooth) / maxIterations * 1.8));
        r = Math.pow(Math.max(0.0, r * brightness), 0.82);
        g = Math.pow(Math.max(0.0, g * brightness), 0.82);
        b = Math.pow(Math.max(0.0, b * brightness), 0.82);
        return 0xff000000 | (toByte(r) << 16) | (toByte(g) << 8) | toByte(b);
    }

    private static int toByte(double x) { return (int) Math.round(Math.max(0, Math.min(1, x)) * 255.0); }
}
