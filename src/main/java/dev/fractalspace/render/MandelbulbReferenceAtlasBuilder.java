package dev.fractalspace.render;

import dev.fractalspace.core.precision.DoubleDouble;
import dev.fractalspace.core.precision.DoubleDoubleVec3;
import dev.fractalspace.core.precision.MandelbulbPerturbation;
import dev.fractalspace.core.precision.MandelbulbReferenceOrbit;
import dev.fractalspace.core.precision.MandelbulbReferenceOrbitGpuData;
import dev.fractalspace.core.precision.MandelbulbReferenceOrbitIO;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Builds an adaptive set of local reference orbits for a deep-zoom parameter slice.
 * Tiles are recursively split whenever any pixel exceeds the perturbation budget or
 * outlives its reference orbit. Each accepted tile therefore has one reference orbit
 * that is valid for every pixel in that tile under the configured budget.
 */
public final class MandelbulbReferenceAtlasBuilder {
    public record Settings(int width, int height, int log2Span, int power,
                           int maxIterations, double bailout, double maxRelativeDelta,
                           int initialTileSize, MandelbulbDeepZoomRenderer.SlicePlane plane) {
        public Settings {
            if (width < 1 || height < 1 || initialTileSize < 1 || maxIterations < 1 || power < 2)
                throw new IllegalArgumentException("Invalid reference atlas dimensions or iteration settings.");
            if (log2Span > 0 || log2Span < -1000) throw new IllegalArgumentException("log2Span must be in [-1000,0].");
            if (!(bailout > 1.0) || !Double.isFinite(bailout)) throw new IllegalArgumentException("bailout must be finite and > 1.");
            if (!(maxRelativeDelta > 0.0) || !Double.isFinite(maxRelativeDelta)) throw new IllegalArgumentException("maxRelativeDelta must be finite and > 0.");
            if (plane == null) throw new IllegalArgumentException("plane is required.");
        }

        public static Settings preview(int width, int height, int log2Span, int initialTileSize,
                                       MandelbulbDeepZoomRenderer.SlicePlane plane) {
            return new Settings(width, height, log2Span, 8, 600, 2.0, 16.0, initialTileSize, plane);
        }
    }

    public record PixelSample(int x, int y, MandelbulbPerturbation.Sample sample) {}

    public record Tile(int id, int x, int y, int width, int height, int depth,
                       double centrePixelX, double centrePixelY,
                       DoubleDoubleVec3 referenceCentre,
                       MandelbulbReferenceOrbit orbit,
                       List<PixelSample> pixels) {
        public Tile {
            pixels = List.copyOf(pixels);
        }
    }

    public record Statistics(int acceptedTiles, int splitEvents, int maxDepth,
                             long referenceOrbitsBuilt, long totalReferenceSteps,
                             long rebasedPixelChecks, int maxReferenceLength) {}

    public record Atlas(Settings settings, DoubleDoubleVec3 baseCentre,
                        List<Tile> tiles, Statistics statistics) {
        public Atlas {
            tiles = List.copyOf(tiles);
        }

        /** Writes per-tile CPU and GPU orbit payloads plus a TSV draw manifest. */
        public void writeTo(Path directory) throws IOException {
            Files.createDirectories(directory);
            Path refs = directory.resolve("references");
            Files.createDirectories(refs);
            try (BufferedWriter writer = Files.newBufferedWriter(directory.resolve("manifest.tsv"), StandardCharsets.UTF_8)) {
                writer.write("# Fractal Space reference atlas v1\n");
                writer.write("# width\theight\tlog2Span\tpower\tmaxIterations\tbailout\tmaxRelativeDelta\tplane\n");
                writer.write(settings.width() + "\t" + settings.height() + "\t" + settings.log2Span() + "\t"
                        + settings.power() + "\t" + settings.maxIterations() + "\t" + settings.bailout() + "\t"
                        + settings.maxRelativeDelta() + "\t" + settings.plane() + "\n");
                writer.write("# id\tx\ty\twidth\theight\tdepth\trefCentreX\trefCentreY\trefCentreZ\torbitCount\tescaped\tfso\tfsg\n");
                for (Tile tile : tiles) {
                    String stem = String.format(Locale.ROOT, "tile_%05d_x%d_y%d_w%d_h%d", tile.id(), tile.x(), tile.y(), tile.width(), tile.height());
                    Path fso = refs.resolve(stem + ".fso");
                    Path fsg = refs.resolve(stem + ".fsg");
                    MandelbulbReferenceOrbitIO.write(fso, tile.orbit());
                    MandelbulbReferenceOrbitGpuData.from(tile.orbit()).write(fsg);
                    writer.write(tile.id() + "\t" + tile.x() + "\t" + tile.y() + "\t" + tile.width() + "\t"
                            + tile.height() + "\t" + tile.depth() + "\t"
                            + tsv(tile.referenceCentre().x()) + "\t" + tsv(tile.referenceCentre().y()) + "\t"
                            + tsv(tile.referenceCentre().z()) + "\t" + tile.orbit().size() + "\t"
                            + tile.orbit().escaped() + "\t" + refs.getFileName() + "/" + fso.getFileName() + "\t"
                            + refs.getFileName() + "/" + fsg.getFileName() + "\n");
                }
            }
            try (BufferedWriter writer = Files.newBufferedWriter(directory.resolve("statistics.txt"), StandardCharsets.UTF_8)) {
                writer.write("Accepted tiles: " + statistics.acceptedTiles() + "\n");
                writer.write("Split events: " + statistics.splitEvents() + "\n");
                writer.write("Maximum subdivision depth: " + statistics.maxDepth() + "\n");
                writer.write("Reference orbits built (including rejected parent tiles): " + statistics.referenceOrbitsBuilt() + "\n");
                writer.write("Total reference steps built: " + statistics.totalReferenceSteps() + "\n");
                writer.write("Rebased pixel checks: " + statistics.rebasedPixelChecks() + "\n");
                writer.write("Maximum accepted reference length: " + statistics.maxReferenceLength() + "\n");
            }
        }
    }

