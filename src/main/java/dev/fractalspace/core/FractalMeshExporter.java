package dev.fractalspace.core;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Exports a mesh as a portable Wavefront OBJ plus MTL palette materials. */
public final class FractalMeshExporter {
    private FractalMeshExporter() {}

    public static void writeObj(FractalMesh mesh, Path objFile) throws IOException {
        if (mesh == null || objFile == null) throw new IllegalArgumentException("mesh and objFile are required.");
        Path absolute = objFile.toAbsolutePath();
        Path parent = absolute.getParent();
        if (parent != null) Files.createDirectories(parent);
        String mtlName = absolute.getFileName().toString().replaceFirst("\\.obj$", "") + ".mtl";
        Path mtlFile = absolute.resolveSibling(mtlName);
        writeMtl(mtlFile);

        try (BufferedWriter out = Files.newBufferedWriter(absolute, StandardCharsets.UTF_8)) {
            out.write("# Fractal Space 0.3 mesh; vertices are internal (u,v,depth) coordinates\n");
            out.write("mtllib " + mtlName + "\n");
            for (Vec3d v : mesh.vertices()) {
                out.write(String.format(Locale.ROOT, "v %.9g %.9g %.9g%n", v.x(), v.y(), v.z()));
            }
            for (Vec3d n : mesh.normals()) {
                out.write(String.format(Locale.ROOT, "vn %.9g %.9g %.9g%n", n.x(), n.y(), n.z()));
            }
            int activeMaterial = -1;
            int[] indices = mesh.triangles();
            int[] colours = mesh.trianglePalette();
            for (int face = 0; face < colours.length; face++) {
                if (colours[face] != activeMaterial) {
                    activeMaterial = colours[face];
                    out.write("usemtl palette_" + activeMaterial + "\n");
                }
                int a = indices[face * 3] + 1;
                int b = indices[face * 3 + 1] + 1;
                int c = indices[face * 3 + 2] + 1;
                out.write("f " + a + "//" + a + " " + b + "//" + b + " " + c + "//" + c + "\n");
            }
        }
    }

    private static void writeMtl(Path path) throws IOException {
        try (BufferedWriter out = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            for (int i = 0; i < BlockPalette.BLOCK_IDS.length; i++) {
                int[] rgb = BlockPalette.rgb(i);
                out.write("newmtl palette_" + i + "\n");
                out.write(String.format(Locale.ROOT, "Kd %.5f %.5f %.5f%n",
                        rgb[0] / 255.0, rgb[1] / 255.0, rgb[2] / 255.0));
                out.write("Ka 0.12000 0.12000 0.12000\nNs 24.0\n\n");
            }
        }
    }
}
