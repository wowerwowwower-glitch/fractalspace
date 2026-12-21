import dev.fractalspace.core.*;

import java.nio.file.Files;
import java.nio.file.Path;

public final class CoreV03SelfTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void near(double a, double b, double epsilon, String message) {
        if (!(Math.abs(a - b) <= epsilon)) throw new AssertionError(message + ": " + a + " vs " + b);
    }

    public static void main(String[] args) throws Exception {
        ZoomChart chart = ZoomChart.defaultMandelbulb();
        Vec3d q = new Vec3d(1.3, -0.7, 37.0);
        Vec3d direction = new Vec3d(0.2, -0.4, 0.6);
        double h = 1.0e-5;
        Vec3d finiteDifference = chart.toFractal(q.add(direction.scale(h)))
                .subtract(chart.toFractal(q.subtract(direction.scale(h))))
                .scale(1.0 / (2.0 * h));
        Vec3d jacobian = chart.jacobianApply(q, direction);
        near(finiteDifference.x(), jacobian.x(), 2.0e-8, "Jacobian X");
        near(finiteDifference.y(), jacobian.y(), 2.0e-8, "Jacobian Y");
        near(finiteDifference.z(), jacobian.z(), 2.0e-8, "Jacobian Z");
        check(chart.maxStretchUpperBound(q) >= chart.directionalStretch(q, direction.normalized()),
                "Jacobian stretch upper bound must dominate unit directions");

        FractalField field = FractalField.defaultMandelbulb();
        FractalMesher.Bounds bounds = new FractalMesher.Bounds(
                new Vec3d(-9, -9, 0), new Vec3d(9, 9, 48), 20, 20, 20);
        FractalMesh mesh = FractalMesher.generate(field, bounds, bounds.minCellSize() * 0.5);
        check(mesh.vertices().length > 100, "Mesh should contain a meaningful surface");
        check(mesh.triangleCount() > 100, "Mesh should contain triangles");
        for (Vec3d vertex : mesh.vertices()) check(vertex.isFinite(), "Mesh vertex must be finite");
        for (Vec3d normal : mesh.normals()) check(normal.isFinite(), "Mesh normal must be finite");

        Path temp = Files.createTempDirectory("fractal-mesh-test");
        Path obj = temp.resolve("surface.obj");
        FractalMeshExporter.writeObj(mesh, obj);
        check(Files.size(obj) > 1024, "OBJ export should not be empty");
        check(Files.exists(temp.resolve("surface.mtl")), "MTL palette export should exist");

        FractalCollision collider = new FractalCollision(field, 0.004, 0.20, 256);
        check(!field.sampleInternal(new Vec3d(0, 0, 0)).escaped(), "Chosen test point should be inside Mandelbulb");
        check(collider.sphereClearance(new Vec3d(8, 0, 0), 0.15) > 0.0,
                "Starting sphere should be outside and clear");
        check(collider.sphereClearance(new Vec3d(0, 0, 0), 0.15) < 0.0,
                "Sphere at interior point should collide");
        FractalCollision.Capsule capsule = FractalCollision.Capsule.playerLike(0.15, 0.2, new Vec3d(0, 1, 0));
        FractalCollision.MoveResult move = collider.moveCapsule(
                new Vec3d(8, 0, 0), new Vec3d(-8, 0, 0), capsule);
        check(move.collided(), "Swept capsule should stop at the Mandelbulb surface");
        check(move.position().x() > 0.0, "Collision should prevent entering the solid body");
        check(!move.iterationLimitReached(), "Small sweep should finish without the safety iteration cap");

        System.out.printf("CORE 0.3 TESTS PASSED%nVertices=%d Triangles=%d MoveX=%.5f Collision=%s Steps=%d%n",
                mesh.vertices().length, mesh.triangleCount(), move.position().x(), move.collided(), move.iterations());

        deleteTree(temp);
    }

    private static void deleteTree(Path root) throws Exception {
        try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }
}
