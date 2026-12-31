package lads.boost;

import java.io.*;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

/**
 * Class file -> jar index for Knot's URL class loader. URLClassPath asks every jar in turn (about 900 in a big pack) on each
 * lookup; the index answers "first jar that has this class file" or "none" from one hash probe.
 *
 * It only ever answers when it can give exactly what the JDK would: plain names ending in .class outside META-INF, every URL
 * of the loader a readable jar file that has been indexed, no jar pulling in others through a manifest Class-Path (or an
 * INDEX.LIST on Java before 21). Anything else returns null and the JDK's own scan runs. Per-jar name hashes are kept in the
 * data dir keyed by path, size and mtime, so a later start does not read the jars again.
 */
public final class ResIndex {
    /** Returned by {@link #find} when no jar of the loader has the class file. */
    public static final URL NONE = none();
    static final int MAGIC = 0x4C425233; // LBR3
    static final int QUIET_MS = 250; // the table is published once no URL was added for this long

    static volatile boolean on;
    static volatile boolean broken;
    static volatile String brokenWhy;
    static volatile Table ready;
    static volatile Object owner;
    static Path file;
    static int feature;

    static final Object LOCK = new Object();
    static final List<JarRec> jars = new ArrayList<>(); // by seq
    static Table working;
    static int unindexed;
    static boolean dirty; // something was scanned this run: write the file at finish
    static final LinkedBlockingQueue<JarRec> queue = new LinkedBlockingQueue<>();
    static Thread worker;
    static final LongAdder hit = new LongAdder(), none = new LongAdder(), fallback = new LongAdder();
    static volatile long readyAtMs = -1, scanned, reused;

    static final class JarRec {
        int seq;
        String path;
        long size, mtime;
        boolean pulls; // Class-Path to existing files, or INDEX.LIST: the JDK may look outside this jar
        long[] hashes;
        int nver; // the first nver hashes are multi-release (versioned) entries: their URL is not base + name, the JDK answers those
        URL base;
    }

    /** Open addressing, key 0 = empty. Never changed after it is published in {@link #ready}. */
    static final class Table {
        long[] keys;
        int[] seqs;
        int n, mask;
        URL[] bases; // set at publish
        Table(int cap) { keys = new long[cap]; seqs = new int[cap]; mask = cap - 1; }

        void put(long h, int seq) {
            if ((n + 1) * 2 > keys.length) grow();
            int i = (int) (h ^ (h >>> 32)) & mask;
            for (;;) {
                long k = keys[i];
                if (k == 0) { keys[i] = h; seqs[i] = seq; n++; return; }
                if (k == h) { if (seq < seqs[i]) seqs[i] = seq; return; }
                i = (i + 1) & mask;
            }
        }

        int get(long h) {
            int i = (int) (h ^ (h >>> 32)) & mask;
            for (;;) {
                long k = keys[i];
                if (k == 0) return -1;
                if (k == h) return seqs[i];
                i = (i + 1) & mask;
            }
        }

        void grow() {
            Table t = new Table(keys.length * 2);
            for (int i = 0; i < keys.length; i++) if (keys[i] != 0) t.put(keys[i], seqs[i]);
            keys = t.keys; seqs = t.seqs; mask = t.mask;
        }

        Table copy() {
            Table t = new Table(keys.length);
            System.arraycopy(keys, 0, t.keys, 0, keys.length);
            System.arraycopy(seqs, 0, t.seqs, 0, seqs.length);
            t.n = n;
            return t;
        }
    }

    @SuppressWarnings("deprecation")
    private static URL none() {
        try { return new URL("file", "", "/lads-boost-none"); } catch (Throwable t) { return null; }
    }

    static void init(Path dir) {
        try {
            if (!BoostHooks.bool("lads.boost.resIndex", true) || NONE == null) return;
            file = dir.resolve("resindex.bin");
            feature = Runtime.version().feature();
            on = true;
        } catch (Throwable t) { on = false; }
    }

