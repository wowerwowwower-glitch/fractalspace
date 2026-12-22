package dev.fractalspace.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.fractalspace.core.FractalVolume;
import dev.fractalspace.core.Vec3d;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import dev.fractalspace.fabric.FractalSpaceMod;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** World-space implicit Mandelbulb renderer. It writes real depth into Minecraft's main depth buffer. */
public final class FractalWorldRenderer {
    private static final Identifier VERTEX_SHADER = Identifier.fromNamespaceAndPath(
            "fractalspace", "shaders/core/fractalspace_world.vsh");
    private static final Identifier FRAGMENT_SHADER = Identifier.fromNamespaceAndPath(
            "fractalspace", "shaders/core/fractalspace_volume.fsh");

    private static final Quality[] QUALITIES = {
            new Quality("LOW", 84, 18, 0.62f),
            new Quality("MEDIUM", 128, 18, 0.70f),
            new Quality("HIGH", 192, 18, 0.76f)
    };

    private static boolean enabled;
    private static int program;
    private static int vao;
    private static int qualityIndex;
    private static String lastError = "";
    private static BlockPos lastFailedAnchor;
    private static final Map<String, Integer> UNIFORMS = new HashMap<>();

    private FractalWorldRenderer() {}

    public static void initialize() {
        WorldRenderEvents.END_MAIN.register(context -> renderFrame());
    }

    public static boolean isEnabled() { return enabled && FractalVolumeManager.active(); }
    public static boolean hasAnchor() { return FractalVolumeManager.anchorPos() != null; }
    public static BlockPos anchorPos() { return FractalVolumeManager.anchorPos(); }

    public static boolean enableFromAnchor(Minecraft client, BlockPos anchor) {
        if (anchor == null || anchor.equals(lastFailedAnchor)) return false;
        if (lastFailedAnchor != null && !lastFailedAnchor.equals(anchor)) lastFailedAnchor = null;
        if (!FractalVolumeManager.activate(client, anchor)) return false;
        enabled = true;
        lastError = "";
        return true;
    }

    /** Manual world-space preview, placed in front of the current camera. */
    public static void enable(Minecraft client) {
        lastFailedAnchor = null;
        if (FractalVolumeManager.activateInFrontOfPlayer(client)) {
            enabled = true;
            lastError = "";
        }
    }

    public static void disable() {
        enabled = false;
        FractalVolumeManager.clear();
    }

