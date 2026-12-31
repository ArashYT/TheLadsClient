package com.thelads.core.v1_21_1.packcompat;

import com.thelads.core.v1_21_1.packcompat.mixin.ArrayVoxelShapeInvoker;
import com.thelads.core.v1_21_1.packcompat.mixin.VoxelShapeAccessor;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CubePointRange;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.function.Supplier;

// Homestyle builds the outline of every furniture piece at start by joining its boxes one by one, then
// again for each of the three other facings: about 3 s of the Sunflower MC start. The result only depends
// on the box numbers, so it is kept on disk and read back on the next start.
// Off: -Dlads.shapeCache=false. Check every cached shape against a fresh one: -Dlads.shapeCache.verify=true.
public final class HomestyleShapeCache {
    private static final Logger LOG = LoggerFactory.getLogger("LadsShapeCache");
    private static final int MAGIC = 0x4C534831; // LSH1
    // sha-256 of com/homestyle/block/StudioFurniture.class this was written against (Homestyle 1.10.73).
    private static final String KNOWN_LOAD = "a8990afd965a8828f2f4e6bf655dd409bd288a15f6de57f1c934fc49c59fbcbf";
    private static final Direction.Axis[] AXES = {Direction.Axis.X, Direction.Axis.Y, Direction.Axis.Z};

    private static final boolean VERIFY = Boolean.getBoolean("lads.shapeCache.verify");
    private static boolean on = !"false".equalsIgnoreCase(System.getProperty("lads.shapeCache"));
    private static Boolean foldOn;
    private static Map<Key, byte[]> entries;
    private static Path file;
    private static String env;
    private static long lastPut;
    private static boolean saver;
    private static int hits, misses, bad;

    private static final ThreadLocal<ArrayList<VoxelShape>> PENDING = ThreadLocal.withInitial(ArrayList::new);

    private HomestyleShapeCache() {
    }

    private record Key(long a, long b) {
    }

    // ShapeUtil.rotate
    public static VoxelShape rotate(VoxelShape shape, Direction facing, Supplier<VoxelShape> original) {
        if (!on || facing == Direction.NORTH) {
            return original.get();
        }
        Key key;
        try {
            Hash h = new Hash('R');
            h.d(facing.ordinal());
            int[] n = {0};
            shape.forAllBoxes((x1, y1, z1, x2, y2, z2) -> {
                h.d(x1); h.d(y1); h.d(z1); h.d(x2); h.d(y2); h.d(z2);
                n[0]++;
            });
            if (n[0] < 2) {
                return original.get();
            }
            key = h.key();
        } catch (Throwable t) {
            off(t);
            return original.get();
        }
        return get(key, original);
    }

    // StudioFurniture.load: Shapes.joinUnoptimized(shape, box, OR) in the box loop
    public static VoxelShape foldAdd(VoxelShape shape, VoxelShape box, BooleanOp op) {
        if (!foldOn() || op != BooleanOp.OR || shape != Shapes.empty()) {
            return Shapes.joinUnoptimized(shape, box, op);
        }
        if (!box.isEmpty()) {
            PENDING.get().add(box);
        }
        return shape;
    }

    // StudioFurniture.load: shape.optimize() after the box loop
    public static VoxelShape foldEnd(VoxelShape shape) {
        ArrayList<VoxelShape> boxes = PENDING.get();
        if (boxes.isEmpty()) {
            return shape.optimize();
        }
        ArrayList<VoxelShape> mine = new ArrayList<>(boxes);
        boxes.clear();
        Supplier<VoxelShape> original = () -> {
            VoxelShape r = shape;
            for (VoxelShape b : mine) {
                r = Shapes.joinUnoptimized(r, b, BooleanOp.OR);
            }
            return r.optimize();
        };
        if (mine.size() < 2) {
            return original.get();
        }
        Key key;
        try {
            Hash h = new Hash('F');
            for (VoxelShape b : mine) {
                for (Direction.Axis a : AXES) {
                    h.d(b.min(a));
                    h.d(b.max(a));
                }
            }
            key = h.key();
        } catch (Throwable t) {
            off(t);
            return original.get();
        }
        return get(key, original);
    }

