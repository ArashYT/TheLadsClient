package lads.boost;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.*;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Per-jar manifest and conservative mixin-dependency analyzer for TheLadsBoost (LBC4).
 *
 * <p>Identifies jars by portable content identity ({@code logicalName}, {@code size}, {@code sha256})
 * while keeping {@code (absPath, size, mtime)} as a local fast-path memo so warm starts hash zero bytes
 * and seeded caches from another directory still match by content.</p>
 */
final class JarManifest {
    static final int FLAG_GLOBAL = 1;
    static final int FLAG_HAS_MIXINS = 2;
    static final int FLAG_TOUCHES_MC = 4;
    static final int FLAG_WILDCARD = 8;

    static final int JAR_ID_UNKNOWN = -1;
    static final int JAR_ID_MC_VIRTUAL = -2;

    private static final byte[] ZERO_HASH = new byte[32];
    private static final Pattern MOD_ID_PAT = Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern PACKAGE_PAT = Pattern.compile("\"package\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern MIXIN_DESC_PAT = Pattern.compile("Lorg/spongepowered/asm/mixin/Mixin;");
    private static final Pattern PROCESSED_MOD_HASH_PAT = Pattern.compile("-[0-9a-f]{16}\\.jar$");

    static final class JarInfo {
        final int id;
        final String logicalName;
        final String absPath;
        final long size;
        final long mtime;
        final byte[] sha256;
        final int flags;
        final byte[] mixinSig;
        final List<String> extraTargets;

        JarInfo(int id, String logicalName, String absPath, long size, long mtime,
                byte[] sha256, int flags, byte[] mixinSig, List<String> extraTargets) {
            this.id = id;
            this.logicalName = logicalName;
            this.absPath = absPath;
            this.size = size;
            this.mtime = mtime;
            this.sha256 = sha256;
            this.flags = flags;
            this.mixinSig = mixinSig;
            this.extraTargets = extraTargets;
        }

        boolean isGlobal() { return (flags & FLAG_GLOBAL) != 0; }
        boolean hasMixins() { return (flags & FLAG_HAS_MIXINS) != 0; }
        boolean touchesMc() { return (flags & FLAG_TOUCHES_MC) != 0; }
        boolean isWildcard() { return (flags & FLAG_WILDCARD) != 0; }

        boolean mixinMetadataEquals(JarInfo o) {
            return hasMixins() == o.hasMixins()
                    && touchesMc() == o.touchesMc()
                    && isWildcard() == o.isWildcard()
                    && Arrays.equals(mixinSig, o.mixinSig)
                    && extraTargets.equals(o.extraTargets);
        }
    }

    static final class Diff {
        final boolean fullInvalidation;
        final boolean anyChanged;
        final boolean mtimeMemoRefreshed;
        final int[] oldToNewId;
        final boolean[] oldHasMixins;
        final int currentGameJarId;
        final boolean dropMc;
        final Set<String> dropPrefixes;
        final int changedCount;
        final int keptJarCount;

        Diff(boolean fullInvalidation, boolean anyChanged, boolean mtimeMemoRefreshed,
             int[] oldToNewId, boolean[] oldHasMixins, int currentGameJarId,
             boolean dropMc, Set<String> dropPrefixes,
             int changedCount, int keptJarCount) {
            this.fullInvalidation = fullInvalidation;
            this.anyChanged = anyChanged;
            this.mtimeMemoRefreshed = mtimeMemoRefreshed;
            this.oldToNewId = oldToNewId;
            this.oldHasMixins = oldHasMixins;
            this.currentGameJarId = currentGameJarId;
            this.dropMc = dropMc;
            this.dropPrefixes = dropPrefixes;
            this.changedCount = changedCount;
            this.keptJarCount = keptJarCount;
        }

        boolean shouldDrop(String className, int oldJarId) {
            if (fullInvalidation) return true;
            if (oldJarId == JAR_ID_MC_VIRTUAL) return dropMc;
            if (oldJarId < 0) return anyChanged;
            if (oldJarId >= oldToNewId.length || oldToNewId[oldJarId] < 0) return true;
            if (dropMc) {
                // SpongeMixin decorates @Accessor/@Invoker/@Unique methods with session-order counters
                // (_$md$<hash>$<n>); when MC targets are invalidated, drop mixin-bearing jars together
                // so targets and mixin interfaces never come from different JVM sessions.
                if (isMcClass(className) || oldHasMixins[oldJarId]) return true;
            }
            for (String p : dropPrefixes) {
                if (className.equals(p) || className.startsWith(p + ".") || className.startsWith(p + "$")) return true;
            }
            return false;
        }

        boolean isMixinSessionEntry(String className, int oldJarId) {
            if (oldJarId == JAR_ID_MC_VIRTUAL || isMcClass(className)) return true;
            return oldJarId >= 0 && oldJarId < oldHasMixins.length && oldHasMixins[oldJarId];
        }

        int remapJarId(int oldJarId) {
            if (oldJarId == JAR_ID_MC_VIRTUAL) {
                return currentGameJarId >= 0 ? currentGameJarId : JAR_ID_MC_VIRTUAL;
            }
            if (oldJarId < 0 || oldJarId >= oldToNewId.length) return JAR_ID_UNKNOWN;
            return oldToNewId[oldJarId];
        }
    }

    final List<JarInfo> jars;
    final Map<String, Integer> pathToId;
    final int gameJarId;
    private final ConcurrentHashMap<String, Integer> dynamicPathToId = new ConcurrentHashMap<>();
    private volatile boolean nestedIndexBuilt;
    private Map<String, Integer> nestedStemToParentId;
    private Map<String, Integer> nestedModIdToParentId;

    JarManifest(List<JarInfo> jars) {
        this.jars = jars;
        this.pathToId = new HashMap<>(jars.size() * 4 + 1);
        int gId = -1;
        for (JarInfo j : jars) {
            if (j.absPath != null && !j.absPath.isEmpty()) {
                String nk = normPathKey(j.absPath);
                pathToId.put(nk, j.id);
                try {
                    Path p = Paths.get(j.absPath);
                    if (Files.exists(p)) {
                        String rk = normPathKey(p.toRealPath().toString());
                        if (!rk.equals(nk)) pathToId.putIfAbsent(rk, j.id);
                    }
                } catch (Throwable ignored) { }
            }
            if (gId < 0 && j.logicalName.startsWith("GAME:")) gId = j.id;
        }
        this.gameJarId = gId;
    }

    static boolean isMcClass(String name) {
        return name.startsWith("net.minecraft.") || name.startsWith("com.mojang.");
    }

    static String normPathKey(String p) {
        String s = p.replace('\\', '/');
        return File.separatorChar == '\\' ? s.toLowerCase(Locale.ROOT) : s;
    }

    /** Resolves which jar in this manifest provided the raw .class resource for {@code name}, or -1 if unknown. */
    int resolveJarId(ClassLoader loader, String className) {
        if (loader != null && className != null) {
            try {
                URL u = loader.getResource(className.replace('.', '/') + ".class");
                if (u != null) {
                    Integer id = matchUrl(u);
                    if (id != null) return id;
                }
            } catch (Throwable ignored) { }
        }
        if (className != null && isMcClass(className)) {
            return gameJarId >= 0 ? gameJarId : JAR_ID_MC_VIRTUAL;
        }
        return JAR_ID_UNKNOWN;
    }

    private Integer matchUrl(URL u) {
        try {
            String proto = u.getProtocol();
            if ("jar".equals(proto)) {
                String spec = u.getPath();
                int bang = spec.indexOf("!/");
                if (bang > 0) {
                    String outer = spec.substring(0, bang);
                    if (outer.startsWith("file:")) {
                        Path p = Paths.get(new URI(outer)).toAbsolutePath().normalize();
                        return lookupJarPath(p);
                    }
                }
            } else if ("file".equals(proto)) {
                Path p = Paths.get(u.toURI()).toAbsolutePath().normalize();
                String key = normPathKey(p.toString());
                Integer exact = pathToId.get(key);
                if (exact != null) return exact;
                for (JarInfo j : jars) {
                    if (j.logicalName.startsWith("DIR:") && !j.absPath.isEmpty()) {
                        String dk = normPathKey(j.absPath);
                        if (!dk.endsWith("/")) dk += "/";
                        if (key.startsWith(dk)) return j.id;
                    }
                }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private Integer lookupJarPath(Path p) {
        String key = normPathKey(p.toString());
        Integer id = pathToId.get(key);
        if (id != null) return id;
        Integer cached = dynamicPathToId.get(key);
        if (cached != null) return cached >= 0 ? cached : null;

        int resolved = -1;
        try {
            if (Files.exists(p)) {
                String realKey = normPathKey(p.toRealPath().toString());
                Integer rid = pathToId.get(realKey);
                if (rid != null) resolved = rid;
            }
        } catch (Throwable ignored) { }

        if (resolved < 0 && key.contains("/.fabric/processedmods/")) {
            resolved = resolveProcessedModJar(p);
        }
        dynamicPathToId.put(key, resolved);
        return resolved >= 0 ? resolved : null;
    }

    private int resolveProcessedModJar(Path processedJar) {
        ensureNestedIndex();
        String fname = processedJar.getFileName() == null ? "" : processedJar.getFileName().toString().toLowerCase(Locale.ROOT);
        String stem = PROCESSED_MOD_HASH_PAT.matcher(fname).replaceFirst("");
        if (stem.endsWith(".jar")) stem = stem.substring(0, stem.length() - 4);
        Integer byStem = nestedStemToParentId.get(stem);
        if (byStem != null) return byStem;
        // Fallback: read fabric.mod.json / quilt.mod.json modId from the extracted JiJ jar
        String modId = readModIdFromZip(processedJar);
        if (modId != null) {
            Integer byId = nestedModIdToParentId.get(modId.toLowerCase(Locale.ROOT));
            if (byId != null) return byId;
        }
        return -1;
    }

    private void ensureNestedIndex() {
        if (nestedIndexBuilt) return;
        synchronized (this) {
            if (nestedIndexBuilt) return;
            Map<String, Integer> byStem = new HashMap<>();
            Map<String, Integer> byModId = new HashMap<>();
            for (JarInfo j : jars) {
                if (!j.logicalName.startsWith("MOD:") || j.absPath == null || j.absPath.isEmpty()) continue;
                Path p = Paths.get(j.absPath);
                if (!Files.isRegularFile(p)) continue;
                try (ZipFile zf = new ZipFile(p.toFile(), StandardCharsets.UTF_8)) {
                    Enumeration<? extends ZipEntry> en = zf.entries();
                    while (en.hasMoreElements()) {
                        ZipEntry ze = en.nextElement();
                        if (ze.isDirectory()) continue;
                        String n = ze.getName();
                        String l = n.toLowerCase(Locale.ROOT);
                        if (!l.startsWith("meta-inf/jars/") || !l.endsWith(".jar")) continue;
                        String base = l.substring("meta-inf/jars/".length(), l.length() - 4);
                        int slash = base.lastIndexOf('/');
                        if (slash >= 0) base = base.substring(slash + 1);
                        byStem.putIfAbsent(base, j.id);
                        // Fabric Loader truncates long processedMod stems to 32-char prefix + 11-char suffix
                        if (base.length() > 43) {
                            String trunc = base.substring(0, 32) + base.substring(base.length() - 11);
                            byStem.putIfAbsent(trunc, j.id);
                        }
                        String nModId = readNestedModId(zf, ze);
                        if (nModId != null) byModId.putIfAbsent(nModId.toLowerCase(Locale.ROOT), j.id);
                    }
                } catch (Throwable ignored) { }
            }
            this.nestedStemToParentId = byStem;
            this.nestedModIdToParentId = byModId;
            this.nestedIndexBuilt = true;
        }
    }

    private static String readModIdFromZip(Path zipPath) {
        try (ZipFile zf = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
            ZipEntry ze = zf.getEntry("fabric.mod.json");
            if (ze == null) ze = zf.getEntry("quilt.mod.json");
            if (ze == null) return null;
            Matcher m = MOD_ID_PAT.matcher(new String(readAll(zf, ze), StandardCharsets.UTF_8));
            return m.find() ? m.group(1) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String readNestedModId(ZipFile outer, ZipEntry nestedEntry) {
        try (ZipInputStream zis = new ZipInputStream(outer.getInputStream(nestedEntry))) {
            ZipEntry ze;
            while ((ze = zis.getNextEntry()) != null) {
                if (ze.isDirectory()) continue;
                String l = ze.getName().toLowerCase(Locale.ROOT);
                if (l.equals("fabric.mod.json") || l.equals("quilt.mod.json")) {
                    Matcher m = MOD_ID_PAT.matcher(new String(readStream(zis), StandardCharsets.UTF_8));
                    return m.find() ? m.group(1) : null;
                }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    /** Scans the active launch classpath, game jars, and mod jars, reusing SHA-256/mixin metadata from {@code memoSources} when (absPath, size, mtime) match. */
    static JarManifest scan(Path game, List<JarManifest> memoSources) throws Exception {
        Map<String, JarInfo> memoByPath = new HashMap<>();
        if (memoSources != null) {
            for (JarManifest m : memoSources) {
                if (m == null) continue;
                for (JarInfo j : m.jars) {
                    if (j.absPath != null && !j.absPath.isEmpty()) {
                        memoByPath.putIfAbsent(normPathKey(j.absPath), j);
                    }
                }
            }
        }

        // Ordered, deduplicated map: normalized absPath -> (kind, Path)
        LinkedHashMap<String, Object[]> found = new LinkedHashMap<>();
        addPathList(found, System.getProperty("java.class.path", ""), "CP");
        for (String prop : new String[] {"fabric.gameJarPath", "fabric.gameJarPath.client"}) {
            String v = System.getProperty(prop);
            if (v != null) addPathList(found, v, "GAME");
        }
        Set<Path> modRoots = new LinkedHashSet<>();
        String mods = System.getProperty("lads.boost.mods");
        modRoots.add(mods != null ? Paths.get(mods) : game.resolve("mods"));
        String mf = System.getProperty("fabric.modsFolder");
        if (mf != null) modRoots.add(Paths.get(mf));
        String am = System.getProperty("fabric.addMods");
        if (am != null) {
            for (String e : am.split(File.pathSeparator)) if (!e.isEmpty()) modRoots.add(Paths.get(e));
        }
        for (Path r : modRoots) collectRoot(found, r, "MOD");

        // Sort deterministically by normalized path so jarIds are stable across runs
        List<Map.Entry<String, Object[]>> entries = new ArrayList<>(found.entrySet());
        entries.sort(Comparator.comparing(Map.Entry::getKey));

        List<JarInfo> list = new ArrayList<>(entries.size());
        int id = 0;
        for (Map.Entry<String, Object[]> en : entries) {
            String kind = (String) en.getValue()[0];
            Path p = (Path) en.getValue()[1];
            JarInfo info = inspectEntry(id, kind, p, memoByPath.get(en.getKey()));
            if (info != null) {
                list.add(info);
                id++;
            }
        }
        return new JarManifest(list);
    }

    private static void addPathList(Map<String, Object[]> out, String raw, String kind) throws IOException {
        if (raw == null || raw.isEmpty()) return;
        for (String e : raw.split(File.pathSeparator)) {
            if (e.isEmpty()) continue;
            Path p = Paths.get(e).toAbsolutePath().normalize();
            if (!Files.exists(p)) continue;
            String effKind = ("CP".equals(kind) && isVersionGameJar(p)) ? "GAME" : kind;
            String k = normPathKey(p.toString());
            // GAME takes priority over CP if the same jar appears on both
            Object[] prev = out.get(k);
            if (prev == null || ("CP".equals(prev[0]) && !"CP".equals(effKind))) {
                out.put(k, new Object[] {effKind, p});
            }
        }
    }

    private static boolean isVersionGameJar(Path p) {
        String fname = p.getFileName() == null ? "" : p.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!fname.endsWith(".jar")) return false;
        Path parent = p.getParent();
        if (parent == null) return false;
        Path grand = parent.getParent();
        if (grand == null || grand.getFileName() == null) return false;
        return "versions".equalsIgnoreCase(grand.getFileName().toString());
    }

    private static void collectRoot(Map<String, Object[]> out, Path r, String kind) throws IOException {
        if (!Files.exists(r)) return;
        Path norm = r.toAbsolutePath().normalize();
        if (Files.isRegularFile(norm)) {
            out.put(normPathKey(norm.toString()), new Object[] {kind, norm});
            return;
        }
        if (!Files.isDirectory(norm)) return;
        Files.walkFileTree(norm, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                Path fn = f.toAbsolutePath().normalize();
                out.put(normPathKey(fn.toString()), new Object[] {kind, fn});
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static JarInfo inspectEntry(int id, String kind, Path p, JarInfo memo) throws Exception {
        BasicFileAttributes attrs;
        try {
            attrs = Files.readAttributes(p, BasicFileAttributes.class);
        } catch (IOException e) {
            return null;
        }
        String abs = p.toAbsolutePath().normalize().toString();
        if (attrs.isDirectory()) {
            // Classpath directory (e.g. dev/selftest classes dir): hash its file listing
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            List<String> files = new ArrayList<>();
            Files.walkFileTree(p, new SimpleFileVisitor<Path>() {
                @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                    files.add(p.relativize(f).toString().replace('\\', '/') + "|" + a.size() + "|" + a.lastModifiedTime().toMillis());
                    return FileVisitResult.CONTINUE;
                }
            });
            Collections.sort(files);
            for (String s : files) { md.update(s.getBytes(StandardCharsets.UTF_8)); md.update((byte) '\n'); }
            String name = "DIR:" + (p.getFileName() == null ? "root" : p.getFileName().toString());
            return new JarInfo(id, name, abs, files.size(), attrs.lastModifiedTime().toMillis(),
                    md.digest(), 0, ZERO_HASH, Collections.emptyList());
        }

        long size = attrs.size();
        long mtime = attrs.lastModifiedTime().toMillis();
        if (memo != null && memo.size == size && memo.mtime == mtime && abs.equalsIgnoreCase(memo.absPath)
                && memo.logicalName.startsWith(kind + ":")) {
            return new JarInfo(id, memo.logicalName, abs, size, mtime,
                    memo.sha256, memo.flags, memo.mixinSig, memo.extraTargets);
        }

        byte[] sha = sha256File(p);
        String fname = p.getFileName() == null ? abs : p.getFileName().toString();
        String lower = fname.toLowerCase(Locale.ROOT);
        boolean global = "GAME".equals(kind) || ("CP".equals(kind) && isGlobalTransformerJar(lower));
        int flags = global ? FLAG_GLOBAL : 0;
        String logicalName = kind + ":" + fname;
        byte[] mixinSig = ZERO_HASH;
        List<String> extraTargets = Collections.emptyList();

        if (lower.endsWith(".jar") || lower.endsWith(".zip")) {
            JarInspection ins = inspectZip(p, kind);
            if (ins.modId != null && !ins.modId.isEmpty() && "MOD".equals(kind)) {
                logicalName = "MOD:" + ins.modId;
            }
            flags |= ins.flags;
            mixinSig = ins.mixinSig;
            extraTargets = ins.extraTargets;
        }
        return new JarInfo(id, logicalName, abs, size, mtime, sha, flags, mixinSig, extraTargets);
    }

    private static boolean isGlobalTransformerJar(String lower) {
        return lower.contains("fabric-loader")
                || lower.contains("sponge-mixin")
                || lower.contains("mixinextras")
                || lower.startsWith("asm-")
                || lower.equals("asm.jar")
                || lower.contains("retrofuturabootstrap")
                || lower.contains("launchwrapper")
                || lower.contains("lads-boost")
                || lower.contains("intermediary");
    }

    private static byte[] sha256File(Path p) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[65536];
        try (InputStream in = Files.newInputStream(p)) {
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        return md.digest();
    }

    private static final class JarInspection {
        String modId;
        int flags;
        byte[] mixinSig = ZERO_HASH;
        List<String> extraTargets = Collections.emptyList();
    }

    private static JarInspection inspectZip(Path p, String kind) {
        JarInspection res = new JarInspection();
        try (ZipFile zf = new ZipFile(p.toFile(), StandardCharsets.UTF_8)) {
            TreeMap<String, byte[]> sigParts = new TreeMap<>();
            Set<String> mixinPkgPrefixes = new HashSet<>();
            Set<String> extraTargets = new TreeSet<>();
            boolean hasMixins = false;
            boolean touchesMc = false;
            boolean wildcard = false;
            List<ZipEntry> nestedJars = new ArrayList<>();

            Enumeration<? extends ZipEntry> en = zf.entries();
            List<ZipEntry> allEntries = new ArrayList<>();
            while (en.hasMoreElements()) allEntries.add(en.nextElement());

            // Pass 1: metadata, mixin configs, access wideners, manifest
            for (ZipEntry ze : allEntries) {
                if (ze.isDirectory()) continue;
                String name = ze.getName();
                String lower = name.toLowerCase(Locale.ROOT);
                if (lower.equals("fabric.mod.json") || lower.equals("quilt.mod.json")) {
                    byte[] b = readAll(zf, ze);
                    String txt = new String(b, StandardCharsets.UTF_8);
                    if (res.modId == null) {
                        Matcher m = MOD_ID_PAT.matcher(txt);
                        if (m.find()) res.modId = m.group(1);
                    }
                    if (txt.contains("\"mixins\"") || txt.contains("\"accessWidener\"")) {
                        hasMixins = true;
                        sigParts.put(name, b);
                    }
                } else if (lower.equals("meta-inf/manifest.mf")) {
                    byte[] b = readAll(zf, ze);
                    String txt = new String(b, StandardCharsets.UTF_8);
                    if (txt.contains("MixinConfigs") || txt.contains("FMLCorePlugin") || txt.contains("TweakClass")) {
                        hasMixins = true;
                        if (txt.contains("FMLCorePlugin") || txt.contains("TweakClass")) wildcard = true;
                        sigParts.put(name, b);
                    }
                } else if (lower.endsWith(".accesswidener") || lower.endsWith("_at.cfg")) {
                    byte[] b = readAll(zf, ze);
                    hasMixins = true;
                    sigParts.put(name, b);
                    if (lower.endsWith(".accesswidener")) {
                        parseAccessWidener(new String(b, StandardCharsets.UTF_8), extraTargets);
                        if (extraTargets.remove("__MC__")) touchesMc = true;
                    } else {
                        wildcard = true;
                    }
                } else if (isMixinJsonName(lower)) {
                    byte[] b = readAll(zf, ze);
                    hasMixins = true;
                    sigParts.put(name, b);
                    String txt = new String(b, StandardCharsets.UTF_8);
                    Matcher pm = PACKAGE_PAT.matcher(txt);
                    if (pm.find()) {
                        String pkg = pm.group(1).replace('.', '/');
                        if (!pkg.isEmpty()) mixinPkgPrefixes.add(pkg.endsWith("/") ? pkg : pkg + "/");
                    } else {
                        wildcard = true;
                    }
                } else if (lower.startsWith("meta-inf/jars/") && lower.endsWith(".jar")) {
                    nestedJars.add(ze);
                }
            }

            // Pass 2: mixin class files (under declared mixin packages, or any class containing /mixin/ when hasMixins)
            if (hasMixins) {
                for (ZipEntry ze : allEntries) {
                    if (ze.isDirectory()) continue;
                    String name = ze.getName();
                    if (!name.endsWith(".class")) continue;
                    boolean inMixinPkg = false;
                    for (String pref : mixinPkgPrefixes) {
                        if (name.startsWith(pref)) { inMixinPkg = true; break; }
                    }
                    if (!inMixinPkg && !name.toLowerCase(Locale.ROOT).contains("/mixin/")) continue;
                    byte[] b = readAll(zf, ze);
                    sigParts.put(name, b);
                    int[] tf = {0}; // bit 0: touchesMc, bit 1: wildcard
                    parseMixinClassTargets(b, extraTargets, tf);
                    if ((tf[0] & 1) != 0) touchesMc = true;
                    if ((tf[0] & 2) != 0) wildcard = true;
                }
            }

            // Pass 3: nested JiJ jars
            for (ZipEntry nje : nestedJars) {
                byte[] nb = readAll(zf, nje);
                boolean[] nf = {false, false, false}; // hasMixins, touchesMc, wildcard
                inspectNestedZip(nje.getName(), nb, sigParts, extraTargets, nf);
                if (nf[0]) hasMixins = true;
                if (nf[1]) touchesMc = true;
                if (nf[2]) wildcard = true;
            }

            if (hasMixins) {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                for (Map.Entry<String, byte[]> e : sigParts.entrySet()) {
                    md.update(e.getKey().getBytes(StandardCharsets.UTF_8));
                    md.update((byte) 0);
                    md.update(e.getValue());
                    md.update((byte) 0);
                }
                res.mixinSig = md.digest();
                res.flags |= FLAG_HAS_MIXINS;
                if (touchesMc) res.flags |= FLAG_TOUCHES_MC;
                if (wildcard) res.flags |= FLAG_WILDCARD;
                res.extraTargets = extraTargets.isEmpty() ? Collections.emptyList() : new ArrayList<>(extraTargets);
            }
        } catch (Throwable ignored) {
            // Non-zip or malformed file: treat as plain non-mixin artifact (still covered by full-file SHA-256).
        }
        return res;
    }

    private static void inspectNestedZip(String outerName, byte[] zipBytes,
                                         TreeMap<String, byte[]> sigParts,
                                         Set<String> extraTargets, boolean[] nf) {
        try {
            Map<String, byte[]> entries = new LinkedHashMap<>();
            try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
                ZipEntry ze;
                while ((ze = zis.getNextEntry()) != null) {
                    if (ze.isDirectory()) continue;
                    String n = ze.getName();
                    String l = n.toLowerCase(Locale.ROOT);
                    if (l.equals("fabric.mod.json") || l.equals("quilt.mod.json")
                            || l.endsWith(".accesswidener") || l.endsWith("_at.cfg")
                            || isMixinJsonName(l) || (l.endsWith(".class") && l.contains("/mixin/"))
                            || l.equals("meta-inf/manifest.mf")) {
                        entries.put(n, readStream(zis));
                    }
                }
            }
            Set<String> mixinPkgs = new HashSet<>();
            boolean localMixins = false;
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                String n = e.getKey();
                String l = n.toLowerCase(Locale.ROOT);
                byte[] b = e.getValue();
                if (l.equals("fabric.mod.json") || l.equals("quilt.mod.json")) {
                    String txt = new String(b, StandardCharsets.UTF_8);
                    if (txt.contains("\"mixins\"") || txt.contains("\"accessWidener\"")) {
                        localMixins = true;
                        sigParts.put(outerName + "!" + n, b);
                    }
                } else if (l.endsWith(".accesswidener")) {
                    localMixins = true;
                    sigParts.put(outerName + "!" + n, b);
                    parseAccessWidener(new String(b, StandardCharsets.UTF_8), extraTargets);
                    if (extraTargets.remove("__MC__")) nf[1] = true;
                } else if (l.endsWith("_at.cfg")) {
                    localMixins = true;
                    nf[2] = true;
                    sigParts.put(outerName + "!" + n, b);
                } else if (isMixinJsonName(l)) {
                    localMixins = true;
                    sigParts.put(outerName + "!" + n, b);
                    Matcher pm = PACKAGE_PAT.matcher(new String(b, StandardCharsets.UTF_8));
                    if (pm.find()) {
                        String pkg = pm.group(1).replace('.', '/');
                        if (!pkg.isEmpty()) mixinPkgs.add(pkg.endsWith("/") ? pkg : pkg + "/");
                    } else {
                        nf[2] = true;
                    }
                }
            }
            if (localMixins) {
                nf[0] = true;
                // Second pass on nested zip if any mixinPkg wasn't captured under /mixin/
                try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
                    ZipEntry ze;
                    while ((ze = zis.getNextEntry()) != null) {
                        if (ze.isDirectory()) continue;
                        String n = ze.getName();
                        if (!n.endsWith(".class")) continue;
                        boolean match = n.toLowerCase(Locale.ROOT).contains("/mixin/");
                        if (!match) {
                            for (String pref : mixinPkgs) if (n.startsWith(pref)) { match = true; break; }
                        }
                        if (!match) continue;
                        byte[] b = readStream(zis);
                        sigParts.put(outerName + "!" + n, b);
                        int[] tf = {0};
                        parseMixinClassTargets(b, extraTargets, tf);
                        if ((tf[0] & 1) != 0) nf[1] = true;
                        if ((tf[0] & 2) != 0) nf[2] = true;
                    }
                }
            }
        } catch (Throwable ignored) { }
    }

    private static boolean isMixinJsonName(String lower) {
        if (!lower.endsWith(".json")) return false;
        int slash = lower.lastIndexOf('/');
        String base = slash >= 0 ? lower.substring(slash + 1) : lower;
        return base.contains("mixin") && !base.endsWith("refmap.json");
    }

    private static void parseAccessWidener(String text, Set<String> extraTargets) {
        for (String line : text.split("\n")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#") || t.startsWith("accessWidener")) continue;
            int hash = t.indexOf('#');
            if (hash >= 0) t = t.substring(0, hash).trim();
            String[] parts = t.split("\\s+");
            if (parts.length >= 3) {
                String cls = parts[2].replace('/', '.');
                if (isMcClass(cls)) extraTargets.add("__MC__");
                else if (!cls.isEmpty()) extraTargets.add(cls);
            }
        }
    }

    private static void parseMixinClassTargets(byte[] classBytes, Set<String> extraTargets, int[] flagsOut) {
        try {
            ClassReader cr = new ClassReader(classBytes);
            cr.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                    if (!MIXIN_DESC_PAT.matcher(descriptor).matches()) return null;
                    return new AnnotationVisitor(Opcodes.ASM9) {
                        @Override
                        public AnnotationVisitor visitArray(String name) {
                            if (!"value".equals(name) && !"targets".equals(name)) return null;
                            return new AnnotationVisitor(Opcodes.ASM9) {
                                @Override
                                public void visit(String n, Object v) {
                                    String cls = null;
                                    if (v instanceof Type) cls = ((Type) v).getClassName();
                                    else if (v instanceof String) cls = ((String) v).replace('/', '.');
                                    if (cls != null && !cls.isEmpty()) {
                                        if (cls.startsWith("L") && cls.endsWith(";") && cls.length() > 2) {
                                            cls = cls.substring(1, cls.length() - 1).replace('/', '.');
                                        }
                                        if (isMcClass(cls)) flagsOut[0] |= 1;
                                        else extraTargets.add(cls);
                                    }
                                }
                            };
                        }
                    };
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        } catch (Throwable t) {
            // If ASM is unavailable or class unreadable, conservatively treat as wildcard
            flagsOut[0] |= 2;
        }
    }

    private static byte[] readAll(ZipFile zf, ZipEntry ze) throws IOException {
        try (InputStream in = zf.getInputStream(ze)) { return readStream(in); }
    }

    private static byte[] readStream(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(4096);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    /** Computes a conservative invalidation diff from {@code cached} to {@code current}. */
    static Diff diff(JarManifest cached, JarManifest current) {
        int oldN = cached.jars.size();
        int[] oldToNew = new int[oldN];
        boolean[] oldHasMixins = new boolean[oldN];
        Arrays.fill(oldToNew, -1);
        for (int oi = 0; oi < oldN; oi++) {
            oldHasMixins[oi] = cached.jars.get(oi).hasMixins();
        }
        boolean[] newMatched = new boolean[current.jars.size()];

        // 1. Exact content match by (logicalName, size, sha256)
        boolean mtimeMemoRefreshed = false;
        for (int oi = 0; oi < oldN; oi++) {
            JarInfo o = cached.jars.get(oi);
            for (int ni = 0; ni < current.jars.size(); ni++) {
                if (newMatched[ni]) continue;
                JarInfo cur = current.jars.get(ni);
                if (o.logicalName.equals(cur.logicalName) && o.size == cur.size && Arrays.equals(o.sha256, cur.sha256)) {
                    oldToNew[oi] = cur.id;
                    newMatched[ni] = true;
                    if (!o.absPath.equalsIgnoreCase(cur.absPath) || o.mtime != cur.mtime) {
                        mtimeMemoRefreshed = true;
                    }
                    break;
                }
            }
        }

        int keptJars = 0;
        for (int m : oldToNew) if (m >= 0) keptJars++;

        boolean dropMc = false;
        boolean fullInvalidation = false;
        Set<String> dropPrefixes = new HashSet<>();
        int changedCount = 0;

        // Pair unmatched old jars with unmatched new jars sharing logicalName (in-place updates)
        Map<String, JarInfo> unmatchedNewByName = new HashMap<>();
        for (int ni = 0; ni < current.jars.size(); ni++) {
            if (!newMatched[ni]) {
                JarInfo cur = current.jars.get(ni);
                unmatchedNewByName.put(cur.logicalName, cur);
            }
        }
        Set<String> pairedNames = new HashSet<>();

        for (int oi = 0; oi < oldN; oi++) {
            if (oldToNew[oi] >= 0) continue;
            changedCount++;
            JarInfo o = cached.jars.get(oi);
            if (o.isGlobal()) { fullInvalidation = true; break; }
            JarInfo cur = unmatchedNewByName.get(o.logicalName);
            if (cur != null) {
                pairedNames.add(o.logicalName);
                if (cur.isGlobal()) { fullInvalidation = true; break; }
                // Same logical jar updated: check if mixin metadata changed or if jar carries mixins
                // (re-transforming any mixin-bearing jar can shift SpongeMixin _$md$ counters vs cached MC targets).
                if (o.hasMixins() || cur.hasMixins()) {
                    dropMc = true;
                }
                if (!o.mixinMetadataEquals(cur)) {
                    if (o.isWildcard() || cur.isWildcard()) { fullInvalidation = true; break; }
                    if (o.touchesMc() || cur.touchesMc()) dropMc = true;
                    dropPrefixes.addAll(o.extraTargets);
                    dropPrefixes.addAll(cur.extraTargets);
                }
            } else {
                // Jar removed completely
                if (o.hasMixins()) {
                    if (o.isWildcard()) { fullInvalidation = true; break; }
                    if (o.touchesMc()) dropMc = true;
                    dropPrefixes.addAll(o.extraTargets);
                } else if (o.logicalName.startsWith("MOD:")) {
                    // Removing a mod could flip another mod's MixinPlugin isModLoaded() check on MC targets
                    dropMc = true;
                }
            }
        }

        if (!fullInvalidation) {
            for (int ni = 0; ni < current.jars.size(); ni++) {
                if (newMatched[ni]) continue;
                JarInfo cur = current.jars.get(ni);
                if (pairedNames.contains(cur.logicalName)) continue;
                changedCount++;
                if (cur.isGlobal()) { fullInvalidation = true; break; }
                // Brand new jar added
                if (cur.hasMixins()) {
                    if (cur.isWildcard()) { fullInvalidation = true; break; }
                    if (cur.touchesMc()) dropMc = true;
                    dropPrefixes.addAll(cur.extraTargets);
                } else if (cur.logicalName.startsWith("MOD:")) {
                    // Adding a mod could flip another mod's MixinPlugin isModLoaded() check on MC targets
                    dropMc = true;
                }
            }
        }

        boolean anyChanged = changedCount > 0;
        return new Diff(fullInvalidation, anyChanged, mtimeMemoRefreshed, oldToNew, oldHasMixins,
                current.gameJarId, dropMc, dropPrefixes, changedCount, keptJars);
    }

    void writeTo(DataOutputStream o) throws IOException {
        o.writeInt(jars.size());
        for (JarInfo j : jars) {
            o.writeUTF(j.logicalName);
            o.writeUTF(j.absPath);
            o.writeLong(j.size);
            o.writeLong(j.mtime);
            o.write(j.sha256, 0, 32);
            o.writeByte(j.flags);
            o.write(j.mixinSig, 0, 32);
            o.writeInt(j.extraTargets.size());
            for (String t : j.extraTargets) o.writeUTF(t);
        }
    }

    static JarManifest readFrom(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > 100_000) throw new IOException("bad jar count " + n);
        List<JarInfo> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            String logicalName = in.readUTF();
            String absPath = in.readUTF();
            long size = in.readLong();
            long mtime = in.readLong();
            byte[] sha = new byte[32]; in.readFully(sha);
            int flags = in.readUnsignedByte();
            byte[] msig = new byte[32]; in.readFully(msig);
            int tc = in.readInt();
            if (tc < 0 || tc > 100_000) throw new IOException("bad target count " + tc);
            List<String> targets = tc == 0 ? Collections.emptyList() : new ArrayList<>(tc);
            for (int k = 0; k < tc; k++) targets.add(in.readUTF());
            list.add(new JarInfo(i, logicalName, absPath, size, mtime, sha, flags, msig, targets));
        }
        return new JarManifest(list);
    }
}
