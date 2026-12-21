import dev.fractalspace.core.Vec3d;
import dev.fractalspace.render.FractalCamera;
import dev.fractalspace.render.MandelbulbSurfaceRenderer;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;

public final class DirectRaymarchDemo {
    public static void main(String[] args) throws Exception {
        int width = args.length > 0 ? Integer.parseInt(args[0]) : 320;
        int height = args.length > 1 ? Integer.parseInt(args[1]) : 200;
        Path output = Path.of(args.length > 2 ? args[2] : "artifacts/raymarch/mandelbulb-surface.png");
        Files.createDirectories(output.toAbsolutePath().getParent());
        FractalCamera camera = FractalCamera.lookAt(
                new Vec3d(2.65, 1.85, 2.85), new Vec3d(0,0,0), new Vec3d(0,1,0), 34.0);
        MandelbulbSurfaceRenderer.Settings settings = MandelbulbSurfaceRenderer.Settings.preview(width,height);
        long start = System.nanoTime();
        MandelbulbSurfaceRenderer.Result result = MandelbulbSurfaceRenderer.render(camera,settings);
        ImageIO.write(result.image(),"png",output.toFile());
        double elapsed=(System.nanoTime()-start)/1.0e9;
        System.out.printf(java.util.Locale.ROOT,
                "Rendered %dx%d in %.3fs | rays=%d hits=%d hitRatio=%.3f avgSteps=%.2f capped=%d%n",
                width,height,elapsed,result.statistics().rays(),result.statistics().hits(),
                result.statistics().hitRatio(),result.statistics().averageSteps(),result.statistics().cappedRays());
        System.out.println("Image: "+output.toAbsolutePath());
    }
}
