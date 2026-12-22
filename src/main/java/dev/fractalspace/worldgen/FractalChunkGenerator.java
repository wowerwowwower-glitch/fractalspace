package dev.fractalspace.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Lazily overlays a block-sampled Mandelbulb into a 1000 x 1000 x 1000 region of vanilla terrain. */
public final class FractalChunkGenerator extends ChunkGenerator {
    public static final MapCodec<FractalChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    BiomeSource.CODEC.fieldOf("biome_source")
                            .forGetter(FractalChunkGenerator::getBiomeSource),
                    NoiseGeneratorSettings.CODEC.fieldOf("settings")
                            .forGetter(generator -> generator.settings),
                    Codec.INT.optionalFieldOf("iterations", FractalVoxelField.ITERATIONS)
                            .forGetter(generator -> generator.iterations)
            ).apply(instance, FractalChunkGenerator::new));

    private final Holder<NoiseGeneratorSettings> settings;
    private final NoiseBasedChunkGenerator vanilla;
    private final int iterations;

    public FractalChunkGenerator(BiomeSource biomeSource, Holder<NoiseGeneratorSettings> settings, int iterations) {
        super(biomeSource);
        if (iterations < 1 || iterations > 32) throw new IllegalArgumentException("iterations must be 1..32");
        this.settings = settings;
        this.vanilla = new NoiseBasedChunkGenerator(biomeSource, settings);
        this.iterations = iterations;
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() { return CODEC; }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState randomState,
                                                         StructureManager structures, ChunkAccess chunk) {
        return vanilla.fillFromNoise(blender, randomState, structures, chunk);
    }

    private ChunkAccess applyFractal(ChunkAccess chunk) {
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        if (minX >= 500 || minX + 16 <= -500 || minZ >= 500 || minZ + 16 <= -500
                || chunk.getMaxY() <= chunk.getMinY()) return chunk;

        double scale = FractalVoxelField.WORLD_UNITS_PER_PARAMETER;
        int closestX = closestCoordinateToZero(minX, minX + 15);
        int closestZ = closestCoordinateToZero(minZ, minZ + 15);
        double horizontal2 = square(closestX / scale) + square(closestZ / scale);
        if (horizontal2 > 4.0) return chunk;
        double yRadius = scale * Math.sqrt(4.0 - horizontal2);
        int firstY = Math.max(Math.max(chunk.getMinY() - 1, FractalVoxelField.MIN_Y - 1),
                (int) Math.ceil(500.0 - yRadius) - 1);
        int lastY = Math.min(Math.min(chunk.getMaxY(), FractalVoxelField.MIN_Y + FractalVoxelField.SIZE),
                (int) Math.floor(500.0 + yRadius) + 1);
        int ySize = lastY - firstY + 1;
        if (ySize < 3) return chunk;

        // Cache the raw Mandelbulb occupancy for this 16x16 chunk plus a one
        // block halo. Shell extraction then needs no repeated field evaluations.
        int grid = 18;
        boolean[] inside = new boolean[grid * ySize * grid];
        for (int yi = 0; yi < ySize; yi++) {
            int worldY = firstY + yi;
            for (int zi = 0; zi < grid; zi++) {
                int worldZ = minZ + zi - 1;
                double pz = worldZ / scale;
                for (int xi = 0; xi < grid; xi++) {
                    int worldX = minX + xi - 1;
                    double px = worldX / scale;
                    if (px * px + pz * pz <= 4.0)
                        inside[(yi * grid + zi) * grid + xi] =
                                FractalVoxelField.insideVolume(worldX, worldY, worldZ, iterations);
                }
            }
        }

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockState air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        int fromY = Math.max(chunk.getMinY(), Math.max(FractalVoxelField.MIN_Y, firstY + 1));
        int toY = Math.min(chunk.getMaxY() - 1,
                Math.min(FractalVoxelField.MIN_Y + FractalVoxelField.SIZE - 1, lastY - 1));
        for (int y = fromY; y <= toY; y++) {
            int yi = y - firstY;
            for (int z = 0; z < 16; z++) {
                int worldZ = minZ + z;
                for (int x = 0; x < 16; x++) {
                    int worldX = minX + x;
                    if (!FractalVoxelField.affects(worldX, y, worldZ)) continue;
                    int index = (yi * grid + (z + 1)) * grid + x + 1;
                    boolean shell = inside[index]
                            && (!inside[index + 1] || !inside[index - 1]
                            || !inside[index + grid] || !inside[index - grid]
                            || !inside[index + grid * grid] || !inside[index - grid * grid]);
                    BlockState state = shell ? FractalVoxelField.materialAt(worldX, y, worldZ, iterations) : air;
                    pos.set(worldX, y, worldZ);
                    if (!chunk.getBlockState(pos).equals(state)) chunk.setBlockState(pos, state, 0);
                }
            }
        }
        return chunk;
    }

    private static int closestCoordinateToZero(int min, int max) {
        if (min > 0) return min;
        if (max < 0) return max;
        return 0;
    }

    private static double square(double value) { return value * value; }

    @Override
    public void applyCarvers(WorldGenRegion region, long seed, RandomState randomState,
                             net.minecraft.world.level.biome.BiomeManager biomeManager,
                             StructureManager structures, ChunkAccess chunk) {
        vanilla.applyCarvers(region, seed, randomState, biomeManager, structures, chunk);
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion region) { vanilla.spawnOriginalMobs(region); }

    @Override
    public int getGenDepth() { return vanilla.getGenDepth(); }

    @Override
    public int getMinY() { return vanilla.getMinY(); }

    @Override
    public int getSeaLevel() { return vanilla.getSeaLevel(); }

    @Override
    public int getSpawnHeight(LevelHeightAccessor level) { return 500; }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types heightmap,
                             LevelHeightAccessor level, RandomState randomState) {
        if (x < -500 || x >= 500 || z < -500 || z >= 500)
            return vanilla.getBaseHeight(x, z, heightmap, level, randomState);
        double px = x / FractalVoxelField.WORLD_UNITS_PER_PARAMETER;
        double pz = z / FractalVoxelField.WORLD_UNITS_PER_PARAMETER;
        double horizontal2 = px * px + pz * pz;
        if (horizontal2 > 4.0) return vanilla.getBaseHeight(x, z, heightmap, level, randomState);
        double yRadius = FractalVoxelField.WORLD_UNITS_PER_PARAMETER * Math.sqrt(4.0 - horizontal2);
        int top = Math.min(level.getMaxY() - 1, (int) Math.floor(500.0 + yRadius));
        int bottom = Math.max(level.getMinY(), (int) Math.ceil(500.0 - yRadius));
        for (int y = top; y >= bottom; y--) {
            if (FractalVoxelField.isSolid(x, y, z, iterations)) return y + 1;
        }
        return vanilla.getBaseHeight(x, z, heightmap, level, randomState);
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState randomState) {
        if (x < -500 || x >= 500 || z < -500 || z >= 500)
            return vanilla.getBaseColumn(x, z, level, randomState);
        NoiseColumn base = vanilla.getBaseColumn(x, z, level, randomState);
        BlockState[] states = new BlockState[level.getHeight()];
        for (int i = 0; i < states.length; i++) states[i] = base.getBlock(level.getMinY() + i);
        double px = x / FractalVoxelField.WORLD_UNITS_PER_PARAMETER;
        double pz = z / FractalVoxelField.WORLD_UNITS_PER_PARAMETER;
        double horizontal2 = px * px + pz * pz;
        if (horizontal2 <= 4.0) {
            double yRadius = FractalVoxelField.WORLD_UNITS_PER_PARAMETER * Math.sqrt(4.0 - horizontal2);
            int from = Math.max(level.getMinY(), (int) Math.ceil(500.0 - yRadius));
            int to = Math.min(level.getMaxY() - 1, (int) Math.floor(500.0 + yRadius));
            for (int y = from; y <= to; y++) {
                BlockState overlay = FractalVoxelField.overlayBlockAt(x, y, z, iterations);
                if (overlay != null) states[y - level.getMinY()] = overlay;
            }
        }
        return new NoiseColumn(level.getMinY(), states);
    }

    @Override
    public void addDebugScreenInfo(List<String> text, RandomState randomState, BlockPos pos) {
        vanilla.addDebugScreenInfo(text, randomState, pos);
        text.add("Fractal Space Mandelbulb: 1000^3, power 8, iterations=" + iterations);
    }

    @Override
    public CompletableFuture<ChunkAccess> createBiomes(RandomState randomState, Blender blender,
                                                        StructureManager structures, ChunkAccess chunk) {
        return vanilla.createBiomes(randomState, blender, structures, chunk);
    }

    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structures,
                             RandomState randomState, ChunkAccess chunk) {
        vanilla.buildSurface(region, structures, randomState, chunk);
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
        vanilla.applyBiomeDecoration(level, chunk, structures);
        // Vanilla biome features and precipitation can place snow/vegetation after
        // the terrain pass. Apply the implicit block field last inside its bound.
        applyFractal(chunk);
    }
}
