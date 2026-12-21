import dev.fractalspace.core.precision.DoubleDouble;
import dev.fractalspace.core.precision.DoubleDoubleVec3;
import dev.fractalspace.core.precision.MandelbulbReferenceOrbit;
import dev.fractalspace.core.precision.MandelbulbReferenceOrbitGpuData;
import dev.fractalspace.core.precision.MandelbulbReferenceOrbitIO;
import dev.fractalspace.render.MandelbulbDeepZoomRenderer;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;

/** Builds a reusable reference orbit and renders one high-precision parameter slice. */
public final class DeepZoomDemo {
    // A slowly escaping reference point found by a coarse boundary search.
    private static final DoubleDoubleVec3 REFERENCE = new DoubleDoubleVec3(
            DoubleDouble.of(0.6406393353097979),
            DoubleDouble.of(-0.37452877504798020, 6.9941762498922130e-18),
            DoubleDouble.of(0.06694786985541173));

    public static void main(String[] args) throws Exception {
        int width = args.length > 0 ? Integer.parseInt(args[0]) : 128;
        int height = args.length > 1 ? Integer.parseInt(args[1]) : 96;
        int log2Span = args.length > 2 ? Integer.parseInt(args[2]) : -48;
        Path imagePath = args.length > 3 ? Path.of(args[3]) : Path.of("artifacts/deep-zoom/mandelbulb-deep-zoom.png");
        Path orbitPath = args.length > 4 ? Path.of(args[4]) : Path.of("artifacts/deep-zoom/reference-orbit.fso");
        var plane = args.length > 5 ? MandelbulbDeepZoomRenderer.SlicePlane.valueOf(args[5].toUpperCase(java.util.Locale.ROOT))
                : MandelbulbDeepZoomRenderer.SlicePlane.XY;

        MandelbulbReferenceOrbit orbit = MandelbulbReferenceOrbit.build(REFERENCE, 8, 600, 2.0);
        MandelbulbReferenceOrbitIO.write(orbitPath, orbit);
        MandelbulbReferenceOrbitGpuData.from(orbit).write(
                orbitPath.resolveSibling("reference-orbit-gpu.fsg"));
        var result = MandelbulbDeepZoomRenderer.render(orbit,
                MandelbulbDeepZoomRenderer.Settings.preview(width, height, log2Span), plane);
        Files.createDirectories(imagePath.toAbsolutePath().getParent());
        ImageIO.write(result.image(), "png", imagePath.toFile());
        System.out.println("DEEP ZOOM RENDER COMPLETE");
        System.out.println("Reference iterations: " + orbit.size() + ", escaped=" + orbit.escaped());
        System.out.println("Span: 2^" + log2Span + " (magnification ~2^" + (-log2Span) + ")");
        System.out.println("Slice plane: " + plane);
        System.out.println("Image: " + imagePath.toAbsolutePath());
        System.out.println("Orbit: " + orbitPath.toAbsolutePath());
        System.out.println("Pixels: " + result.statistics().pixels());
        System.out.println("Escaped: " + result.statistics().escaped());
        System.out.println("Bounded: " + result.statistics().bounded());
        System.out.println("Perturbation evaluations: " + result.statistics().perturbationPixels());
        System.out.println("Pixels rebased to direct DD evaluation: " + result.statistics().rebaseFallbacks());
        System.out.println("Average iterations: " + result.statistics().averageIterations());
        System.out.println("Escape iteration range: " + result.statistics().minEscapeIteration()
                + ".." + result.statistics().maxEscapeIteration());
        System.out.println("Max relative delta: " + result.statistics().maxObservedDeltaRatio());
    }
}
