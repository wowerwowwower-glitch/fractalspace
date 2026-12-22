package dev.fractalspace.client;

import dev.fractalspace.fabric.FractalSpaceMod;
import dev.fractalspace.core.FractalPortalPhysics;
import dev.fractalspace.worldgen.FractalVoxelField;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Client-side local gravity and support tracking inside the generated passages. */
public final class FractalRealmPhysics {
    private static final double GRAVITY = 0.08;
    private static final double SUPPORT_PROBE = 0.10;
    private static final ThreadLocal<double[]> GRAVITY_VECTOR = ThreadLocal.withInitial(() -> new double[3]);

    private FractalRealmPhysics() {}

    public static boolean active(Player player) {
        return player != null
                && player.level().dimensionTypeRegistration().is(FractalSpaceMod.FRACTAL_DIMENSION_TYPE)
                && !player.isSpectator() && !player.isPassenger() && !player.noPhysics
                && !player.isNoGravity();
    }

    /** Modifies the actual Entity.move displacement, keeping vanilla block CCD active. */
    public static Vec3 applyGravity(Player player, Vec3 requested) {
        if (!active(player)) return requested;
        Vec3 center = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
        if (!FractalVoxelField.inFractalSpace(center.x, center.y, center.z)) return requested;
        double[] direction = gravityAt(player, center.x, center.y, center.z);
        double customX = direction[0] * GRAVITY;
        double customY = direction[1] * GRAVITY;
        double customZ = direction[2] * GRAVITY;

        // Entity.tick applied vanilla (0,-GRAVITY,0) before this move call. Remove
        // that component and replace it with the field-oriented acceleration.
        double correctionX = customX;
        double correctionY = customY + GRAVITY;
        double correctionZ = customZ;
        Vec3 velocity = player.getDeltaMovement();
        player.setDeltaMovement(velocity.add(correctionX, correctionY, correctionZ));

        return requested.add(correctionX, correctionY, correctionZ);
    }

    /** Reconciles Minecraft's ground/fall state after its block collision pass. */
    public static void applyContactFlags(Player player) {
        if (!active(player)) return;
        Vec3 center = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
        if (!FractalVoxelField.inFractalSpace(center.x, center.y, center.z)) return;
        double[] direction = gravityAt(player, center.x, center.y, center.z);
        AABB supportProbe = player.getBoundingBox().move(direction[0] * SUPPORT_PROBE,
                direction[1] * SUPPORT_PROBE, direction[2] * SUPPORT_PROBE);
        boolean blockSupport = !player.level().noCollision(player, supportProbe);
        double centerX = player.getX() + direction[0] * SUPPORT_PROBE;
        double centerY = player.getY() + player.getBbHeight() * 0.5 + direction[1] * SUPPORT_PROBE;
        double centerZ = player.getZ() + direction[2] * SUPPORT_PROBE;
        boolean fieldSupport = FractalVoxelField.playerCapsuleHitsHullOriented(
                centerX, centerY, centerZ, player.getBbWidth(), player.getBbHeight(),
                -direction[0], -direction[1], -direction[2]);
        if (!blockSupport && !fieldSupport) return;

        player.setOnGround(true);
        player.resetFallDistance();
        Vec3 velocity = player.getDeltaMovement();
        double intoFloor = velocity.x * direction[0] + velocity.y * direction[1] + velocity.z * direction[2];
        if (intoFloor > 0.0) {
            player.setDeltaMovement(velocity.add(-direction[0] * intoFloor,
                    -direction[1] * intoFloor, -direction[2] * intoFloor));
        }
    }

    /** Up vector for the local player frame, including both passage shape and portal depth. */
    public static Vec3 gravityUp(Player player) {
        Vec3 center = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
        double[] down = gravityAt(player, center.x, center.y, center.z);
        return new Vec3(-down[0], -down[1], -down[2]);
    }

    /** Rotation that carries ordinary world-up movement into the current gravity frame. */
    public static Quaternionf orientation(Player player) {
        Vec3 up = gravityUp(player);
        Quaternionf portalFrame = new Quaternionf(FractalPortalPhysics.state(player).gravityFrame());
        Vector3f frameUp = new Vector3f(0, 1, 0).rotate(portalFrame).normalize();
        Vector3f targetUp = new Vector3f((float) up.x, (float) up.y, (float) up.z).normalize();
        Quaternionf localTilt = new Quaternionf().rotationTo(frameUp, targetUp);
        return localTilt.mul(portalFrame).normalize();
    }

    private static double[] gravityAt(Player player, double x, double y, double z) {
        double[] direction = FractalVoxelField.gravityDirection(x, y, z, GRAVITY_VECTOR.get());
        Quaternionf frame = FractalPortalPhysics.state(player).gravityFrame();
        Vector3f rotated = new Vector3f((float) direction[0], (float) direction[1],
                (float) direction[2]).rotate(frame).normalize();
        direction[0] = rotated.x;
        direction[1] = rotated.y;
        direction[2] = rotated.z;
        return direction;
    }
}
