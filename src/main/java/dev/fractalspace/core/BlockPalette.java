package dev.fractalspace.core;

/** Stable 16-entry palette intended to map to a Minecraft block palette later. */
public final class BlockPalette {
    private BlockPalette() {}

    public static final String[] BLOCK_IDS = {
            "minecraft:purple_concrete",
            "minecraft:blue_concrete",
            "minecraft:light_blue_concrete",
            "minecraft:cyan_concrete",
            "minecraft:lime_concrete",
            "minecraft:yellow_concrete",
            "minecraft:orange_concrete",
            "minecraft:red_concrete",
            "minecraft:magenta_concrete",
            "minecraft:purple_terracotta",
            "minecraft:blue_terracotta",
            "minecraft:light_blue_terracotta",
            "minecraft:cyan_terracotta",
            "minecraft:lime_terracotta",
            "minecraft:yellow_terracotta",
            "minecraft:orange_terracotta"
    };

    private static final int[][] RGB = {
            {112, 44, 140}, {45, 50, 140}, {65, 160, 210}, {21, 150, 150},
            {90, 170, 45}, {210, 190, 35}, {220, 105, 25}, {170, 40, 45},
            {175, 55, 170}, {133, 79, 91}, {74, 59, 91}, {113, 108, 137},
            {76, 83, 87}, {76, 130, 42}, {142, 119, 68}, {161, 83, 37}
    };

    public static int index(Mandelbulb.Sample sample, int maxIterations) {
        int iterBand = sample.iterations() * 5 / Math.max(1, maxIterations);
        double trap = Math.max(1.0e-12, sample.orbitTrap());
        int trapBand = (int) Math.floor(Math.min(10.0, -Math.log10(trap)));
        int escapeBand = sample.escaped() ? 3 : 11;
        return Math.floorMod(iterBand * 3 + trapBand + escapeBand, BLOCK_IDS.length);
    }

    public static int[] rgb(int index) {
        return RGB[Math.floorMod(index, RGB.length)].clone();
    }

    public static String blockId(int index) {
        return BLOCK_IDS[Math.floorMod(index, BLOCK_IDS.length)];
    }
}