    // ---------------------------------------------------------------- hooks (from the patched DynamicURLClassLoader)
    /** Before the loader's own addURL. */
    @SuppressWarnings("deprecation")
    public static void added(Object loader, URL url) {
        if (!on || broken) return;
        try {
            synchronized (LOCK) {
                if (owner == null) {
                    // A loader that already has URLs was not seen from its start: its order is unknown.
                    if (!(loader instanceof URLClassLoader) || ((URLClassLoader) loader).getURLs().length != 0) { breakIt("loader not empty at first add"); return; }
                    owner = loader;
                } else if (owner != loader) { breakIt("second loader"); return; }
                String p = url == null ? null : url.getPath();
                if (url == null || !"file".equals(url.getProtocol()) || p == null || p.endsWith("/")
                        || (url.getHost() != null && !url.getHost().isEmpty()) || url.getQuery() != null || url.getRef() != null) {
                    breakIt("not a jar file: " + url);
                    return;
                }
                JarRec r = new JarRec();
                r.seq = jars.size();
                r.path = Paths.get(url.toURI()).toString();
                r.base = new URL("jar", "", -1, url + "!/");
                jars.add(r);
                unindexed++;
                if (ready != null) { working = ready.copy(); ready = null; } // published tables never change
                queue.add(r);
                if (worker == null) {
                    worker = new Thread(ResIndex::work, "lads-boost-index");
                    worker.setDaemon(true);
                    worker.start();
                }
            }
        } catch (Throwable t) { breakIt("add failed: " + t); }
    }

    /** The URL the loader's own findResource would return, {@link #NONE} when it would return null, or null to ask it. */
    @SuppressWarnings("deprecation")
    public static URL find(Object loader, String name) {
        Table t = ready;
        if (t == null || loader != owner || name == null) { if (on) fallback.increment(); return null; }
        try {
            int len = name.length();
            if (len < 7 || !name.endsWith(".class") || name.startsWith("META-INF/")) { fallback.increment(); return null; }
            long h = 0xcbf29ce484222325L;
            char prev = '/';
            for (int i = 0; i < len; i++) {
                char c = name.charAt(i);
                boolean plain = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '$' || c == '-'
                        || (c == '.' && prev != '.' && prev != '/') || (c == '/' && prev != '/');
                if (!plain) { fallback.increment(); return null; } // odd names: the JDK normalises and encodes these itself
                h = (h ^ c) * 0x100000001b3L;
                prev = c;
            }
            int v = t.get(mix(h));
            if (v < 0) { none.increment(); return NONE; }
            if ((v & 1) != 0) { fallback.increment(); return null; } // versioned entry of a multi-release jar
            URL u = new URL(t.bases[v >> 1], name);
            hit.increment();
            return u;
        } catch (Throwable e) {
            fallback.increment();
            return null;
        }
    }

