import dev.fractalspace.core.FractalField;
import dev.fractalspace.core.FractalMesh;
import dev.fractalspace.core.FractalMeshExporter;
import dev.fractalspace.core.FractalMesher;
import dev.fractalspace.core.Vec3d;

import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** Builds a bounded Mandelbulb surface preview without allocating a world-sized voxel array. */
public final class MeshDemo {
    public static void main(String[] args) throws Exception {
        Path outputDir = Path.of(args.length > 0 ? args[0] : "artifacts/mesh-demo");
        int resolution = args.length > 1 ? Integer.parseInt(args[1]) : 48;
        Files.createDirectories(outputDir);

        FractalField field = FractalField.defaultMandelbulb();
        double min = -9.0;
        double max = 9.0;
        FractalMesher.Bounds bounds = new FractalMesher.Bounds(
                new Vec3d(min, min, 0.0), new Vec3d(max, max, 48.0),
                resolution, resolution, resolution);
        double bias = bounds.minCellSize() * 0.5;
        long start = System.nanoTime();
        System.out.printf("Sampling %d x %d x %d grid (%d field samples)...%n",
                resolution + 1, resolution + 1, resolution + 1,
                (long) (resolution + 1) * (resolution + 1) * (resolution + 1));
        FractalMesh mesh = FractalMesher.generate(field, bounds, bias);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000L;

        Path obj = outputDir.resolve("mandelbulb-internal-mesh.obj");
        FractalMeshExporter.writeObj(mesh, obj);
        Path bin = outputDir.resolve("mesh-preview.bin");
        writePreviewData(mesh, bin);

        System.out.printf("Vertices: %d%nTriangles: %d%nElapsed: %d ms%nOBJ: %s%n",
                mesh.vertices().length, mesh.triangleCount(), elapsedMs, obj.toAbsolutePath());
        System.out.println("Preview data: " + bin.toAbsolutePath());
    }

    private static void writePreviewData(FractalMesh mesh, Path file) throws Exception {
        try (DataOutputStream out = new DataOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(file)))) {
            out.writeInt(mesh.vertices().length);
            out.writeInt(mesh.triangleCount());
            for (int i = 0; i < mesh.vertices().length; i++) {
                Vec3d p = mesh.vertices()[i];
                Vec3d n = mesh.normals()[i];
                out.writeDouble(p.x()); out.writeDouble(p.y()); out.writeDouble(p.z());
                out.writeFloat((float) n.x()); out.writeFloat((float) n.y()); out.writeFloat((float) n.z());
                out.writeByte(mesh.paletteIndices()[i]);
            }
            for (int i = 0; i < mesh.triangleCount(); i++) {
                out.writeInt(mesh.triangles()[i * 3]);
                out.writeInt(mesh.triangles()[i * 3 + 1]);
                out.writeInt(mesh.triangles()[i * 3 + 2]);
                out.writeByte(mesh.trianglePalette()[i]);
            }
        }
    }
}
