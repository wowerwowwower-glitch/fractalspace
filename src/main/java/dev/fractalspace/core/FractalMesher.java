package dev.fractalspace.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Streaming-friendly marching-tetrahedra surface extractor for the Mandelbulb field.
 * Samples are held only for the requested mesh window, never for the whole world.
 */
public final class FractalMesher {
    private static final int[][] TETRAHEDRA = {
            {0, 5, 1, 6}, {0, 1, 2, 6}, {0, 2, 3, 6},
            {0, 3, 7, 6}, {0, 7, 4, 6}, {0, 4, 5, 6}
    };
    private static final int[] CX = {0, 1, 1, 0, 0, 1, 1, 0};
    private static final int[] CY = {0, 0, 1, 1, 0, 0, 1, 1};
    private static final int[] CZ = {0, 0, 0, 0, 1, 1, 1, 1};

    private FractalMesher() {}

    public record Bounds(Vec3d min, Vec3d max, int nx, int ny, int nz) {
        public Bounds {
            if (min == null || max == null || !min.isFinite() || !max.isFinite())
                throw new IllegalArgumentException("Mesh bounds must be finite.");
            if (!(max.x() > min.x() && max.y() > min.y() && max.z() > min.z()))
                throw new IllegalArgumentException("Mesh bounds must have positive extents.");
            if (nx < 2 || ny < 2 || nz < 2 || nx > 192 || ny > 192 || nz > 192)
                throw new IllegalArgumentException("Each mesh resolution must be in [2,192].");
            long points = (long) (nx + 1) * (ny + 1) * (nz + 1);
            if (points > 8_000_000L) throw new IllegalArgumentException("Mesh sample grid is too large.");
        }

        public double dx() { return (max.x() - min.x()) / nx; }
        public double dy() { return (max.y() - min.y()) / ny; }
        public double dz() { return (max.z() - min.z()) / nz; }
        public double minCellSize() { return Math.min(dx(), Math.min(dy(), dz())); }
    }

