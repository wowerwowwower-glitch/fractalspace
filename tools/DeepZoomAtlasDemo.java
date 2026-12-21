import dev.fractalspace.core.precision.DoubleDouble;
import dev.fractalspace.core.precision.DoubleDoubleVec3;
import dev.fractalspace.render.MandelbulbDeepZoomAtlasRenderer;
import dev.fractalspace.render.MandelbulbDeepZoomRenderer;
import dev.fractalspace.render.MandelbulbReferenceAtlasBuilder;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;

/** Builds a deep-zoom image and a per-tile .fso/.fsg reference-orbit atlas. */
public final class DeepZoomAtlasDemo {
    private static final DoubleDoubleVec3 REFERENCE = new DoubleDoubleVec3(
            DoubleDouble.of(0.6406393353097979),
            DoubleDouble.of(-0.37452877504798020, 6.9941762498922130e-18),
            DoubleDouble.of(0.06694786985541173));

    public static void main(String[] args) throws Exception {
        int width = args.length > 0 ? Integer.parseInt(args[0]) : 64;
        int height = args.length > 1 ? Integer.parseInt(args[1]) : 48;
        int log2Span = args.length > 2 ? Integer.parseInt(args[2]) : -48;
        Path outputDirectory = args.length > 3 ? Path.of(args[3]) : Path.of("artifacts/deep-zoom/adaptive-atlas");
        int initialTileSize = args.length > 4 ? Integer.parseInt(args[4]) : 8;
        var plane = args.length > 5 ? MandelbulbDeepZoomRenderer.SlicePlane.valueOf(args[5].toUpperCase(java.util.Locale.ROOT))
                : MandelbulbDeepZoomRenderer.SlicePlane.YZ;

        var settings = MandelbulbReferenceAtlasBuilder.Settings.preview(width,height,log2Span,initialTileSize,plane);
        var result = MandelbulbDeepZoomAtlasRenderer.render(settings,REFERENCE);
        Files.createDirectories(outputDirectory);
        Path imagePath = outputDirectory.resolve("deep-zoom-atlas-render.png");
        ImageIO.write(result.image(),"png",imagePath.toFile());
        result.atlas().writeTo(outputDirectory);

        var s = result.statistics();
        System.out.println("ADAPTIVE DEEP-ZOOM ATLAS COMPLETE");
        System.out.println("Image: " + imagePath.toAbsolutePath());
        System.out.println("Window: 2^" + log2Span + " (magnification ~2^" + (-log2Span) + ")");
        System.out.println("Plane: " + plane + ", dimensions: " + width + "x" + height);
        System.out.println("Pixels: " + s.pixels() + ", escaped: " + s.escaped() + ", bounded: " + s.bounded());
        System.out.println("Reference tiles: " + s.referenceTiles() + ", split events: " + s.splitEvents()
                + ", max depth: " + s.maxSubdivisionDepth());
        System.out.println("Reference orbits built: " + s.referenceOrbitsBuilt()
                + ", total reference steps: " + s.totalReferenceSteps());
        System.out.println("Rebased pixel checks: " + s.rebasedPixelChecks());
        System.out.println("Average iteration: " + s.averageIterations()
                + ", range: " + s.minEscapeIteration() + ".." + s.maxEscapeIteration());
        System.out.println("Manifest: " + outputDirectory.resolve("manifest.tsv").toAbsolutePath());
    }
}
