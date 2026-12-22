package dev.fractalspace.mixin;

import dev.fractalspace.client.FractalRealmPhysics;
import dev.fractalspace.worldgen.FractalVoxelField;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Redirects jump impulse along the same local up axis used by gravity and support. */
@Mixin(LivingEntity.class)
public abstract class FractalJumpGravityMixin {
    @Shadow protected abstract float getJumpPower();

    @Unique private Vec3 fractalspace$velocityBeforeJump;

    @Inject(method = "jumpFromGround", at = @At("HEAD"))
    private void fractalspace$rememberJump(CallbackInfo ci) {
        Object self = this;
        if (self instanceof Player player && FractalRealmPhysics.active(player))
            fractalspace$velocityBeforeJump = player.getDeltaMovement();
        else fractalspace$velocityBeforeJump = null;
    }

    @Inject(method = "jumpFromGround", at = @At("TAIL"))
    private void fractalspace$orientJump(CallbackInfo ci) {
        Object self = this;
        if (!(self instanceof Player player) || fractalspace$velocityBeforeJump == null) return;
        Vec3 center = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
        if (FractalVoxelField.inFractalSpace(center.x, center.y, center.z)) {
            Vec3 after = player.getDeltaMovement();
            Vec3 horizontalBoost = new Vec3(after.x - fractalspace$velocityBeforeJump.x,
                    0.0, after.z - fractalspace$velocityBeforeJump.z);
            Vector3f rotatedBoost = new Vector3f((float) horizontalBoost.x,
                    (float) horizontalBoost.y, (float) horizontalBoost.z)
                    .rotate(FractalRealmPhysics.orientation(player));
            Vec3 orientedBoost = new Vec3(rotatedBoost.x, rotatedBoost.y, rotatedBoost.z);
            Vec3 up = FractalRealmPhysics.gravityUp(player);
            double alongUp = fractalspace$velocityBeforeJump.dot(up);
            double jumpImpulse = Math.max(0.0, getJumpPower() - alongUp);
            player.setDeltaMovement(fractalspace$velocityBeforeJump
                    .add(orientedBoost.x, orientedBoost.y, orientedBoost.z)
                    .add(up.scale(jumpImpulse)));
            player.setOnGround(false);
            player.resetFallDistance();
        }
        fractalspace$velocityBeforeJump = null;
    }
}
