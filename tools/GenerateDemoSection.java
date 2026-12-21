import dev.fractalspace.core.FractalField;
import dev.fractalspace.core.FractalSectionStore;
import dev.fractalspace.core.SectionVoxelizer;
import dev.fractalspace.core.ZoomChart;

import java.nio.file.Path;

/** Generates and saves one 16^3 section, demonstrating bounded-memory disk output. */
public final class GenerateDemoSection {
    public static void main(String[] args) throws Exception {
        int sx = args.length > 0 ? Integer.parseInt(args[0]) : 0;
        int sy = args.length > 1 ? Integer.parseInt(args[1]) : 0;
        int sz = args.length > 2 ? Integer.parseInt(args[2]) : 0;
        Path output = Path.of(args.length > 3 ? args[3] : "artifacts/sections");

        FractalField field = new FractalField(ZoomChart.defaultMandelbulb(),
                8, 84, 2.0, 0.035, FractalField.Mode.SOLID);
        SectionVoxelizer voxelizer = new SectionVoxelizer(field, 24.0);
        byte[] palette = voxelizer.voxelize(sx, sy, sz);
        FractalSectionStore store = new FractalSectionStore(output);
        store.write(sx, sy, sz, palette);
        byte[] verify = store.read(sx, sy, sz);
        if (!java.util.Arrays.equals(palette, verify)) throw new IllegalStateException("Section read-back mismatch.");
        int occupied = SectionVoxelizer.countOccupied(palette);
        System.out.printf("Saved section (%d,%d,%d): %d / %d occupied voxels, %d bytes raw.%n",
                sx, sy, sz, occupied, SectionVoxelizer.VOXELS, palette.length);
        System.out.println("File: " + store.sectionPath(sx, sy, sz).toAbsolutePath());
    }
}
