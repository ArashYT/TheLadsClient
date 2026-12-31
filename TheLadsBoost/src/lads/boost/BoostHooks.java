package lads.boost;

import java.io.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.zip.CRC32;

/** Hook target called from the rewritten KnotClassDelegate (Fabric) or LaunchClassLoader (RetroFuturaBootstrap, 1.8.9).
 *  Every entry point is exception-safe. */
public final class BoostHooks {
    static final String P = "[LadsBoost] ";
    static final int MAGIC = 0x4C424335; // LBC5: jar manifest with content hashes + CRC32 per entry
    static final String MARK = "#TRIGGER";

    static volatile boolean disabled;
    static boolean cacheOn, perJar, preloadOn, eager, cachedOnly, safeSupers, debug;
    static int preloadThreads;
    static String trigger;
    static final String MAIN = "net.minecraft.client.main.Main";
    /** -Dlads.boost.preloadTrigger=early: Knot pre-loads from the first class after its transformers are up, instead of from
     *  Main. Off by default: on Sunflower MC (arash-pc, 12-31) it was 2.5 s slower, Mixin holds the pre-load back anyway. */
    static boolean early;
    static Path dir;
    static Path seedDir;
    static byte[] envKey;
    static byte[] legacyKey;
    static String keyHex = "";
    static JarManifest currentManifest;
    static volatile boolean needsRewrite;

    /** One cached class entry in the mapped data file. */
    static final class Entry {
        final long off;
        final int len;
        final long crc;
        Entry(long off, int len, long crc) {
            this.off = off; this.len = len; this.crc = crc;
        }
    }

    /** One mapped cache generation. Replaced as a whole after a flush; readers take one reference. */
    static final class Cache {
        final MappedByteBuffer buf;
        final Map<String, Entry> idx;
        final String file; // local data file name in dir (null if backed purely by seedDir)
        Cache(MappedByteBuffer buf, Map<String, Entry> idx, String file) {
            this.buf = buf;
            this.idx = idx;
            this.file = file;
        }
    }

    static final class RawIndex {
        final byte[] envKey;
        final boolean perJar;
        final byte[] legacyKey;
        final String file;
        final long dlen;
        final JarManifest manifest;
        final List<RawEntry> entries;
        RawIndex(byte[] envKey, boolean perJar, byte[] legacyKey, String file, long dlen,
                 JarManifest manifest, List<RawEntry> entries) {
            this.envKey = envKey; this.perJar = perJar; this.legacyKey = legacyKey;
            this.file = file; this.dlen = dlen; this.manifest = manifest; this.entries = entries;
        }
    }

    static final class RawEntry {
        final String name;
        final long off;
        final int len;
        final long crc;
        RawEntry(String name, long off, int len, long crc) {
            this.name = name; this.off = off; this.len = len; this.crc = crc;
        }
    }

    static volatile Cache cache;
    static boolean keyOk;
    // this run
    static final ConcurrentHashMap<String, byte[]> fresh = new ConcurrentHashMap<>();
    static final ConcurrentLinkedQueue<String> order = new ConcurrentLinkedQueue<>();
    static final Set<String> seen = ConcurrentHashMap.newKeySet();
    static final Set<String> repair = ConcurrentHashMap.newKeySet(); // cached entries that failed their CRC this run
    static List<String> loadedOrder; // non-null when a valid order file was read
    static final AtomicBoolean triggered = new AtomicBoolean(), eagerDone = new AtomicBoolean(), failLogged = new AtomicBoolean(), badLogged = new AtomicBoolean();
    static final LongAdder skipped = new LongAdder(), hits = new LongAdder(), misses = new LongAdder(), bad = new LongAdder(), lookupNs = new LongAdder();
    static final AtomicInteger pOk = new AtomicInteger(), pFail = new AtomicInteger(), pDone = new AtomicInteger(), pUnsafe = new AtomicInteger();
    static volatile long writtenBytes;
    static int lastWrittenOrder = 0;
    static boolean finishedOnce;
    static MethodHandle canTransform;
    static boolean canTransformResolved;
    static Field clField;
    static boolean clFieldResolved;
    static BufferedWriter dbg;
    // Mixin configs added while the game starts (a mod's plugin or entrypoint calling Mixins.addConfiguration, e.g. ReplayMod)
    // are prepared on the next transform, and Mixin refuses one whose target class is already loaded. A hit skips that
    // transform, so hits are served only while every config has been visited; pre-loads wait until an original transform has
    // finished with as many configs as the recorded start had (they would otherwise define a target ahead of its config).
    static MethodHandle mxConfigs, mxUnvisited;
    static volatile boolean mxResolved, mxPreloadOk;
    /** Knot: original transform calls in flight on game threads. While one runs, Mixin may be preparing configs it has
     *  already marked visited, so the config count looks settled too early: the pre-load never starts inside that window. */
    static final java.util.concurrent.atomic.AtomicInteger origActive = new java.util.concurrent.atomic.AtomicInteger();
    static volatile int mxCleanSize = -1;
    static int mxExpect = -1; // config count of the recorded start (order file), -1 = unknown / no Mixin
    static final LongAdder mxPending = new LongAdder();
    static final java.io.PrintStream ERR = System.err; // MC/log4j replaces System.err later; keep the real one

    static final class PreloadThread extends Thread {
        PreloadThread(Runnable r, String n) { super(r, n); setDaemon(true); }
    }

