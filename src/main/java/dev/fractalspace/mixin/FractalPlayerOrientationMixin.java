package dev.fractalspace.mixin;

import dev.fractalspace.client.FractalRealmPhysics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Rotates player locomotion increments into the same local frame as surface gravity. */
@Mixin(Entity.class)
public abstract class FractalPlayerOrientationMixin {
    @Unique private Vec3 fractalspace$velocityBeforeRelativeMove;
    @Unique private Quaternionf fractalspace$relativeMoveFrame;

    @Inject(method = "moveRelative(FLnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"))
    private void fractalspace$rememberRelativeMove(float friction, Vec3 input, CallbackInfo ci) {
        Object self = this;
        if (!(self instanceof Player player) || !FractalRealmPhysics.active(player)) {
            fractalspace$velocityBeforeRelativeMove = null;
            fractalspace$relativeMoveFrame = null;
            return;
        }
        Vec3 center = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
        if (!dev.fractalspace.worldgen.FractalVoxelField.inFractalSpace(center.x, center.y, center.z)) {
            fractalspace$velocityBeforeRelativeMove = null;
            fractalspace$relativeMoveFrame = null;
            return;
        }
        fractalspace$velocityBeforeRelativeMove = player.getDeltaMovement();
        fractalspace$relativeMoveFrame = FractalRealmPhysics.orientation(player);
    }

    @Inject(method = "moveRelative(FLnet/minecraft/world/phys/Vec3;)V", at = @At("TAIL"))
    private void fractalspace$rotateRelativeMove(float friction, Vec3 input, CallbackInfo ci) {
        Object self = this;
        if (!(self instanceof Player player) || fractalspace$velocityBeforeRelativeMove == null
                || fractalspace$relativeMoveFrame == null) return;
        Vec3 before = fractalspace$velocityBeforeRelativeMove;
        Vec3 after = player.getDeltaMovement();
        Vector3f change = new Vector3f((float) (after.x - before.x),
                (float) (after.y - before.y), (float) (after.z - before.z))
                .rotate(fractalspace$relativeMoveFrame);
        player.setDeltaMovement(before.add(change.x, change.y, change.z));
        fractalspace$velocityBeforeRelativeMove = null;
        fractalspace$relativeMoveFrame = null;
    }
}
