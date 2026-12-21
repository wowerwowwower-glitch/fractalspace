package dev.fractalspace.render;

import dev.fractalspace.core.precision.DoubleDoubleVec3;
import dev.fractalspace.core.precision.MandelbulbPerturbation;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/** Renders a deep-zoom slice using an adaptively subdivided reference-orbit atlas. */
public final class MandelbulbDeepZoomAtlasRenderer {
    public record Statistics(long pixels, long escaped, long bounded, long iterations,
                             int minEscapeIteration, int maxEscapeIteration,
                             int referenceTiles, int splitEvents, int maxSubdivisionDepth,
                             long referenceOrbitsBuilt, long totalReferenceSteps,
                             long rebasedPixelChecks) {
        public double averageIterations() { return pixels == 0 ? 0.0 : iterations / (double) pixels; }
    }

    public record Result(BufferedImage image, Statistics statistics,
                         MandelbulbReferenceAtlasBuilder.Atlas atlas) {}

    private MandelbulbDeepZoomAtlasRenderer() {}

    public static Result render(MandelbulbReferenceAtlasBuilder.Settings settings,
                                DoubleDoubleVec3 baseCentre) {
        MandelbulbReferenceAtlasBuilder.Atlas atlas = MandelbulbReferenceAtlasBuilder.build(settings, baseCentre);
        BufferedImage image = new BufferedImage(settings.width(), settings.height(), BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        long escaped = 0, bounded = 0, iterationSum = 0;
        int minIteration = Integer.MAX_VALUE, maxIteration = 0;

        for (MandelbulbReferenceAtlasBuilder.Tile tile : atlas.tiles()) {
            for (MandelbulbReferenceAtlasBuilder.PixelSample item : tile.pixels()) {
                MandelbulbPerturbation.Sample sample = item.sample();
                boolean isEscaped = sample.status() == MandelbulbPerturbation.Status.ESCAPED;
                int iter = sample.iterations();
                if (isEscaped) escaped++; else bounded++;
                iterationSum += iter;
                minIteration = Math.min(minIteration, iter);
                maxIteration = Math.max(maxIteration, iter);
                pixels[item.y() * settings.width() + item.x()] = MandelbulbDeepZoomRenderer.colour(
                        isEscaped, sample.smoothIterations(), sample.orbitTrap(), iter, settings.maxIterations());
            }
        }
        long count = (long) settings.width() * settings.height();
        if (escaped + bounded != count) throw new IllegalStateException("Reference atlas did not cover every pixel.");
        var a = atlas.statistics();
        Statistics stats = new Statistics(count, escaped, bounded, iterationSum,
                minIteration == Integer.MAX_VALUE ? 0 : minIteration, maxIteration,
                a.acceptedTiles(), a.splitEvents(), a.maxDepth(), a.referenceOrbitsBuilt(),
                a.totalReferenceSteps(), a.rebasedPixelChecks());
        return new Result(image, stats, atlas);
    }
}
