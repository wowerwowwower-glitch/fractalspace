package dev.fractalspace.core.precision;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;

/** Versioned, CRC-protected reference-orbit cache (.fso). Big-endian fields. */
public final class MandelbulbReferenceOrbitIO {
    private static final int MAGIC = 0x46534f52; // FSOR
    private static final int VERSION = 1;
    private MandelbulbReferenceOrbitIO() {}

    public static void write(Path path, MandelbulbReferenceOrbit orbit) throws IOException {
        if (path == null || orbit == null) throw new IllegalArgumentException("path and orbit are required.");
        Files.createDirectories(path.toAbsolutePath().getParent());
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(MAGIC); out.writeInt(VERSION); out.writeInt(orbit.power());
            out.writeInt(orbit.requestedIterations()); out.writeDouble(orbit.bailout());
            writeVec(out, orbit.centre()); out.writeInt(orbit.size()); out.writeBoolean(orbit.escaped());
            for (MandelbulbReferenceOrbit.Step s : orbit.steps()) {
                writeVec(out, s.point()); writeDd(out, s.radius()); writeDd(out, s.rho());
                writeVec(out, s.mapped());
                writeDd(out, s.sinThetaPower()); writeDd(out, s.cosThetaPower());
                writeDd(out, s.sinPhiPower()); writeDd(out, s.cosPhiPower());
                for (double v : s.jacobian().toArray()) out.writeDouble(v);
            }
        }
        byte[] payload = bytes.toByteArray();
        CRC32 crc = new CRC32(); crc.update(payload);
        try (var out = new BufferedOutputStream(Files.newOutputStream(path))) {
            out.write(payload);
            DataOutputStream data = new DataOutputStream(out);
            data.writeInt((int) crc.getValue());
            data.flush();
        }
    }

    public static MandelbulbReferenceOrbit read(Path path) throws IOException {
        byte[] all = Files.readAllBytes(path);
        if (all.length < 48) throw new IOException("Reference orbit file is too short.");
        int storedCrc = ((all[all.length-4] & 255) << 24) | ((all[all.length-3] & 255) << 16)
                | ((all[all.length-2] & 255) << 8) | (all[all.length-1] & 255);
        CRC32 crc = new CRC32(); crc.update(all, 0, all.length - 4);
        if ((int) crc.getValue() != storedCrc) throw new IOException("Reference orbit CRC32 mismatch.");
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                new java.io.ByteArrayInputStream(all, 0, all.length - 4)))) {
            if (in.readInt() != MAGIC) throw new IOException("Not an FSOR reference orbit.");
            int version = in.readInt();
            if (version != VERSION) throw new IOException("Unsupported FSOR version " + version);
            int power = in.readInt(); int maxIterations = in.readInt(); double bailout = in.readDouble();
            DoubleDoubleVec3 centre = readVec(in); int count = in.readInt(); boolean escaped = in.readBoolean();
            if (power < 2 || maxIterations < 1 || count < 1 || count > maxIterations)
                throw new IOException("Invalid reference orbit metadata.");
            List<MandelbulbReferenceOrbit.Step> steps = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                DoubleDoubleVec3 point = readVec(in); DoubleDouble radius = readDd(in); DoubleDouble rho = readDd(in);
                DoubleDoubleVec3 mapped = readVec(in);
                DoubleDouble st = readDd(in), ct = readDd(in), sp = readDd(in), cp = readDd(in);
                double[] j = new double[9]; for (int k = 0; k < 9; k++) j[k] = in.readDouble();
                steps.add(new MandelbulbReferenceOrbit.Step(point, radius, rho, mapped, st, ct, sp, cp,
                        Jacobian3.fromArray(j, 0)));
            }
            if (in.read() != -1) throw new IOException("Unexpected trailing data in reference orbit.");
            return MandelbulbReferenceOrbit.restore(centre, power, maxIterations, bailout, steps, escaped);
        } catch (EOFException e) {
            throw new IOException("Truncated reference orbit file.", e);
        }
    }

    private static void writeDd(DataOutputStream out, DoubleDouble x) throws IOException { out.writeDouble(x.hi()); out.writeDouble(x.lo()); }
    private static DoubleDouble readDd(DataInputStream in) throws IOException { return DoubleDouble.of(in.readDouble(), in.readDouble()); }
    private static void writeVec(DataOutputStream out, DoubleDoubleVec3 v) throws IOException { writeDd(out,v.x()); writeDd(out,v.y()); writeDd(out,v.z()); }
    private static DoubleDoubleVec3 readVec(DataInputStream in) throws IOException { return new DoubleDoubleVec3(readDd(in),readDd(in),readDd(in)); }
}
