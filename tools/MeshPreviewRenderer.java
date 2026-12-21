import dev.fractalspace.core.BlockPalette;
import dev.fractalspace.core.FractalMesh;
import dev.fractalspace.core.Vec3d;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;

/** Dependency-free orthographic software renderer for a generated FractalMesh. */
public final class MeshPreviewRenderer {
    private static final int WIDTH = 1000;
    private static final int HEIGHT = 760;

    public static void main(String[] args) throws Exception {
        if (args.length < 2 || args.length > 4) throw new IllegalArgumentException("Usage: MeshPreviewRenderer <mesh.bin> <preview.png> [yaw] [pitch]");
        FractalMesh mesh = readMesh(new File(args[0]));
        double yaw = args.length > 2 ? Double.parseDouble(args[2]) : 0.68;
        double pitch = args.length > 3 ? Double.parseDouble(args[3]) : 0.57;
        BufferedImage image = render(mesh, yaw, pitch);
        File output = new File(args[1]);
        File parent = output.getAbsoluteFile().getParentFile();
        if (parent != null) parent.mkdirs();
        ImageIO.write(image, "png", output);
        System.out.printf("Rendered preview: %s (%d triangles)%n", output, mesh.triangleCount());
    }

    private static FractalMesh readMesh(File file) throws Exception {
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(new java.io.FileInputStream(file)))) {
            int nv = in.readInt();
            int nt = in.readInt();
            Vec3d[] vertices = new Vec3d[nv];
            Vec3d[] normals = new Vec3d[nv];
            int[] palette = new int[nv];
            for (int i = 0; i < nv; i++) {
                vertices[i] = new Vec3d(in.readDouble(), in.readDouble(), in.readDouble());
                normals[i] = new Vec3d(in.readFloat(), in.readFloat(), in.readFloat());
                palette[i] = in.readUnsignedByte();
            }
            int[] triangles = new int[nt * 3];
            int[] facePalette = new int[nt];
            for (int i = 0; i < nt; i++) {
                triangles[i * 3] = in.readInt();
                triangles[i * 3 + 1] = in.readInt();
                triangles[i * 3 + 2] = in.readInt();
                facePalette[i] = in.readUnsignedByte();
            }
            return new FractalMesh(vertices, normals, palette, triangles, facePalette);
        }
    }

    private static BufferedImage render(FractalMesh mesh, double yaw, double pitch) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        int[] pixels = ((java.awt.image.DataBufferInt) image.getRaster().getDataBuffer()).getData();
        double[] depth = new double[WIDTH * HEIGHT];
        Arrays.fill(depth, Double.NEGATIVE_INFINITY);
        Arrays.fill(pixels, 0x080B14);

        Vec3d[] source = mesh.vertices();
        Vec3d[] normals = mesh.normals();
        Vec3d[] transformed = new Vec3d[source.length];
        Vec3d[] transformedNormals = new Vec3d[normals.length];
        double cy = Math.cos(yaw), sy = Math.sin(yaw);
        double cx = Math.cos(pitch), sx = Math.sin(pitch);
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < source.length; i++) {
            Vec3d v = rotate(source[i], cy, sy, cx, sx);
            Vec3d n = rotate(normals[i], cy, sy, cx, sx).normalized();
            transformed[i] = v;
            transformedNormals[i] = n;
            minX = Math.min(minX, v.x()); maxX = Math.max(maxX, v.x());
            minY = Math.min(minY, v.y()); maxY = Math.max(maxY, v.y());
            minZ = Math.min(minZ, v.z()); maxZ = Math.max(maxZ, v.z());
        }
        double extentX = Math.max(1.0e-9, maxX - minX);
        double extentY = Math.max(1.0e-9, maxY - minY);
        double scale = Math.min((WIDTH - 100.0) / extentX, (HEIGHT - 100.0) / extentY);
        double offsetX = (WIDTH - extentX * scale) * 0.5 - minX * scale;
        double offsetY = (HEIGHT - extentY * scale) * 0.5 + maxY * scale;
        double[] sxp = new double[source.length];
        double[] syp = new double[source.length];
        for (int i = 0; i < source.length; i++) {
            sxp[i] = transformed[i].x() * scale + offsetX;
            syp[i] = offsetY - transformed[i].y() * scale;
        }

        int[] indices = mesh.triangles();
        int[] colours = mesh.trianglePalette();
        Vec3d light = new Vec3d(-0.45, 0.72, 0.88).normalized();
        for (int f = 0; f < colours.length; f++) {
            int ia = indices[f * 3], ib = indices[f * 3 + 1], ic = indices[f * 3 + 2];
            double ax = sxp[ia], ay = syp[ia];
            double bx = sxp[ib], by = syp[ib];
            double cxp = sxp[ic], cyp = syp[ic];
            double area = edge(ax, ay, bx, by, cxp, cyp);
            if (Math.abs(area) < 1.0e-9) continue;
            int minPx = clamp((int) Math.floor(Math.min(ax, Math.min(bx, cxp))), 0, WIDTH - 1);
            int maxPx = clamp((int) Math.ceil(Math.max(ax, Math.max(bx, cxp))), 0, WIDTH - 1);
            int minPy = clamp((int) Math.floor(Math.min(ay, Math.min(by, cyp))), 0, HEIGHT - 1);
            int maxPy = clamp((int) Math.ceil(Math.max(ay, Math.max(by, cyp))), 0, HEIGHT - 1);
            Vec3d normal = transformedNormals[ia].add(transformedNormals[ib]).add(transformedNormals[ic]).normalized();
            double lambert = Math.max(0.0, normal.dot(light));
            double intensity = 0.28 + 0.72 * lambert;
            int[] rgb = BlockPalette.rgb(colours[f]);
            int red = Math.min(255, (int) (rgb[0] * intensity));
            int green = Math.min(255, (int) (rgb[1] * intensity));
            int blue = Math.min(255, (int) (rgb[2] * intensity));
            int colour = (red << 16) | (green << 8) | blue;
            for (int py = minPy; py <= maxPy; py++) {
                for (int px = minPx; px <= maxPx; px++) {
                    double wa = edge(bx, by, cxp, cyp, px + 0.5, py + 0.5) / area;
                    double wb = edge(cxp, cyp, ax, ay, px + 0.5, py + 0.5) / area;
                    double wc = 1.0 - wa - wb;
                    if (wa < -1.0e-8 || wb < -1.0e-8 || wc < -1.0e-8) continue;
                    double z = wa * transformed[ia].z() + wb * transformed[ib].z() + wc * transformed[ic].z();
                    int offset = py * WIDTH + px;
                    if (z > depth[offset]) {
                        depth[offset] = z;
                        pixels[offset] = colour;
                    }
                }
            }
        }
        return image;
    }

    private static Vec3d rotate(Vec3d v, double cy, double sy, double cx, double sx) {
        double x = cy * v.x() + sy * v.z();
        double z1 = -sy * v.x() + cy * v.z();
        double y = cx * v.y() - sx * z1;
        double z = sx * v.y() + cx * z1;
        return new Vec3d(x, y, z);
    }

    private static double edge(double ax, double ay, double bx, double by, double px, double py) {
        return (px - ax) * (by - ay) - (py - ay) * (bx - ax);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
