package com.thelads.core.v26_2.speed.join;

import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

/**
 * One folder of structures updated to this game version. A result is only kept at first; the next time the game updates the
 * same input, both results are compared, and only an equal one is ever served. One that differs is never served.
 *
 * <p>File: magic, state, SHA-256 of the rest, then the tag as gzip. Anything unreadable counts as not there.
 */
final class TemplateShelf {
    enum State { KEPT, PROVED, NEVER }

    /** {@code tag} is null for NEVER. */
    record Found(State state, CompoundTag tag) {}

    private static final int MAGIC = 0x4C535431, HEADER = 4 + 1 + 32; // "LST1"
    private static final long MAX_FILE = 8L << 20, MAX_FOLDER = 128L << 20, MAX_PENDING = 32L << 20;

    private final Path folder;
    private final Executor writer;
    private final AtomicLong used = new AtomicLong(), pending = new AtomicLong();
    private volatile boolean readOnly;

    TemplateShelf(Path folder, Executor writer) throws IOException {
        this.folder = Files.createDirectories(folder);
        this.writer = writer;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            long anHourAgo = System.currentTimeMillis() - 3_600_000L;
            for (Path file : files) {
                boolean leftOver = file.toString().endsWith(".tmp") && Files.getLastModifiedTime(file).toMillis() < anHourAgo;
                if (!leftOver || !Files.deleteIfExists(file)) used.addAndGet(Files.size(file));
            }
        }
    }

    static String key(CompoundTag input, int version) throws IOException {
        MessageDigest sha = sha256();
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), sha), 8192))) {
            out.writeInt(version);
            NbtIo.write(input, out);
        }
        return HexFormat.of().formatHex(sha.digest());
    }

    /** Null when there is nothing usable. The tag is the caller's own copy. */
    Found find(String key) {
        try {
            Path file = file(key);
            if (!Files.isRegularFile(file) || Files.size(file) > MAX_FILE) return null;
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length < HEADER) return null;
            ByteBuffer header = ByteBuffer.wrap(bytes);
            if (header.getInt() != MAGIC) return null;
            int state = header.get();
            if (state < 0 || state >= State.values().length) return null;
            byte[] sum = new byte[32];
            header.get(sum);
            MessageDigest sha = sha256();
            sha.update((byte) state);
            sha.update(bytes, HEADER, bytes.length - HEADER);
            if (!Arrays.equals(sum, sha.digest())) return null;
            State s = State.values()[state];
            return new Found(s, s == State.NEVER ? null : read(bytes));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The game's own fresh result for {@code key}, where {@code before} is what {@link #find} gave. Read here, written later. */
    void learn(String key, Found before, CompoundTag fresh) throws IOException {
        if (readOnly || before != null && before.state != State.KEPT) return;
        if (before != null) {
            boolean equal = before.tag.equals(fresh);
            put(key, equal ? State.PROVED : State.NEVER, equal ? raw(fresh) : new byte[0]);
        } else {
            put(key, State.KEPT, raw(fresh));
        }
    }

    private void put(String key, State state, byte[] raw) {
        if (pending.addAndGet(raw.length) > MAX_PENDING) { // another start will do
            pending.addAndGet(-raw.length);
            return;
        }
        writer.execute(() -> {
            try {
                write(key, state, raw);
            } catch (IOException | RuntimeException e) { // full or locked disk: what is there can still be read
                readOnly = true;
            } finally {
                pending.addAndGet(-raw.length);
            }
        });
    }

    private void write(String key, State state, byte[] raw) throws IOException {
        if (readOnly) return;
        ByteArrayOutputStream packed = new ByteArrayOutputStream(raw.length / 4 + 64);
        if (state != State.NEVER) try (GZIPOutputStream zip = new GZIPOutputStream(packed)) {
            zip.write(raw);
        }
        byte[] payload = packed.toByteArray();
        int length = HEADER + payload.length;
        if (length > MAX_FILE || used.get() + length > MAX_FOLDER) return;
        MessageDigest sha = sha256();
        sha.update((byte) state.ordinal());
        byte[] file = ByteBuffer.allocate(length).putInt(MAGIC).put((byte) state.ordinal()).put(sha.digest(payload)).put(payload).array();
        Path temp = Files.createTempFile(folder, "new", ".tmp");
        try {
            Files.write(temp, file);
            Files.move(temp, file(key), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            used.addAndGet(length); // a replaced file counts twice until the next start: only ever too careful
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private Path file(String key) {
        return folder.resolve(key + ".nbt");
    }

    private static byte[] raw(CompoundTag tag) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(16384);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            NbtIo.write(tag, out);
        }
        return bytes.toByteArray();
    }

    private static CompoundTag read(byte[] file) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(file, HEADER, file.length - HEADER), 8192))) {
            byte[] raw = in.readAllBytes();
            return NbtIo.read(new DataInputStream(new ByteArrayInputStream(raw)), NbtAccounter.unlimitedHeap());
        }
    }

    static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new UncheckedIOException(new IOException(e)); // every Java has it
        }
    }
}
