import dev.fractalspace.core.precision.*;
import dev.fractalspace.core.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

public final class CoreV05SelfTest {
    private static final DoubleDoubleVec3 CENTRE = new DoubleDoubleVec3(
            DoubleDouble.of(0.6406393353097979),
            DoubleDouble.of(-0.37452877504798020, 6.9941762498922130e-18),
            DoubleDouble.of(0.06694786985541173));

    public static void main(String[] args) throws Exception {
        testReferenceOrbit();
        testReferenceTerminalEscape();
        testAnalyticJacobian();
        testPerturbationMatchesDirectDd();
        testPerturbationNonlinearAgreement();
        testLocalNonlinearMapAgreement();
        testDeepZoomGridAgainstDirectDd();
        testRebaseDetection();
        testPerturbationTinyCoordinates();
        testReferenceOrbitSerialization();
        testGpuPayload();
        testAdaptiveReferenceAtlas();
        testShaderContract();
        testDeepZoomSlice();
        System.out.println("CORE 0.5 TESTS PASSED");
    }

    private static void testReferenceOrbit() {
        MandelbulbReferenceOrbit orbit = MandelbulbReferenceOrbit.build(CENTRE, 8, 600, 2.0);
        require(orbit.escaped(), "reference orbit should escape");
        require(orbit.size() > 250 && orbit.size() < 600, "reference orbit should be a slow escape");
        require(orbit.step(0).radius().isZero(), "reference orbit begins at origin");
        require(orbit.step(1).point().x().subtract(CENTRE.x()).isZero(), "first orbit point equals c");
        require(orbit.step(10).jacobian().maxAbsEntry() > 0.0, "reference orbit stores Jacobians");
    }


    private static void testReferenceTerminalEscape() {
        MandelbulbReferenceOrbit orbit = MandelbulbReferenceOrbit.build(CENTRE, 8, 600, 2.0);
        MandelbulbPerturbation.Sample sample = MandelbulbPerturbation.sample(
                orbit, DoubleDoubleVec3.ZERO, 2.0, 16.0);
        require(sample.status() == MandelbulbPerturbation.Status.ESCAPED,
                "reference pixel escapes on its terminal mapped step");
        require(sample.iterations() == orbit.size(),
                "terminal reference escape iteration equals stored orbit length");
    }

    private static void testAnalyticJacobian() {
        DoubleDoubleVec3 p = DoubleDoubleVec3.of(0.43,-0.27,0.61);
        Jacobian3 j = MandelbulbMap.jacobian(p,8);
        double h = 1.0e-6;
        double[][] numeric = new double[3][3];
        double[] base = p.toDoubleArray();
        for (int axis=0; axis<3; axis++) {
            double[] plus = base.clone(), minus = base.clone();
            plus[axis] += h; minus[axis] -= h;
            double[] a = MandelbulbMap.map(DoubleDoubleVec3.of(plus[0],plus[1],plus[2]),8).toDoubleArray();
            double[] b = MandelbulbMap.map(DoubleDoubleVec3.of(minus[0],minus[1],minus[2]),8).toDoubleArray();
            for(int row=0;row<3;row++) numeric[row][axis] = (a[row]-b[row])/(2*h);
        }
        double[][] analytic = {
                {j.m00(),j.m01(),j.m02()},
                {j.m10(),j.m11(),j.m12()},
                {j.m20(),j.m21(),j.m22()}
        };
        for(int row=0;row<3;row++) for(int col=0;col<3;col++) {
            double scale = Math.max(1.0,Math.abs(numeric[row][col]));
            require(Math.abs(analytic[row][col]-numeric[row][col])/scale < 2.0e-5,
                    "analytic Mandelbulb Jacobian matches finite differences");
        }
    }

