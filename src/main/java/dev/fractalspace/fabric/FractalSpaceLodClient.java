package dev.fractalspace.fabric;

import dev.fractalspace.client.FractalDistantLodRenderer;
import dev.fractalspace.client.FractalPortalSurfaceRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;

/** Client entry point for the coarse distant surface of the block-generated world. */
public final class FractalSpaceLodClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FractalDistantLodRenderer.initialize();
        FractalPortalSurfaceRenderer.initialize();
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            FractalDistantLodRenderer.shutdown();
            FractalPortalSurfaceRenderer.shutdown();
        });
        FractalSpaceMod.LOGGER.info("Mandelbulb distant LOD and nested portal surfaces registered.");
    }
}
