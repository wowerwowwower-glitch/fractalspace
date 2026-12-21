import dev.fractalspace.core.FractalField;
import dev.fractalspace.core.Mandelbulb;
import dev.fractalspace.core.Vec3d;
import dev.fractalspace.core.precision.DeepZoomState;
import dev.fractalspace.core.precision.DoubleDouble;
import dev.fractalspace.core.precision.DoubleDoubleVec3;
import dev.fractalspace.core.precision.MandelbulbDoubleDouble;
import dev.fractalspace.render.FractalCamera;
import dev.fractalspace.render.MandelbulbRaymarcher;
import dev.fractalspace.render.MandelbulbSurfaceRenderer;

import java.nio.file.Files;
import java.nio.file.Path;

public final class CoreV04SelfTest {
    public static void main(String[] args) throws Exception {
        testDoubleDoubleArithmetic();
        testDoubleDoubleTrig();
        testDeepZoomCoordinateRetention();
        testDoubleDoubleMandelbulb();
        testSmallRaymarch();
        testDirectSurfaceRenderer();
        System.out.println("CORE 0.4 TESTS PASSED");
    }

    private static void testDoubleDoubleArithmetic() {
        DoubleDouble tiny = DoubleDouble.ONE.add(1.0e-20).subtract(DoubleDouble.ONE);
        require(Math.abs(tiny.value() - 1.0e-20) < 1.0e-35, "double-double cancellation recovery");
        DoubleDouble product = DoubleDouble.of(1.0 + 1.0e-15).multiply(DoubleDouble.of(1.0 - 1.0e-15));
        require(Math.abs(product.value() - 1.0) < 1.0e-30, "double-double product");
        DoubleDouble root = DoubleDouble.of(2.0).sqrt();
        require(Math.abs(root.square().subtract(2.0).value()) < 1.0e-30, "double-double sqrt");
    }

    private static void testDoubleDoubleTrig() {
        for (double x : new double[]{-7.7, -3.1, -0.9, -0.2, 0.0, 0.3, 1.2, 3.2, 7.8}) {
            DoubleDouble dd = DoubleDouble.of(x, 2.0e-17);
            DoubleDouble identity = dd.sin().square().add(dd.cos().square());
            require(Math.abs(identity.subtract(1.0).value()) < 2.0e-30, "sin/cos identity at " + x);
            require(Math.abs(dd.sin().value() - Math.sin(x + 2.0e-17)) < 2.0e-15, "sin reference at " + x);
            require(Math.abs(dd.cos().value() - Math.cos(x + 2.0e-17)) < 2.0e-15, "cos reference at " + x);
            DoubleDouble angle = DoubleDouble.atan2(dd.sin(), dd.cos());
            require(Math.abs(angle.sin().subtract(dd.sin()).value()) < 2.0e-29
                    && Math.abs(angle.cos().subtract(dd.cos()).value()) < 2.0e-29, "atan2 roundtrip at " + x);
        }
        DoubleDouble base = DoubleDouble.of(0.4);
        DoubleDouble tiny = base.add(1.0e-30);
        double sineDelta = tiny.sin().subtract(base.sin()).value();
        require(Math.abs(sineDelta - Math.cos(0.4) * 1.0e-30) < 5.0e-32,
                "double-double sine preserves a 1e-30 input perturbation");
    }

    private static void testDeepZoomCoordinateRetention() {
        DeepZoomState state = new DeepZoomState(DoubleDoubleVec3.of(0.731234567890123, -0.2, 0.1), -90.0);
        DoubleDoubleVec3 resolved = state.resolve(DoubleDoubleVec3.of(1.0, 0.0, 0.0));
        DoubleDouble delta = resolved.x().subtract(state.reference().x());
        double expected = Math.scalb(1.0, -90);
        require(Math.abs(delta.value() - expected) < expected * 1.0e-28, "deep zoom low bits survive reference addition");
        state.deepenByOctaves(12.0);
        require(state.log2Scale() == -102.0, "logarithmic scale update");
    }

