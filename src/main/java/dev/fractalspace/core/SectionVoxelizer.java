package dev.fractalspace.core;

import java.util.Arrays;

/**
 * Voxelizes exactly one 16^3 section at a time. AIR=255, palette entries=0..15.
 * Section coordinates are relative to the centre of the compact chart / anchor.
 */
public final class SectionVoxelizer {
    public static final int SIZE = 16;
    public static final int VOXELS = SIZE * SIZE * SIZE;
    public static final byte AIR = (byte) 0xFF;

    private final FractalField field;
    private final double chartRadius;

    public SectionVoxelizer(FractalField field, double chartRadius) {
        if (field == null) throw new IllegalArgumentException("field is required.");
        if (!(chartRadius > 0.0) || !Double.isFinite(chartRadius))
            throw new IllegalArgumentException("chartRadius must be positive and finite.");
        this.field = field;
        this.chartRadius = chartRadius;
    }

    /**
     * Creates one section. The returned array is only 4096 bytes; callers should
     * persist/process it before requesting the next section.
     *
     * Index layout is Minecraft-style YZX for easy future section adaptation:
     * index = (y << 8) | (z << 4) | x.
     */
    public byte[] voxelize(int sectionX, int sectionY, int sectionZ) {
        byte[] palette = new byte[VOXELS];
        Arrays.fill(palette, AIR);

        for (int y = 0; y < SIZE; y++) {
            double py = sectionY * SIZE + y + 0.5;
            for (int z = 0; z < SIZE; z++) {
                double pz = sectionZ * SIZE + z + 0.5;
                for (int x = 0; x < SIZE; x++) {
                    double px = sectionX * SIZE + x + 0.5;
                    Vec3d visible = new Vec3d(px, py, pz);
                    if (visible.lengthSquared() >= chartRadius * chartRadius) continue;

                    FractalField.FieldSample sample = field.sampleVisible(visible, chartRadius);
                    if (sample.occupied()) {
                        int index = (y << 8) | (z << 4) | x;
                        palette[index] = (byte) sample.paletteIndex();
                    }
                }
            }
        }
        return palette;
    }

    public static int countOccupied(byte[] palette) {
        if (palette == null || palette.length != VOXELS)
            throw new IllegalArgumentException("A section must contain exactly 4096 palette bytes.");
        int count = 0;
        for (byte value : palette) if (value != AIR) count++;
        return count;
    }
}
