package dev.fractalspace.mixin.client;

import dev.fractalspace.client.FractalWorldPhysics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Intercepts the actual Entity.move call made by LocalPlayer.move's super implementation. */
@Mixin(Entity.class)
public abstract class EntityMoveMixin {
    @ModifyVariable(
            method = "move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0
    )
    private Vec3 fractalspace$clipAgainstImplicitVolume(Vec3 requested) {
        Object self = this;
        if (self instanceof LocalPlayer player) {
            return FractalWorldPhysics.clipLocalPlayer(player, requested);
        }
        return requested;
    }

    @Inject(
            method = "move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("TAIL")
    )
    private void fractalspace$applyImplicitContactFlags(MoverType moverType, Vec3 requested, CallbackInfo ci) {
        Object self = this;
        if (self instanceof LocalPlayer player) {
            FractalWorldPhysics.applyContactFlags(player);
        }
    }
}
