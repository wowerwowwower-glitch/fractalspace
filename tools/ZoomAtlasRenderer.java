import dev.fractalspace.core.BlockPalette;
import dev.fractalspace.core.FractalField;
import dev.fractalspace.core.Vec3d;
import dev.fractalspace.core.ZoomChart;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.io.File;

/** Renders real Mandelbulb cross-sections at successive continuous zoom depths. */
public final class ZoomAtlasRenderer {
    private static final int WIDTH = 240;
    private static final int HEIGHT = 240;
    private static final int COLUMNS = 3;
    private static final int ROWS = 2;
    private static final int HEADER = 28;
    private static final int[] DEPTHS = {0, 48, 96, 144, 192, 240};
    private static final double EXTENT = 2.8;

    public static void main(String[] args) throws Exception {
        File output = new File(args.length > 0 ? args[0] : "artifacts/mandelbulb-zoom-atlas.png");
        File parent = output.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IllegalStateException("Cannot create output directory: " + parent);
        }

        ZoomChart chart = ZoomChart.defaultMandelbulb();
        FractalField field = new FractalField(chart, 8, 84, 2.0, 0.035, FractalField.Mode.SOLID);
        BufferedImage atlas = new BufferedImage(WIDTH * COLUMNS, (HEIGHT + HEADER) * ROWS, BufferedImage.TYPE_INT_RGB);
        Graphics2D labels = atlas.createGraphics();
        labels.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));

        for (int panel = 0; panel < DEPTHS.length; panel++) {
            int depth = DEPTHS[panel];
            int ox = (panel % COLUMNS) * WIDTH;
            int oy = (panel / COLUMNS) * (HEIGHT + HEADER) + HEADER;
            for (int py = 0; py < HEIGHT; py++) {
                double v = ((HEIGHT - 1 - py) / (double) (HEIGHT - 1) * 2.0 - 1.0) * EXTENT;
                for (int px = 0; px < WIDTH; px++) {
                    double u = (px / (double) (WIDTH - 1) * 2.0 - 1.0) * EXTENT;
                    FractalField.FieldSample sample = field.sampleInternal(new Vec3d(u, v, depth));
                    int color = color(sample, field.shellThickness());
                    atlas.setRGB(ox + px, oy + py, color);
                }
            }
            int headerY = (panel / COLUMNS) * (HEIGHT + HEADER);
            labels.setColor(new Color(24, 24, 32));
            labels.fillRect(ox, headerY, WIDTH, HEADER);
            labels.setColor(Color.WHITE);
            labels.drawString(String.format("d=%d | s=%.4g | %.2f oct",
                    depth, chart.scaleAtDepth(depth), chart.zoomLevelsAtDepth(depth)), ox + 8, headerY + 19);
            System.out.printf("Rendered depth=%d, scale=%.9g, zoom=%.3f octaves%n",
                    depth, chart.scaleAtDepth(depth), chart.zoomLevelsAtDepth(depth));
        }
        labels.dispose();
        ImageIO.write(atlas, "png", output);
        System.out.println("Wrote " + output.getAbsolutePath());
    }

    private static int color(FractalField.FieldSample sample, double thickness) {
        int[] rgb = BlockPalette.rgb(sample.paletteIndex());
        double intensity;
        if (!sample.escaped()) {
            intensity = 0.78;
        } else if (sample.distanceEstimateInInternalSpace() <= thickness) {
            intensity = 1.0 - 0.35 * Math.min(1.0,
                    sample.distanceEstimateInInternalSpace() / Math.max(thickness, 1.0e-9));
        } else {
            // Escape-time glow keeps the surrounding field legible without pretending
            // that every outside point is solid geometry.
            double glow = Math.exp(-sample.distanceEstimateInInternalSpace() * 1.8);
            intensity = 0.025 + 0.10 * glow;
        }
        int r = (int) Math.min(255, rgb[0] * intensity);
        int g = (int) Math.min(255, rgb[1] * intensity);
        int b = (int) Math.min(255, rgb[2] * intensity);
        return (r << 16) | (g << 8) | b;
    }
}