    private static void testDoubleDoubleMandelbulb() {
        DoubleDoubleVec3 c = DoubleDoubleVec3.of(1.2, 0.2, 0.1);
        MandelbulbDoubleDouble.Sample dd = MandelbulbDoubleDouble.sample(c, 8, 40, 2.0);
        require(dd.escaped(), "double-double Mandelbulb escapes known exterior point");
        require(dd.iterations() > 0 && dd.distanceEstimate() >= 0.0, "double-double Mandelbulb sample fields");
        Mandelbulb.Sample ordinary = Mandelbulb.sample(new Vec3d(1.2, 0.2, 0.1), 8, 40, 2.0);
        require(ordinary.escaped() == dd.escaped(), "double-double and double evaluator agree on exterior classification");
        require(ordinary.iterations() == dd.iterations(), "double-double and double evaluator agree on escape iteration");

        DoubleDoubleVec3 base = DoubleDoubleVec3.of(0.3, 0.2, 0.1);
        DoubleDoubleVec3 perturbed = new DoubleDoubleVec3(base.x().add(1.0e-30), base.y(), base.z());
        MandelbulbDoubleDouble.Sample baseOrbit = MandelbulbDoubleDouble.sample(base, 8, 20, 2.0);
        MandelbulbDoubleDouble.Sample perturbedOrbit = MandelbulbDoubleDouble.sample(perturbed, 8, 20, 2.0);
        double retainedDelta = perturbedOrbit.finalOrbit().x().subtract(baseOrbit.finalOrbit().x()).value();
        require(Math.abs(retainedDelta) > 5.0e-31 && Math.abs(retainedDelta) < 2.0e-30,
                "double-double orbit retains a 1e-30 coordinate perturbation");

        DoubleDoubleVec3 inside = DoubleDoubleVec3.of(0.0, 0.0, 0.0);
        MandelbulbDoubleDouble.Sample origin = MandelbulbDoubleDouble.sample(inside, 8, 24, 2.0);
        require(!origin.escaped(), "Mandelbulb origin remains bounded");
    }

    private static void testSmallRaymarch() throws Exception {
        FractalField field = FractalField.defaultMandelbulb();
        FractalCamera camera = FractalCamera.lookAt(
                new Vec3d(13.5, -4.5, 20.0), new Vec3d(0, 0, 48), new Vec3d(0, 1, 0), 43.0);
        MandelbulbRaymarcher.Settings settings = new MandelbulbRaymarcher.Settings(
                64, 48, 180, 6, 0.016, 90.0, 0.52, 1.1, 0.09, 2);
        MandelbulbRaymarcher.RenderResult render = MandelbulbRaymarcher.render(field, camera, settings);
        require(render.statistics().rays() == 64L * 48L, "ray count");
        require(render.statistics().hits() > 0, "raymarch finds Mandelbulb surface");
        require(render.statistics().averageSteps() > 0.0, "raymarch statistics");
        Path temp = Files.createTempFile("fractalspace-raymarch-test", ".png");
        javax.imageio.ImageIO.write(render.image(), "png", temp.toFile());
        require(Files.size(temp) > 256, "raymarch produces non-empty image");
        Files.deleteIfExists(temp);
    }

    private static void testDirectSurfaceRenderer() {
        FractalCamera camera = FractalCamera.lookAt(
                new Vec3d(2.65, 1.85, 2.85), new Vec3d(0,0,0), new Vec3d(0,1,0), 42.0);
        MandelbulbSurfaceRenderer.Settings settings = new MandelbulbSurfaceRenderer.Settings(
                64, 48, 240, 56, 0.002, 9.0, 0.72, 0.28, 2);
        MandelbulbSurfaceRenderer.Result result = MandelbulbSurfaceRenderer.render(camera, settings);
        require(result.statistics().rays() == 64L * 48L, "direct renderer ray count");
        require(result.statistics().hits() > 100, "direct renderer sees Mandelbulb silhouette");
        require(result.statistics().hitRatio() > 0.05, "direct renderer hit ratio");
        require(result.statistics().cappedRays() < result.statistics().rays(), "direct renderer completes rays");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
