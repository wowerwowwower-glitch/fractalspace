package dev.fractalspace.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import dev.fractalspace.worldgen.FractalVoxelField;
import dev.fractalspace.worldgen.FractalChunkGenerator;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class FractalSpaceMod implements ModInitializer {
    public static final String MOD_ID = "fractalspace";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    public static final ResourceKey<DimensionType> FRACTAL_DIMENSION_TYPE =
            ResourceKey.create(Registries.DIMENSION_TYPE,
                    Identifier.fromNamespaceAndPath(MOD_ID, "fractal_realm"));

    @Override
    public void onInitialize() {
        FractalBlocks.initialize();
        ResourceKey<com.mojang.serialization.MapCodec<? extends ChunkGenerator>> generatorKey =
                ResourceKey.create(Registries.CHUNK_GENERATOR,
                        Identifier.fromNamespaceAndPath(MOD_ID, "mandelbulb"));
        Registry.register(BuiltInRegistries.CHUNK_GENERATOR, generatorKey, FractalChunkGenerator.CODEC);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            if (!player.level().dimensionTypeRegistration().is(FRACTAL_DIMENSION_TYPE)) return;
            boolean nearSpawn = Math.abs(player.getX()) <= 32.0 && Math.abs(player.getZ()) <= 32.0;
            boolean atCoreSpawn = Math.abs(player.getX()) <= 16.0
                    && Math.abs(player.getY() - 500.0) <= 16.0
                    && Math.abs(player.getZ()) <= 16.0;
            if (nearSpawn) {
                if (!atCoreSpawn) {
                    // Vanilla's heightmap scan can choose the outer shell. Start in
                    // the hollow negative volume at the centre of the actual bulb.
                    player.teleportTo(player.level(), 0.5, 500.0, 0.5, java.util.Set.of(),
                            -90.0F, 0.0F, false);
                    LOGGER.info("Placed {} in the open core of the Mandelbulb space after vanilla spawn scan.",
                            player.getGameProfile().name());
                }
                player.setYRot(-90.0F);
                player.setXRot(0.0F);
                player.setYHeadRot(-90.0F);
                player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            }
        });
        LOGGER.info("Fractal Space block-based power-8 Mandelbulb world generator registered.");
    }
}
