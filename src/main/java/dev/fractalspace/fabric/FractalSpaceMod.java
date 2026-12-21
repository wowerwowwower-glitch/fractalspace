package dev.fractalspace.fabric;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class FractalSpaceMod implements ModInitializer {
    public static final String MOD_ID = "fractalspace";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        FractalBlocks.initialize();
        FractalCommands.register();
        LOGGER.info("Fractal Space prototype initialized.");
    }
}