    private static boolean foldOn() {
        Boolean f = foldOn;
        if (f == null) {
            boolean ok = false;
            if (on) {
                try (InputStream in = HomestyleShapeCache.class.getClassLoader()
                        .getResourceAsStream("com/homestyle/block/StudioFurniture.class")) {
                    ok = in != null && KNOWN_LOAD.equals(HexFormat.of().formatHex(
                        MessageDigest.getInstance("SHA-256").digest(in.readAllBytes())));
                } catch (Throwable ignored) {
                }
                if (!ok) {
                    LOG.info("Homestyle changed: furniture outlines are built the normal way, rotations stay cached");
                }
            }
            foldOn = f = ok;
        }
        return f;
    }

    private static synchronized VoxelShape get(Key key, Supplier<VoxelShape> original) {
        if (!on) {
            return original.get();
        }
        try {
            if (entries == null) {
                load();
            }
            byte[] data = entries.get(key);
            if (data != null) {
                VoxelShape cached = decode(data);
                hits++;
                if (!VERIFY) {
                    return cached;
                }
                VoxelShape fresh = original.get();
                if (!same(cached, fresh)) {
                    bad++;
                    LOG.error("shape cache mismatch #{}: cached {} fresh {}", bad, cached, fresh);
                }
                return fresh;
            }
        } catch (Throwable t) {
            off(t);
            return original.get();
        }
        VoxelShape fresh = original.get();
        try {
            byte[] data = encode(fresh);
            if (data != null) {
                misses++;
                entries.put(key, data);
                lastPut = System.nanoTime();
                if (!saver) {
                    saver = true;
                    Thread t = new Thread(HomestyleShapeCache::saveWhenQuiet, "Lads shape cache");
                    t.setDaemon(true);
                    t.start();
                }
            }
        } catch (Throwable t) {
            off(t);
        }
        return fresh;
    }

    private static void off(Throwable t) {
        on = false;
        LOG.warn("shape cache off", t);
    }

