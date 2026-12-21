import dev.fractalspace.core.FractalField;
import dev.fractalspace.core.Vec3d;
import dev.fractalspace.render.FractalCamera;
import dev.fractalspace.render.MandelbulbRaymarcher;

import javax.imageio.ImageIO;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

public final class RaymarchDemo {
    public static void main(String[] args) throws Exception {
        int width = args.length > 0 ? Integer.parseInt(args[0]) : 320;
        int height = args.length > 1 ? Integer.parseInt(args[1]) : 200;
        Path output = Path.of(args.length > 2 ? args[2] : "artifacts/diagnostics/zoomchart-cpu-diagnostic.png");
        Files.createDirectories(output.toAbsolutePath().getParent());

        FractalField field = FractalField.defaultMandelbulb();
        FractalCamera camera = FractalCamera.lookAt(
                new Vec3d(13.5, -4.5, 20.0),
                new Vec3d(0.0, 0.0, 48.0),
                new Vec3d(0.0, 1.0, 0.0),
                43.0);
        MandelbulbRaymarcher.Settings settings = MandelbulbRaymarcher.Settings.preview(width, height);
        long start = System.nanoTime();
        MandelbulbRaymarcher.RenderResult result = MandelbulbRaymarcher.render(field, camera, settings);
        ImageIO.write(result.image(), "png", output.toFile());
        double seconds = (System.nanoTime() - start) / 1.0e9;
        System.out.printf(java.util.Locale.ROOT,
                "Rendered %dx%d in %.3fs | rays=%d hits=%d hitRatio=%.3f avgSteps=%.2f insideSteps=%d capped=%d%n",
                width, height, seconds, result.statistics().rays(), result.statistics().hits(),
                result.statistics().hitRatio(), result.statistics().averageSteps(),
                result.statistics().insideSteps(), result.statistics().failedRays());
        System.out.println("Image: " + output.toAbsolutePath());
    }
}
