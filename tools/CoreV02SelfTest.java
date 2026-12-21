import dev.fractalspace.core.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

public final class CoreV02SelfTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void near(double a, double b, double eps, String message) {
        if (!(Math.abs(a - b) <= eps)) {
            throw new AssertionError(message + ": " + a + " vs " + b);
        }
    }

    public static void main(String[] args) {
        ZoomChart chart = ZoomChart.defaultMandelbulb();
        Vec3d[] points = {
                new Vec3d(0, 0, 0),
                new Vec3d(1.25, -0.75, 12.0),
                new Vec3d(-4.0, 3.0, 120.0),
                new Vec3d(0.5, 0.25, -30.0)
        };
        for (Vec3d point : points) {
            Vec3d restored = chart.toInternal(chart.toFractal(point));
            near(restored.x(), point.x(), 1.0e-9, "Zoom chart X round-trip");
            near(restored.y(), point.y(), 1.0e-9, "Zoom chart Y round-trip");
            near(restored.z(), point.z(), 1.0e-8, "Zoom chart depth round-trip");
        }

        double lastScale = chart.scaleAtDepth(0);
        for (int depth = 1; depth <= 300; depth++) {
            double scale = chart.scaleAtDepth(depth);
            check(scale < lastScale, "Scale must decrease with positive depth");
            lastScale = scale;
        }
        near(chart.scaleAtDepth(48), chart.initialScale() / Math.E, 1.0e-12,
                "One depthScale should equal one e-fold");

        Vec3d visible = RadialChart.toCompact(new Vec3d(3.0, -2.0, 1.0), 24.0);
        FractalField field = FractalField.defaultMandelbulb();
        FractalField.FieldSample fromVisible = field.sampleVisible(visible, 24.0);
        FractalField.FieldSample fromInternal = field.sampleInternal(new Vec3d(3.0, -2.0, 1.0));
        near(fromVisible.fractalCoordinate().x(), fromInternal.fractalCoordinate().x(), 1.0e-9,
                "Compact-to-internal field mapping");

        check(BlockPalette.BLOCK_IDS.length == 16, "Palette must contain 16 entries");
        for (String id : BlockPalette.BLOCK_IDS) {
            check(id.startsWith("minecraft:"), "Invalid Minecraft block ID: " + id);
        }

        // Orbit trap must no longer be pinned to zero by the initial z0=(0,0,0).
        Mandelbulb.Sample outside = Mandelbulb.sample(new Vec3d(0.8, 0.2, 0.2), 8, 80, 2.0);
        check(outside.orbitTrap() > 0.0, "Orbit trap should ignore the initial zero orbit point");

        FractalField.FieldSample shallow = field.sampleInternal(new Vec3d(0, 0, 0));
        FractalField.FieldSample deep = field.sampleInternal(new Vec3d(0, 0, 192));
        check(deep.zoomScale() < shallow.zoomScale(), "Deep sample must reveal a smaller fractal neighbourhood");

        // The section file format is disk-backed and checksums its 4096-byte payload.
        try {
            Path cache = Files.createTempDirectory("fractal-section-test");
            FractalSectionStore store = new FractalSectionStore(cache);
            byte[] section = new byte[SectionVoxelizer.VOXELS];
            Arrays.fill(section, SectionVoxelizer.AIR);
            section[0] = 3;
            section[1234] = 15;
            store.write(-2, 1, 0, section);
            byte[] restored = store.read(-2, 1, 0);
            check(Arrays.equals(section, restored), "Section cache round-trip");
            Files.deleteIfExists(store.sectionPath(-2, 1, 0));
            Files.deleteIfExists(cache);
        } catch (Exception exception) {
            throw new AssertionError("Section cache test failed", exception);
        }

        System.out.println("CORE 0.2 TESTS PASSED");
        System.out.printf("Scale d=0: %.9g | d=192: %.9g | zoom: %.3f octaves%n",
                shallow.zoomScale(), deep.zoomScale(), chart.zoomLevelsAtDepth(192));
        System.out.printf("Sample at focus: escaped=%s, iterations=%d, DE=%.9g%n",
                shallow.escaped(), shallow.iterations(), shallow.distanceEstimateInFractalSpace());
    }
}
