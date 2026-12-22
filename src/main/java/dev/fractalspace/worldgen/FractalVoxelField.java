package dev.fractalspace.worldgen;

import dev.fractalspace.fabric.FractalBlocks;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** One-block-thick, hollow power-8 Mandelbulb shell made from recursive space blocks. */
public final class FractalVoxelField {
    public static final int SIZE = 1000;
    public static final int ITERATIONS = 12;
    public static final int MIN_XZ = -SIZE / 2;
    public static final int MIN_Y = 0;
    public static final double WORLD_UNITS_PER_PARAMETER = 250.0;
    private static final double POWER = 8.0;
    private static final double BAILOUT_SQUARED = 4.0;
    private static final double CENTER_Y = 500.0;
    private static final double BOUND_RADIUS_SQUARED = 4.0;

    private static final BlockState[] MATERIALS = createMaterials();

    private FractalVoxelField() {}

    private static BlockState[] createMaterials() {
        if (Boolean.getBoolean("fractalspace.selftest.vanillaMaterials")) {
            return new BlockState[]{Blocks.STONE.defaultBlockState(), Blocks.DEEPSLATE.defaultBlockState(),
                    Blocks.TUFF.defaultBlockState(), Blocks.AMETHYST_BLOCK.defaultBlockState(),
                    Blocks.PRISMARINE.defaultBlockState(), Blocks.CALCITE.defaultBlockState()};
        }
        return new BlockState[]{FractalBlocks.spaceState(0), FractalBlocks.spaceState(1),
                FractalBlocks.spaceState(2), FractalBlocks.spaceState(3),
                FractalBlocks.spaceState(4), FractalBlocks.spaceState(5)};
    }

    public static boolean inCube(int x, int y, int z) {
        return x >= MIN_XZ && x < MIN_XZ + SIZE
                && z >= MIN_XZ && z < MIN_XZ + SIZE
                && y >= MIN_Y && y < MIN_Y + SIZE;
    }

    public static boolean affects(int x, int y, int z) {
        if (!inCube(x, y, z)) return false;
        double px = x / WORLD_UNITS_PER_PARAMETER;
        double py = (y - CENTER_Y) / WORLD_UNITS_PER_PARAMETER;
        double pz = z / WORLD_UNITS_PER_PARAMETER;
        return px * px + py * py + pz * pz <= BOUND_RADIUS_SQUARED;
    }

    public static boolean isSolid(int x, int y, int z) {
        return isSolid(x, y, z, ITERATIONS);
    }

    public static boolean isSolid(int x, int y, int z, int iterations) {
        if (!inCube(x, y, z)) return false;
        if (!insideCell(x, y, z, iterations)) return false;
        // Only the sampled boundary is block matter. The Mandelbulb interior
        // stays open as real space, so a player can explore its negative volume.
        return !insideCell(x + 1, y, z, iterations) || !insideCell(x - 1, y, z, iterations)
                || !insideCell(x, y + 1, z, iterations) || !insideCell(x, y - 1, z, iterations)
                || !insideCell(x, y, z + 1, iterations) || !insideCell(x, y, z - 1, iterations);
    }

    private static boolean insideCell(int x, int y, int z, int iterations) {
        if (!inCube(x, y, z)) return false;
        double px = x / WORLD_UNITS_PER_PARAMETER;
        double py = (y - CENTER_Y) / WORLD_UNITS_PER_PARAMETER;
        double pz = z / WORLD_UNITS_PER_PARAMETER;
        return px * px + py * py + pz * pz <= BOUND_RADIUS_SQUARED
                && insideMandelbulb(px, py, pz, iterations);
    }

    /** Filled-set query for coarse LOD extraction before boundary shelling. */
    public static boolean insideVolume(int x, int y, int z) {
        return insideVolume(x, y, z, ITERATIONS);
    }

    public static boolean insideVolume(int x, int y, int z, int iterations) {
        if (!inCube(x, y, z)) return false;
        double px = x / WORLD_UNITS_PER_PARAMETER;
        double py = (y - CENTER_Y) / WORLD_UNITS_PER_PARAMETER;
        double pz = z / WORLD_UNITS_PER_PARAMETER;
        return px * px + py * py + pz * pz <= BOUND_RADIUS_SQUARED
                && insideMandelbulb(px, py, pz, iterations);
    }

    /** Returns the field overlay, or null when the vanilla block must remain untouched. */
    public static BlockState overlayBlockAt(int x, int y, int z, int iterations) {
        if (!inCube(x, y, z)) return null;
        double px = x / WORLD_UNITS_PER_PARAMETER;
        double py = (y - CENTER_Y) / WORLD_UNITS_PER_PARAMETER;
        double pz = z / WORLD_UNITS_PER_PARAMETER;
        if (px * px + py * py + pz * pz > BOUND_RADIUS_SQUARED) return null;
        return isSolid(x, y, z, iterations) ? materialAt(x, y, z) : Blocks.AIR.defaultBlockState();
    }