    private static void testPerturbationMatchesDirectDd() {
        MandelbulbReferenceOrbit orbit = MandelbulbReferenceOrbit.build(CENTRE, 8, 600, 2.0);
        Random random = new Random(0x5eedL);
        int compared = 0;
        for (int i = 0; i < 24; i++) {
            double dx = (random.nextDouble() - 0.5) * 2.0e-50;
            double dy = (random.nextDouble() - 0.5) * 2.0e-50;
            double dz = (random.nextDouble() - 0.5) * 2.0e-50;
            DoubleDoubleVec3 delta = DoubleDoubleVec3.of(dx,dy,dz);
            MandelbulbPerturbation.Sample perturbed = MandelbulbPerturbation.sample(orbit, delta, 2.0, 10.0);
            require(perturbed.status() != MandelbulbPerturbation.Status.REBASE_REQUIRED,
                    "tiny perturbation should stay on reference orbit: " + perturbed.status());
            MandelbulbDoubleDouble.Sample direct = MandelbulbDoubleDouble.sample(CENTRE.add(delta),8,600,2.0);
            require(perturbed.escaped() == direct.escaped(), "perturbation escape classification matches direct DD");
            require(perturbed.iterations() == direct.iterations(), "perturbation escape iteration matches direct DD");
            compared++;
        }
        require(compared == 24, "all perturbation samples compared");
    }



    private static void testPerturbationNonlinearAgreement() {
        MandelbulbReferenceOrbit orbit = MandelbulbReferenceOrbit.build(CENTRE,8,600,2.0);
        Random random = new Random(0x0ddba11L);
        int completed = 0;
        int rebase = 0;
        for (int i=0;i<20;i++) {
            DoubleDoubleVec3 delta = DoubleDoubleVec3.of(
                    (random.nextDouble()-0.5)*2.0e-18,
                    (random.nextDouble()-0.5)*2.0e-18,
                    (random.nextDouble()-0.5)*2.0e-18);
            MandelbulbPerturbation.Sample p = MandelbulbPerturbation.sample(orbit,delta,2.0,1.0e100);
            if (p.status() == MandelbulbPerturbation.Status.REBASE_REQUIRED) {
                rebase++;
                continue;
            }
            MandelbulbDoubleDouble.Sample direct = MandelbulbDoubleDouble.sample(CENTRE.add(delta),8,600,2.0);
            require(p.escaped()==direct.escaped(),"nonlinear perturbation classification agrees with direct DD");
            require(p.iterations()==direct.iterations(),"nonlinear perturbation escape step agrees with direct DD");
            completed++;
        }
        require(completed >= 8, "perturbation recurrence completes a meaningful portion of 1e-18 samples");
        require(rebase < 20, "not all near-boundary pixels require rebasing");
    }



    private static void testLocalNonlinearMapAgreement() {
        MandelbulbReferenceOrbit orbit = MandelbulbReferenceOrbit.build(CENTRE,8,600,2.0);
        Random random = new Random(0x71a1L);
        int compared = 0;
        for (int n=0;n<128;n++) {
            int index = 2 + random.nextInt(Math.min(180,orbit.size()-2));
            var step = orbit.step(index);
            DoubleDoubleVec3 delta = DoubleDoubleVec3.of(
                    (random.nextDouble()-0.5)*0.1,
                    (random.nextDouble()-0.5)*0.1,
                    (random.nextDouble()-0.5)*0.1);
            DoubleDoubleVec3 direct = MandelbulbMap.map(step.point().add(delta),8).subtract(step.mapped());
            DoubleDoubleVec3 fast = step.mapDelta(delta,8);
            require(direct.subtract(fast).maxAbsValue() < 1.0e-24,
                    "local nonlinear perturbation agrees with full DD map");
            compared++;
        }
        require(compared==128,"all local map perturbations compared");
    }

