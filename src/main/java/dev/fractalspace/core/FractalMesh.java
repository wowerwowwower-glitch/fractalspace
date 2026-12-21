package dev.fractalspace.core;

/** Immutable triangle mesh in internal (u,v,depth) coordinates. */
public record FractalMesh(Vec3d[] vertices, Vec3d[] normals, int[] paletteIndices,
                          int[] triangles, int[] trianglePalette) {
    public FractalMesh {
        if (vertices == null || normals == null || paletteIndices == null
                || triangles == null || trianglePalette == null) {
            throw new IllegalArgumentException("Mesh arrays cannot be null.");
        }
        if (vertices.length != normals.length || vertices.length != paletteIndices.length) {
            throw new IllegalArgumentException("Vertex, normal and palette arrays must have equal length.");
        }
        if (triangles.length % 3 != 0 || trianglePalette.length != triangles.length / 3) {
            throw new IllegalArgumentException("Triangle index and palette arrays do not match.");
        }
        for (int index : triangles) {
            if (index < 0 || index >= vertices.length) throw new IllegalArgumentException("Triangle index out of bounds.");
        }
    }

    public int triangleCount() { return triangles.length / 3; }
}
