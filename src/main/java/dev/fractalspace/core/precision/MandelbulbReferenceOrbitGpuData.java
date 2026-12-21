package dev.fractalspace.core.precision;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.CRC32;

/**
 * Packed float texture payload for GLSL 1.50. Each texture is RGBA32F,
 * width = orbit length, height = 1. Arrays contain high/low pairs for each
 * reference quantity. This is a transport format; client-side GL upload is
 * intentionally outside the runtime-independent core.
 */
public final class MandelbulbReferenceOrbitGpuData {
    private static final int MAGIC = 0x46534f47; // FSOG
    private static final int VERSION = 1;

    private final int count;
    private final float[] positionHi, positionLo;
    private final float[] shapeHi, shapeLo;
    private final float[] angleHi, angleLo;
    private final float[] mappedHi, mappedLo;

    private MandelbulbReferenceOrbitGpuData(MandelbulbReferenceOrbit orbit) {
        count = orbit.size();
        positionHi = new float[count*4]; positionLo = new float[count*4];
        shapeHi = new float[count*4]; shapeLo = new float[count*4];
        angleHi = new float[count*4]; angleLo = new float[count*4];
        mappedHi = new float[count*4]; mappedLo = new float[count*4];
        for (int i=0;i<count;i++) {
            MandelbulbReferenceOrbit.Step s = orbit.step(i);
            putVec(positionHi, positionLo, i, s.point());
            DoubleDouble rp = s.radius().pow(orbit.power());
            putScalar(shapeHi, shapeLo, i, 0, s.radius());
            putScalar(shapeHi, shapeLo, i, 1, s.rho());
            putScalar(shapeHi, shapeLo, i, 2, rp);
            putScalar(angleHi, angleLo, i, 0, s.sinThetaPower());
            putScalar(angleHi, angleLo, i, 1, s.cosThetaPower());
            putScalar(angleHi, angleLo, i, 2, s.sinPhiPower());
            putScalar(angleHi, angleLo, i, 3, s.cosPhiPower());
            putVec(mappedHi, mappedLo, i, s.mapped());
        }
    }

    public static MandelbulbReferenceOrbitGpuData from(MandelbulbReferenceOrbit orbit) {
        if (orbit == null) throw new IllegalArgumentException("orbit is required.");
        return new MandelbulbReferenceOrbitGpuData(orbit);
    }

    private static void putVec(float[] hi, float[] lo, int i, DoubleDoubleVec3 v) {
        putScalar(hi, lo, i, 0, v.x()); putScalar(hi, lo, i, 1, v.y()); putScalar(hi, lo, i, 2, v.z());
    }
    private static void putScalar(float[] hi, float[] lo, int i, int component, DoubleDouble v) {
        float high = (float) v.hi();
        float low = (float) ((v.hi() - (double) high) + v.lo());
        hi[i*4+component] = high;
        lo[i*4+component] = low;
    }

    public int count() { return count; }
    public float[] positionHi() { return positionHi.clone(); }
    public float[] positionLo() { return positionLo.clone(); }
    public float[] shapeHi() { return shapeHi.clone(); }
    public float[] shapeLo() { return shapeLo.clone(); }
    public float[] angleHi() { return angleHi.clone(); }
    public float[] angleLo() { return angleLo.clone(); }
    public float[] mappedHi() { return mappedHi.clone(); }
    public float[] mappedLo() { return mappedLo.clone(); }

    public void write(Path path) throws IOException {
        if (path == null) throw new IllegalArgumentException("path is required.");
        Files.createDirectories(path.toAbsolutePath().getParent());
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(MAGIC); out.writeInt(VERSION); out.writeInt(count);
            writeArray(out, positionHi); writeArray(out, positionLo);
            writeArray(out, shapeHi); writeArray(out, shapeLo);
            writeArray(out, angleHi); writeArray(out, angleLo);
            writeArray(out, mappedHi); writeArray(out, mappedLo);
        }
        byte[] payload = bytes.toByteArray(); CRC32 crc = new CRC32(); crc.update(payload);
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(path)))) {
            out.write(payload); out.writeInt((int) crc.getValue());
        }
    }

    private static void writeArray(DataOutputStream out, float[] a) throws IOException {
        out.writeInt(a.length); for (float v : a) out.writeFloat(v);
    }
}
