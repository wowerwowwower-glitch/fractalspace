package dev.fractalspace.render;

import dev.fractalspace.core.BlockPalette;
import dev.fractalspace.core.FractalField;
import dev.fractalspace.core.Vec3d;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

/**
 * CPU reference implementation of the internal-coordinate Mandelbulb raymarcher.
 * The same field and camera contract is mirrored by the GLSL shader resource.
 */
public final class MandelbulbRaymarcher {
    private static final double[] PALETTE = new double[16 * 3];
    static {
        for (int i = 0; i < 16; i++) {
            int[] rgb = BlockPalette.rgb(i);
            PALETTE[i * 3] = srgbToLinear(rgb[0] / 255.0);
            PALETTE[i * 3 + 1] = srgbToLinear(rgb[1] / 255.0);
            PALETTE[i * 3 + 2] = srgbToLinear(rgb[2] / 255.0);
        }
    }

    public record Settings(int width, int height, int maxSteps, int normalSamples,
                           double epsilon, double maxDistance, double safetyFactor,
                           double maxStep, double insideStep, int threads) {
        public Settings {
            if (width < 16 || height < 16) throw new IllegalArgumentException("Image must be at least 16x16.");
            if (maxSteps < 8 || maxSteps > 4096) throw new IllegalArgumentException("maxSteps out of range.");
            if (normalSamples < 1 || normalSamples > 8) throw new IllegalArgumentException("normalSamples out of range.");
            if (!(epsilon > 0.0) || !(maxDistance > 0.0) || !(safetyFactor > 0.0 && safetyFactor < 1.0)
                    || !(maxStep > 0.0) || !(insideStep > 0.0) || threads < 1) {
                throw new IllegalArgumentException("Invalid raymarch settings.");
            }
        }
        public static Settings preview(int width, int height) {
            int threads = Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() - 1));
            return new Settings(width, height, 220, 6, 0.012, 90.0, 0.52, 1.1, 0.09, threads);
        }
    }

    public record Statistics(long rays, long hits, long steps, long insideSteps, long failedRays) {
        public double hitRatio() { return rays == 0 ? 0.0 : hits / (double) rays; }
        public double averageSteps() { return rays == 0 ? 0.0 : steps / (double) rays; }
    }

    public record RenderResult(BufferedImage image, Statistics statistics) {}
    private record Hit(Vec3d point, Vec3d normal, int paletteIndex, int iterations,
                       double orbitTrap, double distance, int steps, int insideSteps) {}
    private record TraceResult(Hit hit, int steps, int insideSteps, boolean exhausted) {}

    private MandelbulbRaymarcher() {}

    public static RenderResult render(FractalField field, FractalCamera camera, Settings settings) {
        if (field == null || camera == null || settings == null) throw new IllegalArgumentException("field, camera and settings are required.");
        BufferedImage image = new BufferedImage(settings.width(), settings.height(), BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        int workers = Math.max(1, Math.min(settings.threads(), settings.height()));
        CountDownLatch latch = new CountDownLatch(workers);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        long[] counters = new long[workers * 5];
        Vec3d right = camera.right();
        double tanHalfFov = Math.tan(Math.toRadians(camera.verticalFovDegrees()) * 0.5);
        double aspect = settings.width() / (double) settings.height();

        for (int worker = 0; worker < workers; worker++) {
            final int workerIndex = worker;
            final int yStart = worker * settings.height() / workers;
            final int yEnd = (worker + 1) * settings.height() / workers;
            Thread thread = new Thread(() -> {
                try {
                    long rays = 0, hits = 0, steps = 0, insideSteps = 0, failed = 0;
                    for (int y = yStart; y < yEnd; y++) {
                        for (int x = 0; x < settings.width(); x++) {
                            double sx = (2.0 * (x + 0.5) / settings.width() - 1.0) * aspect * tanHalfFov;
                            double sy = (1.0 - 2.0 * (y + 0.5) / settings.height()) * tanHalfFov;
                            Vec3d direction = camera.forward().add(right.scale(sx)).add(camera.up().scale(sy)).normalized();
                            TraceResult trace = trace(field, camera.position(), direction, settings);
                            rays++;
                            steps += trace.steps();
                            insideSteps += trace.insideSteps();
                            if (trace.hit() != null) {
                                hits++;
                                pixels[y * settings.width() + x] = shade(trace.hit(), direction);
                            } else {
                                if (trace.exhausted()) failed++;
                                pixels[y * settings.width() + x] = background(direction);
                            }
                        }
                    }
                    counters[workerIndex * 5] = rays;
                    counters[workerIndex * 5 + 1] = hits;
                    counters[workerIndex * 5 + 2] = steps;
                    counters[workerIndex * 5 + 3] = insideSteps;
                    counters[workerIndex * 5 + 4] = failed;
                } catch (Throwable t) {
                    failure.compareAndSet(null, t);
                } finally {
                    latch.countDown();
                }
            }, "fractal-raymarch-" + worker);
            thread.setDaemon(true);
            thread.start();
        }

        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Raymarch interrupted.", e);
        }
        if (failure.get() != null) throw new IllegalStateException("Raymarch failed.", failure.get());

        long rays = 0, hits = 0, steps = 0, insideSteps = 0, failed = 0;
        for (int i = 0; i < workers; i++) {
            rays += counters[i * 5]; hits += counters[i * 5 + 1]; steps += counters[i * 5 + 2];
            insideSteps += counters[i * 5 + 3]; failed += counters[i * 5 + 4];
        }
        return new RenderResult(image, new Statistics(rays, hits, steps, insideSteps, failed));
    }

    private static TraceResult trace(FractalField field, Vec3d origin, Vec3d direction, Settings settings) {
        double t = 0.0;
        double previousT = 0.0;
        boolean previousEscaped = false;
        boolean initialized = false;
        int insideSteps = 0;
        int steps = 0;

        for (; steps < settings.maxSteps() && t <= settings.maxDistance(); steps++) {
            Vec3d p = origin.add(direction.scale(t));
            FractalField.FieldSample sample;
            try {
                sample = field.sampleInternal(p);
            } catch (IllegalArgumentException ex) {
                return new TraceResult(null, steps + 1, insideSteps, false);
            }
            boolean escaped = sample.escaped();

            if (!initialized) {
                initialized = true;
                previousEscaped = escaped;
                previousT = t;
                if (!escaped) {
                    // A camera may start inside the solid. Walk conservatively until the first exit.
                    t += settings.insideStep();
                    insideSteps++;
                    continue;
                }
            } else if (escaped != previousEscaped) {
                double surfaceT = bisectBoundary(field, origin, direction, previousT, t, previousEscaped, 14);
                Vec3d hitPoint = origin.add(direction.scale(surfaceT));
                return new TraceResult(makeHit(field, hitPoint, direction, surfaceT, steps, insideSteps, settings.epsilon()),
                        steps + 1, insideSteps, false);
            }

            if (escaped) {
                double distance = sample.distanceEstimateInInternalSpace();
                if (distance <= settings.epsilon()) {
                    Vec3d hitPoint = p;
                    return new TraceResult(makeHit(field, hitPoint, direction, t, steps, insideSteps, settings.epsilon()),
                            steps + 1, insideSteps, false);
                }
                previousEscaped = true;
                previousT = t;
                double step = distance * settings.safetyFactor();
                step = Math.max(settings.epsilon() * 0.35, Math.min(settings.maxStep(), step));
                t += step;
            } else {
                previousEscaped = false;
                previousT = t;
                t += settings.insideStep();
                insideSteps++;
            }
        }
        return new TraceResult(null, steps, insideSteps, steps >= settings.maxSteps());
    }

    private static double bisectBoundary(FractalField field, Vec3d origin, Vec3d direction,
                                         double a, double b, boolean escapedAtA, int iterations) {
        double lo = a, hi = b;
        for (int i = 0; i < iterations; i++) {
            double mid = 0.5 * (lo + hi);
            boolean escaped;
            try {
                escaped = field.sampleInternal(origin.add(direction.scale(mid))).escaped();
            } catch (IllegalArgumentException ex) {
                escaped = escapedAtA;
            }
            if (escaped == escapedAtA) lo = mid; else hi = mid;
        }
        return 0.5 * (lo + hi);
    }

    private static Hit makeHit(FractalField field, Vec3d point, Vec3d rayDirection,
                               double distance, int steps, int insideSteps, double epsilon) {
        Vec3d normal = estimateNormal(field, point, epsilon);
        FractalField.FieldSample sample = field.sampleInternal(point);
        if (normal.dot(rayDirection) > 0.0) normal = normal.scale(-1.0);
        return new Hit(point, normal, sample.paletteIndex(), sample.iterations(), sample.orbitTrap(),
                distance, steps, insideSteps);
    }

    private static Vec3d estimateNormal(FractalField field, Vec3d p, double epsilon) {
        double e = Math.max(0.004, epsilon * 2.5);
        double dx = signedProbe(field, p.add(new Vec3d(e, 0, 0)), e)
                - signedProbe(field, p.add(new Vec3d(-e, 0, 0)), e);
        double dy = signedProbe(field, p.add(new Vec3d(0, e, 0)), e)
                - signedProbe(field, p.add(new Vec3d(0, -e, 0)), e);
        double dz = signedProbe(field, p.add(new Vec3d(0, 0, e)), e)
                - signedProbe(field, p.add(new Vec3d(0, 0, -e)), e);
        Vec3d gradient = new Vec3d(dx, dy, dz).normalized();
        return gradient.lengthSquared() > 0.0 ? gradient : new Vec3d(0, 1, 0);
    }

    private static double signedProbe(FractalField field, Vec3d p, double epsilon) {
        try {
            FractalField.FieldSample sample = field.sampleInternal(p);
            return sample.escaped() ? Math.max(epsilon * 0.02, sample.distanceEstimateInInternalSpace()) : -epsilon;
        } catch (IllegalArgumentException ex) {
            return epsilon;
        }
    }

    private static int shade(Hit hit, Vec3d rayDirection) {
        int index = hit.paletteIndex() & 15;
        double baseR = PALETTE[index * 3];
        double baseG = PALETTE[index * 3 + 1];
        double baseB = PALETTE[index * 3 + 2];
        Vec3d light = new Vec3d(-0.45, 0.72, -0.55).normalized();
        double diffuse = Math.max(0.0, hit.normal().dot(light));
        double rim = Math.pow(1.0 - Math.max(0.0, -hit.normal().dot(rayDirection)), 2.0);
        double ao = 1.0 / (1.0 + 0.006 * hit.steps() + 0.012 * hit.insideSteps());
        double lighting = (0.20 + 0.78 * diffuse + 0.16 * rim) * ao;
        double distanceFog = Math.exp(-Math.max(0.0, hit.distance() - 5.0) * 0.012);
        double trapAccent = 0.92 + 0.08 * Math.sin(Math.log1p(Math.max(0.0, hit.orbitTrap())) * 8.0);
        double r = (baseR * lighting * trapAccent) * distanceFog;
        double g = (baseG * lighting * trapAccent) * distanceFog;
        double b = (baseB * lighting * trapAccent) * distanceFog;
        double fog = 1.0 - distanceFog;
        r = mix(r, 0.008, fog); g = mix(g, 0.012, fog); b = mix(b, 0.028, fog);
        return 0xff000000 | (toSrgbByte(r) << 16) | (toSrgbByte(g) << 8) | toSrgbByte(b);
    }

    private static int background(Vec3d direction) {
        double horizon = Math.max(0.0, 1.0 - Math.abs(direction.y()));
        double glow = Math.pow(Math.max(0.0, direction.dot(new Vec3d(-0.35, 0.18, 0.92).normalized())), 32.0);
        double r = 0.004 + 0.012 * horizon + 0.055 * glow;
        double g = 0.006 + 0.018 * horizon + 0.025 * glow;
        double b = 0.018 + 0.045 * horizon + 0.11 * glow;
        return 0xff000000 | (toSrgbByte(r) << 16) | (toSrgbByte(g) << 8) | toSrgbByte(b);
    }

    private static double srgbToLinear(double c) {
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static int toSrgbByte(double linear) {
        double c = Math.max(0.0, Math.min(1.0, linear));
        double srgb = c <= 0.0031308 ? 12.92 * c : 1.055 * Math.pow(c, 1.0 / 2.4) - 0.055;
        return (int) Math.round(Math.max(0.0, Math.min(1.0, srgb)) * 255.0);
    }

    private static double mix(double a, double b, double t) { return a * (1.0 - t) + b * t; }
}