    private static final class MutableStats {
        int acceptedTiles;
        int splitEvents;
        int maxDepth;
        long referenceOrbitsBuilt;
        long totalReferenceSteps;
        long rebasedPixelChecks;
        int maxReferenceLength;
    }

    private final Settings settings;
    private final DoubleDoubleVec3 baseCentre;
    private final MutableStats stats = new MutableStats();
    private final List<Tile> output = new ArrayList<>();

    private MandelbulbReferenceAtlasBuilder(Settings settings, DoubleDoubleVec3 baseCentre) {
        this.settings = settings;
        this.baseCentre = baseCentre;
    }

    public static Atlas build(Settings settings, DoubleDoubleVec3 baseCentre) {
        if (settings == null || baseCentre == null) throw new IllegalArgumentException("settings and baseCentre are required.");
        MandelbulbReferenceAtlasBuilder builder = new MandelbulbReferenceAtlasBuilder(settings, baseCentre);
        for (int y = 0; y < settings.height(); y += settings.initialTileSize()) {
            for (int x = 0; x < settings.width(); x += settings.initialTileSize()) {
                int w = Math.min(settings.initialTileSize(), settings.width() - x);
                int h = Math.min(settings.initialTileSize(), settings.height() - y);
                builder.buildTile(x, y, w, h, 0);
            }
        }
        Statistics resultStats = new Statistics(builder.stats.acceptedTiles, builder.stats.splitEvents,
                builder.stats.maxDepth, builder.stats.referenceOrbitsBuilt, builder.stats.totalReferenceSteps,
                builder.stats.rebasedPixelChecks, builder.stats.maxReferenceLength);
        return new Atlas(settings, baseCentre, builder.output, resultStats);
    }

    private void buildTile(int x, int y, int width, int height, int depth) {
        stats.maxDepth = Math.max(stats.maxDepth, depth);
        double centreX = x + (width - 1) * 0.5;
        double centreY = y + (height - 1) * 0.5;
        DoubleDoubleVec3 centreOffset = sliceOffset(centreX, centreY);
        DoubleDoubleVec3 referenceCentre = baseCentre.add(centreOffset);
        MandelbulbReferenceOrbit orbit = MandelbulbReferenceOrbit.build(referenceCentre,
                settings.power(), settings.maxIterations(), settings.bailout());
        stats.referenceOrbitsBuilt++;
        stats.totalReferenceSteps += orbit.size();
        stats.maxReferenceLength = Math.max(stats.maxReferenceLength, orbit.size());

        List<PixelSample> samples = new ArrayList<>(width * height);
        boolean needsSplit = false;
        for (int py = y; py < y + height && !needsSplit; py++) {
            for (int px = x; px < x + width; px++) {
                DoubleDoubleVec3 delta = sliceOffset(px, py).subtract(centreOffset);
                MandelbulbPerturbation.Sample sample = MandelbulbPerturbation.sample(orbit, delta,
                        settings.bailout(), settings.maxRelativeDelta());
                if (sample.status() == MandelbulbPerturbation.Status.REBASE_REQUIRED) {
                    stats.rebasedPixelChecks++;
                    needsSplit = true;
                    break;
                }
                samples.add(new PixelSample(px, py, sample));
            }
        }

        if (!needsSplit) {
            output.add(new Tile(output.size(), x, y, width, height, depth, centreX, centreY,
                    referenceCentre, orbit, samples));
            stats.acceptedTiles++;
            return;
        }

        if (width == 1 && height == 1) {
            // A one-pixel tile has deltaC=0 and should always be representable by itself.
            throw new IllegalStateException("Single-pixel reference tile unexpectedly requested rebasing at " + x + "," + y);
        }
        stats.splitEvents++;
        int[] xs = width > 1 ? new int[]{x, x + width / 2, x + width} : new int[]{x, x + 1};
        int[] ys = height > 1 ? new int[]{y, y + height / 2, y + height} : new int[]{y, y + 1};
        for (int yi = 0; yi < ys.length - 1; yi++) {
            for (int xi = 0; xi < xs.length - 1; xi++) {
                buildTile(xs[xi], ys[yi], xs[xi + 1] - xs[xi], ys[yi + 1] - ys[yi], depth + 1);
            }
        }
    }

    private DoubleDoubleVec3 sliceOffset(double pixelX, double pixelY) {
        double nx = 2.0 * (pixelX + 0.5) / settings.width() - 1.0;
        double ny = 1.0 - 2.0 * (pixelY + 0.5) / settings.height();
        DoubleDouble dx = DoubleDouble.of(Math.scalb(nx * 0.5, settings.log2Span()));
        DoubleDouble dy = DoubleDouble.of(Math.scalb(ny * 0.5, settings.log2Span()));
        return switch (settings.plane()) {
            case XY -> new DoubleDoubleVec3(dx, dy, DoubleDouble.ZERO);
            case XZ -> new DoubleDoubleVec3(dx, DoubleDouble.ZERO, dy);
            case YZ -> new DoubleDoubleVec3(DoubleDouble.ZERO, dx, dy);
        };
    }

    private static String tsv(DoubleDouble value) {
        return String.format(Locale.ROOT, "%.17g,%+.17g", value.hi(), value.lo());
    }
}