    static long hash(String name) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0, n = name.length(); i < n; i++) h = (h ^ name.charAt(i)) * 0x100000001b3L;
        return mix(h);
    }

    static long mix(long h) {
        h ^= h >>> 33; h *= 0xff51afd7ed558ccdL; h ^= h >>> 33; h *= 0xc4ceb9fe1a85ec53L; h ^= h >>> 33;
        return h == 0 ? 1 : h;
    }

    static void breakIt(String why) {
        broken = true;
        ready = null;
        if (brokenWhy == null) { brokenWhy = why; BoostHooks.log("class index off: " + why); }
    }

    // ---------------------------------------------------------------- worker
    static void work() {
        try {
            Map<String, JarRec> st = readStored();
            for (;;) {
                JarRec r = queue.poll(QUIET_MS, TimeUnit.MILLISECONDS);
                if (broken) return;
                if (r == null) { publish(); continue; }
                index(r, st);
                synchronized (LOCK) {
                    if (broken) return;
                    if (r.pulls) { breakIt("jar pulls in other jars: " + r.path); return; }
                    if (working == null) working = new Table(1 << 16);
                    for (int i = 0; i < r.hashes.length; i++) working.put(r.hashes[i], r.seq * 2 + (i < r.nver ? 1 : 0));
                    unindexed--;
                }
            }
        } catch (InterruptedException ignored) {
        } catch (Throwable t) { breakIt("index failed: " + t); }
    }

    static void publish() {
        synchronized (LOCK) {
            if (broken || working == null || unindexed != 0 || !queue.isEmpty()) return;
            URL[] b = new URL[jars.size()];
            for (int i = 0; i < b.length; i++) b[i] = jars.get(i).base;
            working.bases = b;
            ready = working;
            working = null;
            if (readyAtMs < 0) {
                readyAtMs = BoostHooks.sinceStart();
                BoostHooks.log("class index ready: jars=" + b.length + " classes=" + ready.n + " reused=" + reused + " scanned=" + scanned);
            }
        }
    }

    static void index(JarRec r, Map<String, JarRec> st) throws IOException {
        Path p = Paths.get(r.path);
        BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
        if (!a.isRegularFile()) throw new IOException("not a file: " + p);
        r.size = a.size();
        r.mtime = a.lastModifiedTime().toMillis();
        JarRec old = st.get(r.path);
        if (old != null && old.size == r.size && old.mtime == r.mtime) {
            r.hashes = old.hashes; r.nver = old.nver; r.pulls = old.pulls;
            reused++;
            return;
        }
        List<String> names = new ArrayList<>();
        List<String> vers = new ArrayList<>();
        try (JarFile jf = new JarFile(p.toFile(), false, java.util.zip.ZipFile.OPEN_READ, Runtime.version())) {
            Manifest mf = jf.getManifest();
            String cp = mf == null ? null : mf.getMainAttributes().getValue(Attributes.Name.CLASS_PATH);
            if (cp != null) {
                for (String e : cp.trim().split("\\s+")) {
                    if (e.isEmpty()) continue;
                    try {
                        Path o = e.contains(":") || e.contains("%") ? null : p.resolveSibling(e).normalize();
                        if (o == null || Files.exists(o)) { r.pulls = true; break; } // schemes and escapes: do not guess
                    } catch (Throwable t) { r.pulls = true; break; }
                }
            }
            if (feature < 21 && jf.getEntry("META-INF/INDEX.LIST") != null) r.pulls = true;
            jf.versionedStream().forEach(e -> {
                String n = e.getName();
                if (n.endsWith(".class") && !n.startsWith("META-INF/")) (n.equals(e.getRealName()) ? names : vers).add(n);
            });
        }
        r.nver = vers.size();
        vers.addAll(names);
        long[] hs = new long[vers.size()];
        for (int i = 0; i < hs.length; i++) hs[i] = hash(vers.get(i));
        r.hashes = hs;
        scanned++;
        synchronized (LOCK) { dirty = true; }
    }

    static Map<String, JarRec> readStored() {
        Map<String, JarRec> m = new HashMap<>();
        try {
            if (file == null || !Files.exists(file)) return m;
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), 1 << 16))) {
                if (in.readInt() != MAGIC || in.readInt() != feature) return m;
                int n = in.readInt();
                if (n < 0 || n > 100_000) return m;
                for (int i = 0; i < n; i++) {
                    JarRec r = new JarRec();
                    r.path = in.readUTF(); r.size = in.readLong(); r.mtime = in.readLong(); r.pulls = in.readBoolean(); r.nver = in.readInt();
                    int c = in.readInt();
                    if (c < 0 || c > 5_000_000) return new HashMap<>();
                    byte[] raw = new byte[c * 8];
                    in.readFully(raw);
                    r.hashes = new long[c];
                    java.nio.ByteBuffer.wrap(raw).asLongBuffer().get(r.hashes);
                    m.put(r.path, r);
                }
            }
        } catch (Throwable t) { return new HashMap<>(); }
        return m;
    }

    /** From BoostHooks.finish: keeps the per-jar hashes for the next start and logs what the index did. */
    static void finish() {
        if (!on) return;
        try {
            List<JarRec> out = new ArrayList<>();
            boolean write;
            synchronized (LOCK) {
                write = dirty && unindexed == 0 && !jars.isEmpty() && !broken;
                if (write) { out.addAll(jars); dirty = false; }
            }
            if (write) {
                Path tmp = file.resolveSibling("resindex.bin.tmp");
                try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp), 1 << 16))) {
                    Set<String> done = new HashSet<>();
                    List<JarRec> uniq = new ArrayList<>();
                    for (JarRec r : out) if (r.hashes != null && done.add(r.path)) uniq.add(r);
                    o.writeInt(MAGIC); o.writeInt(feature); o.writeInt(uniq.size());
                    for (JarRec r : uniq) {
                        o.writeUTF(r.path); o.writeLong(r.size); o.writeLong(r.mtime); o.writeBoolean(r.pulls); o.writeInt(r.nver);
                        o.writeInt(r.hashes.length);
                        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(r.hashes.length * 8);
                        b.asLongBuffer().put(r.hashes);
                        o.write(b.array());
                    }
                }
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
            if (owner != null) BoostHooks.log("class index: " + (broken ? "off (" + brokenWhy + ")" : ready != null ? "ready at +" + readyAtMs + "ms" : "not ready")
                    + " hit=" + hit + " none=" + none + " fallback=" + fallback + " jars=" + jars.size() + " reused=" + reused + " scanned=" + scanned);
        } catch (Throwable t) { BoostHooks.log("class index not saved: " + t); }
    }

    private ResIndex() { }
}
