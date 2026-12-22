package dev.fractalspace.client;

import dev.fractalspace.core.FractalVolume;
import dev.fractalspace.core.Vec3d;
import dev.fractalspace.core.WorldFractalCollider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Adapts the implicit world-space Mandelbulb collision solver to the local Minecraft player. */
public final class FractalWorldPhysics {
    private static long lastLimitWarningTick = Long.MIN_VALUE;
    private static PendingContact pendingContact;

    private FractalWorldPhysics() {}

    /** Called from Entity.move HEAD, before vanilla block collision resolution. */
    public static Vec3 clipLocalPlayer(LocalPlayer player, Vec3 requested) {
        pendingContact = null;
        // FractalPortalMoveMixin handles generated-world gravity on both the
        // local client player and the integrated server player.
        if (FractalRealmPhysics.active(player)) return requested;
        Minecraft client = Minecraft.getInstance();
        if (player == null || requested == null || client.player != player
                || client.level == null || !FractalWorldRenderer.isEnabled()
                || player.isSpectator() || player.isPassenger() || player.noPhysics
                || requested.lengthSqr() < 1e-14) {
            return requested;
        }

        FractalVolume volume = FractalVolumeManager.volume();
        if (volume == null) return requested;
        AABB box = player.getBoundingBox();
        double width = box.getXsize();
        double height = box.getYsize();
        double radius = Math.max(0.22, Math.min(0.34, width * 0.46));
        Vec3d feet = new Vec3d(player.getX(), box.minY, player.getZ());
        Vec3d movement = new Vec3d(requested.x, requested.y, requested.z);

        WorldFractalCollider collider = new WorldFractalCollider(
                volume, FractalVolumeManager.sizeFactor(), 0.028, 0.08);
        WorldFractalCollider.MoveResult result = collider.moveCapsule(feet, movement, radius, height);
        if (result.collided() || result.iterationLimited()) {
            pendingContact = new PendingContact(
                    result.normal(), movement, result.collided(), result.iterationLimited(), result.fieldSamples());
        }
        if (result.iterationLimited() && player.tickCount - lastLimitWarningTick >= 40) {
            lastLimitWarningTick = player.tickCount;
            player.displayClientMessage(Component.literal(
                    "Fractal Space: collision safety limit reached; movement stopped rather than tunnelling."), true);
        }
        return new Vec3(result.displacement().x(), result.displacement().y(), result.displacement().z());
    }

    /** Called at Entity.move TAIL so Minecraft's movement flags agree with implicit contacts. */
    public static void applyContactFlags(LocalPlayer player) {
        if (FractalRealmPhysics.active(player)) return;
        PendingContact state = pendingContact;
        pendingContact = null;
        if (player == null || state == null || !state.collided) return;

        Vec3d n = state.normal.normalized();
        if (n.lengthSquared() < 0.5) return;

        Vec3 velocity = player.getDeltaMovement();
        double intoSurface = velocity.x * n.x() + velocity.y * n.y() + velocity.z * n.z();
        if (intoSurface < 0.0) {
            Vec3 corrected = velocity.add(-n.x() * intoSurface, -n.y() * intoSurface, -n.z() * intoSurface);
            player.setDeltaMovement(corrected);
        }

        boolean groundContact = n.y() > 0.55 && state.requested.y() <= 0.02;
        boolean ceilingContact = n.y() < -0.55 && state.requested.y() >= -0.02;
        boolean sideContact = Math.abs(n.x()) > 0.25 || Math.abs(n.z()) > 0.25;

        if (groundContact) {
            player.verticalCollision = true;
            player.verticalCollisionBelow = true;
            player.setOnGround(true);
            player.resetFallDistance();
        } else if (ceilingContact) {
            player.verticalCollision = true;
            player.verticalCollisionBelow = false;
        }
        if (sideContact) player.horizontalCollision = true;
    }

    private record PendingContact(Vec3d normal, Vec3d requested,
                                  boolean collided, boolean iterationLimited, int fieldSamples) {}
}
