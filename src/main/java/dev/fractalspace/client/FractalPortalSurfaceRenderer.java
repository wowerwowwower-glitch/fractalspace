package dev.fractalspace.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.fractalspace.core.FractalPortalPhysics;
import dev.fractalspace.fabric.FractalSpaceMod;
import dev.fractalspace.fabric.FractalBlocks;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;

/** Batched world-space portal faces on exposed Mandelbulb hull cells. */
public final class FractalPortalSurfaceRenderer {
    private static final int SCAN_RADIUS = 18;
    private static final int PORTAL_VIEW_SIZE = 256;
    private static final Identifier VERTEX = Identifier.fromNamespaceAndPath(
            "fractalspace", "shaders/core/mandelbulb_portal.vsh");
    private static final Identifier FRAGMENT = Identifier.fromNamespaceAndPath(
            "fractalspace", "shaders/core/mandelbulb_portal.fsh");
    private static final float[][] NORMALS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    private static boolean initialized;
    private static Level cachedLevel;
    private static int cachedChunkX = Integer.MIN_VALUE;
    private static int cachedChunkY = Integer.MIN_VALUE;
    private static int cachedChunkZ = Integer.MIN_VALUE;
    private static int vao;
    private static int vertexBuffer;
    private static int indexBuffer;
    private static int program;
    private static int indexCount;
    private static int portalFramebuffer;
    private static int portalTexture;
    private static int portalDepthBuffer;
    private static String failure = "";

    private FractalPortalSurfaceRenderer() {}

    public static void initialize() {
        if (initialized) return;
        initialized = true;
        WorldRenderEvents.END_MAIN.register(context -> render());
    }

    public static void shutdown() {
        if (vao != 0) GL30C.glDeleteVertexArrays(vao);
        if (vertexBuffer != 0) GL15C.glDeleteBuffers(vertexBuffer);
        if (indexBuffer != 0) GL15C.glDeleteBuffers(indexBuffer);
        if (program != 0) GL20C.glDeleteProgram(program);
        if (portalFramebuffer != 0) GL30C.glDeleteFramebuffers(portalFramebuffer);
        if (portalTexture != 0) GL11C.glDeleteTextures(portalTexture);
        if (portalDepthBuffer != 0) GL30C.glDeleteRenderbuffers(portalDepthBuffer);
        vao = vertexBuffer = indexBuffer = program = indexCount = 0;
        portalFramebuffer = portalTexture = portalDepthBuffer = 0;
        cachedLevel = null;
        initialized = false;
    }

    private static void render() {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null
                || !client.level.dimensionTypeRegistration().is(FractalSpaceMod.FRACTAL_DIMENSION_TYPE)) return;
        RenderSystem.assertOnRenderThread();