    public static FractalMesh generate(FractalField field, Bounds bounds, double interiorBias) {
        if (field == null || bounds == null) throw new IllegalArgumentException("field and bounds are required.");
        if (!(interiorBias > 0.0) || !Double.isFinite(interiorBias))
            throw new IllegalArgumentException("interiorBias must be positive and finite.");

        int sx = bounds.nx + 1;
        int sy = bounds.ny + 1;
        int sz = bounds.nz + 1;
        int total = sx * sy * sz;
        float[] scalar = new float[total];
        byte[] palette = new byte[total];
        double[] gx = new double[sx];
        double[] gy = new double[sy];
        double[] gz = new double[sz];
        for (int x = 0; x < sx; x++) gx[x] = bounds.min.x() + x * bounds.dx();
        for (int y = 0; y < sy; y++) gy[y] = bounds.min.y() + y * bounds.dy();
        for (int z = 0; z < sz; z++) gz[z] = bounds.min.z() + z * bounds.dz();

        for (int z = 0; z < sz; z++) {
            for (int y = 0; y < sy; y++) {
                for (int x = 0; x < sx; x++) {
                    int id = index(x, y, z, sx, sy);
                    FractalField.FieldSample sample = field.sampleInternal(new Vec3d(gx[x], gy[y], gz[z]));
                    boolean occupied = sample.occupied();
                    double value;
                    if (field.mode() == FractalField.Mode.SOLID) {
                        value = sample.escaped()
                                ? sample.distanceEstimateInInternalSpace() - field.shellThickness()
                                : -interiorBias;
                    } else {
                        value = occupied ? -interiorBias
                                : Math.max(1.0e-8, sample.distanceEstimateInInternalSpace() - field.shellThickness());
                    }
                    if (!Double.isFinite(value)) value = 1.0e6;
                    scalar[id] = (float) Math.max(-1.0e6, Math.min(1.0e6, value));
                    palette[id] = (byte) sample.paletteIndex();
                }
            }
        }

        List<Vec3d> vertices = new ArrayList<>();
        List<Integer> vertexPalette = new ArrayList<>();
        List<Integer> triangleIndices = new ArrayList<>();
        List<Integer> trianglePalette = new ArrayList<>();
        Map<Long, Integer> edgeCache = new HashMap<>();
        int[] cubeIds = new int[8];
        float[] cubeValues = new float[8];
        int[] cubePalette = new int[8];
        Vec3d[] cubePoints = new Vec3d[8];

        for (int z = 0; z < bounds.nz; z++) {
            for (int y = 0; y < bounds.ny; y++) {
                for (int x = 0; x < bounds.nx; x++) {
                    for (int c = 0; c < 8; c++) {
                        int px = x + CX[c], py = y + CY[c], pz = z + CZ[c];
                        int id = index(px, py, pz, sx, sy);
                        cubeIds[c] = id;
                        cubeValues[c] = scalar[id];
                        cubePalette[c] = Byte.toUnsignedInt(palette[id]);
                        cubePoints[c] = new Vec3d(gx[px], gy[py], gz[pz]);
                    }
                    float min = Float.POSITIVE_INFINITY;
                    float max = Float.NEGATIVE_INFINITY;
                    for (float value : cubeValues) { min = Math.min(min, value); max = Math.max(max, value); }
                    if (min >= 0.0f || max < 0.0f) continue;

                    for (int[] tetra : TETRAHEDRA) {
                        polygonizeTetra(tetra, cubeIds, cubeValues, cubePalette, cubePoints,
                                vertices, vertexPalette, triangleIndices, trianglePalette, edgeCache);
                    }
                }
            }
        }

        Vec3d[] vertexArray = vertices.toArray(Vec3d[]::new);
        int[] vertexPaletteArray = vertexPalette.stream().mapToInt(Integer::intValue).toArray();
        int[] triangleArray = triangleIndices.stream().mapToInt(Integer::intValue).toArray();
        int[] trianglePaletteArray = trianglePalette.stream().mapToInt(Integer::intValue).toArray();
        Vec3d[] normals = calculateNormals(vertexArray, triangleArray);
        return new FractalMesh(vertexArray, normals, vertexPaletteArray, triangleArray, trianglePaletteArray);
    }

    private static void polygonizeTetra(int[] tetra, int[] ids, float[] values, int[] palettes,
                                        Vec3d[] points, List<Vec3d> vertices, List<Integer> vertexPalettes,
                                        List<Integer> triangles, List<Integer> facePalettes,
                                        Map<Long, Integer> edgeCache) {
        int[] inside = new int[4];
        int[] outside = new int[4];
        int ni = 0, no = 0;
        Vec3d insideCentre = Vec3d.ZERO;
        Vec3d outsideCentre = Vec3d.ZERO;
        for (int local : tetra) {
            if (values[local] < 0.0f) {
                inside[ni++] = local;
                insideCentre = insideCentre.add(points[local]);
            } else {
                outside[no++] = local;
                outsideCentre = outsideCentre.add(points[local]);
            }
        }
        if (ni == 0 || ni == 4) return;
        insideCentre = insideCentre.scale(1.0 / ni);
        outsideCentre = outsideCentre.scale(1.0 / no);
        Vec3d desiredNormal = outsideCentre.subtract(insideCentre);

        if (ni == 1) {
            int a = edgeVertex(inside[0], outside[0], ids, values, palettes, points,
                    vertices, vertexPalettes, edgeCache);
            int b = edgeVertex(inside[0], outside[1], ids, values, palettes, points,
                    vertices, vertexPalettes, edgeCache);
            int c = edgeVertex(inside[0], outside[2], ids, values, palettes, points,
                    vertices, vertexPalettes, edgeCache);
            addTriangle(a, b, c, desiredNormal, vertices, triangles, facePalettes, vertexPalettes);
        } else if (ni == 3) {
            int a = edgeVertex(outside[0], inside[0], ids, values, palettes, points,
                    vertices, vertexPalettes, edgeCache);
            int b = edgeVertex(outside[0], inside[1], ids, values, palettes, points,
                    vertices, vertexPalettes, edgeCache);
            int c = edgeVertex(outside[0], inside[2], ids, values, palettes, points,
                    vertices, vertexPalettes, edgeCache);
            addTriangle(a, b, c, desiredNormal, vertices, triangles, facePalettes, vertexPalettes);
        } else {
            int a = edgeVertex(inside[0], outside[0], ids, values, palettes, points,
                    vertices, vertexPalettes, edgeCache);
            int b = edgeVertex(inside[0], outside[1], ids, values, palettes, points,
                    vertices, vertexPalettes, edgeCache);
            int c = edgeVertex(inside[1], outside[0], ids, values, palettes, points,
                    vertices, vertexPalettes, edgeCache);
            int d = edgeVertex(inside[1], outside[1], ids, values, palettes, points,
                    vertices, vertexPalettes, edgeCache);
            addTriangle(a, b, c, desiredNormal, vertices, triangles, facePalettes, vertexPalettes);
            addTriangle(b, d, c, desiredNormal, vertices, triangles, facePalettes, vertexPalettes);
        }
    }

