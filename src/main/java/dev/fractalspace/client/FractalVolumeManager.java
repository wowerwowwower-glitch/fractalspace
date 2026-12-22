package dev.fractalspace.client;

import dev.fractalspace.core.FractalVolume;
import dev.fractalspace.core.Vec3d;
import dev.fractalspace.fabric.FractalBlocks;
import dev.fractalspace.fabric.FractalAnchorBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Owns the one currently active, world-anchored Fractal Volume on this client. */
public final class FractalVolumeManager {
    public static final double BASE_WORLD_RADIUS = 4.2;
    public static final double BULB_BOUND_RADIUS = 1.90;
    private static final double CENTER_OFFSET = 9.0;

    private static BlockPos anchorPos;
    private static ResourceKey<Level> dimension;
    private static FractalVolume volume;
    private static double sizeFactor = 1.0;
    private static long generation;

    private FractalVolumeManager() {}

    public static boolean activate(Minecraft client, BlockPos anchor) {
        if (client.player == null || client.level == null || anchor == null) return false;
        Direction facing = client.level.getBlockState(anchor).is(FractalBlocks.FRACTAL_ANCHOR)
                ? client.level.getBlockState(anchor).getValue(FractalAnchorBlock.FACING)
                : client.player.getDirection().getOpposite();
        Vec3 frameForward = new Vec3(facing.getStepX(), 0, facing.getStepZ());
        Vec3 worldUp = new Vec3(0, 1, 0);
        Vec3 right = worldUp.cross(frameForward).normalize();
        Vec3 up = frameForward.cross(right).normalize();
        // The tunnel's +local-Z end points back to the oriented anchor.
        Vec3 center = Vec3.atCenterOf(anchor).subtract(frameForward.scale(CENTER_OFFSET));

        volume = new FractalVolume(toCore(center), toCore(right), toCore(up), toCore(frameForward),
                BASE_WORLD_RADIUS, BULB_BOUND_RADIUS);
        anchorPos = anchor.immutable();
        dimension = client.level.dimension();
        sizeFactor = 1.0;
        generation++;
        return true;
    }

    /** Manual preview uses the same world-anchored geometry, placed in front of the camera. */
    public static boolean activateInFrontOfPlayer(Minecraft client) {
        if (client.player == null || client.level == null) return false;
        if (!activate(client, BlockPos.containing(client.player.position()))) return false;
        // A manual preview has no physical anchor to validate or remove.
        anchorPos = null;
        return true;
    }

    public static boolean validate(Minecraft client) {
        if (volume == null) return false;
        if (client.level == null || dimension == null || !dimension.equals(client.level.dimension())) {
            clear();
            return false;
        }
        if (anchorPos != null && !client.level.getBlockState(anchorPos).is(FractalBlocks.FRACTAL_ANCHOR)) {
            clear();
            return false;
        }
        return true;
    }

    public static void clear() {
        volume = null;
        anchorPos = null;
        dimension = null;
        sizeFactor = 1.0;
        generation++;
    }

    public static void adjustScale(int direction) {
        if (volume == null || direction == 0) return;
        sizeFactor = Math.max(0.25, Math.min(4.0, sizeFactor * Math.pow(2.0, direction * 0.25)));
    }

    public static FractalVolume volume() { return volume; }
    public static BlockPos anchorPos() { return anchorPos; }
    public static ResourceKey<Level> dimension() { return dimension; }
    public static double sizeFactor() { return sizeFactor; }
    public static long generation() { return generation; }
    public static boolean active() { return volume != null; }

    private static Vec3d toCore(Vec3 v) { return new Vec3d(v.x, v.y, v.z); }
}