    /** Called synchronously from the client-side anchor's onRemove callback. */
    public static void onAnchorRemoved(BlockPos removed) {
        if (removed != null && removed.equals(lastFailedAnchor)) lastFailedAnchor = null;
        BlockPos active = FractalVolumeManager.anchorPos();
        if (active != null && active.equals(removed)) {
            disable();
            Minecraft client = Minecraft.getInstance();
            if (client.player != null) client.player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal(
                            "Fractal Space: anchor removed; world geometry and collision cleared."), true);
        }
    }

    public static void onWorldClosed() {
        enabled = false;
        lastFailedAnchor = null;
        FractalVolumeManager.clear();
    }

    public static void tick(Minecraft client) {
        if (enabled && !FractalVolumeManager.validate(client)) {
            enabled = false;
            if (client.player != null) {
                client.player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                        "Fractal Space: anchor removed or world changed; volume and spatial state cleared."), true);
            }
        }
    }

    public static void recenter(Minecraft client) {
        // The fractal is world-anchored: recenter is intentionally a no-op.
        // Moving the camera never moves the geometry.
    }

    public static void adjustZoom(int delta) {
        FractalVolumeManager.adjustScale(delta);
    }

    public static int cycleQuality() {
        qualityIndex = (qualityIndex + 1) % QUALITIES.length;
        return qualityIndex;
    }

    public static String qualityName(int index) {
        return QUALITIES[Math.max(0, Math.min(QUALITIES.length - 1, index))].name;
    }

    public static String hudStatus() {
        if (!isEnabled()) return "";
        FractalVolume v = FractalVolumeManager.volume();
        BlockPos anchor = FractalVolumeManager.anchorPos();
        String anchorText = anchor == null ? "manual" : anchor.getX() + "," + anchor.getY() + "," + anchor.getZ();
        return String.format(Locale.ROOT,
                "FRACTAL SPACE 0.8.0 | WORLD-ANCHORED MANDELBULB | anchor %s | radius %.2f | %s | COLLISION",
                anchorText, v.effectiveRadius(FractalVolumeManager.sizeFactor()), QUALITIES[qualityIndex].name);
    }

    public static String lastError() { return lastError; }

    private static void renderFrame() {
        if (!enabled || !FractalVolumeManager.active()) return;
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null || client.screen != null) return;
        if (!FractalVolumeManager.validate(client)) {
            enabled = false;
            return;
        }
        RenderSystem.assertOnRenderThread();

        try {
            ensureResources(client);
            FractalVolume volume = FractalVolumeManager.volume();
            Camera camera = client.gameRenderer.getMainCamera();
            Vec3 cameraWorld = camera.position();
            Quaternionf q = new Quaternionf(camera.rotation());

            Vec3d worldRight = toCore(new Vector3f(1, 0, 0).rotate(q).normalize());
            Vec3d worldUp = toCore(new Vector3f(0, 1, 0).rotate(q).normalize());
            Vec3d worldForward = toCore(new Vector3f(0, 0, -1).rotate(q).normalize());
            Vec3d cameraOrigin = volume.toParameter(toCore(cameraWorld), FractalVolumeManager.sizeFactor());
            Vec3d cameraRight = volume.directionToLocal(worldRight);
            Vec3d cameraUp = volume.directionToLocal(worldUp);
            Vec3d cameraForward = volume.directionToLocal(worldForward);

            // END_MAIN draws into Minecraft's main RenderTarget. Use its physical
            // framebuffer dimensions rather than the logical window size (HiDPI).
            int width = client.getMainRenderTarget().width;
            int height = client.getMainRenderTarget().height;
            if (width <= 0 || height <= 0) return;
            float aspect = width / (float) height;
            float fovRadians = (float) Math.toRadians(client.options.fov().get());
            float tanHalfFov = (float) Math.tan(fovRadians * 0.5);
            float nearPlane = 0.05f;
            float farPlane = Math.max(64.0f, client.gameRenderer.getDepthFar());
            drawWorldVolume(width, height, aspect, tanHalfFov, cameraOrigin,
                    cameraRight, cameraUp, cameraForward,
                    (float) volume.effectiveRadius(FractalVolumeManager.sizeFactor()),
                    nearPlane, farPlane, QUALITIES[qualityIndex]);
        } catch (Throwable error) {
            enabled = false;
            lastFailedAnchor = FractalVolumeManager.anchorPos();
            lastError = error.getClass().getSimpleName() + ": " + error.getMessage();
            FractalVolumeManager.clear();
            FractalSpaceMod.LOGGER.error("Fractal world-volume renderer disabled: " + lastError);
            if (client.player != null) client.player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal("Fractal Space render error: " + lastError), false);
        }
    }

    private static void ensureResources(Minecraft client) throws IOException {
        if (program != 0 && vao != 0) return;
        String vertex = readResource(client, VERTEX_SHADER);
        String fragment = readResource(client, FRAGMENT_SHADER);
        int nextProgram = linkProgram(vertex, fragment);
        int nextVao = GL30C.glGenVertexArrays();
        if (nextVao == 0) {
            GL20C.glDeleteProgram(nextProgram);
            throw new IllegalStateException("OpenGL could not allocate fullscreen VAO.");
        }
        program = nextProgram;
        vao = nextVao;
        UNIFORMS.clear();
    }

    private static String readResource(Minecraft client, Identifier id) throws IOException {
        try (InputStream stream = client.getResourceManager().getResource(id)
                .orElseThrow(() -> new IOException("Missing shader resource " + id)).open()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static int linkProgram(String vertexSource, String fragmentSource) {
        int vertex = compile(GL20C.GL_VERTEX_SHADER, vertexSource, "volume vertex");
        int fragment = 0;
        int linked = 0;
        try {
            fragment = compile(GL20C.GL_FRAGMENT_SHADER, fragmentSource, "volume fragment");
            linked = GL20C.glCreateProgram();
            GL20C.glAttachShader(linked, vertex);
            GL20C.glAttachShader(linked, fragment);
            GL20C.glLinkProgram(linked);
            int status = GL20C.glGetProgrami(linked, GL20C.GL_LINK_STATUS);
            String log = GL20C.glGetProgramInfoLog(linked);
            GL20C.glDetachShader(linked, vertex);
            GL20C.glDetachShader(linked, fragment);
            if (status == GL11C.GL_FALSE) {
                throw new IllegalStateException("Fractal volume shader link failed: " + log);
            }
            if (!log.isBlank()) FractalSpaceMod.LOGGER.info("Fractal volume link log: " + log);
            return linked;
        } catch (RuntimeException | Error failure) {
            if (linked != 0) GL20C.glDeleteProgram(linked);
            throw failure;
        } finally {
            GL20C.glDeleteShader(vertex);
            if (fragment != 0) GL20C.glDeleteShader(fragment);
        }
    }

    private static int compile(int type, String source, String label) {
        int shader = GL20C.glCreateShader(type);
        GL20C.glShaderSource(shader, source);
        GL20C.glCompileShader(shader);
        int status = GL20C.glGetShaderi(shader, GL20C.GL_COMPILE_STATUS);
        String log = GL20C.glGetShaderInfoLog(shader);
        if (status == GL11C.GL_FALSE) {
            GL20C.glDeleteShader(shader);
            throw new IllegalStateException(label + " shader compilation failed: " + log);
        }
        if (!log.isBlank()) FractalSpaceMod.LOGGER.info(label + " shader log: " + log);
        return shader;
    }

    private static void drawWorldVolume(int width, int height, float aspect, float tanHalfFov,
                                        Vec3d origin, Vec3d right, Vec3d up, Vec3d forward,
                                        float worldRadius, float nearPlane, float farPlane, Quality quality) {
        int oldProgram = GL11C.glGetInteger(GL20C.GL_CURRENT_PROGRAM);
        int oldVao = GL11C.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
        int oldDepthFunc = GL11C.glGetInteger(GL11C.GL_DEPTH_FUNC);
        int[] oldViewport = new int[4];
        GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, oldViewport);
        boolean oldDepth = GL11C.glIsEnabled(GL11C.GL_DEPTH_TEST);
        boolean oldBlend = GL11C.glIsEnabled(GL11C.GL_BLEND);
        boolean oldCull = GL11C.glIsEnabled(GL11C.GL_CULL_FACE);
        boolean oldScissor = GL11C.glIsEnabled(GL11C.GL_SCISSOR_TEST);
        boolean oldDepthMask = GL11C.glGetBoolean(GL11C.GL_DEPTH_WRITEMASK);

        try {
            // Draw directly into Minecraft's current main framebuffer. The shader
            // discards misses and writes gl_FragDepth for real block/fractal occlusion.
            GL11C.glViewport(0, 0, width, height);
            GL11C.glEnable(GL11C.GL_DEPTH_TEST);
            GL11C.glDepthFunc(GL11C.GL_LEQUAL);
            GL11C.glDepthMask(true);
            GL11C.glDisable(GL11C.GL_BLEND);
            GL11C.glDisable(GL11C.GL_CULL_FACE);
            GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
            GL20C.glUseProgram(program);
            GL30C.glBindVertexArray(vao);

            uniform2f("uResolution", width, height);
            uniform3f("uCameraOrigin", origin);
            uniform3f("uCameraRight", right);
            uniform3f("uCameraUp", up);
            uniform3f("uCameraForward", forward);
            uniform1f("uAspect", aspect);
            uniform1f("uTanHalfFov", tanHalfFov);
            uniform1f("uVolumeRadius", worldRadius);
            uniform1f("uNearPlane", nearPlane);
            uniform1f("uFarPlane", farPlane);
            uniform1i("uMaxSteps", quality.steps);
            uniform1i("uIterations", quality.iterations);
            uniform1f("uStepSafety", quality.stepSafety);
            GL11C.glDrawArrays(GL11C.GL_TRIANGLES, 0, 3);
        } finally {
            GL20C.glUseProgram(oldProgram);
            GL30C.glBindVertexArray(oldVao);
            GL11C.glDepthFunc(oldDepthFunc);
            GL11C.glDepthMask(oldDepthMask);
            GL11C.glViewport(oldViewport[0], oldViewport[1], oldViewport[2], oldViewport[3]);
            setEnabled(GL11C.GL_DEPTH_TEST, oldDepth);
            setEnabled(GL11C.GL_BLEND, oldBlend);
            setEnabled(GL11C.GL_CULL_FACE, oldCull);
            setEnabled(GL11C.GL_SCISSOR_TEST, oldScissor);
        }
    }

    private static int uniform(String name) {
        return UNIFORMS.computeIfAbsent(name, n -> GL20C.glGetUniformLocation(program, n));
    }
    private static void uniform1f(String n, float v) { int l = uniform(n); if (l >= 0) GL20C.glUniform1f(l, v); }
    private static void uniform1i(String n, int v) { int l = uniform(n); if (l >= 0) GL20C.glUniform1i(l, v); }
    private static void uniform2f(String n, float x, float y) { int l = uniform(n); if (l >= 0) GL20C.glUniform2f(l, x, y); }
    private static void uniform3f(String n, Vec3d v) { int l = uniform(n); if (l >= 0) GL20C.glUniform3f(l, (float) v.x(), (float) v.y(), (float) v.z()); }

    private static void setEnabled(int cap, boolean state) {
        if (state) GL11C.glEnable(cap); else GL11C.glDisable(cap);
    }

    public static void shutdown() {
        enabled = false;
        FractalVolumeManager.clear();
        RenderSystem.assertOnRenderThread();
        if (program != 0) GL20C.glDeleteProgram(program);
        if (vao != 0) GL30C.glDeleteVertexArrays(vao);
        program = 0;
        vao = 0;
        UNIFORMS.clear();
    }

    private static Vec3d toCore(Vector3f v) { return new Vec3d(v.x, v.y, v.z); }
    private static Vec3d toCore(Vec3 v) { return new Vec3d(v.x, v.y, v.z); }

    private record Quality(String name, int steps, int iterations, float stepSafety) {}
}