    // ---------------------------------------------------------------- init
    /** Kill switch: -Dlads.boost=false or a file named "off" in the data dir turns the agent off before anything is patched. */
    static boolean killed() {
        try {
            if (!bool("lads.boost", true)) { log("off (lads.boost=false)"); return true; }
            Path d = dataDir();
            if (Files.exists(d.resolve("off"))) { log("off (" + d.resolve("off") + " exists)"); return true; }
            return false;
        } catch (Throwable t) { return false; }
    }

    static Path dataDir() {
        String d = System.getProperty("lads.boost.dir");
        return d != null ? Paths.get(d) : gameDir().resolve(".lads-boost");
    }

    static void init() {
        try {
            cacheOn = bool("lads.boost.cache", true);
            perJar = bool("lads.boost.perJar", true);
            preloadOn = bool("lads.boost.preload", true);
            eager = !"lazy".equalsIgnoreCase(System.getProperty("lads.boost.prepare", "eager"));
            cachedOnly = bool("lads.boost.preloadCachedOnly", true);
            safeSupers = bool("lads.boost.preloadSafeSupers", true);
            debug = bool("lads.boost.debug", false);
            preloadThreads = Math.max(1, Integer.getInteger("lads.boost.preloadThreads",
                    Math.min(6, Math.max(1, Runtime.getRuntime().availableProcessors() / 2))));
            trigger = System.getProperty("lads.boost.preloadTrigger", MAIN);
            early = "early".equalsIgnoreCase(trigger);
            if (early) trigger = MAIN; // RetroFuturaBootstrap (1.8.9) has no such point: it keeps Main
            Path game = gameDir();
            dir = dataDir().toAbsolutePath().normalize();
            Files.createDirectories(dir);
            openLogFile();
            String sd = System.getProperty("lads.boost.seedDir");
            if (perJar && sd != null && !sd.isBlank()) {
                Path candidate = Paths.get(sd).toAbsolutePath().normalize();
                if (!candidate.equals(dir) && Files.isDirectory(candidate)) seedDir = candidate;
            }
            // Crash guard: the marker lives from start to the first flush and counts the runs that never got there.
            // A run that was only closed or killed early leaves the cache as its last good flush wrote it: keep it.
            // Start from nothing once when that run left a crash report, or when two runs in a row ended that way.
            Path pend = dir.resolve("pending");
            String guard = "";
            boolean crashedLastRun = false;
            int unfinished = 0;
            if (Files.exists(pend)) {
                try { unfinished = Math.max(1, Integer.parseInt(new String(Files.readAllBytes(pend), StandardCharsets.US_ASCII).trim())); }
                catch (Throwable t) { unfinished = 1; }
                String why = unfinished >= 2 ? unfinished + " runs in a row ended before their flush"
                        : crashEvidence(game, Files.getLastModifiedTime(pend).toMillis());
                if (why != null) {
                    crashedLastRun = true;
                    unfinished = 0;
                    guard = " (" + why + ": cache reset)";
                    for (String f : new String[] {"cache.idx", "order.txt", "resindex.bin"}) Files.deleteIfExists(dir.resolve(f));
                } else {
                    guard = " (last run ended before its flush, no crash report: cache kept)";
                }
            }
            Files.write(pend, String.valueOf(unfinished + 1).getBytes(StandardCharsets.US_ASCII));
            ResIndex.init(dir);
            envKey = computeEnvKey(game);
            legacyKey = perJar ? new byte[32] : computeLegacyKey(game);
            keyHex = hex(perJar ? envKey : legacyKey);
            String load = "none";
            if (cacheOn) load = loadCache(game, crashedLastRun);
            sweepDataFiles();
            if (preloadOn) loadOrder(crashedLastRun);
            if (debug) dbg = Files.newBufferedWriter(dir.resolve("debug.log"), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            Cache c = cache;
            log("init cache=" + cacheOn + " perJar=" + perJar + " (" + load + ", key " + (keyOk ? "ok" : "mismatch/none") + ", entries="
                    + (c == null ? 0 : c.idx.size()) + ", mapped=" + (c == null ? 0 : c.buf.capacity()) + ") prepare="
                    + (eager ? "eager" : "lazy") + " preload=" + preloadOn + " threads=" + preloadThreads
                    + " cachedOnly=" + cachedOnly + " safeSupers=" + safeSupers + " order=" + (loadedOrder == null ? 0 : loadedOrder.size())
                    + " trigger=" + (early ? "early" : trigger) + " classIndex=" + ResIndex.on + " dir=" + dir + (seedDir != null ? " seedDir=" + seedDir : "") + guard);
            Runtime.getRuntime().addShutdownHook(new Thread(BoostHooks::finish, "lads-boost-flush"));
            int sec = Integer.getInteger("lads.boost.flushAfterSec", 90);
            Thread tm = new Thread(() -> {
                try { Thread.sleep(sec * 1000L); } catch (InterruptedException e) { return; }
                finish();
            }, "lads-boost-timer");
            tm.setDaemon(true);
            tm.start();
        } catch (Throwable t) {
            fail("init", t);
        }
    }

    /** A crash report or JVM crash log written after the unfinished run started, or null. */
    static String crashEvidence(Path game, long since) {
        try {
            Path cr = game.resolve("crash-reports");
            if (Files.isDirectory(cr)) try (DirectoryStream<Path> ds = Files.newDirectoryStream(cr, "*.txt")) {
                for (Path f : ds) if (Files.getLastModifiedTime(f).toMillis() >= since) return "last run left " + f.getFileName();
            }
            Set<Path> roots = new LinkedHashSet<>();
            roots.add(game);
            roots.add(Paths.get(System.getProperty("user.dir", ".")).toAbsolutePath());
            for (Path r : roots) {
                if (!Files.isDirectory(r)) continue;
                try (DirectoryStream<Path> ds = Files.newDirectoryStream(r, "hs_err_pid*.log")) {
                    for (Path f : ds) if (Files.getLastModifiedTime(f).toMillis() >= since) return "last run left " + f.getFileName();
                }
            }
            return null;
        } catch (Throwable t) { return "crash check failed"; } // cannot tell: the safe side
    }

    static boolean bool(String k, boolean def) { return Boolean.parseBoolean(System.getProperty(k, String.valueOf(def))); }

    static Path gameDir() {
        String g = System.getProperty("lads.boost.gameDir");
        if (g == null) g = System.getProperty("fabric.gameDir");
        if (g == null) g = gameDirOf(System.getProperty("sun.java.command", ""));
        return Paths.get(g != null ? g : System.getProperty("user.dir")).toAbsolutePath();
    }

    /** The command line comes unquoted, so a folder with a space ("C:\\Users\\Jane Doe\\...") runs up to the next option. */
    static String gameDirOf(String command) {
        int at = command.indexOf(" --gameDir ");
        if (at < 0) return null;
        String rest = command.substring(at + " --gameDir ".length());
        int end = rest.indexOf(" --");
        rest = (end < 0 ? rest : rest.substring(0, end)).trim();
        return rest.isEmpty() ? null : rest;
    }

    // ---------------------------------------------------------------- key
    /** Portable environment key: JVM version, salt, agent revision, {@code lads.*} properties and mixin config file contents (by basename). */
    static byte[] computeEnvKey(Path game) throws Exception {
        List<String> l = new ArrayList<>();
        l.add("jv=" + System.getProperty("java.version") + "|" + System.getProperty("java.vm.version"));
        l.add("salt=" + System.getProperty("lads.boost.salt", ""));
        l.add("agent=8"); // bump when cache semantics change
        for (String n : System.getProperties().stringPropertyNames()) { // mixin plugins read these
            if (n.startsWith("lads.") && !n.startsWith("lads.boost.") && !n.startsWith("lads.modsync.") && !n.equals("lads.modpack"))
                l.add("prop=" + n + "=" + System.getProperty(n));
        }
        Path cfg = game.resolve("config");
        if (Files.isDirectory(cfg)) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(cfg)) {
                for (Path f : ds) {
                    String n = f.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (Files.isRegularFile(f) && (n.endsWith("mixins.properties") || n.contains("mixin"))) {
                        l.add("cfg=" + n + "|" + hex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(f))));
                    }
                }
            }
        }
        Collections.sort(l);
        if (debug && perJar) writeDebugKey(l);
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        for (String s : l) { md.update(s.getBytes(StandardCharsets.UTF_8)); md.update((byte) '\n'); }
        return md.digest();
    }

    /** Legacy monolithic key used only when -Dlads.boost.perJar=false. */
    static byte[] computeLegacyKey(Path game) throws Exception {
        List<String> l = new ArrayList<>();
        l.add("env=" + hex(envKey));
        for (String e : System.getProperty("java.class.path", "").split(File.pathSeparator)) if (!e.isEmpty()) l.add("cp=" + fp(Paths.get(e)));
        for (String p : new String[] {"fabric.gameJarPath", "fabric.gameJarPath.client"}) {
            String v = System.getProperty(p);
            if (v != null) for (String e : v.split(File.pathSeparator)) l.add(p + "=" + fp(Paths.get(e)));
        }
        Set<Path> roots = new LinkedHashSet<>();
        String mods = System.getProperty("lads.boost.mods");
        roots.add(mods != null ? Paths.get(mods) : game.resolve("mods"));
        String mf = System.getProperty("fabric.modsFolder");
        if (mf != null) roots.add(Paths.get(mf));
        String am = System.getProperty("fabric.addMods");
        if (am != null) for (String e : am.split(File.pathSeparator)) if (!e.isEmpty()) roots.add(Paths.get(e));
        for (Path r : roots) walk(r, l, "mods=");
        Collections.sort(l);
        if (debug && !perJar) writeDebugKey(l);
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        for (String s : l) { md.update(s.getBytes(StandardCharsets.UTF_8)); md.update((byte) '\n'); }
        return md.digest();
    }

    private static void writeDebugKey(List<String> l) {
        try {
            Path kp = dir.resolve("key.txt");
            if (Files.exists(kp)) Files.move(kp, dir.resolve("key.prev.txt"), StandardCopyOption.REPLACE_EXISTING);
            Files.write(kp, l, StandardCharsets.UTF_8);
        } catch (Throwable ignored) { }
    }

    static void walk(Path r, List<String> out, String pre) throws IOException {
        if (Files.isRegularFile(r)) { out.add(pre + fp(r)); return; }
        if (!Files.isDirectory(r)) { out.add(pre + r.toAbsolutePath() + "|absent"); return; }
        Files.walkFileTree(r, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                out.add(pre + f.toAbsolutePath() + "|" + a.size() + "|" + a.lastModifiedTime().toMillis());
                return FileVisitResult.CONTINUE;
            }
        });
    }

    static String fp(Path p) {
        try {
            BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
            return p.toAbsolutePath().normalize() + "|" + a.size() + "|" + a.lastModifiedTime().toMillis();
        } catch (IOException e) { return p.toAbsolutePath().normalize() + "|absent"; }
    }

    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }

    // ---------------------------------------------------------------- load
    static RawIndex readRawIndex(Path baseDir) throws IOException {
        Path ip = baseDir.resolve("cache.idx");
        if (!Files.exists(ip)) return null;
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(Files.readAllBytes(ip)));
        if (in.readInt() != MAGIC) throw new IOException("bad magic");
        byte[] ek = new byte[32]; in.readFully(ek);
        boolean pj = in.readByte() != 0;
        byte[] lk = new byte[32]; in.readFully(lk);
        String file = in.readUTF();
        long dlen = in.readLong();
        if (file.contains("/") || file.contains("\\") || !file.startsWith("cache-")) throw new IOException("bad data file name " + file);
        Path dp = baseDir.resolve(file);
        if (!Files.exists(dp) || Files.size(dp) != dlen) throw new IOException("data length mismatch for " + file);
        JarManifest manifest = JarManifest.readFrom(in);
        int n = in.readInt();
        if (n < 0 || n > 2_000_000) throw new IOException("bad entry count " + n);
        List<RawEntry> entries = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            String nm = in.readUTF();
            long off = in.readInt() & 0xFFFFFFFFL;
            int len = in.readInt();
            long crc = in.readInt() & 0xFFFFFFFFL;
            if (len < 0 || off + len > dlen) throw new IOException("bad entry " + nm);
            entries.add(new RawEntry(nm, off, len, crc));
        }
        return new RawIndex(ek, pj, lk, file, dlen, manifest, entries);
    }

    /** Index check only (magic, key/manifest, data file name and length); data files are mapped, not read. */
    static String loadCache(Path game, boolean crashedLastRun) {
        RawIndex local = null;
        boolean localCorrupt = false;
        try {
            local = readRawIndex(dir);
        } catch (Throwable t) {
            localCorrupt = true;
            log("cache file unusable, rebuilding: " + t);
        }

        if (!perJar) {
            if (local == null) return localCorrupt ? "corrupt" : "empty";
            if (local.perJar || !Arrays.equals(local.envKey, envKey) || !Arrays.equals(local.legacyKey, legacyKey)) {
                return "stale";
            }
            try {
                use(dir, local, local.file);
                return "mapped";
            } catch (Throwable t) {
                cache = null; keyOk = false;
                log("cache file unusable, rebuilding: " + t);
                return "corrupt";
            }
        }

        // Per-jar mode: optionally inspect seedDir as well (unless last run crashed — reset once cleanly)
        RawIndex seed = null;
        if (!crashedLastRun && seedDir != null && !Files.exists(seedDir.resolve("pending"))) {
            try {
                seed = readRawIndex(seedDir);
            } catch (Throwable t) {
                log("seed cache unusable, ignoring: " + t);
            }
        }

        try {
            List<JarManifest> memos = new ArrayList<>(2);
            if (local != null && local.manifest != null) memos.add(local.manifest);
            if (seed != null && seed.manifest != null) memos.add(seed.manifest);
            currentManifest = JarManifest.scan(game, memos);
        } catch (Throwable t) {
            // Without the list of mods nobody can tell whether a cache still fits: no cache this run.
            cache = null; keyOk = false; cacheOn = false;
            log("jar list failed, cache off: " + t);
            return "no jar list";
        }

        if (usable(local)) {
            try {
                use(dir, local, local.file);
                needsRewrite = !local.manifest.sameMemo(currentManifest);
                return "mapped";
            } catch (Throwable t) {
                localCorrupt = true;
                log("cache file unusable, rebuilding: " + t);
            }
        }
        // Only the Lads jar changed (a client release): keep everything that jar cannot have touched.
        if (!localCorrupt && local != null && local.perJar && !local.entries.isEmpty() && Arrays.equals(local.envKey, envKey)) {
            try {
                Set<String> drop = Delta.plan(dir, local.manifest, currentManifest);
                if (drop != null) {
                    use(dir, local, local.file);
                    Cache c = cache;
                    Map<String, String[]> sup = new HashMap<>(c.idx.size() * 2);
                    for (String n : c.idx.keySet()) {
                        byte[] b = read(c, n);
                        String[] x = b == null ? null : Supers.of(b);
                        if (b == null) drop.add(n); else if (x != null) sup.put(n, x);
                    }
                    Delta.closure(drop, sup);
                    int all = c.idx.size();
                    c.idx.keySet().removeAll(drop);
                    repair.clear();
                    needsRewrite = true;
                    return "delta: Lads jar changed, kept " + c.idx.size() + " of " + all;
                }
            } catch (Throwable t) {
                cache = null; keyOk = false;
                log("delta reuse failed, rebuilding: " + t);
            }
        }
        if (usable(seed)) {
            try {
                use(seedDir, seed, null);
                needsRewrite = true;
                return "seeded(" + cache.idx.size() + ")";
            } catch (Throwable t) {
                log("seed data file unusable, ignoring: " + t);
            }
        }
        cache = null;
        keyOk = false;
        if (localCorrupt) return "corrupt";
        return local == null ? "empty" : "stale";
    }

    /** All or nothing: one changed jar can change the transformed bytes of any class. */
    static boolean usable(RawIndex r) {
        return r != null && r.perJar && !r.entries.isEmpty() && Arrays.equals(r.envKey, envKey) && r.manifest.sameContent(currentManifest);
    }

    /** @param ownFile name of the data file when it is this folder's own generation, null for a seed */
    static void use(Path from, RawIndex r, String ownFile) throws IOException {
        HashMap<String, Entry> m = new HashMap<>(r.entries.size() * 2 + 1);
        for (RawEntry re : r.entries) m.put(re.name, new Entry(re.off, re.len, re.crc));
        cache = new Cache(map(from.resolve(r.file), r.dlen), m, ownFile);
        keyOk = true;
    }

    static MappedByteBuffer map(Path p, long len) throws IOException {
        try (FileChannel ch = FileChannel.open(p, StandardOpenOption.READ)) { return ch.map(FileChannel.MapMode.READ_ONLY, 0, len); }
    }

    /** Data files of older generations: a mapped file cannot be deleted on Windows, so they go at the next start. */
    static void sweepDataFiles() {
        Cache c = cache;
        String active = c == null ? null : c.file;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "cache*.dat*")) {
            for (Path f : ds) if (active == null || !f.getFileName().toString().equals(active)) try { Files.deleteIfExists(f); } catch (IOException ignored) { }
        } catch (Throwable ignored) { }
    }

    static void loadOrder(boolean crashedLastRun) {
        if (tryLoadOrder(dir.resolve("order.txt"))) return;
        if (!crashedLastRun && perJar && seedDir != null && !Files.exists(seedDir.resolve("pending"))) {
            tryLoadOrder(seedDir.resolve("order.txt"));
        }
    }

    static boolean tryLoadOrder(Path p) {
        try {
            if (!Files.exists(p)) return false;
            List<String> ls = Files.readAllLines(p, StandardCharsets.UTF_8);
            if (ls.isEmpty() || !ls.get(0).equals("KEY " + keyHex)) return false;
            int from = 1;
            if (ls.size() > 1 && ls.get(1).startsWith("MIXINCFG ")) { mxExpect = Integer.parseInt(ls.get(1).substring(9).trim()); from = 2; }
            loadedOrder = new ArrayList<>(ls.subList(from, ls.size()));
            return true;
        } catch (Throwable t) { loadedOrder = null; log("order file unusable: " + t); return false; }
    }

    /** The cached bytes of one class, CRC-checked; null on a miss or a bad entry (then the original path runs and stores fresh bytes). */
    static byte[] read(Cache c, String name) {
        Entry e = c.idx.get(name);
        if (e == null) return null;
        byte[] b = new byte[e.len];
        c.buf.get((int) e.off, b, 0, b.length);
        CRC32 x = new CRC32(); x.update(b);
        if (x.getValue() != e.crc) {
            bad.increment();
            repair.add(name);
            if (badLogged.compareAndSet(false, true)) log("bad cache entry " + name + ", served by the original path");
            return null;
        }
        return b;
    }

    // ---------------------------------------------------------------- hooks
    public static byte[] lookup(Object delegate, String name, boolean init) {
        byte[] r = lookup0(delegate, name, init);
        if (r == null && init && !(delegate instanceof ClassLoader) && !(Thread.currentThread() instanceof PreloadThread)) origActive.incrementAndGet();
        return r;
    }

    private static byte[] lookup0(Object delegate, String name, boolean init) {
        if (disabled) return null;
        long s = System.nanoTime();
        try {
            if (preloadOn && name != null && !(Thread.currentThread() instanceof PreloadThread)) {
                if (trigger != null && !triggered.get()
                        && (early && init && !(delegate instanceof ClassLoader) || name.startsWith(trigger))
                        && triggered.compareAndSet(false, true)) {
                    order.add(MARK);
                    log("preload trigger: " + name);
                    startPreload(delegate, name);
                }
                if (seen.add(name)) order.add(name);
            }
            if (!init || !cacheOn || name == null) return null; // pre-transform phase: exactly as before
            if (eager && !eagerDone.get() && canTransform(delegate, name) && eagerDone.compareAndSet(false, true)) {
                misses.increment();
                log("first transform (original path): " + name);
                dbg("EAGER-ORIG " + name);
                return null;
            }
            Cache c = cache;
            byte[] b = c == null ? null : read(c, name);
            if (b != null && !mixinSettled(delegate)) {
                mxPending.increment();
                misses.increment();
                dbg("MIXIN-PENDING " + name);
                return null;
            }
            if (b != null) {
                hits.increment();
                dbg("HIT " + name);
                return b;
            }
            misses.increment();
            dbg("MISS " + name);
            return null;
        } catch (Throwable t) {
            fail("lookup", t);
            return null;
        } finally {
            lookupNs.add(System.nanoTime() - s);
        }
    }

    public static void store(Object delegate, String name, byte[] bytes, boolean init) {
        boolean outer = !init || delegate instanceof ClassLoader || Thread.currentThread() instanceof PreloadThread || origActive.decrementAndGet() <= 0;
        if (disabled || !init || !cacheOn || bytes == null || name == null) return;
        try {
            // An original transform has finished here: every config it saw is prepared.
            if (!mxPreloadOk && outer && mixinCount(delegate) >= mxExpect && mixinSettled(delegate)) mxPreloadOk = true;
            Cache c = cache;
            if (c != null && c.idx.containsKey(name) && !repair.contains(name)) return; // already cached (eager call): no rewrite
            if (refsGenerated(bytes)) { skipped.increment(); dbg("SKIP-GENERATED " + name); return; }
            fresh.putIfAbsent(name, bytes);
        } catch (Throwable t) { fail("store", t); }
    }

    // ---------------------------------------------------------------- RetroFuturaBootstrap (1.8.9 Forge)
    // LaunchClassLoader.findClass: raw bytes -> runTransformers (FML, Mixin, ...) -> runRfbTransformers (8to25, ...) -> define.
    // The patch wraps both: a hit in runTransformers returns the final bytes and makes the rfb step a no-op; a miss marks the
    // name so the rfb step stores its result. Nothing is served or stored before the trigger class (Main) has been loaded the
    // normal way: by then every tweaker has registered its transformers and Mixin is in its default phase.
    static volatile boolean armed;
    static final ThreadLocal<String> RFB = new ThreadLocal<>();

    public static byte[] rfbLookup(Object loader, String tname) {
        if (disabled || tname == null) { RFB.remove(); return null; }
        boolean init = armed;
        if (!init && trigger != null && tname.startsWith(trigger)) armed = true;
        byte[] c = lookup(loader, tname, init);
        if (c != null) RFB.set("H" + tname); else RFB.remove();
        return c;
    }

    /** After the original runTransformers returned (nested loads inside it have set and cleared their own marks). */
    public static void rfbPending(String tname) {
        if (!disabled && armed && tname != null) RFB.set("P" + tname); else RFB.remove();
    }

    /** 1 = cache hit, skip the rfb transformers; 2 = run them and store the result; 0 = run them, store nothing. */
    public static int rfbBefore(String tname) {
        String m = RFB.get();
        RFB.remove();
        if (m == null || tname == null || disabled || m.length() != tname.length() + 1 || !m.endsWith(tname)) return 0;
        return m.charAt(0) == 'H' ? 1 : 2;
    }

    /** Transformed bytes that reference a class generated at runtime (MixinExtras ref/generated/*) must not be replayed:
     *  the generator only runs while the class is being transformed, so a cache hit leaves the generated class undefined. */
    static boolean refsGenerated(byte[] b) { return has(b, GEN) || has(b, SYN) || has(b, ANON) || has(b, MD); }
    private static boolean has(byte[] b, byte[] p) {
        outer:
        for (int i = 0, n = b.length - p.length; i <= n; i++) {
            if (b[i] != p[0]) continue;
            for (int j = 1; j < p.length; j++) if (b[i + j] != p[j]) continue outer;
            return true;
        }
        return false;
    }
    /** Mixin's own runtime classes (ModifyArgs Args$N, ...) are numbered per run: a replay can name a different class. */
    static final byte[] SYN = "asm/synthetic/".getBytes(StandardCharsets.US_ASCII);
    /** Mixin names inner classes of a mixin "Target$Anonymous$<uuid>" (InnerClassGenerator.getUniqueReference). */
    static final byte[] ANON = "$Anonymous$".getBytes(StandardCharsets.US_ASCII);
    /** Merged private/@Unique members "name$<session hash>$<n>": a target and its mixin interface must come from one run. */
    static final byte[] MD = "_$md$".getBytes(StandardCharsets.US_ASCII);
    static final byte[] GEN = "/generated/".getBytes(StandardCharsets.US_ASCII);

    static boolean canTransform(Object d, String name) {
        try {
            if (!canTransformResolved) {
                synchronized (BoostHooks.class) {
                    if (!canTransformResolved) {
                        try {
                            MethodHandles.Lookup lk = MethodHandles.privateLookupIn(d.getClass(), MethodHandles.lookup());
                            canTransform = lk.findStatic(d.getClass(), "canTransformClass", MethodType.methodType(boolean.class, String.class));
                        } catch (Throwable t) { canTransform = null; }
                        canTransformResolved = true;
                    }
                }
            }
            return canTransform == null || (boolean) canTransform.invoke(name);
        } catch (Throwable t) { return true; }
    }

    // ---------------------------------------------------------------- preload
    static void startPreload(Object delegate, String triggerName) {
        List<String> all = loadedOrder;
        if (all == null) return;
        ClassLoader cl = knotLoader(delegate);
        if (cl == null) { log("preload skipped: no class loader"); return; }
        Cache c = cache;
        // Loaded (or being loaded by this thread's callers) before the trigger: a pre-load never has to load these.
        Set<String> before = new HashSet<>(seen);
        before.remove(triggerName);
        // Everything the recorded start loaded, in its order, wherever that start put its mark: what is not cached
        // (loaded before the transformers were up) or already loaded is left out.
        int m = all.indexOf(MARK);
        List<String> todo = new ArrayList<>();
        for (int i = cachedOnly || m < 0 ? 0 : m + 1; i < all.size(); i++) {
            String n = all.get(i);
            if (n.equals(MARK) || before.contains(n)) continue;
            if (cachedOnly && (c == null || !c.idx.containsKey(n))) continue;
            todo.add(n);
        }
        Map<String, Boolean> memo = new ConcurrentHashMap<>();
        long st = System.nanoTime();
        int nt = preloadThreads;
        for (int i = 0; i < nt; i++) {
            final int off = i;
            PreloadThread th = new PreloadThread(() -> {
                try {
                    // Nothing may load before Mixin prepared its configs (eager original call on the loading thread).
                    for (int w = 0; eager && !eagerDone.get() && !disabled && w < 60000; w++) Thread.sleep(1);
                    if (!eagerDone.get() && eager) { log("preload skipped: eager original call never came"); return; }
                    long ws = System.nanoTime();
                    // No original transform after the last config (all hits): accept a count that stayed settled for 200 ms.
                    for (int w = 0, steady = 0; !mxPreloadOk && !disabled && w < 60000; w++) {
                        Thread.sleep(1);
                        steady = origActive.get() <= 0 && mixinCount(delegate) >= mxExpect && mixinSettled(delegate) ? steady + 1 : 0;
                        if (steady >= 200) mxPreloadOk = true;
                    }
                    if (!mxPreloadOk) {
                        if (off == 0) log("preload skipped: mixin configs " + mixinCount(delegate) + " of " + mxExpect + " never settled, transforms in flight " + origActive.get());
                        return;
                    }
                    if (off == 0) mxWaitMs = (System.nanoTime() - ws) / 1_000_000;
                    for (int j = off; j < todo.size() && !disabled; j += nt) {
                        String n = todo.get(j);
                        // With several threads, a class whose supertypes would need the original transform path (Mixin, under its
                        // lock) is left to the main thread: a pre-load thread only ever defines cached bytes, so it never waits
                        // on the transformer while holding a class-loading lock the main thread needs.
                        if (cachedOnly && safeSupers && !safe(n, c, before, memo, 0)) { pUnsafe.incrementAndGet(); continue; }
                        // A config added after the wait: stop, the main thread loads the rest through the gate in lookup.
                        if (!mixinSettled(delegate)) { if (off == 0) log("preload stopped: a mixin config was added"); break; }
                        try { Class.forName(n, false, cl); pOk.incrementAndGet(); }
                        catch (Throwable t) { pFail.incrementAndGet(); dbg("PRELOAD-FAIL " + n + " " + t); }
                    }
                } catch (Throwable t) { fail("preload", t); }
                finally {
                    if (pDone.incrementAndGet() == nt)
                        log("preload done: tried=" + todo.size() + " ok=" + pOk + " failed=" + pFail + " unsafe=" + pUnsafe + " threads=" + nt + " mixinWaitMs=" + mxWaitMs + " ms=" + (System.nanoTime() - st) / 1_000_000);
                }
            }, "lads-boost-preload-" + i);
            th.start();
        }
    }

    static boolean safe(String n, Cache c, Set<String> before, Map<String, Boolean> memo, int depth) {
        if (n.startsWith("java.") || n.startsWith("javax.") || n.startsWith("jdk.") || n.startsWith("sun.") || n.startsWith("com.sun.")) return true;
        if (before.contains(n)) return true;
        Boolean k = memo.get(n);
        if (k != null) return k;
        boolean ok = false;
        if (depth < 64 && c != null && c.idx.containsKey(n)) {
            byte[] b = read(c, n);
            String[] sup = b == null ? null : Supers.of(b);
            if (sup != null) {
                ok = true;
                for (String s : sup) if (!safe(s, c, before, memo, depth + 1)) { ok = false; break; }
            }
        }
        memo.put(n, ok);
        return ok;
    }

    static volatile long mxWaitMs;

    static void resolveMixin(Object d) {
        synchronized (BoostHooks.class) {
            if (mxResolved) return;
            try {
                // Knot: Mixin sits next to the delegate on the app class path. RFB: the hook owner is the LaunchClassLoader.
                ClassLoader l = d instanceof ClassLoader ? (ClassLoader) d : d.getClass().getClassLoader();
                Class<?> m = Class.forName("org.spongepowered.asm.mixin.Mixins", false, l);
                MethodHandles.Lookup lk = MethodHandles.publicLookup();
                mxConfigs = lk.findStatic(m, "getConfigs", MethodType.methodType(Set.class));
                mxUnvisited = lk.findStatic(m, "getUnvisitedCount", MethodType.methodType(int.class));
            } catch (Throwable t) { mxConfigs = null; mxUnvisited = null; } // no Mixin: nothing to wait for
            mxResolved = true;
        }
    }

    /** Number of registered Mixin configs, -1 without Mixin (d == null: only if already resolved). */
    static int mixinCount(Object d) {
        if (!mxResolved) { if (d == null) return -1; resolveMixin(d); }
        MethodHandle h = mxConfigs;
        if (h == null) return -1;
        try { return ((Set<?>) h.invoke()).size(); } catch (Throwable t) { return -1; }
    }

    /** True when no registered Mixin config waits to be visited (or there is no Mixin). */
    static boolean mixinSettled(Object d) {
        if (!mxResolved) resolveMixin(d);
        if (mxConfigs == null) return true;
        try {
            int n = ((Set<?>) mxConfigs.invoke()).size();
            if (n == mxCleanSize) return true;
            if ((int) mxUnvisited.invoke() != 0) return false;
            mxCleanSize = n;
            return true;
        } catch (Throwable t) { return false; } // e.g. a config being added right now: take the original path
    }

    static ClassLoader knotLoader(Object d) {
        if (d instanceof ClassLoader) return (ClassLoader) d; // RFB: the hook's owner is the LaunchClassLoader itself
        try {
            if (!clFieldResolved) { clField = d.getClass().getDeclaredField("classLoader"); clField.setAccessible(true); clFieldResolved = true; }
            return (ClassLoader) clField.get(d);
        } catch (Throwable t) { return Thread.currentThread().getContextClassLoader(); }
    }

    // ---------------------------------------------------------------- finalize
    static synchronized void finish() {
        if (disabled || dir == null) return;
        long s = System.nanoTime();
        try {
            if (cacheOn && (!fresh.isEmpty() || needsRewrite)) writeCache();
            else if (cacheOn && perJar && cache != null && Delta.on && !Files.exists(dir.resolve(Delta.FILE))) Delta.write(dir, currentManifest); // cache of an older agent
            if (preloadOn && (loadedOrder == null || !Files.exists(dir.resolve("order.txt"))) && triggered.get()) {
                int osz = order.size();
                if (osz > lastWrittenOrder) { writeOrder(); lastWrittenOrder = osz; }
            }
            if (!finishedOnce) { finishedOnce = true; Files.deleteIfExists(dir.resolve("pending")); }
            ResIndex.finish();
            dbgFlush();
            Cache c = cache;
            log("final hits=" + hits + " misses=" + misses + " bad=" + bad + " stored=" + (c == null ? 0 : c.idx.size()) + " skippedGenerated=" + skipped + " lookupMs=" + lookupNs.sum() / 1_000_000
                    + " written=" + writtenBytes + " finishMs=" + (System.nanoTime() - s) / 1_000_000 + " mixinPending=" + mxPending);
        } catch (Throwable t) { fail("finish", t); }
    }

    /** Writes a new data generation (old entries copied from the map, fresh ones appended), points the index at it, maps it,
     *  and drops the fresh bytes from the heap. */
    static void writeCache() throws Exception {
        Cache old = keyOk ? cache : null;
        if (old == null && fresh.isEmpty()) { needsRewrite = false; return; }
        String file = "cache-" + System.currentTimeMillis() + ".dat";
        Path dt = dir.resolve(file + ".tmp"), it = dir.resolve("cache.idx.tmp");
        LinkedHashMap<String, Entry> ent = new LinkedHashMap<>();
        Map<String, byte[]> wrote = new HashMap<>(fresh);
        long pos = 0;
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(dt), 1 << 20)) {
            if (old != null) {
                byte[] buf = new byte[1 << 16];
                for (Map.Entry<String, Entry> e : old.idx.entrySet()) {
                    if (wrote.containsKey(e.getKey())) continue;
                    Entry v = e.getValue();
                    if (buf.length < v.len) buf = new byte[v.len];
                    old.buf.get((int) v.off, buf, 0, v.len);
                    out.write(buf, 0, v.len);
                    ent.put(e.getKey(), new Entry(pos, v.len, v.crc));
                    pos += v.len;
                }
            }
            CRC32 crc = new CRC32();
            for (Map.Entry<String, byte[]> e : wrote.entrySet()) {
                byte[] b = e.getValue();
                crc.reset(); crc.update(b);
                out.write(b);
                ent.put(e.getKey(), new Entry(pos, b.length, crc.getValue()));
                pos += b.length;
            }
        }
        if (pos > 0xFFFFFFFFL) throw new IOException("cache too large");
        JarManifest mfToWrite = (perJar && currentManifest != null) ? currentManifest : new JarManifest(Collections.emptyList());
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(it)))) {
            o.writeInt(MAGIC);
            o.write(envKey, 0, 32);
            o.writeByte(perJar ? 1 : 0);
            o.write(legacyKey, 0, 32);
            o.writeUTF(file);
            o.writeLong(pos);
            mfToWrite.writeTo(o);
            o.writeInt(ent.size());
            for (Map.Entry<String, Entry> e : ent.entrySet()) {
                Entry v = e.getValue();
                o.writeUTF(e.getKey());
                o.writeInt((int) v.off);
                o.writeInt(v.len);
                o.writeInt((int) v.crc);
            }
        }
        Path dp = dir.resolve(file);
        Files.move(dt, dp, StandardCopyOption.ATOMIC_MOVE);
        // Before the index: an owned.bin that is newer than the index names jars the index does not have, which reads as "cold".
        if (perJar) Delta.write(dir, currentManifest);
        Files.move(it, dir.resolve("cache.idx"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        cache = new Cache(map(dp, pos), ent, file);
        keyOk = true;
        needsRewrite = false;
        for (Map.Entry<String, byte[]> e : wrote.entrySet()) fresh.remove(e.getKey(), e.getValue());
        if (old != null && old.file != null) try { Files.deleteIfExists(dir.resolve(old.file)); } catch (IOException ignored) { } // Windows: still mapped, swept next start
        writtenBytes = pos;
    }

    static void writeOrder() throws IOException {
        List<String> l = new ArrayList<>(); l.add("KEY " + keyHex);
        int n = mixinCount(null);
        if (n >= 0) l.add("MIXINCFG " + n);
        l.addAll(order);
        Path t = dir.resolve("order.txt.tmp");
        Files.write(t, l, StandardCharsets.UTF_8);
        Files.move(t, dir.resolve("order.txt"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    // ---------------------------------------------------------------- util
    static void fail(String where, Throwable t) {
        disabled = true;
        if (failLogged.compareAndSet(false, true)) {
            log("DISABLED after error in " + where + ": " + t);
            try { t.printStackTrace(ERR); } catch (Throwable ignored) { }
        }
    }

    static void log(String s) {
        ERR.println(P + s);
        Writer w = logFile;
        if (w != null) try { synchronized (w) { w.write("+" + sinceStart() + "ms " + s + "\n"); w.flush(); } } catch (Throwable ignored) { }
    }

    // The game's stderr is not kept for every launch (modpack launches do not redirect it): the same lines, with the time
    // since the JVM started, go to boost.log in the data dir.
    static volatile Writer logFile;
    static final long JVM_START = jvmStart();

    static long jvmStart() {
        try { return ProcessHandle.current().info().startInstant().map(java.time.Instant::toEpochMilli).orElseGet(System::currentTimeMillis); }
        catch (Throwable t) { return System.currentTimeMillis(); }
    }

    static long sinceStart() { return System.currentTimeMillis() - JVM_START; }

    static void openLogFile() {
        try {
            Path f = dir.resolve("boost.log");
            if (Files.exists(f) && Files.size(f) > 256 * 1024) { // keep the tail
                byte[] b = Files.readAllBytes(f);
                Files.write(f, Arrays.copyOfRange(b, b.length - 64 * 1024, b.length));
            }
            Writer w = Files.newBufferedWriter(f, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            w.write("--- " + java.time.Instant.now() + "\n");
            logFile = w;
        } catch (Throwable ignored) { }
    }

    static void dbg(String s) {
        BufferedWriter w = dbg;
        if (w == null) return;
        try { synchronized (w) { w.write(s); w.newLine(); } } catch (Throwable ignored) { }
    }

    static void dbgFlush() { BufferedWriter w = dbg; if (w != null) try { synchronized (w) { w.flush(); } } catch (Throwable ignored) { } }
}
