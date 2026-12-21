package dev.fractalspace.core;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** Disk-backed per-section cache. It never keeps the whole world in memory. */
public final class FractalSectionStore {
    private static final int MAGIC = 0x46525343; // FRSC
    private static final int VERSION = 1;

    private final Path root;

    public FractalSectionStore(Path root) {
        this.root = root;
    }

    public Path sectionPath(int sx, int sy, int sz) {
        return root.resolve("section_" + sx + "_" + sy + "_" + sz + ".fsc");
    }

    public void write(int sx, int sy, int sz, byte[] palette) throws IOException {
        if (palette == null || palette.length != SectionVoxelizer.VOXELS)
            throw new IllegalArgumentException("A section must contain exactly 4096 palette bytes.");
        Files.createDirectories(root);
        Path target = sectionPath(sx, sy, sz);
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        CRC32 crc = new CRC32();
        crc.update(palette);

        try (OutputStream raw = Files.newOutputStream(temporary)) {
            DataOutputStream header = new DataOutputStream(raw);
            header.writeInt(MAGIC);
            header.writeInt(VERSION);
            header.writeInt(sx);
            header.writeInt(sy);
            header.writeInt(sz);
            header.writeInt(palette.length);
            header.writeLong(crc.getValue());
            header.flush();

            DeflaterOutputStream compressed = new DeflaterOutputStream(raw);
            compressed.write(palette);
            compressed.finish();
            compressed.flush();
        }

        try {
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public byte[] read(int expectedX, int expectedY, int expectedZ) throws IOException {
        Path file = sectionPath(expectedX, expectedY, expectedZ);
        try (InputStream raw = Files.newInputStream(file)) {
            DataInputStream header = new DataInputStream(raw);
            if (header.readInt() != MAGIC) throw new IOException("Invalid Fractal Section magic: " + file);
            int version = header.readInt();
            if (version != VERSION) throw new IOException("Unsupported section version: " + version);
            int sx = header.readInt();
            int sy = header.readInt();
            int sz = header.readInt();
            int length = header.readInt();
            long expectedCrc = header.readLong();
            if (sx != expectedX || sy != expectedY || sz != expectedZ)
                throw new IOException("Section coordinate mismatch: " + file);
            if (length != SectionVoxelizer.VOXELS)
                throw new IOException("Invalid section payload length: " + length);

            InflaterInputStream inflater = new InflaterInputStream(raw);
            byte[] data = inflater.readNBytes(length);
            if (data.length != length || inflater.read() != -1)
                throw new IOException("Truncated or oversized section payload: " + file);
            CRC32 crc = new CRC32();
            crc.update(data);
            if (crc.getValue() != expectedCrc) throw new IOException("Section CRC mismatch: " + file);
            return data;
        }
    }
}
