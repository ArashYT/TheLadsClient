package com.thelads.core.v26_2.speed.boot;

import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.CRC32;

/** The file of the shader cache: a stamp that says what it was made with, then key, checksum and bytes of each entry. */
public final class ShaderStore {
    private static final int MAGIC = 0x4C535031; // "LSP1"
    public static final long MAX_BYTES = 48L << 20;

    private ShaderStore() {}

    /** Everything readable in the file; empty when it is missing, made by something else or damaged. */
    public static Map<String, byte[]> load(Path file, String stamp) {
        Map<String, byte[]> out = new HashMap<>();
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > MAX_BYTES * 2) return out;
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(Files.readAllBytes(file)));
            if (in.readInt() != MAGIC || !in.readUTF().equals(stamp)) return out;
            for (int left = in.readInt(); left > 0; left--) {
                String key = in.readUTF();
                int length = in.readInt();
                long sum = in.readLong();
                if (length <= 0 || length > in.available()) break;
                byte[] data = in.readNBytes(length);
                if (sum(key, data) == sum) out.put(key, data);
            }
        } catch (IOException | RuntimeException e) {
            // cut off or damaged: what was read before that point is checked already
        }
        return out;
    }

    /** Writes to a second file first, so the old one stays whole until the new one is. One at a time: they share its name. */
    public static synchronized void save(Path file, String stamp, Map<String, byte[]> entries) throws IOException {
        Files.createDirectories(file.getParent());
        Path fresh = file.resolveSibling(file.getFileName() + "." + ProcessHandle.current().pid() + ".tmp");
        try {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(fresh)))) {
                out.writeInt(MAGIC);
                out.writeUTF(stamp);
                out.writeInt(entries.size());
                for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                    out.writeUTF(e.getKey());
                    out.writeInt(e.getValue().length);
                    out.writeLong(sum(e.getKey(), e.getValue()));
                    out.write(e.getValue());
                }
            }
            try {
                Files.move(fresh, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(fresh);
        }
    }

    private static long sum(String key, byte[] data) {
        CRC32 crc = new CRC32();
        for (int i = 0; i < key.length(); i++) crc.update(key.charAt(i));
        crc.update(data);
        return crc.getValue();
    }
}
