package dev.fractalspace.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import dev.fractalspace.client.FractalWorldRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import org.lwjgl.glfw.GLFW;

/** Client input, anchor discovery and minimal world-space volume HUD. */
public final class FractalSpaceClient implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY = new KeyMapping.Category(
            Identifier.fromNamespaceAndPath(FractalSpaceMod.MOD_ID, "controls"));

    private static KeyMapping toggleView;
    private static KeyMapping scaleUp;
    private static KeyMapping scaleDown;
    private static KeyMapping quality;
    private static boolean anchorOverlappingLastTick;
    private static BlockPos lastOverlappedAnchor;
    private static Object lastClientLevel;
    private static BlockPos suppressedAnchor;

    @Override
    public void onInitializeClient() {
        toggleView = register("key.fractalspace.toggle_view", GLFW.GLFW_KEY_V);
        scaleUp = register("key.fractalspace.zoom_in", GLFW.GLFW_KEY_RIGHT_BRACKET);
        scaleDown = register("key.fractalspace.zoom_out", GLFW.GLFW_KEY_LEFT_BRACKET);
        quality = register("key.fractalspace.quality", GLFW.GLFW_KEY_K);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || client.level == null) {
                FractalWorldRenderer.onWorldClosed();
                anchorOverlappingLastTick = false;
                lastOverlappedAnchor = null;
                lastClientLevel = null;
                suppressedAnchor = null;
                return;
            }
            if (lastClientLevel != client.level) {
                lastClientLevel = client.level;
                anchorOverlappingLastTick = false;
                lastOverlappedAnchor = null;
                suppressedAnchor = null;
                FractalWorldRenderer.onWorldClosed();
            }

            // If the anchor was destroyed, clear the actual volume before looking for a new one.
            FractalWorldRenderer.tick(client);
            if (client.screen != null) return;

            BlockPos overlapping = findOverlappingAnchor(client);
            if (overlapping == null) suppressedAnchor = null;
            if (overlapping != null && !overlapping.equals(suppressedAnchor)) {
                boolean newEntry = !anchorOverlappingLastTick || !overlapping.equals(lastOverlappedAnchor);
                if (newEntry || !FractalWorldRenderer.isEnabled()) {
                    if (FractalWorldRenderer.enableFromAnchor(client, overlapping)) {
                        client.player.displayClientMessage(Component.literal(
                                "Fractal Space: world-anchored Mandelbulb volume created at " +
                                        overlapping.getX() + " " + overlapping.getY() + " " + overlapping.getZ() +
                                        ". The surface is depth-tested and collision-enabled."), true);
                    }
                }
            }
            anchorOverlappingLastTick = overlapping != null;
            lastOverlappedAnchor = overlapping;

            while (toggleView.consumeClick()) {
                if (FractalWorldRenderer.isEnabled()) {
                    BlockPos activeAnchor = FractalWorldRenderer.anchorPos();
                    FractalWorldRenderer.disable();
                    suppressedAnchor = activeAnchor;
                    client.player.displayClientMessage(Component.literal(
                            "Fractal Space: volume disabled and state cleared. Leave the anchor block to re-enter."), true);
                } else {
                    FractalWorldRenderer.enable(client);
                    client.player.displayClientMessage(Component.literal(
                            "Fractal Space: manual world-space Mandelbulb volume created in front of the player."), true);
                }
            }

            if (FractalWorldRenderer.isEnabled()) {
                while (scaleUp.consumeClick()) {
                    FractalWorldRenderer.adjustZoom(1);
                    client.player.displayClientMessage(Component.literal(
                            "Fractal Space: world-space Mandelbulb volume enlarged."), true);
                }
                while (scaleDown.consumeClick()) {
                    FractalWorldRenderer.adjustZoom(-1);
                    client.player.displayClientMessage(Component.literal(
                            "Fractal Space: world-space Mandelbulb volume reduced."), true);
                }
                while (quality.consumeClick()) {
                    int q = FractalWorldRenderer.cycleQuality();
                    client.player.displayClientMessage(Component.literal(
                            "Fractal Space: raymarch quality " + FractalWorldRenderer.qualityName(q)), true);
                }
            }
        });

        FractalAnchorBlock.setClientRemovalListener(FractalWorldRenderer::onAnchorRemoved);
        FractalWorldRenderer.initialize();
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> FractalWorldRenderer.shutdown());
        registerHud();
        FractalSpaceMod.LOGGER.info("Fractal Space world-volume renderer, collision mixin and HUD registered.");
    }

    private static BlockPos findOverlappingAnchor(Minecraft client) {
        if (client.player == null || client.level == null) return null;
        AABB box = client.player.getBoundingBox().inflate(0.015);
        int minX = floor(box.minX), minY = floor(box.minY), minZ = floor(box.minZ);
        int maxX = floor(box.maxX), maxY = floor(box.maxY), maxZ = floor(box.maxZ);
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (client.level.getBlockState(pos).is(FractalBlocks.FRACTAL_ANCHOR)) return pos.immutable();
                }
            }
        }
        return null;
    }

    private static int floor(double value) {
        int integer = (int) value;
        return value < integer ? integer - 1 : integer;
    }

    private static void registerHud() {
        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath(FractalSpaceMod.MOD_ID, "world_volume_hud"),
                (graphics, deltaTracker) -> {
                    String text = FractalWorldRenderer.hudStatus();
                    if (text.isEmpty()) return;
                    Minecraft client = Minecraft.getInstance();
                    int width = client.font.width(text);
                    graphics.fill(6, 6, 16 + width, 25, 0xD0101422);
                    graphics.drawString(client.font, text, 11, 12, 0xFFE9F2FF, true);
                });
    }

    private static KeyMapping register(String translationKey, int glfwKey) {
        return KeyBindingHelper.registerKeyBinding(new KeyMapping(
                translationKey, InputConstants.Type.KEYSYM, glfwKey, CATEGORY));
    }
}
