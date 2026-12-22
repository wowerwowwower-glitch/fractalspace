package dev.fractalspace.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.fractalspace.fabric.FractalSpaceMod;
import dev.fractalspace.fabric.FractalBlocks;
import dev.fractalspace.fabric.FractalSpaceBlock;
import dev.fractalspace.worldgen.FractalVoxelField;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

/** One-draw coarse surface mesh used only beyond the normally loaded block range. */
public final class FractalDistantLodRenderer {
    private static final int CELL = 8;
    private static final int GRID = FractalVoxelField.SIZE / CELL;
    private static final Identifier VERTEX = Identifier.fromNamespaceAndPath(
            "fractalspace", "shaders/core/mandelbulb_lod.vsh");
    private static final Identifier FRAGMENT = Identifier.fromNamespaceAndPath(
            "fractalspace", "shaders/core/mandelbulb_lod.fsh");
    private static final float[][][] FACE_CORNERS = {
            {{1, 0, 0}, {1, 0, 1}, {1, 1, 1}, {1, 1, 0}},
            {{0, 0, 1}, {0, 0, 0}, {0, 1, 0}, {0, 1, 1}},
            {{0, 1, 0}, {1, 1, 0}, {1, 1, 1}, {0, 1, 1}},
            {{0, 0, 1}, {1, 0, 1}, {1, 0, 0}, {0, 0, 0}},
            {{1, 0, 1}, {0, 0, 1}, {0, 1, 1}, {1, 1, 1}},
            {{0, 0, 0}, {1, 0, 0}, {1, 1, 0}, {0, 1, 0}}
    };
    private static final int[][] NEIGHBORS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };
    private static final float[][] FACE_LIGHT = {
            {0.64f, 0.64f, 0.64f}, {0.48f, 0.48f, 0.48f},
            {1.00f, 1.00f, 1.00f}, {0.42f, 0.42f, 0.42f},
            {0.70f, 0.70f, 0.70f}, {0.56f, 0.56f, 0.56f}
    };

    private static CompletableFuture<MeshData> meshBuild;
    private static int vao;
    private static int vertexBuffer;
    private static int indexBuffer;
    private static int program;
    private static int indexCount;
    private static boolean initialized;
    private static String failure = "";

    private FractalDistantLodRenderer() {}

    public static void initialize() {
        if (initialized) return;
        initialized = true;
        WorldRenderEvents.END_MAIN.register(context -> render());
    }

    private static void render() {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null
                || !client.level.dimensionTypeRegistration().is(FractalSpaceMod.FRACTAL_DIMENSION_TYPE)) return;
        RenderSystem.assertOnRenderThread();

        if (meshBuild == null) {
            synchronized (FractalDistantLodRenderer.class) {
                if (meshBuild == null) {
                    FractalSpaceMod.LOGGER.info("Building 8-block Mandelbulb far-field mesh off the render thread.");
                    meshBuild = CompletableFuture.supplyAsync(FractalDistantLodRenderer::buildMesh);
                }
            }
        }
        if (program == 0 && failure.isEmpty()) {
            try { initializeProgram(client); }
            catch (Throwable error) { failure = error.getClass().getSimpleName() + ": " + error.getMessage(); }
        }
        if (vao == 0 && meshBuild.isDone() && failure.isEmpty()) {
            try { upload(meshBuild.join()); }
            catch (Throwable error) { failure = error.getClass().getSimpleName() + ": " + error.getMessage(); }
        }
        if (vao == 0 || program == 0 || indexCount == 0 || !failure.isEmpty()) return;

        try { draw(client); }
        catch (Throwable error) {
            failure = error.getClass().getSimpleName() + ": " + error.getMessage();
            FractalSpaceMod.LOGGER.error("Mandelbulb distant LOD renderer stopped: {}", failure);
        }
    }

    private static MeshData buildMesh() {
        long started = System.nanoTime();
        byte[] occupied = new byte[GRID * GRID * GRID];
        int occupiedCount = 0;
        for (int gy = 0; gy < GRID; gy++) {
            int y = gy * CELL + CELL / 2;
            for (int gz = 0; gz < GRID; gz++) {
                int z = FractalVoxelField.MIN_XZ + gz * CELL + CELL / 2;
                int row = (gy * GRID + gz) * GRID;
                for (int gx = 0; gx < GRID; gx++) {
                    int x = FractalVoxelField.MIN_XZ + gx * CELL + CELL / 2;
                    if (FractalVoxelField.insideVolume(x, y, z)) {
                        occupied[row + gx] = 1;
                        occupiedCount++;
                    }
                }
            }
        }

        FloatBuilder vertices = new FloatBuilder(Math.max(1 << 20, occupiedCount * 18));
        IntBuilder indices = new IntBuilder(Math.max(1 << 18, occupiedCount * 3));
        for (int gy = 0; gy < GRID; gy++) {
            int y = gy * CELL;
            for (int gz = 0; gz < GRID; gz++) {
                int z = FractalVoxelField.MIN_XZ + gz * CELL;
                int row = (gy * GRID + gz) * GRID;
                for (int gx = 0; gx < GRID; gx++) {
                    if (occupied[row + gx] == 0) continue;
                    int x = FractalVoxelField.MIN_XZ + gx * CELL;
                    BlockState material = FractalVoxelField.materialAt(x + CELL / 2, y + CELL / 2, z + CELL / 2);
                    float[] color = color(material);
                    for (int face = 0; face < 6; face++) {
                        int nx = gx + NEIGHBORS[face][0];
                        int ny = gy + NEIGHBORS[face][1];
                        int nz = gz + NEIGHBORS[face][2];
                        if (nx >= 0 && nx < GRID && ny >= 0 && ny < GRID && nz >= 0 && nz < GRID
                                && occupied[(ny * GRID + nz) * GRID + nx] != 0) continue;
                        addFace(vertices, indices, x, y, z, face, color);
                    }
                }
            }
        }
        FractalSpaceMod.LOGGER.info("Mandelbulb far-field mesh ready: {} occupied samples, {} faces, {} ms.",
                occupiedCount, indices.size / 6, (System.nanoTime() - started) / 1_000_000L);
        return new MeshData(vertices.toArray(), indices.toArray());
    }

    private static void addFace(FloatBuilder vertices, IntBuilder indices,
                                int x, int y, int z, int face, float[] baseColor) {
        float brightness = FACE_LIGHT[face][0];
        int first = vertices.vertexCount();
        for (float[] corner : FACE_CORNERS[face]) {
            vertices.add(x + corner[0] * CELL, y + corner[1] * CELL,
                    z + corner[2] * CELL,
                    baseColor[0] * brightness, baseColor[1] * brightness, baseColor[2] * brightness);
        }
        indices.add(first, first + 1, first + 2, first, first + 2, first + 3);
    }

    private static float[] color(BlockState state) {
        if (state.is(FractalBlocks.FRACTAL_SPACE)) {
            return switch (state.getValue(FractalSpaceBlock.MATERIAL)) {
                case 1 -> new float[]{0.20f, 0.25f, 0.43f};
                case 2 -> new float[]{0.38f, 0.29f, 0.46f};
                case 3 -> new float[]{0.78f, 0.38f, 0.96f};
                case 4 -> new float[]{0.12f, 0.79f, 0.73f};
                case 5 -> new float[]{0.96f, 0.78f, 0.57f};
                default -> new float[]{0.69f, 0.75f, 0.95f};
            };
        }
        if (state.is(Blocks.DEEPSLATE)) return new float[]{0.20f, 0.25f, 0.43f};
        if (state.is(Blocks.TUFF)) return new float[]{0.38f, 0.29f, 0.46f};
        if (state.is(Blocks.AMETHYST_BLOCK)) return new float[]{0.78f, 0.38f, 0.96f};
        if (state.is(Blocks.PRISMARINE)) return new float[]{0.12f, 0.79f, 0.73f};
        if (state.is(Blocks.CALCITE)) return new float[]{0.96f, 0.78f, 0.57f};
        if (state.is(Blocks.POLISHED_ANDESITE)) return new float[]{0.69f, 0.75f, 0.95f};
        return new float[]{0.43f, 0.51f, 0.70f};
    }

    private static void initializeProgram(Minecraft client) throws IOException {
        String vertex = readResource(client, VERTEX);
        String fragment = readResource(client, FRAGMENT);
        int vs = compile(GL20C.GL_VERTEX_SHADER, vertex);
        int fs = compile(GL20C.GL_FRAGMENT_SHADER, fragment);
        int linked = GL20C.glCreateProgram();
        try {
            GL20C.glAttachShader(linked, vs);
            GL20C.glAttachShader(linked, fs);
            GL20C.glBindAttribLocation(linked, 0, "Position");
            GL20C.glBindAttribLocation(linked, 1, "Color");
            GL20C.glLinkProgram(linked);
            if (GL20C.glGetProgrami(linked, GL20C.GL_LINK_STATUS) == GL11C.GL_FALSE)
                throw new IllegalStateException("LOD shader link failed: " + GL20C.glGetProgramInfoLog(linked));
            program = linked;
        } catch (Throwable error) {
            GL20C.glDeleteProgram(linked);
            throw error;
        } finally {
            GL20C.glDeleteShader(vs);
            GL20C.glDeleteShader(fs);
        }
    }

    private static int compile(int type, String source) {
        int shader = GL20C.glCreateShader(type);
        GL20C.glShaderSource(shader, source);
        GL20C.glCompileShader(shader);
        if (GL20C.glGetShaderi(shader, GL20C.GL_COMPILE_STATUS) == GL11C.GL_FALSE) {
            String log = GL20C.glGetShaderInfoLog(shader);
            GL20C.glDeleteShader(shader);
            throw new IllegalStateException("LOD shader compile failed: " + log);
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
        int previousVao = GL11C.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
        int previousArray = GL11C.glGetInteger(GL15C.GL_ARRAY_BUFFER_BINDING);
        int previousElement = GL11C.glGetInteger(GL15C.GL_ELEMENT_ARRAY_BUFFER_BINDING);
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
        GL20C.glVertexAttribPointer(0, 3, GL11C.GL_FLOAT, false, 6 * Float.BYTES, 0L);
        GL20C.glEnableVertexAttribArray(1);
        GL20C.glVertexAttribPointer(1, 3, GL11C.GL_FLOAT, false, 6 * Float.BYTES, 3L * Float.BYTES);
        indexCount = mesh.indices.length;
        GL30C.glBindVertexArray(previousVao);
        GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, previousArray);
        GL15C.glBindBuffer(GL15C.GL_ELEMENT_ARRAY_BUFFER, previousElement);
    }

    private static void draw(Minecraft client) {
        Camera camera = client.gameRenderer.getMainCamera();
        drawScene(client, camera.position(), new Quaternionf(camera.rotation()),
                client.getMainRenderTarget().width, client.getMainRenderTarget().height,
                Math.max(64.0f, client.options.renderDistance().get() * 16.0f - 32.0f));
    }

    /** Draws the master Mandelbulb into a caller-owned low-resolution portal framebuffer. */
    public static boolean renderPortalView(Minecraft client, Vec3 position, Quaternionf rotation,
                                           int width, int height) {
        if (vao == 0 || program == 0 || indexCount == 0 || width <= 0 || height <= 0) return false;
        drawScene(client, position, rotation, width, height, 0.0f);
        return true;
    }

    private static void drawScene(Minecraft client, Vec3 position, Quaternionf rotation,
                                  int width, int height, float detailRadius) {
        int previousProgram = GL11C.glGetInteger(GL20C.GL_CURRENT_PROGRAM);
        int previousVao = GL11C.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
        int previousArray = GL11C.glGetInteger(GL15C.GL_ARRAY_BUFFER_BINDING);
        int previousDepthFunc = GL11C.glGetInteger(GL11C.GL_DEPTH_FUNC);
        boolean depthTest = GL11C.glIsEnabled(GL11C.GL_DEPTH_TEST);
        boolean cull = GL11C.glIsEnabled(GL11C.GL_CULL_FACE);
        boolean blend = GL11C.glIsEnabled(GL11C.GL_BLEND);
        boolean depthMask = GL11C.glGetBoolean(GL11C.GL_DEPTH_WRITEMASK);

        try {
            if (width <= 0 || height <= 0) return;
            Quaternionf q = new Quaternionf(rotation);
            Vector3f right = new Vector3f(1, 0, 0).rotate(q).normalize();
            Vector3f up = new Vector3f(0, 1, 0).rotate(q).normalize();
            Vector3f forward = new Vector3f(0, 0, -1).rotate(q).normalize();
            float aspect = width / height;
            float tanHalfFov = (float) Math.tan(Math.toRadians(client.options.fov().get()) * 0.5);
            float near = 0.05f;
            float far = Math.max(64.0f, client.gameRenderer.getDepthFar());

            GL11C.glEnable(GL11C.GL_DEPTH_TEST);
            GL11C.glDepthMask(true);
            GL11C.glDepthFunc(GL11C.GL_LEQUAL);
            GL11C.glDisable(GL11C.GL_CULL_FACE);
            GL11C.glDisable(GL11C.GL_BLEND);
            GL20C.glUseProgram(program);
            GL20C.glUniform3f(GL20C.glGetUniformLocation(program, "uCameraOrigin"),
                    (float) position.x, (float) position.y, (float) position.z);
            GL20C.glUniform3f(GL20C.glGetUniformLocation(program, "uCameraRight"), right.x, right.y, right.z);
            GL20C.glUniform3f(GL20C.glGetUniformLocation(program, "uCameraUp"), up.x, up.y, up.z);
            GL20C.glUniform3f(GL20C.glGetUniformLocation(program, "uCameraForward"), forward.x, forward.y, forward.z);
            GL20C.glUniform1f(GL20C.glGetUniformLocation(program, "uAspect"), aspect);
            GL20C.glUniform1f(GL20C.glGetUniformLocation(program, "uTanHalfFov"), tanHalfFov);
            GL20C.glUniform1f(GL20C.glGetUniformLocation(program, "uNear"), near);
            GL20C.glUniform1f(GL20C.glGetUniformLocation(program, "uFar"), far);
            GL20C.glUniform1f(GL20C.glGetUniformLocation(program, "uDetailRadius"), detailRadius);
            GL30C.glBindVertexArray(vao);
            GL30C.glDrawElements(GL11C.GL_TRIANGLES, indexCount, GL11C.GL_UNSIGNED_INT, 0L);
        } finally {
            GL30C.glBindVertexArray(previousVao);
            GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, previousArray);
            GL20C.glUseProgram(previousProgram);
            GL11C.glDepthFunc(previousDepthFunc);
            GL11C.glDepthMask(depthMask);
            setEnabled(GL11C.GL_DEPTH_TEST, depthTest);
            setEnabled(GL11C.GL_CULL_FACE, cull);
            setEnabled(GL11C.GL_BLEND, blend);
        }
    }

    private static void setEnabled(int capability, boolean enabled) {
        if (enabled) GL11C.glEnable(capability); else GL11C.glDisable(capability);
    }

    public static void shutdown() {
        if (vao != 0) GL30C.glDeleteVertexArrays(vao);
        if (vertexBuffer != 0) GL15C.glDeleteBuffers(vertexBuffer);
        if (indexBuffer != 0) GL15C.glDeleteBuffers(indexBuffer);
        if (program != 0) GL20C.glDeleteProgram(program);
        vao = vertexBuffer = indexBuffer = program = indexCount = 0;
    }

    private record MeshData(float[] vertices, int[] indices) {}

    private static final class FloatBuilder {
        private float[] data;
        private int size;
        private FloatBuilder(int capacity) { data = new float[capacity]; }
        private int vertexCount() { return size / 6; }
        private void add(float x, float y, float z, float r, float g, float b) {
            ensure(6);
            data[size++] = x; data[size++] = y; data[size++] = z;
            data[size++] = r; data[size++] = g; data[size++] = b;
        }
        private void ensure(int more) {
            if (size + more <= data.length) return;
            float[] next = new float[Math.max(size + more, data.length * 2)];
            System.arraycopy(data, 0, next, 0, size);
            data = next;
        }
        private float[] toArray() {
            float[] result = new float[size];
            System.arraycopy(data, 0, result, 0, size);
            return result;
        }
    }

    private static final class IntBuilder {
        private int[] data;
        private int size;
        private IntBuilder(int capacity) { data = new int[capacity]; }
        private void add(int a, int b, int c, int d, int e, int f) {
            ensure(6);
            data[size++] = a; data[size++] = b; data[size++] = c;
            data[size++] = d; data[size++] = e; data[size++] = f;
        }
        private void ensure(int more) {
            if (size + more <= data.length) return;
            int[] next = new int[Math.max(size + more, data.length * 2)];
            System.arraycopy(data, 0, next, 0, size);
            data = next;
        }
        private int[] toArray() {
            int[] result = new int[size];
            System.arraycopy(data, 0, result, 0, size);
            return result;
        }
    }
}
