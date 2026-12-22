package dev.fractalspace.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;

import java.util.Random;

public final class FractalVoxelFieldSelfTest {
    private static final double CENTER_X = 0.5;
    private static final double CENTER_Y = 500.5;
    private static final double CENTER_Z = 0.5;

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        System.setProperty("fractalspace.selftest.vanillaMaterials", "true");
        Bootstrap.bootStrap();

        require(FractalVoxelField.insideMandelbulb(0, 0, 0, 12),
                "origin is in the raw power-8 Mandelbulb set");
        require(!FractalVoxelField.insideMandelbulb(2.1, 0, 0, 12), "bailout point is outside");

        require(FractalVoxelField.blockAt(0, 500, 0).isAir(), "block-space center is open");
        require(FractalVoxelField.inFractalSpace(CENTER_X, CENTER_Y, CENTER_Z),
                "block-space center belongs to the fractal interior");
        require(FractalVoxelField.playerCapsuleClear(CENTER_X, 500.0, CENTER_Z),
                "a player capsule can occupy the free center");
        require(FractalVoxelField.overlayBlockAt(0, 500, 0, 12).isAir(),
                "world generation clears the Mandelbulb interior to free space");

        int[] shellVoxel = findShellVoxel();
        require(shellVoxel != null, "a one-block Mandelbulb boundary shell is sampled");
        int shellX = shellVoxel[0];
        int shellY = shellVoxel[1];
        int shellZ = shellVoxel[2];
        require(FractalVoxelField.isSolid(shellX, shellY, shellZ),
                "the discovered Mandelbulb boundary sample is shell matter");
        require(FractalVoxelField.playerCapsuleHitsHull(
                        shellX + 0.5, shellY - 0.9, shellZ + 0.5, 0.6, 1.8),
                "a player capsule detects contact with the block-space shell");

        require(FractalVoxelField.overlayBlockAt(490, 500, 490, 12) == null,
                "vanilla terrain beyond the Mandelbulb bound is preserved");
        require(FractalVoxelField.overlayBlockAt(600, 500, 0, 12) == null,
                "vanilla terrain outside the finite block-space cube is preserved");

        double[] centerGravity = FractalVoxelField.gravityDirection(CENTER_X, CENTER_Y, CENTER_Z);
        double[] xGravity = FractalVoxelField.gravityDirection(100.5, 500.5, 0.5);
        double[] zGravity = FractalVoxelField.gravityDirection(0.5, 500.5, 100.5);
        double[] outsideGravity = FractalVoxelField.gravityDirection(900, 501, 900);
        require(Math.abs(centerGravity[0]) < 1.0e-9 && Math.abs(centerGravity[1] + 1.0) < 1.0e-9
                        && Math.abs(centerGravity[2]) < 1.0e-9,
                "the center uses the stable downward gravity fallback");
        require(xGravity[0] > 0.99 && Math.abs(xGravity[2]) < 1.0e-9,
                "local gravity points radially toward the shell along X");
        require(zGravity[2] > 0.99 && Math.abs(zGravity[0]) < 1.0e-9,
                "local gravity points radially toward the shell along Z");
        require(Math.abs(outsideGravity[0]) < 1.0e-9 && outsideGravity[1] == -1.0
                        && Math.abs(outsideGravity[2]) < 1.0e-9,
                "ordinary world gravity is unchanged outside block-space bounds");

        Random random = new Random(0x4d414e44454cL);
        for (int i = 0; i < 768; i++) {
            double x = random.nextDouble() * 3.2 - 1.6;
            double y = random.nextDouble() * 3.2 - 1.6;
            double z = random.nextDouble() * 3.2 - 1.6;
            boolean reference = slowReference(x, y, z, 12);
            boolean optimized = FractalVoxelField.insideMandelbulb(x, y, z, 12);
            require(reference == optimized, "fast power map matches angular reference at sample " + i);
        }

        System.out.println("MANDELBULB_FAST_MAP_REFERENCE_SAMPLES=768_PASS");
        System.out.println("MANDELBULB_FREE_BLOCK_SPACE_CENTER=PASS");
        System.out.println("MANDELBULB_BOUNDARY_SHELL_VOXEL=" + shellX + "," + shellY + "," + shellZ);
        System.out.println("MANDELBULB_PLAYER_CAPSULE_SHELL_CONTACT=PASS");
        System.out.println("MANDELBULB_RADIAL_LOCAL_GRAVITY=PASS");
        System.out.println("MANDELBULB_FINITE_1000_CUBE=PASS");
        System.out.println("VANILLA_OUTSIDE_FIELD_PRESERVED=PASS");
    }

    /** Finds an occupied shell voxel along several rays without hard-coding its location. */
    private static int[] findShellVoxel() {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    for (int radius = 1; radius <= 490; radius++) {
                        int x = (int) Math.round(radius * dx / length);
                        int y = 500 + (int) Math.round(radius * dy / length);
                        int z = (int) Math.round(radius * dz / length);
                        if (FractalVoxelField.isSolid(x, y, z)) return new int[]{x, y, z};
                    }
                }
            }
        }
        return null;
    }

    private static boolean slowReference(double cx, double cy, double cz, int iterations) {
        if (cx * cx + cy * cy + cz * cz > 4.0) return false;
        double x = 0.0, y = 0.0, z = 0.0;
        for (int i = 0; i < iterations; i++) {
            double r2 = x * x + y * y + z * z;
            if (r2 > 4.0) return false;
            if (r2 < 1.0e-24) {
                x = cx; y = cy; z = cz;
                continue;
            }
            double r = Math.sqrt(r2);
            double theta = Math.acos(Math.max(-1.0, Math.min(1.0, z / r))) * 8.0;
            double phi = Math.atan2(y, x) * 8.0;
            double r8 = r2 * r2 * r2 * r2;
            x = r8 * Math.sin(theta) * Math.cos(phi) + cx;
            y = r8 * Math.sin(theta) * Math.sin(phi) + cy;
            z = r8 * Math.cos(theta) + cz;
        }
        return x * x + y * y + z * z <= 4.0;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
