package dev.fractalspace.mixin;

import dev.fractalspace.core.FractalPortalPhysics;
import dev.fractalspace.client.FractalRealmPhysics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Common integrated-server/client movement hook for portal faces and local gravity. */
@Mixin(Entity.class)
public abstract class FractalPortalMoveMixin {
    @Inject(
            method = "move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void fractalspace$enterNestedSpace(MoverType moverType, Vec3 requested, CallbackInfo ci) {
        Object self = this;
        if (self instanceof Player player && FractalPortalPhysics.crossSpaceFace(player, requested)) {
            ci.cancel();
        }
    }

    @ModifyVariable(
            method = "move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0
    )
    private Vec3 fractalspace$applyFieldGravity(Vec3 requested) {
        Object self = this;
        if (self instanceof Player player && !FractalPortalPhysics.transitionedThisTick(player)) {
            return FractalRealmPhysics.applyGravity(player, requested);
        }
        return requested;
    }

    @Inject(
            method = "move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("TAIL")
    )
    private void fractalspace$reconcileFieldSupport(MoverType moverType, Vec3 requested, CallbackInfo ci) {
        Object self = this;
        if (self instanceof Player player) FractalRealmPhysics.applyContactFlags(player);
    }
}
