package lads.boost;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.*;

/**
 * The jars one start runs with, by content (kind, file name, sha256), so a seeded cache from another folder still matches.
 * {@code (absPath, size, mtime)} is a memo only: a warm start hashes nothing.
 *
 * <p>A cache is valid for exactly one such set. Keeping "untouched" classes after a mod changed is not safe: mixin plugins ask
 * which mods are loaded, enum extensions and injected interfaces reach classes of other jars, so any jar can change any class.</p>
 */
final class JarManifest {
    static final class JarInfo {
        final String name; // kind:file name, mods with their folder under mods/ (loaders skip some subfolders)
        final String absPath;
        final long size;
        final long mtime;
        final byte[] sha256;

        JarInfo(String name, String absPath, long size, long mtime, byte[] sha256) {
            this.name = name;
            this.absPath = absPath;
            this.size = size;
            this.mtime = mtime;
            this.sha256 = sha256;
        }
    }

    final List<JarInfo> jars;

    JarManifest(List<JarInfo> jars) { this.jars = jars; }

    /** Same jars with the same content, wherever they are. */
    boolean sameContent(JarManifest o) { return contents().equals(o.contents()); }

    private List<String> contents() {
        List<String> l = new ArrayList<>(jars.size());
        for (JarInfo j : jars) l.add(j.name + "|" + BoostHooks.hex(j.sha256));
        Collections.sort(l);
        return l;
    }

    /** Same paths and file times too: the stored memo needs no rewrite. */
    boolean sameMemo(JarManifest o) {
        if (jars.size() != o.jars.size()) return false;
        for (int i = 0; i < jars.size(); i++) {
            JarInfo a = jars.get(i), b = o.jars.get(i);
            if (a.mtime != b.mtime || !a.absPath.equalsIgnoreCase(b.absPath)) return false;
        }
        return true;
    }

    static String normPathKey(String p) {
        String s = p.replace('\\', '/');
        return File.separatorChar == '\\' ? s.toLowerCase(Locale.ROOT) : s;
    }

    /** Scans the active launch classpath, game jars, and mod jars, reusing hashes from {@code memoSources} when (absPath, size, mtime) match. */
    static JarManifest scan(Path game, List<JarManifest> memoSources) throws Exception {
        Map<String, JarInfo> memoByPath = new HashMap<>();
        for (JarManifest m : memoSources) for (JarInfo j : m.jars) memoByPath.putIfAbsent(normPathKey(j.absPath), j);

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
        // The Lads Client always has mods, so none means the wrong folder: adding a mod would go unseen.
        if (found.values().stream().noneMatch(v -> "MOD".equals(v[0]))) throw new IOException("no mods found in " + modRoots);

        // Sort deterministically by normalized path so two manifests compare by position
        List<Map.Entry<String, Object[]>> entries = new ArrayList<>(found.entrySet());
        entries.sort(Comparator.comparing(Map.Entry::getKey));

        List<JarInfo> list = new ArrayList<>(entries.size());
        for (Map.Entry<String, Object[]> en : entries) {
            String kind = (String) en.getValue()[0];
            Path p = (Path) en.getValue()[1];
            String rel = en.getValue().length > 2 ? (String) en.getValue()[2] : null;
            JarInfo info = inspectEntry(kind, p, rel, memoByPath.get(en.getKey()));
            if (info != null) list.add(info);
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
                if (!isArchive(fn)) return FileVisitResult.CONTINUE; // the loaders read nothing else (a.jar.disabled, notes)
                out.put(normPathKey(fn.toString()), new Object[] {kind, fn, norm.relativize(fn).toString().replace('\\', '/')});
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static boolean isArchive(Path p) {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        return n.endsWith(".jar") || n.endsWith(".zip");
    }

    private static JarInfo inspectEntry(String kind, Path p, String rel, JarInfo memo) throws Exception {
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
            return new JarInfo(name, abs, files.size(), attrs.lastModifiedTime().toMillis(), md.digest());
        }

        long size = attrs.size();
        long mtime = attrs.lastModifiedTime().toMillis();
        String name = kind + ":" + (rel != null ? rel : p.getFileName().toString());
        if (memo != null && memo.size == size && memo.mtime == mtime && abs.equalsIgnoreCase(memo.absPath) && memo.name.equals(name)) return memo;
        return new JarInfo(name, abs, size, mtime, sha256File(p));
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

    void writeTo(DataOutputStream o) throws IOException {
        o.writeInt(jars.size());
        for (JarInfo j : jars) {
            o.writeUTF(j.name);
            o.writeUTF(j.absPath);
            o.writeLong(j.size);
            o.writeLong(j.mtime);
            o.write(j.sha256, 0, 32);
        }
    }

    static JarManifest readFrom(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > 100_000) throw new IOException("bad jar count " + n);
        List<JarInfo> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            String name = in.readUTF();
            String absPath = in.readUTF();
            long size = in.readLong();
            long mtime = in.readLong();
            byte[] sha = new byte[32]; in.readFully(sha);
            list.add(new JarInfo(name, absPath, size, mtime, sha));
        }
        return new JarManifest(list);
    }
}