    /**
     * Standard spherical power-8 map z_(n+1)=z_n^8+c. Repeated angle
     * doubling and complex squaring replace acos/atan/sin/cos in the voxel hot
     * path. This evaluates the same angular map without transcendental calls.
     */
    public static boolean insideMandelbulb(double cx, double cy, double cz, int iterations) {
        if (!Double.isFinite(cx) || !Double.isFinite(cy) || !Double.isFinite(cz)
                || iterations < 1 || iterations > 32) return false;
        if (cx * cx + cy * cy + cz * cz > BAILOUT_SQUARED) return false;

        double x = 0.0, y = 0.0, z = 0.0;
        for (int i = 0; i < iterations; i++) {
            double r2 = x * x + y * y + z * z;
            if (r2 > BAILOUT_SQUARED) return false;
            if (r2 < 1.0e-24) {
                x = cx;
                y = cy;
                z = cz;
                continue;
            }

            double r = Math.sqrt(r2);
            double rho2 = x * x + y * y;
            double cosTheta = z / r;
            double sinTheta = Math.sqrt(Math.max(0.0, rho2)) / r;

            double cos2 = 2.0 * cosTheta * cosTheta - 1.0;
            double sin2 = 2.0 * sinTheta * cosTheta;
            double cos4 = 2.0 * cos2 * cos2 - 1.0;
            double sin4 = 2.0 * sin2 * cos2;
            double cos8 = 2.0 * cos4 * cos4 - 1.0;
            double sin8 = 2.0 * sin4 * cos4;

            double phaseX = 1.0, phaseY = 0.0;
            if (rho2 > 1.0e-24) {
                double invRho = 1.0 / Math.sqrt(rho2);
                double a = x * invRho, b = y * invRho;
                double a2 = a * a - b * b, b2 = 2.0 * a * b;
                double a4 = a2 * a2 - b2 * b2, b4 = 2.0 * a2 * b2;
                phaseX = a4 * a4 - b4 * b4;
                phaseY = 2.0 * a4 * b4;
            }

            double r8 = r2 * r2 * r2 * r2;
            x = r8 * sin8 * phaseX + cx;
            y = r8 * sin8 * phaseY + cy;
            z = r8 * cos8 + cz;
        }
        return x * x + y * y + z * z <= BAILOUT_SQUARED;
    }

    public static BlockState blockAt(int x, int y, int z) {
        return blockAt(x, y, z, ITERATIONS);
    }

    public static BlockState blockAt(int x, int y, int z, int iterations) {
        if (!isSolid(x, y, z, iterations)) return Blocks.AIR.defaultBlockState();
        return materialAt(x, y, z);
    }

    /** Material for a location already known to be occupied. */
    public static BlockState materialAt(int x, int y, int z) {
        double px = x / WORLD_UNITS_PER_PARAMETER;
        double py = (y - CENTER_Y) / WORLD_UNITS_PER_PARAMETER;
        double pz = z / WORLD_UNITS_PER_PARAMETER;
        // A warped 3D vein field follows the same continuous coordinates as the
        // Mandelbulb instead of painting concentric radial material rings.
        double vein = Math.sin(8.0 * px + 2.1 * Math.sin(6.0 * py + 2.0 * pz))
                + 0.72 * Math.sin(7.0 * pz - 1.8 * Math.sin(5.0 * px - 2.5 * py))
                + 0.48 * Math.sin(9.0 * py + 2.0 * Math.sin(4.0 * pz));
        double grain = Math.sin(0.173 * x + 0.119 * y - 0.151 * z)
                * Math.sin(0.097 * z - 0.061 * x);
        int material = Math.floorMod((int) Math.floor((vein + 0.38 * grain + 3.2) * 1.18), MATERIALS.length);
        return MATERIALS[material];
    }

    /** Checks Minecraft's nominal 0.6 x 1.8 player AABB against occupied field blocks. */
    public static boolean playerCapsuleClear(double x, double feetY, double z) {
        int minX = (int) Math.floor(x - 0.30 + 1.0e-7);
        int maxX = (int) Math.floor(x + 0.30 - 1.0e-7);
        int minY = (int) Math.floor(feetY + 1.0e-7);
        int maxY = (int) Math.floor(feetY + 1.80 - 1.0e-7);
        int minZ = (int) Math.floor(z - 0.30 + 1.0e-7);
        int maxZ = (int) Math.floor(z + 0.30 - 1.0e-7);
        for (int by = minY; by <= maxY; by++)
            for (int bz = minZ; bz <= maxZ; bz++)
                for (int bx = minX; bx <= maxX; bx++)
                    if (isSolid(bx, by, bz)) return false;
        return true;
    }

    /** True when a player-sized box overlaps the Mandelbulb hull, excluding the spawn pad. */
    public static boolean playerCapsuleHitsHull(double x, double feetY, double z,
                                                double width, double height) {
        double halfWidth = width * 0.5;
        int minX = (int) Math.floor(x - halfWidth + 1.0e-7);
        int maxX = (int) Math.floor(x + halfWidth - 1.0e-7);
        int minY = (int) Math.floor(feetY + 1.0e-7);
        int maxY = (int) Math.floor(feetY + height - 1.0e-7);
        int minZ = (int) Math.floor(z - halfWidth + 1.0e-7);
        int maxZ = (int) Math.floor(z + halfWidth - 1.0e-7);
        for (int by = minY; by <= maxY; by++) {
            for (int bz = minZ; bz <= maxZ; bz++) {
                for (int bx = minX; bx <= maxX; bx++) {
                    if (isSolid(bx, by, bz)) return true;
                }
            }
        }
        return false;
    }