    private static void load() {
        entries = new HashMap<>();
        FabricLoader fl = FabricLoader.getInstance();
        env = ver(fl, "homestyle") + "|" + ver(fl, "lithium") + "|" + ver(fl, "minecraft");
        file = fl.getGameDir().resolve(".cache").resolve("thelads").resolve("homestyle-shapes.bin");
        if (!Files.isRegularFile(file)) {
            return;
        }
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(file)))) {
            if (in.readInt() != MAGIC || !env.equals(in.readUTF())) {
                return;
            }
            int n = in.readInt();
            Map<Key, byte[]> m = new HashMap<>(n * 2);
            for (int i = 0; i < n; i++) {
                Key k = new Key(in.readLong(), in.readLong());
                byte[] d = new byte[in.readUnsignedShort()];
                in.readFully(d);
                m.put(k, d);
            }
            entries = m;
        } catch (Throwable t) {
            LOG.warn("shape cache unreadable, rebuilding: {}", t.toString());
        }
    }

    private static String ver(FabricLoader fl, String id) {
        return fl.getModContainer(id).map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("-");
    }

    private static void saveWhenQuiet() {
        try {
            while (true) {
                Thread.sleep(3000);
                synchronized (HomestyleShapeCache.class) {
                    if (System.nanoTime() - lastPut < 3_000_000_000L) {
                        continue;
                    }
                    saver = false;
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream(1 << 16);
                    DataOutputStream out = new DataOutputStream(bytes);
                    out.writeInt(MAGIC);
                    out.writeUTF(env);
                    out.writeInt(entries.size());
                    for (Map.Entry<Key, byte[]> e : entries.entrySet()) {
                        out.writeLong(e.getKey().a());
                        out.writeLong(e.getKey().b());
                        out.writeShort(e.getValue().length);
                        out.write(e.getValue());
                    }
                    Files.createDirectories(file.getParent());
                    Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
                    Files.write(tmp, bytes.toByteArray());
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
                    LOG.info("shape cache saved: {} shapes ({} read back, {} built{})", entries.size(), hits, misses,
                        VERIFY ? ", " + bad + " mismatches" : "");
                    return;
                }
            }
        } catch (Throwable t) {
            LOG.warn("shape cache not saved: {}", t.toString());
        }
    }

    // Only the plain joined form is stored; anything else (a single box, another mod's shape class) is rebuilt.
    private static byte[] encode(VoxelShape shape) {
        if (shape.getClass() != ArrayVoxelShape.class) {
            return null;
        }
        DiscreteVoxelShape d = ((VoxelShapeAccessor) shape).lads$shape();
        if (d.getClass() != BitSetDiscreteVoxelShape.class) {
            return null;
        }
        int xs = d.getXSize(), ys = d.getYSize(), zs = d.getZSize();
        int[] size = {xs, ys, zs};
        int cells = xs * ys * zs;
        ByteBuffer buf = ByteBuffer.allocate(3 * 3 + (xs + ys + zs + 3) * 8 + (cells + 7) / 8);
        for (int i = 0; i < 3; i++) {
            DoubleList list = shape.getCoords(AXES[i]);
            if (size[i] > 0xFFFF || list.size() != size[i] + 1) {
                return null;
            }
            boolean range = list instanceof CubePointRange;
            buf.put((byte) (range ? 1 : 0)).putShort((short) size[i]);
            if (!range) {
                for (int j = 0; j <= size[i]; j++) {
                    buf.putDouble(list.getDouble(j));
                }
            }
        }
        byte[] bits = new byte[(cells + 7) / 8];
        int idx = 0;
        for (int x = 0; x < xs; x++) {
            for (int y = 0; y < ys; y++) {
                for (int z = 0; z < zs; z++, idx++) {
                    if (d.isFull(x, y, z)) {
                        bits[idx >> 3] |= (byte) (1 << (idx & 7));
                    }
                }
            }
        }
        buf.put(bits);
        if (buf.position() > 0xFFFF) {
            return null;
        }
        byte[] out = new byte[buf.position()];
        buf.flip().get(out);
        return out;
    }

    private static VoxelShape decode(byte[] data) {
        ByteBuffer buf = ByteBuffer.wrap(data);
        int[] size = new int[3];
        DoubleList[] lists = new DoubleList[3];
        for (int i = 0; i < 3; i++) {
            boolean range = buf.get() == 1;
            size[i] = buf.getShort() & 0xFFFF;
            if (range) {
                lists[i] = new CubePointRange(size[i]);
            } else {
                double[] v = new double[size[i] + 1];
                for (int j = 0; j < v.length; j++) {
                    v[j] = buf.getDouble();
                }
                lists[i] = DoubleArrayList.wrap(v);
            }
        }
        BitSetDiscreteVoxelShape d = new BitSetDiscreteVoxelShape(size[0], size[1], size[2]);
        int base = buf.position(), idx = 0;
        for (int x = 0; x < size[0]; x++) {
            for (int y = 0; y < size[1]; y++) {
                for (int z = 0; z < size[2]; z++, idx++) {
                    if ((data[base + (idx >> 3)] >> (idx & 7) & 1) != 0) {
                        d.fill(x, y, z);
                    }
                }
            }
        }
        return ArrayVoxelShapeInvoker.lads$create(d, lists[0], lists[1], lists[2]);
    }

    private static boolean same(VoxelShape a, VoxelShape b) {
        DiscreteVoxelShape da = ((VoxelShapeAccessor) a).lads$shape(), db = ((VoxelShapeAccessor) b).lads$shape();
        if (da.getXSize() != db.getXSize() || da.getYSize() != db.getYSize() || da.getZSize() != db.getZSize()) {
            return false;
        }
        for (Direction.Axis ax : AXES) {
            if (!a.getCoords(ax).equals(b.getCoords(ax)) || da.firstFull(ax) != db.firstFull(ax)
                || da.lastFull(ax) != db.lastFull(ax)) {
                return false;
            }
        }
        for (int x = 0; x < da.getXSize(); x++) {
            for (int y = 0; y < da.getYSize(); y++) {
                for (int z = 0; z < da.getZSize(); z++) {
                    if (da.isFull(x, y, z) != db.isFull(x, y, z)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static final class Hash {
        private final MessageDigest md;
        private final ByteBuffer one = ByteBuffer.allocate(8);

        Hash(char kind) throws Exception {
            md = MessageDigest.getInstance("SHA-256");
            md.update((byte) kind);
        }

        void d(double v) {
            one.clear();
            md.update(one.putDouble(v).array());
        }

        Key key() {
            ByteBuffer b = ByteBuffer.wrap(md.digest());
            return new Key(b.getLong(), b.getLong());
        }
    }
}
