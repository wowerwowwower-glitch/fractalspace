package dev.fractalspace.mixin.client;

import dev.fractalspace.client.FractalRealmPhysics;
import dev.fractalspace.worldgen.FractalVoxelField;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Rolls and tilts the first-person camera so local up follows the generated passage. */
@Mixin(Camera.class)
public abstract class FractalCameraGravityMixin {
    @Shadow @Final private Quaternionf rotation;

    @Inject(method = "setup", at = @At("TAIL"))
    private void fractalspace$alignCameraToGravity(CallbackInfo ci) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !FractalRealmPhysics.active(player)) return;
        Vec3 center = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
        if (!FractalVoxelField.inFractalSpace(center.x, center.y, center.z)) return;

        rotation.premul(FractalRealmPhysics.orientation(player)).normalize();
    }
}