    private static int edgeVertex(int aLocal, int bLocal, int[] ids, float[] values, int[] palettes,
                                  Vec3d[] points, List<Vec3d> vertices, List<Integer> vertexPalettes,
                                  Map<Long, Integer> edgeCache) {
        int ga = ids[aLocal];
        int gb = ids[bLocal];
        int lo = Math.min(ga, gb);
        int hi = Math.max(ga, gb);
        long key = ((long) lo << 32) | (hi & 0xFFFF_FFFFL);
        Integer cached = edgeCache.get(key);
        if (cached != null) return cached;

        double va = values[aLocal];
        double vb = values[bLocal];
        double t = va / (va - vb);
        t = Math.max(0.0, Math.min(1.0, t));
        Vec3d p = points[aLocal].add(points[bLocal].subtract(points[aLocal]).scale(t));
        int colour = Math.abs(va) <= Math.abs(vb) ? palettes[aLocal] : palettes[bLocal];
        int id = vertices.size();
        vertices.add(p);
        vertexPalettes.add(colour);
        edgeCache.put(key, id);
        return id;
    }

    private static void addTriangle(int a, int b, int c, Vec3d desiredNormal,
                                    List<Vec3d> vertices, List<Integer> triangles,
                                    List<Integer> facePalettes, List<Integer> vertexPalettes) {
        Vec3d pa = vertices.get(a), pb = vertices.get(b), pc = vertices.get(c);
        Vec3d normal = pb.subtract(pa).cross(pc.subtract(pa));
        if (normal.dot(desiredNormal) < 0.0) {
            int swap = b; b = c; c = swap;
        }
        triangles.add(a); triangles.add(b); triangles.add(c);
        int palette = (vertexPalettes.get(a) + vertexPalettes.get(b) + vertexPalettes.get(c)) / 3;
        facePalettes.add(palette & 15);
    }

    private static Vec3d[] calculateNormals(Vec3d[] vertices, int[] triangles) {
        Vec3d[] normals = new Vec3d[vertices.length];
        for (int i = 0; i < normals.length; i++) normals[i] = Vec3d.ZERO;
        for (int i = 0; i < triangles.length; i += 3) {
            int a = triangles[i], b = triangles[i + 1], c = triangles[i + 2];
            Vec3d n = vertices[b].subtract(vertices[a]).cross(vertices[c].subtract(vertices[a]));
            normals[a] = normals[a].add(n);
            normals[b] = normals[b].add(n);
            normals[c] = normals[c].add(n);
        }
        for (int i = 0; i < normals.length; i++) normals[i] = normals[i].normalized();
        return normals;
    }

    private static int index(int x, int y, int z, int sx, int sy) {
        return (z * sy + y) * sx + x;
    }
}