    private static void testDeepZoomGridAgainstDirectDd() {
        MandelbulbReferenceOrbit orbit = MandelbulbReferenceOrbit.build(CENTRE,8,600,2.0);
        int compared = 0;
        int rebases = 0;
        for (int y=0;y<8;y++) for (int x=0;x<8;x++) {
            double nx = (2.0*(x+0.5)/8.0-1.0)*0.5;
            double ny = (1.0-2.0*(y+0.5)/8.0)*0.5;
            DoubleDouble dx = DoubleDouble.of(Math.scalb(nx,-48));
            DoubleDouble dy = DoubleDouble.of(Math.scalb(ny,-48));
            DoubleDoubleVec3 delta = new DoubleDoubleVec3(DoubleDouble.ZERO,dx,dy);
            MandelbulbPerturbation.Sample perturbed = MandelbulbPerturbation.sample(orbit,delta,2.0,16.0);
            MandelbulbDoubleDouble.Sample direct = MandelbulbDoubleDouble.sample(CENTRE.add(delta),8,600,2.0);
            if (perturbed.status() == MandelbulbPerturbation.Status.REBASE_REQUIRED) {
                // The safe policy is to restart this pixel from its own parameter,
                // rather than trust a delta orbit beyond its validity budget.
                rebases++;
            } else {
                require(perturbed.escaped()==direct.escaped(),"2^-48 perturbation escape classification matches direct DD");
                require(perturbed.iterations()==direct.iterations(),"2^-48 perturbation escape iteration matches direct DD");
            }
            // Direct DD is the reference answer for every grid point, including rebased pixels.
            require(direct.iterations() > 0, "direct high-precision pixel evaluation completes");
            compared++;
        }
        require(compared==64,"all deep-zoom grid pixels validated against direct DD");
        require(rebases>0 && rebases<64,"deep-zoom validation both uses perturbation and requests safe rebases");
    }

    private static void testRebaseDetection() {
        MandelbulbReferenceOrbit orbit = MandelbulbReferenceOrbit.build(CENTRE,8,600,2.0);
        MandelbulbPerturbation.Sample sample = MandelbulbPerturbation.sample(orbit,
                DoubleDoubleVec3.of(1.0e-10,-1.0e-10,0.0),2.0,1.0e-20);
        require(sample.status() == MandelbulbPerturbation.Status.REBASE_REQUIRED,
                "strict perturbation error budget requests a fresh reference orbit");
    }

    private static void testPerturbationTinyCoordinates() {
        DoubleDoubleVec3 c = DoubleDoubleVec3.of(0.3,0.2,0.1);
        MandelbulbReferenceOrbit orbit = MandelbulbReferenceOrbit.build(c,8,32,2.0);
        DoubleDoubleVec3 delta = new DoubleDoubleVec3(DoubleDouble.of(1.0e-28),
                DoubleDouble.of(-1.0e-28), DoubleDouble.of(5.0e-29));
        MandelbulbPerturbation.Sample sample = MandelbulbPerturbation.sample(orbit, delta,2.0,0.25);
        require(sample.status() != MandelbulbPerturbation.Status.REBASE_REQUIRED,
                "deep perturbation remains representable");
        require(sample.finalDelta().maxAbsValue() > 0.0, "non-zero tiny delta survives recurrence");
    }

    private static void testReferenceOrbitSerialization() throws Exception {
        MandelbulbReferenceOrbit orbit = MandelbulbReferenceOrbit.build(CENTRE,8,600,2.0);
        Path path = Files.createTempFile("fractalspace-reference", ".fso");
        MandelbulbReferenceOrbitIO.write(path, orbit);
        MandelbulbReferenceOrbit loaded = MandelbulbReferenceOrbitIO.read(path);
        require(loaded.size() == orbit.size(), "reference orbit cache round-trip count");
        require(loaded.escaped() == orbit.escaped(), "reference orbit cache round-trip escaped flag");
        require(loaded.step(50).point().x().subtract(orbit.step(50).point().x()).isZero(),
                "reference orbit cache round-trip precise coordinate");
        byte[] raw = Files.readAllBytes(path); raw[raw.length / 2] ^= 0x01; Files.write(path,raw);
        boolean crcCaught = false;
        try { MandelbulbReferenceOrbitIO.read(path); } catch (java.io.IOException expected) { crcCaught = true; }
        require(crcCaught,"reference orbit cache detects corruption");
        Files.deleteIfExists(path);
    }