    /** Oriented capsule query used when the nested gravity frame tilts the player's body. */
    public static boolean playerCapsuleHitsHullOriented(double centerX, double centerY, double centerZ,
                                                        double width, double height,
                                                        double upX, double upY, double upZ) {
        double upLength = Math.sqrt(upX * upX + upY * upY + upZ * upZ);
        if (upLength < 1.0e-9) return playerCapsuleHitsHull(centerX,
                centerY - height * 0.5, centerZ, width, height);
        upX /= upLength; upY /= upLength; upZ /= upLength;

        double refX = Math.abs(upY) < 0.9 ? 0.0 : 1.0;
        double refY = Math.abs(upY) < 0.9 ? 1.0 : 0.0;
        double rightX = upY * 0.0 - upZ * refY;
        double rightY = upZ * refX - upX * 0.0;
        double rightZ = upX * refY - upY * refX;
        double rightLength = Math.sqrt(rightX * rightX + rightY * rightY + rightZ * rightZ);
        rightX /= rightLength; rightY /= rightLength; rightZ /= rightLength;
        double forwardX = upY * rightZ - upZ * rightY;
        double forwardY = upZ * rightX - upX * rightZ;
        double forwardZ = upX * rightY - upY * rightX;

        double radius = width * 0.5;
        double halfHeight = Math.max(radius, height * 0.5);
        double cylinder = Math.max(0.0, halfHeight - radius);
        if (hullAt(centerX - upX * halfHeight, centerY - upY * halfHeight,
                centerZ - upZ * halfHeight)
                || hullAt(centerX + upX * halfHeight, centerY + upY * halfHeight,
                centerZ + upZ * halfHeight)) return true;
        for (int axial = -2; axial <= 2; axial++) {
            double along = axial * cylinder * 0.5;
            if (hullAt(centerX + upX * along, centerY + upY * along,
                    centerZ + upZ * along)) return true;
            for (int radial = 0; radial < 12; radial++) {
                double angle = radial * (Math.PI / 6.0);
                double sideX = Math.cos(angle) * radius;
                double sideZ = Math.sin(angle) * radius;
                if (hullAt(centerX + upX * along + rightX * sideX + forwardX * sideZ,
                        centerY + upY * along + rightY * sideX + forwardY * sideZ,
                        centerZ + upZ * along + rightZ * sideX + forwardZ * sideZ)) return true;
            }
        }
        return false;
    }

    private static boolean hullAt(double x, double y, double z) {
        int bx = (int) Math.floor(x);
        int by = (int) Math.floor(y);
        int bz = (int) Math.floor(z);
        return isSolid(bx, by, bz);
    }

    /** True for the open interior and voids within the bounded Mandelbulb space. */
    public static boolean inFractalSpace(double worldX, double worldY, double worldZ) {
        int x = (int) Math.floor(worldX);
        int y = (int) Math.floor(worldY);
        int z = (int) Math.floor(worldZ);
        if (!inCube(x, y, z)) return false;
        double px = worldX / WORLD_UNITS_PER_PARAMETER;
        double py = (worldY - CENTER_Y) / WORLD_UNITS_PER_PARAMETER;
        double pz = worldZ / WORLD_UNITS_PER_PARAMETER;
        return px * px + py * py + pz * pz <= BOUND_RADIUS_SQUARED && !isSolid(x, y, z);
    }

    /**
     * Local gravity attracts the player toward the Mandelbulb shell. The direction
     * varies continuously across the open volume and is transformed again at each
     * block-space crossing.
     */
    public static double[] gravityDirection(double worldX, double worldY, double worldZ) {
        return gravityDirection(worldX, worldY, worldZ, new double[3]);
    }

    /** Writes the local gravity unit vector into a caller-owned 3-value array. */
    public static double[] gravityDirection(double worldX, double worldY, double worldZ, double[] result) {
        if (result.length < 3) throw new IllegalArgumentException("gravity output needs 3 values");
        if (!inFractalSpace(worldX, worldY, worldZ)) return setGravity(result, 0.0, -1.0, 0.0);
        double x = worldX / WORLD_UNITS_PER_PARAMETER;
        double y = (worldY - CENTER_Y) / WORLD_UNITS_PER_PARAMETER;
        double z = worldZ / WORLD_UNITS_PER_PARAMETER;
        double length = Math.sqrt(x * x + y * y + z * z);
        if (length < 1.0e-8) return setGravity(result, 0.0, -1.0, 0.0);
        return setGravity(result, x / length, y / length, z / length);
    }

    private static double[] setGravity(double[] result, double x, double y, double z) {
        result[0] = x;
        result[1] = y;
        result[2] = z;
        return result;
    }

}
