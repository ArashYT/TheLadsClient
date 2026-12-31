package lads.boost;

import java.net.URL;
import java.nio.file.*;

/** args: workDir. A jar whose Class-Path names a real file: the JDK reads that one too, so the index must switch itself off. */
public class IndexPullCheck {
    public static void main(String[] a) throws Exception {
        Path w = Paths.get(a[0]);
        Files.createDirectories(w);
        Path lib = w.resolve("lib.jar"), top = w.resolve("top.jar");
        IndexCheck.jar(lib, false, null, "lib/L.class");
        IndexCheck.jar(top, false, "lib.jar", "top/T.class");
        ResIndex.init(w);
        IndexCheck.Hooked h = new IndexCheck.Hooked();
        h.addURL(top.toUri().toURL());
        for (int i = 0; i < 200 && !ResIndex.broken && ResIndex.ready == null; i++) Thread.sleep(25);
        Thread.sleep(400);
        URL u = h.findResource("lib/L.class");
        boolean ok = ResIndex.broken && ResIndex.ready == null && u != null && u.toString().endsWith("lib.jar!/lib/L.class");
        System.out.println((ok ? "PASS" : "FAIL") + " IndexPullCheck broken=" + ResIndex.broken + " url=" + u);
        System.exit(ok ? 0 : 1);
    }
}