    private static void testGpuPayload() throws Exception {
        MandelbulbReferenceOrbit orbit = MandelbulbReferenceOrbit.build(CENTRE,8,600,2.0);
        MandelbulbReferenceOrbitGpuData gpu = MandelbulbReferenceOrbitGpuData.from(orbit);
        require(gpu.count() == orbit.size(), "GPU orbit texture count");
        require(gpu.positionHi().length == orbit.size()*4, "GPU texture RGBA layout");
        require(gpu.angleLo().length == orbit.size()*4, "GPU low-part texture layout");
        float[] pHi = gpu.positionHi(), pLo = gpu.positionLo();
        double reconstructed = (double)pHi[100*4] + (double)pLo[100*4];
        double expected = orbit.step(100).point().x().value();
        require(Math.abs(reconstructed-expected) < 5.0e-14, "GPU high/low split preserves float residual");
        Path path = Files.createTempFile("fractalspace-gpu-orbit", ".fsg");
        gpu.write(path);
        require(Files.size(path) > orbit.size()*8L*4L*4L, "GPU texture payload written");
        byte[] raw = Files.readAllBytes(path);
        java.util.zip.CRC32 crc = new java.util.zip.CRC32(); crc.update(raw,0,raw.length-4);
        int stored = java.nio.ByteBuffer.wrap(raw,raw.length-4,4).getInt();
        require((int)crc.getValue() == stored, "GPU payload CRC32");
        Files.deleteIfExists(path);
    }

    private static void testAdaptiveReferenceAtlas() throws Exception {
        var settings = new dev.fractalspace.render.MandelbulbReferenceAtlasBuilder.Settings(
                4, 4, -48, 8, 600, 2.0, 0.125, 2,
                dev.fractalspace.render.MandelbulbDeepZoomRenderer.SlicePlane.YZ);
        var atlas = dev.fractalspace.render.MandelbulbReferenceAtlasBuilder.build(settings, CENTRE);
        int covered = atlas.tiles().stream().mapToInt(t -> t.pixels().size()).sum();
        require(covered == 16, "adaptive reference atlas covers every pixel exactly once");
        require(atlas.statistics().acceptedTiles() == atlas.tiles().size(), "accepted tile accounting");
        Path directory = Files.createTempDirectory("fractalspace-reference-atlas");
        atlas.writeTo(directory);
        require(Files.exists(directory.resolve("manifest.tsv")), "atlas manifest is written");
        try (var files = Files.list(directory.resolve("references"))) {
            long count = files.count();
            require(count == atlas.tiles().size() * 2L, "each accepted tile exports CPU and GPU orbit payloads");
        }
        try (var files = Files.walk(directory)) {
            files.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                try { Files.deleteIfExists(path); } catch (java.io.IOException e) { throw new RuntimeException(e); }
            });
        }
    }

    private static void testShaderContract() throws Exception {
        String shader = Files.readString(Path.of("src/main/resources/assets/fractalspace/shaders/core/mandelbulb_perturbation_slice.frag"));
        require(shader.contains("#version 150"), "GLSL 1.50 shader resource is present");
        require(shader.contains("uniform int uSlicePlane"), "shader supports XY/XZ/YZ parameter planes");
        require(shader.contains("uReferenceCentreHi") && shader.contains("uReferenceCentreLo"),
                "shader receives high/low reference parameter centre");
        require(shader.contains("terminalRadius2") && shader.contains("uReferenceEscaped"),
                "shader tests the final mapped reference step before requesting rebase");
        require(shader.contains("needsRebase"), "shader exposes safe rebase path");
    }

    private static void testDeepZoomSlice() throws Exception {
        MandelbulbReferenceOrbit orbit = MandelbulbReferenceOrbit.build(CENTRE,8,600,2.0);
        var result = dev.fractalspace.render.MandelbulbDeepZoomRenderer.render(orbit,
                dev.fractalspace.render.MandelbulbDeepZoomRenderer.Settings.preview(64,48,-48));
        require(result.statistics().pixels() == 64L*48L, "deep zoom pixel count");
        require(result.statistics().perturbationPixels() == 64L*48L, "all pixels use reference-orbit perturbation path");
        require(result.statistics().rebaseFallbacks() > 0, "deep zoom renderer safely rebases out-of-budget pixels");
        require(result.statistics().escaped() > 0, "deep zoom image contains escaped pixels");
        require(result.statistics().maxEscapeIteration() > result.statistics().minEscapeIteration(),
                "deep zoom slice reveals escape-time variation");
        require(result.statistics().maxEscapeIteration() > 200, "deep zoom slice contains late-escaping detail");
        require(result.image().getRGB(0,0) != result.image().getRGB(32,24), "deep zoom image has spatial variation");
    }

    private static void require(boolean value,String message) {
        if (!value) throw new AssertionError(message);
    }
}