        Camera camera = client.gameRenderer.getMainCamera();
        Vec3 position = camera.position();
        int chunkX = ((int) Math.floor(position.x)) >> 4;
        int chunkY = ((int) Math.floor(position.y)) >> 4;
        int chunkZ = ((int) Math.floor(position.z)) >> 4;
        if (cachedLevel != client.level || chunkX != cachedChunkX || chunkY != cachedChunkY || chunkZ != cachedChunkZ) {
            upload(buildMesh(client.level, (int) Math.floor(position.x),
                    (int) Math.floor(position.y), (int) Math.floor(position.z)));
            cachedLevel = client.level;
            cachedChunkX = chunkX;
            cachedChunkY = chunkY;
            cachedChunkZ = chunkZ;
        }
        if (indexCount == 0 || !failure.isEmpty()) return;
        try {
            if (program == 0) initializeProgram(client);
            draw(client, renderPortalView(client));
        } catch (Throwable error) {
            failure = error.getClass().getSimpleName() + ": " + error.getMessage();
            FractalSpaceMod.LOGGER.error("Mandelbulb portal surface renderer stopped: {}", failure, error);
        }
    }

    private static boolean renderPortalView(Minecraft client) {
        ensurePortalTarget();
        int oldFramebuffer = GL11C.glGetInteger(GL30C.GL_FRAMEBUFFER_BINDING);
        int oldActiveTexture = GL11C.glGetInteger(GL13C.GL_ACTIVE_TEXTURE);
        int oldTexture = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
        IntBuffer viewport = MemoryUtil.memAllocInt(4);
        FloatBuffer clearColor = MemoryUtil.memAllocFloat(4);
        try {
            GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, viewport);
            GL11C.glGetFloatv(GL11C.GL_COLOR_CLEAR_VALUE, clearColor);
            GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, portalFramebuffer);
            GL11C.glViewport(0, 0, PORTAL_VIEW_SIZE, PORTAL_VIEW_SIZE);
            GL11C.glClearColor(0.012f, 0.018f, 0.055f, 1.0f);
            GL11C.glClear(GL11C.GL_COLOR_BUFFER_BIT | GL11C.GL_DEPTH_BUFFER_BIT);

            Camera camera = client.gameRenderer.getMainCamera();
            Vec3 portalCamera = camera.position();
            Quaternionf rotation = new Quaternionf(camera.rotation());
            boolean rendered = FractalDistantLodRenderer.renderPortalView(client, portalCamera,
                    rotation, PORTAL_VIEW_SIZE, PORTAL_VIEW_SIZE);

            GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, oldFramebuffer);
            GL11C.glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
            GL11C.glClearColor(clearColor.get(0), clearColor.get(1), clearColor.get(2), clearColor.get(3));
            return rendered;
        } finally {
            GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, oldFramebuffer);
            GL11C.glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
            GL11C.glClearColor(clearColor.get(0), clearColor.get(1), clearColor.get(2), clearColor.get(3));
            GL13C.glActiveTexture(oldActiveTexture);
            GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, oldTexture);
            GL13C.glActiveTexture(oldActiveTexture);
            MemoryUtil.memFree(viewport);
            MemoryUtil.memFree(clearColor);
        }
    }

    private static void ensurePortalTarget() {
        if (portalFramebuffer != 0) return;
        int oldFramebuffer = GL11C.glGetInteger(GL30C.GL_FRAMEBUFFER_BINDING);
        int oldRenderbuffer = GL11C.glGetInteger(GL30C.GL_RENDERBUFFER_BINDING);
        int oldActiveTexture = GL11C.glGetInteger(GL13C.GL_ACTIVE_TEXTURE);
        GL13C.glActiveTexture(GL13C.GL_TEXTURE0);
        int oldTexture = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
        try {
            portalFramebuffer = GL30C.glGenFramebuffers();
            portalTexture = GL11C.glGenTextures();
            portalDepthBuffer = GL30C.glGenRenderbuffers();
            GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, portalTexture);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_LINEAR);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_LINEAR);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_S, GL12C.GL_CLAMP_TO_EDGE);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_T, GL12C.GL_CLAMP_TO_EDGE);
            GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_RGBA8,
                    PORTAL_VIEW_SIZE, PORTAL_VIEW_SIZE, 0, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, 0L);
            GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, portalFramebuffer);
            GL30C.glFramebufferTexture2D(GL30C.GL_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0,
                    GL11C.GL_TEXTURE_2D, portalTexture, 0);
            GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER, portalDepthBuffer);
            GL30C.glRenderbufferStorage(GL30C.GL_RENDERBUFFER, GL30C.GL_DEPTH_COMPONENT24,
                    PORTAL_VIEW_SIZE, PORTAL_VIEW_SIZE);
            GL30C.glFramebufferRenderbuffer(GL30C.GL_FRAMEBUFFER, GL30C.GL_DEPTH_ATTACHMENT,
                    GL30C.GL_RENDERBUFFER, portalDepthBuffer);
            int status = GL30C.glCheckFramebufferStatus(GL30C.GL_FRAMEBUFFER);
            if (status != GL30C.GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Nested Mandelbulb framebuffer incomplete: 0x"
                        + Integer.toHexString(status));
        } finally {
            GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, oldFramebuffer);
            GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER, oldRenderbuffer);
            GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, oldTexture);
            GL13C.glActiveTexture(oldActiveTexture);
        }
    }

    private static MeshData buildMesh(Level level, int centerX, int centerY, int centerZ) {
        FloatBuilder vertices = new FloatBuilder(1 << 16);
        IntBuilder indices = new IntBuilder(1 << 15);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int side = SCAN_RADIUS * 2 + 1;
        int originX = centerX - SCAN_RADIUS;
        int originY = centerY - SCAN_RADIUS;
        int originZ = centerZ - SCAN_RADIUS;
        boolean[] hull = new boolean[side * side * side];
        for (int iy = 0; iy < side; iy++) {
            for (int iz = 0; iz < side; iz++) {
                for (int ix = 0; ix < side; ix++) {
                    int x = originX + ix;
                    int y = originY + iy;
                    int z = originZ + iz;
                    pos.set(x, y, z);
                    hull[index(ix, iy, iz, side)] = level.getBlockState(pos).is(FractalBlocks.FRACTAL_SPACE);
                }
            }
        }

        boolean[] mask = new boolean[side * side];
        for (int face = 0; face < 6; face++) {
            int axis = face / 2;
            int sign = (face & 1) == 0 ? 1 : -1;
            int uAxis = axis == 0 ? 2 : 0;
            int vAxis = axis == 1 ? 2 : 1;
            for (int slice = 1; slice < side - 1; slice++) {
                java.util.Arrays.fill(mask, false);
                for (int v = 0; v < side; v++) {
                    for (int u = 0; u < side; u++) {
                        int[] cell = coordinates(axis, slice, uAxis, u, vAxis, v);
                        if (!hull[index(cell[0], cell[1], cell[2], side)]) continue;
                        int[] neighbor = cell.clone();
                        neighbor[axis] += sign;
                        if (!hull[index(neighbor[0], neighbor[1], neighbor[2], side)])
                            mask[v * side + u] = true;
                    }
                }

                for (int v = 0; v < side; v++) {
                    for (int u = 0; u < side; ) {
                        if (!mask[v * side + u]) { u++; continue; }
                        int width = 1;
                        while (u + width < side && mask[v * side + u + width]) width++;
                        int height = 1;
                        boolean extend = true;
                        while (v + height < side && extend) {
                            for (int du = 0; du < width; du++) {
                                if (!mask[(v + height) * side + u + du]) { extend = false; break; }
                            }
                            if (extend) height++;
                        }
                        for (int dv = 0; dv < height; dv++)
                            java.util.Arrays.fill(mask, (v + dv) * side + u,
                                    (v + dv) * side + u + width, false);
                        int[] cell = coordinates(axis, slice, uAxis, u, vAxis, v);
                        addRectangle(vertices, indices, originX + cell[0], originY + cell[1],
                                originZ + cell[2], axis, sign, uAxis, vAxis, width, height);
                        u += width;
                    }
                }
            }
        }
        return new MeshData(vertices.toArray(), indices.toArray());
    }

    private static int index(int x, int y, int z, int side) {
        return (y * side + z) * side + x;
    }

    private static int[] coordinates(int axis, int slice, int uAxis, int u, int vAxis, int v) {
        int[] cell = new int[3];
        cell[axis] = slice;
        cell[uAxis] = u;
        cell[vAxis] = v;
        return cell;
    }

    private static void addRectangle(FloatBuilder vertices, IntBuilder indices,
                                     int x, int y, int z, int axis, int sign,
                                     int uAxis, int vAxis, int width, int height) {
        int[] origin = {x, y, z};
        origin[axis] += sign > 0 ? 1 : 0;
        float[] normal = NORMALS[axis * 2 + (sign > 0 ? 0 : 1)];
        float[] us = {0.0f, 1.0f, 1.0f, 0.0f};
        float[] vs = {0.0f, 0.0f, 1.0f, 1.0f};
        int first = vertices.vertexCount();
        for (int i = 0; i < 4; i++) {
            float[] point = {origin[0], origin[1], origin[2]};
            point[uAxis] += us[i] * width;
            point[vAxis] += vs[i] * height;
            point[0] += normal[0] * 0.003f;
            point[1] += normal[1] * 0.003f;
            point[2] += normal[2] * 0.003f;
            vertices.add(point[0], point[1], point[2], us[i], vs[i], normal[0], normal[1], normal[2]);
        }
        indices.add(first, first + 1, first + 2, first, first + 2, first + 3);
    }

    private static void initializeProgram(Minecraft client) {
        try {
            int vs = compile(GL20C.GL_VERTEX_SHADER, readResource(client, VERTEX));
            int fs = compile(GL20C.GL_FRAGMENT_SHADER, readResource(client, FRAGMENT));
            int linked = GL20C.glCreateProgram();
            try {
                GL20C.glAttachShader(linked, vs);
                GL20C.glAttachShader(linked, fs);
                GL20C.glBindAttribLocation(linked, 0, "Position");
                GL20C.glBindAttribLocation(linked, 1, "UV");
                GL20C.glBindAttribLocation(linked, 2, "Normal");
                GL20C.glLinkProgram(linked);
                if (GL20C.glGetProgrami(linked, GL20C.GL_LINK_STATUS) == GL11C.GL_FALSE)
                    throw new IllegalStateException(GL20C.glGetProgramInfoLog(linked));
                program = linked;
            } finally {
                GL20C.glDeleteShader(vs);
                GL20C.glDeleteShader(fs);
            }
        } catch (IOException error) {
            throw new IllegalStateException("Could not load Mandelbulb portal shader", error);
        }
    }

    private static int compile(int type, String source) {
        int shader = GL20C.glCreateShader(type);
        GL20C.glShaderSource(shader, source);
        GL20C.glCompileShader(shader);
        if (GL20C.glGetShaderi(shader, GL20C.GL_COMPILE_STATUS) == GL11C.GL_FALSE) {
            String log = GL20C.glGetShaderInfoLog(shader);
            GL20C.glDeleteShader(shader);
            throw new IllegalStateException("Mandelbulb portal shader compile failed: " + log);
        }
        return shader;
    }

    private static String readResource(Minecraft client, Identifier id) throws IOException {
        try (InputStream stream = client.getResourceManager().getResource(id)
                .orElseThrow(() -> new IOException("Missing shader " + id)).open()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void upload(MeshData mesh) {
        if (vao != 0) GL30C.glDeleteVertexArrays(vao);
        if (vertexBuffer != 0) GL15C.glDeleteBuffers(vertexBuffer);
        if (indexBuffer != 0) GL15C.glDeleteBuffers(indexBuffer);
        vao = vertexBuffer = indexBuffer = 0;
        indexCount = mesh.indices.length;
        if (indexCount == 0) return;

        int oldVao = GL11C.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
        int oldArray = GL11C.glGetInteger(GL15C.GL_ARRAY_BUFFER_BINDING);
        int oldElement = GL11C.glGetInteger(GL15C.GL_ELEMENT_ARRAY_BUFFER_BINDING);
        vao = GL30C.glGenVertexArrays();
        vertexBuffer = GL15C.glGenBuffers();
        indexBuffer = GL15C.glGenBuffers();
        GL30C.glBindVertexArray(vao);
        GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, vertexBuffer);
        FloatBuffer vertexData = MemoryUtil.memAllocFloat(mesh.vertices.length);
        IntBuffer indexData = MemoryUtil.memAllocInt(mesh.indices.length);
        try {
            vertexData.put(mesh.vertices).flip();
            indexData.put(mesh.indices).flip();
            GL15C.glBufferData(GL15C.GL_ARRAY_BUFFER, vertexData, GL15C.GL_STATIC_DRAW);
            GL15C.glBindBuffer(GL15C.GL_ELEMENT_ARRAY_BUFFER, indexBuffer);
            GL15C.glBufferData(GL15C.GL_ELEMENT_ARRAY_BUFFER, indexData, GL15C.GL_STATIC_DRAW);
        } finally {
            MemoryUtil.memFree(vertexData);
            MemoryUtil.memFree(indexData);
        }
        GL20C.glEnableVertexAttribArray(0);
        GL20C.glVertexAttribPointer(0, 3, GL11C.GL_FLOAT, false, 8 * Float.BYTES, 0L);
        GL20C.glEnableVertexAttribArray(1);
        GL20C.glVertexAttribPointer(1, 2, GL11C.GL_FLOAT, false, 8 * Float.BYTES, 3L * Float.BYTES);
        GL20C.glEnableVertexAttribArray(2);
        GL20C.glVertexAttribPointer(2, 3, GL11C.GL_FLOAT, false, 8 * Float.BYTES, 5L * Float.BYTES);
        GL30C.glBindVertexArray(oldVao);
        GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, oldArray);
        GL15C.glBindBuffer(GL15C.GL_ELEMENT_ARRAY_BUFFER, oldElement);
    }

    private static void draw(Minecraft client, boolean hasPortalView) {
        int oldProgram = GL11C.glGetInteger(GL20C.GL_CURRENT_PROGRAM);
        int oldVao = GL11C.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
        int oldArray = GL11C.glGetInteger(GL15C.GL_ARRAY_BUFFER_BINDING);
        int oldDepthFunc = GL11C.glGetInteger(GL11C.GL_DEPTH_FUNC);
        int oldSrcRgb = GL11C.glGetInteger(GL14C.GL_BLEND_SRC_RGB);
        int oldDstRgb = GL11C.glGetInteger(GL14C.GL_BLEND_DST_RGB);
        int oldSrcAlpha = GL11C.glGetInteger(GL14C.GL_BLEND_SRC_ALPHA);
        int oldDstAlpha = GL11C.glGetInteger(GL14C.GL_BLEND_DST_ALPHA);
        int oldActiveTexture = GL11C.glGetInteger(GL13C.GL_ACTIVE_TEXTURE);
        boolean oldDepthTest = GL11C.glIsEnabled(GL11C.GL_DEPTH_TEST);
        boolean oldCull = GL11C.glIsEnabled(GL11C.GL_CULL_FACE);
        boolean oldBlend = GL11C.glIsEnabled(GL11C.GL_BLEND);
        boolean oldDepthMask = GL11C.glGetBoolean(GL11C.GL_DEPTH_WRITEMASK);
        GL13C.glActiveTexture(GL13C.GL_TEXTURE0);
        int oldPortalTexture = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
        try {
            Camera camera = client.gameRenderer.getMainCamera();
            Vec3 position = camera.position();
            Quaternionf q = new Quaternionf(camera.rotation());
            Vector3f right = new Vector3f(1, 0, 0).rotate(q).normalize();
            Vector3f up = new Vector3f(0, 1, 0).rotate(q).normalize();
            Vector3f forward = new Vector3f(0, 0, -1).rotate(q).normalize();
            float width = client.getMainRenderTarget().width;
            float height = client.getMainRenderTarget().height;
            if (width <= 0 || height <= 0) return;
            float aspect = width / height;
            float tanHalfFov = (float) Math.tan(Math.toRadians(client.options.fov().get()) * 0.5);

            GL11C.glEnable(GL11C.GL_DEPTH_TEST);
            GL11C.glDepthFunc(GL11C.GL_LEQUAL);
            GL11C.glDepthMask(false);
            GL11C.glDisable(GL11C.GL_CULL_FACE);
            GL11C.glEnable(GL11C.GL_BLEND);
            GL11C.glBlendFunc(GL11C.GL_SRC_ALPHA, GL11C.GL_ONE_MINUS_SRC_ALPHA);
            GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, hasPortalView ? portalTexture : 0);
            GL20C.glUseProgram(program);
            uniform3f("uCameraOrigin", (float) position.x, (float) position.y, (float) position.z);
            uniform3f("uCameraRight", right.x, right.y, right.z);
            uniform3f("uCameraUp", up.x, up.y, up.z);
            uniform3f("uCameraForward", forward.x, forward.y, forward.z);
            uniform1f("uAspect", aspect);
            uniform1f("uTanHalfFov", tanHalfFov);
            uniform1f("uNear", 0.05f);
            uniform1f("uFar", Math.max(256.0f, client.gameRenderer.getDepthFar()));
            uniform1i("uDepth", FractalPortalPhysics.state(client.player).depth());
            uniform1i("uPortalScene", 0);
            uniform1i("uHasPortalScene", hasPortalView ? 1 : 0);
            uniform1f("uTime", (client.level.getGameTime() + client.getDeltaTracker().getGameTimeDeltaPartialTick(false)));
            GL30C.glBindVertexArray(vao);
            GL11C.glDrawElements(GL11C.GL_TRIANGLES, indexCount, GL11C.GL_UNSIGNED_INT, 0L);
        } finally {
            GL20C.glUseProgram(oldProgram);
            GL30C.glBindVertexArray(oldVao);
            GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, oldArray);
            GL11C.glDepthFunc(oldDepthFunc);
            GL11C.glDepthMask(oldDepthMask);
            GL14C.glBlendFuncSeparate(oldSrcRgb, oldDstRgb, oldSrcAlpha, oldDstAlpha);
            GL13C.glActiveTexture(GL13C.GL_TEXTURE0);
            GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, oldPortalTexture);
            GL13C.glActiveTexture(oldActiveTexture);
            restore(GL11C.GL_DEPTH_TEST, oldDepthTest);
            restore(GL11C.GL_CULL_FACE, oldCull);
            restore(GL11C.GL_BLEND, oldBlend);
        }
    }

    private static void uniform1f(String name, float value) {
        int location = GL20C.glGetUniformLocation(program, name);
        if (location >= 0) GL20C.glUniform1f(location, value);
    }

    private static void uniform1i(String name, int value) {
        int location = GL20C.glGetUniformLocation(program, name);
        if (location >= 0) GL20C.glUniform1i(location, value);
    }

    private static void uniform3f(String name, float x, float y, float z) {
        int location = GL20C.glGetUniformLocation(program, name);
        if (location >= 0) GL20C.glUniform3f(location, x, y, z);
    }

    private static void restore(int capability, boolean enabled) {
        if (enabled) GL11C.glEnable(capability); else GL11C.glDisable(capability);
    }

    private record MeshData(float[] vertices, int[] indices) {}

    private static final class FloatBuilder {
        private float[] values;
        private int size;
        private FloatBuilder(int capacity) { values = new float[capacity]; }
        private int vertexCount() { return size / 8; }
        private void add(float... vertex) {
            ensure(vertex.length);
            System.arraycopy(vertex, 0, values, size, vertex.length);
            size += vertex.length;
        }
        private void ensure(int add) {
            if (size + add > values.length) values = java.util.Arrays.copyOf(values,
                    Math.max(size + add, values.length * 2));
        }
        private float[] toArray() { return java.util.Arrays.copyOf(values, size); }
    }

    private static final class IntBuilder {
        private int[] values;
        private int size;
        private IntBuilder(int capacity) { values = new int[capacity]; }
        private void add(int... indices) {
            if (size + indices.length > values.length) values = java.util.Arrays.copyOf(values,
                    Math.max(size + indices.length, values.length * 2));
            System.arraycopy(indices, 0, values, size, indices.length);
            size += indices.length;
        }
        private int[] toArray() { return java.util.Arrays.copyOf(values, size); }
    }
}
