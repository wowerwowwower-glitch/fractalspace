package dev.fractalspace.render;

import dev.fractalspace.core.Mandelbulb;
import dev.fractalspace.core.Vec3d;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Direct parameter-space Mandelbulb raymarcher used as a visual reference for
 * validating the escape-time DE, palette, normals and lighting independently
 * from the non-linear deep-zoom chart.
 */
public final class MandelbulbSurfaceRenderer {
    public record Settings(int width, int height, int maxSteps, int maxIterations,
                           double epsilon, double maxDistance, double safetyFactor,
                           double maxStep, int threads) {
        public Settings {
            if (width < 16 || height < 16 || maxSteps < 8 || maxIterations < 8 || threads < 1)
                throw new IllegalArgumentException("Invalid renderer dimensions or limits.");
            if (!(epsilon > 0) || !(maxDistance > 0) || !(safetyFactor > 0 && safetyFactor < 1) || !(maxStep > 0))
                throw new IllegalArgumentException("Invalid renderer numeric settings.");
        }
        public static Settings preview(int width, int height) {
            return new Settings(width, height, 240, 72, 0.0015, 9.0, 0.72, 0.28,
                    Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() - 1)));
        }
    }

    public record Statistics(long rays, long hits, long steps, long cappedRays) {
        public double hitRatio() { return rays == 0 ? 0 : hits / (double) rays; }
        public double averageSteps() { return rays == 0 ? 0 : steps / (double) rays; }
    }
    public record Result(BufferedImage image, Statistics statistics) {}
    private record Hit(Vec3d position, Vec3d normal, double distance,
                       double smoothIterations, double orbitTrap) {}
    private record Trace(Hit hit, int steps, boolean capped) {}

    private MandelbulbSurfaceRenderer() {}

    public static Result render(FractalCamera camera, Settings settings) {
        if (camera == null || settings == null) throw new IllegalArgumentException("camera and settings are required.");
        BufferedImage image = new BufferedImage(settings.width(), settings.height(), BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        int workers = Math.max(1, Math.min(settings.threads(), settings.height()));
        CountDownLatch latch = new CountDownLatch(workers);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        long[][] stats = new long[workers][4];
        Vec3d right = camera.right();
        double tanHalfFov = Math.tan(Math.toRadians(camera.verticalFovDegrees()) * 0.5);
        double aspect = settings.width() / (double) settings.height();

        for (int w = 0; w < workers; w++) {
            final int wi = w;
            final int y0 = w * settings.height() / workers;
            final int y1 = (w + 1) * settings.height() / workers;
            Thread thread = new Thread(() -> {
                try {
                    long rays = 0, hits = 0, steps = 0, capped = 0;
                    for (int y = y0; y < y1; y++) {
                        for (int x = 0; x < settings.width(); x++) {
                            double px = (2.0 * (x + 0.5) / settings.width() - 1.0) * aspect * tanHalfFov;
                            double py = (1.0 - 2.0 * (y + 0.5) / settings.height()) * tanHalfFov;
                            Vec3d ray = camera.forward().add(right.scale(px)).add(camera.up().scale(py)).normalized();
                            Trace trace = trace(camera.position(), ray, settings);
                            rays++;
                            steps += trace.steps();
                            if (trace.hit() != null) {
                                hits++;
                                pixels[y * settings.width() + x] = shade(trace.hit(), ray, settings);
                            } else {
                                if (trace.capped()) capped++;
                                pixels[y * settings.width() + x] = background(ray);
                            }
                        }
                    }
                    stats[wi][0] = rays; stats[wi][1] = hits; stats[wi][2] = steps; stats[wi][3] = capped;
                } catch (Throwable t) {
                    failure.compareAndSet(null, t);
                } finally { latch.countDown(); }
            }, "mandelbulb-surface-render-" + w);
            thread.setDaemon(true);
            thread.start();
        }
        try { latch.await(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException("Render interrupted.", e); }
        if (failure.get() != null) throw new IllegalStateException("Render failed.", failure.get());

        long rays = 0, hits = 0, steps = 0, capped = 0;
        for (long[] s : stats) { rays += s[0]; hits += s[1]; steps += s[2]; capped += s[3]; }
        return new Result(image, new Statistics(rays, hits, steps, capped));
    }

    private static Trace trace(Vec3d origin, Vec3d direction, Settings settings) {
        double t = 0.0, prevT = 0.0;
        boolean prevEscaped = true;
        int steps = 0;
        for (; steps < settings.maxSteps() && t <= settings.maxDistance(); steps++) {
            Vec3d p = origin.add(direction.scale(t));
            Mandelbulb.Sample sample = Mandelbulb.sample(p, 8, settings.maxIterations(), 2.0);
            if (!sample.escaped()) {
                double hitT = bisect(origin, direction, prevT, t, settings, prevEscaped);
                Vec3d hitPoint = origin.add(direction.scale(hitT));
                Mandelbulb.Sample atHit = Mandelbulb.sample(hitPoint, 8, settings.maxIterations(), 2.0);
                return new Trace(new Hit(hitPoint, normal(hitPoint, settings), hitT,
                        atHit.smoothIterations(), atHit.orbitTrap()), steps + 1, false);
            }
            if (sample.distanceEstimate() <= settings.epsilon()) {
                Vec3d hitPoint = p;
                return new Trace(new Hit(hitPoint, normal(hitPoint, settings), t,
                        sample.smoothIterations(), sample.orbitTrap()), steps + 1, false);
            }
            prevT = t;
            prevEscaped = true;
            double advance = sample.distanceEstimate() * settings.safetyFactor();
            t += Math.max(settings.epsilon() * 0.4, Math.min(settings.maxStep(), advance));
        }
        return new Trace(null, steps, steps >= settings.maxSteps());
    }

    private static double bisect(Vec3d origin, Vec3d direction, double a, double b,
                                 Settings settings, boolean escapedAtA) {
        double lo = a, hi = b;
        for (int i = 0; i < 18; i++) {
            double mid = 0.5 * (lo + hi);
            boolean escaped = Mandelbulb.sample(origin.add(direction.scale(mid)), 8,
                    settings.maxIterations(), 2.0).escaped();
            if (escaped == escapedAtA) lo = mid; else hi = mid;
        }
        return 0.5 * (lo + hi);
    }

    private static Vec3d normal(Vec3d p, Settings settings) {
        double e = 0.0018;
        double dx = signed(p.add(new Vec3d(e,0,0)), settings) - signed(p.add(new Vec3d(-e,0,0)), settings);
        double dy = signed(p.add(new Vec3d(0,e,0)), settings) - signed(p.add(new Vec3d(0,-e,0)), settings);
        double dz = signed(p.add(new Vec3d(0,0,e)), settings) - signed(p.add(new Vec3d(0,0,-e)), settings);
        Vec3d n = new Vec3d(dx,dy,dz).normalized();
        return n.lengthSquared() == 0.0 ? p.normalized() : n;
    }

    private static double signed(Vec3d p, Settings settings) {
        Mandelbulb.Sample s = Mandelbulb.sample(p, 8, settings.maxIterations(), 2.0);
        return s.escaped() ? Math.max(1.0e-6, s.distanceEstimate()) : -0.0018;
    }

    private static int shade(Hit hit, Vec3d ray, Settings settings) {
        double trapBand = -Math.log10(Math.max(1.0e-9, hit.orbitTrap()));
        double phase = fract(hit.smoothIterations() * 0.105 + trapBand * 0.075);
        double[] base = continuousPalette(phase);
        double r = base[0], g = base[1], b = base[2];
        Vec3d light = new Vec3d(-0.45, 0.72, -0.55).normalized();
        double diffuse = Math.max(0.0, hit.normal().dot(light));
        double rim = Math.pow(1.0 - Math.max(0.0, -hit.normal().dot(ray)), 2.0);
        Vec3d halfVector = light.subtract(ray).normalized();
        double specular = Math.pow(Math.max(0.0, hit.normal().dot(halfVector)), 28.0) * 0.24;
        double ao = ambientOcclusion(hit, settings.maxIterations());
        double lighting = (0.18 + 0.76 * diffuse + 0.22 * rim + specular) * ao;
        double fog = 1.0 - Math.exp(-Math.max(0.0, hit.distance() - 2.0) * 0.12);
        r = mix(r * lighting, 0.008, fog); g = mix(g * lighting, 0.011, fog); b = mix(b * lighting, 0.026, fog);
        return 0xff000000 | (toSrgb(r) << 16) | (toSrgb(g) << 8) | toSrgb(b);
    }



    private static double ambientOcclusion(Hit hit, int maxIterations) {
        double[] distances = {0.006, 0.014, 0.030, 0.060};
        double[] weights = {0.22, 0.16, 0.11, 0.07};
        double occlusion = 0.0;
        for (int i = 0; i < distances.length; i++) {
            double d = distances[i];
            Vec3d probe = hit.position().add(hit.normal().scale(d));
            Mandelbulb.Sample s = Mandelbulb.sample(probe, 8, maxIterations, 2.0);
            double blocked;
            if (!s.escaped()) blocked = 1.0;
            else blocked = Math.max(0.0, Math.min(1.0, 1.0 - s.distanceEstimate() / (d * 2.2)));
            occlusion += blocked * weights[i];
        }
        return Math.max(0.48, 1.0 - occlusion);
    }

    private static double[] continuousPalette(double t) {
        // Smooth six-stop spectrum: midnight violet -> blue -> cyan -> green -> gold -> magenta.
        double[][] stops = {
                {0.045, 0.018, 0.16}, {0.055, 0.12, 0.48}, {0.025, 0.58, 0.72},
                {0.28, 0.78, 0.34}, {0.95, 0.52, 0.12}, {0.72, 0.10, 0.52},
                {0.045, 0.018, 0.16}
        };
        double x = fract(t) * 6.0;
        int i = Math.min(5, (int) x);
        double f = x - i;
        // Smoothstep avoids visible joins between palette segments.
        f = f * f * (3.0 - 2.0 * f);
        return new double[]{mix(stops[i][0], stops[i + 1][0], f),
                mix(stops[i][1], stops[i + 1][1], f), mix(stops[i][2], stops[i + 1][2], f)};
    }

    private static double fract(double x) { return x - Math.floor(x); }

    private static int background(Vec3d ray) {
        double horizon = Math.pow(Math.max(0.0, 1.0 - Math.abs(ray.y())), 1.7);
        double glow = Math.pow(Math.max(0.0, ray.dot(new Vec3d(-0.35,0.2,0.9).normalized())), 24.0);
        double r = 0.004 + horizon * 0.013 + glow * 0.055;
        double g = 0.006 + horizon * 0.018 + glow * 0.028;
        double b = 0.018 + horizon * 0.045 + glow * 0.12;
        return 0xff000000 | (toSrgb(r) << 16) | (toSrgb(g) << 8) | toSrgb(b);
    }

    private static double srgbToLinear(double c) { return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4); }
    private static int toSrgb(double c) {
        c = Math.max(0, Math.min(1, c));
        double s = c <= 0.0031308 ? 12.92 * c : 1.055 * Math.pow(c, 1.0 / 2.4) - 0.055;
        return (int)Math.round(Math.max(0,Math.min(1,s))*255);
    }
    private static double mix(double a, double b, double t) { return a * (1.0 - t) + b * t; }
}
