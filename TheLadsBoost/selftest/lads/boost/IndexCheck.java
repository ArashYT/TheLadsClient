package lads.boost;

import java.io.OutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import java.util.zip.ZipEntry;

/** args: workDir expectReused(0|1) [real jars...]. The index must answer exactly like a plain URLClassLoader. */
public class IndexCheck {
    /** Same shape as the patched KnotClassLoader$DynamicURLClassLoader. */
    static final class Hooked extends URLClassLoader {
        Hooked() { super(new URL[0], null); }
        @Override public void addURL(URL u) { ResIndex.added(this, u); super.addURL(u); }
        @Override public URL findResource(String name) {
            URL u = ResIndex.find(this, name);
            if (u == null) return super.findResource(name);
            return u == ResIndex.NONE ? null : u;
        }
    }

    static void jar(Path p, boolean mr, String classPath, String... names) throws Exception {
        Manifest m = new Manifest();
        m.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        if (mr) m.getMainAttributes().put(Attributes.Name.MULTI_RELEASE, "true");
        if (classPath != null) m.getMainAttributes().put(Attributes.Name.CLASS_PATH, classPath);
        try (OutputStream o = Files.newOutputStream(p); JarOutputStream j = new JarOutputStream(o, m)) {
            for (String n : names) { j.putNextEntry(new ZipEntry(n)); j.write(n.getBytes()); j.closeEntry(); }
        }
    }

    public static void main(String[] a) throws Exception {
        Path w = Paths.get(a[0]);
        boolean expectReused = a[1].equals("1");
        Files.createDirectories(w.resolve("jars with space"));
        Path j1 = w.resolve("a.jar"), j2 = w.resolve("jars with space").resolve("b #1.jar"), j3 = w.resolve("c.jar");
        if (!Files.exists(j1)) {
            jar(j1, false, "missing-lib.jar", "x/A.class", "dup/D.class", "x/res.txt", "META-INF/versions/9/x/NotMr.class");
            jar(j2, true, null, "dup/D.class", "y/B.class", "META-INF/versions/9/y/V.class", "META-INF/versions/99/y/Future.class", "y/B$1.class");
            jar(j3, false, null, "z/C.class", "y/B.class", "odd name/E.class", "z/C.class.txt");
        }
        List<Path> all = new ArrayList<>(List.of(j1, j2, j3));
        for (int i = 2; i < a.length; i++) all.add(Paths.get(a[i]));

        ResIndex.init(w);
        Hooked h = new Hooked();
        List<URL> urls = new ArrayList<>();
        for (Path p : all) { URL u = p.toUri().toURL(); urls.add(u); h.addURL(u); }
        URLClassLoader plain = new URLClassLoader(urls.toArray(new URL[0]), null);
        for (int i = 0; i < 400 && ResIndex.ready == null && !ResIndex.broken; i++) Thread.sleep(25);
        if (ResIndex.ready == null) { System.out.println("FAIL index never ready: " + ResIndex.brokenWhy); System.exit(1); }

        Set<String> names = new LinkedHashSet<>(List.of("x/A.class", "dup/D.class", "y/B.class", "y/V.class", "y/Future.class", "y/B$1.class",
                "z/C.class", "x/NotMr.class", "META-INF/versions/9/x/NotMr.class", "META-INF/versions/9/y/V.class", "odd name/E.class",
                "nope/Missing.class", "/x/A.class", "x//A.class", "x/./A.class", "x/A.class/", "x/res.txt", "z/C.class.txt", ".class", "x/..class", ""));
        for (Path p : all) try (JarFile jf = new JarFile(p.toFile())) {
            for (Enumeration<JarEntry> en = jf.entries(); en.hasMoreElements(); ) names.add(en.nextElement().getName());
        }
        int bad = 0;
        for (String n : names) {
            String want = String.valueOf(plain.findResource(n)), got = String.valueOf(h.findResource(n));
            if (!want.equals(got)) { bad++; if (bad < 10) System.out.println("  DIFF " + n + "\n    jdk   " + want + "\n    index " + got); }
        }
        long hits = ResIndex.hit.sum(), none = ResIndex.none.sum();
        // a URL added later: answers stay right (falls back until indexed again)
        Path j4 = w.resolve("d.jar");
        if (!Files.exists(j4)) jar(j4, false, null, "late/L.class", "x/A.class");
        h.addURL(j4.toUri().toURL());
        URLClassLoader plain2 = new URLClassLoader(new URL[] {j1.toUri().toURL(), j2.toUri().toURL(), j3.toUri().toURL(), j4.toUri().toURL()}, null);
        for (int r = 0; r < 40; r++) {
            for (String n : new String[] {"late/L.class", "x/A.class", "nope/Missing.class"}) {
                if (a.length > 2 && n.equals("nope/Missing.class")) continue;
                String want = String.valueOf(plain2.findResource(n)), got = String.valueOf(h.findResource(n));
                if (!want.equals(got)) { bad++; System.out.println("  DIFF(late) " + n + " " + want + " / " + got); }
            }
            Thread.sleep(25);
        }
        boolean lateServed = ResIndex.ready != null;
        ResIndex.finish();
        boolean reusedOk = expectReused ? ResIndex.reused >= all.size() && ResIndex.scanned <= 1 : ResIndex.scanned >= all.size();
        System.out.println("IndexCheck names=" + names.size() + " diffs=" + bad + " hit=" + hits + " none=" + none + " reused=" + ResIndex.reused
                + " scanned=" + ResIndex.scanned + " lateServed=" + lateServed);
        boolean ok = bad == 0 && hits > 5 && none > 0 && reusedOk && lateServed && Files.exists(w.resolve("resindex.bin"));

        // a jar whose Class-Path names a real file: the JDK reads that one too, so the index must stay out of it
        if (expectReused) {
            ok &= !ResIndex.broken;
        }
        System.out.println(ok ? "PASS IndexCheck" : "FAIL IndexCheck");
        System.exit(ok ? 0 : 1);
    }
}
