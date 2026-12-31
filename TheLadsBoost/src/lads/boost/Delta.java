package lads.boost;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Keeps the cache when only the Lads jar changed (every client release replaces theladscore.jar; without this each
 * release starts the game cold once).
 * <p>
 * A changed jar can change the transformed bytes of: its own classes, the targets of its mixins, the classes its access
 * wideners name, and every class below one of those (Mixin looks members up through the hierarchy). Those are dropped and
 * go through the original path again; everything else is served as before. This only holds for a jar no other mod tests
 * for (a mixin plugin of mod A that checks the version of mod B changes A's mixins when B changes), so it is limited to
 * the jars named in -Dlads.boost.ownJars (default theladscore). Any other change still drops everything.
 * <p>
 * owned.bin keeps the names per owned jar of the run that wrote the cache: the old jar is gone by the time it matters.
 * -Dlads.boost.delta=false turns it off.
 */
final class Delta {
    static final boolean on = !"false".equalsIgnoreCase(System.getProperty("lads.boost.delta"));
    static final String[] OWN = System.getProperty("lads.boost.ownJars", "theladscore").toLowerCase(Locale.ROOT).split(",");
    static final String FILE = "owned.bin";
    static final int MAGIC = 0x4C424431; // LBD1
    static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";

    /** manifestName = kind:path, e.g. MOD:theladscore.jar */
    static boolean owned(String manifestName) {
        if (!manifestName.startsWith("MOD:")) return false;
        String f = manifestName.substring(4);
        f = f.substring(f.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        if (!f.endsWith(".jar")) return false;
        for (String p : OWN) if (!p.isBlank() && f.startsWith(p.trim())) return true;
        return false;
    }

    static String key(JarManifest.JarInfo j) { return j.name + "|" + BoostHooks.hex(j.sha256); }

    /** Every class name (dotted) this jar can change the transformed bytes of, before the hierarchy step. */
    static Set<String> affected(Path jar) throws IOException {
        Set<String> out = new HashSet<>();
        try (InputStream in = new BufferedInputStream(Files.newInputStream(jar), 1 << 16)) { scan(in, out, 0); }
        return out;
    }

    private static void scan(InputStream in, Set<String> out, int depth) throws IOException {
        ZipInputStream z = new ZipInputStream(in);
        for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
            String n = e.getName();
            if (e.isDirectory()) continue;
            if (n.endsWith(".class")) {
                byte[] b = z.readAllBytes();
                String c = n;
                if (c.startsWith("META-INF/versions/")) { int i = c.indexOf('/', 18); if (i > 0) c = c.substring(i + 1); }
                out.add(c.substring(0, c.length() - 6).replace('/', '.'));
                mixinTargets(b, out);
            } else if (n.endsWith(".jar") && depth < 4) {
                scan(new ByteArrayInputStream(z.readAllBytes()), out, depth + 1);
            } else if (n.endsWith(".accesswidener") || n.endsWith(".classtweaker") || n.endsWith(".aw")) {
                BufferedReader r = new BufferedReader(new InputStreamReader(new ByteArrayInputStream(z.readAllBytes()), StandardCharsets.UTF_8));
                for (String l; (l = r.readLine()) != null; ) {
                    int h = l.indexOf('#');
                    String[] t = (h >= 0 ? l.substring(0, h) : l).trim().split("\\s+");
                    if (t.length >= 3 && !t[0].equals("accessWidener") && !t[0].equals("classTweaker")) out.add(t[2].replace('/', '.'));
                }
            }
        }
    }

    private static void mixinTargets(byte[] b, Set<String> out) {
        try {
            new ClassReader(b).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                    if (!MIXIN.equals(desc)) return null;
                    return new AnnotationVisitor(Opcodes.ASM9) {
                        @Override public AnnotationVisitor visitArray(String name) {
                            return new AnnotationVisitor(Opcodes.ASM9) {
                                @Override public void visit(String n, Object v) {
                                    if (v instanceof Type) out.add(((Type) v).getClassName());
                                    else if (v instanceof String) out.add(((String) v).replace('/', '.'));
                                }
                            };
                        }
                    };
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        } catch (Throwable ignored) { } // not a class file this ASM reads: its name is in the set already
    }

    /** Called with the cache write: the names of each owned jar as it is now, only if the file still is what was hashed at start. */
    static void write(Path dir, JarManifest mf) {
        Path f = dir.resolve(FILE);
        try {
            if (!on || mf == null) { Files.deleteIfExists(f); return; }
            List<JarManifest.JarInfo> own = new ArrayList<>();
            for (JarManifest.JarInfo j : mf.jars) if (owned(j.name)) own.add(j);
            Path t = dir.resolve(FILE + ".tmp");
            try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(t)))) {
                o.writeInt(MAGIC);
                o.writeInt(own.size());
                for (JarManifest.JarInfo j : own) {
                    Path p = Paths.get(j.absPath);
                    Set<String> a = affected(p);
                    if (!Arrays.equals(JarManifest.sha256File(p), j.sha256)) throw new IOException(j.name + " changed while the game ran");
                    o.writeUTF(key(j));
                    o.writeInt(a.size());
                    for (String s : a) o.writeUTF(s);
                }
            }
            Files.move(t, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Throwable e) {
            try { Files.deleteIfExists(f); } catch (IOException ignored) { }
            BoostHooks.log("owned jar names not written (next Lads update starts cold): " + e);
        }
    }

    /** The names to drop so the cache of {@code old} fits {@code cur}, or null when that cannot be told (drop everything). */
    static Set<String> plan(Path dir, JarManifest old, JarManifest cur) throws IOException {
        if (!on || old == null || cur == null) return null;
        Map<String, JarManifest.JarInfo> o = new HashMap<>(), c = new HashMap<>();
        for (JarManifest.JarInfo j : old.jars) o.put(key(j), j);
        for (JarManifest.JarInfo j : cur.jars) c.put(key(j), j);
        List<JarManifest.JarInfo> gone = new ArrayList<>(), come = new ArrayList<>();
        for (Map.Entry<String, JarManifest.JarInfo> e : o.entrySet()) if (!c.containsKey(e.getKey())) gone.add(e.getValue());
        for (Map.Entry<String, JarManifest.JarInfo> e : c.entrySet()) if (!o.containsKey(e.getKey())) come.add(e.getValue());
        if (gone.isEmpty() && come.isEmpty()) return null;
        for (JarManifest.JarInfo j : gone) if (!owned(j.name)) return null;
        for (JarManifest.JarInfo j : come) if (!owned(j.name)) return null;
        Map<String, List<String>> known = new HashMap<>();
        Path f = dir.resolve(FILE);
        if (!Files.isRegularFile(f)) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(f)))) {
            if (in.readInt() != MAGIC) return null;
            int n = in.readInt();
            if (n < 0 || n > 64) return null;
            for (int i = 0; i < n; i++) {
                String k = in.readUTF();
                int m = in.readInt();
                if (m < 0 || m > 4_000_000) return null;
                List<String> l = new ArrayList<>(m);
                for (int x = 0; x < m; x++) l.add(in.readUTF());
                known.put(k, l);
            }
        }
        Set<String> out = new HashSet<>();
        for (JarManifest.JarInfo j : gone) {
            List<String> l = known.get(key(j));
            if (l == null) return null;
            out.addAll(l);
        }
        for (JarManifest.JarInfo j : come) out.addAll(affected(Paths.get(j.absPath)));
        return out;
    }

    /** Adds every cached class that has one of {@code bad} above it. {@code supers}: cached name to its supertypes. */
    static void closure(Set<String> bad, Map<String, String[]> supers) {
        for (boolean more = true; more; ) {
            more = false;
            for (Map.Entry<String, String[]> e : supers.entrySet()) {
                if (bad.contains(e.getKey())) continue;
                for (String s : e.getValue()) if (bad.contains(s)) { bad.add(e.getKey()); more = true; break; }
            }
        }
    }
}
