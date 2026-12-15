import net.fabricmc.loader.impl.launch.knot.KnotClassDelegate;

import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicInteger;

/** args: preinit missing  (counts). Prints "RESULT orig=.. sha=.. cl=.." */
public class Main {
    public static void main(String[] a) throws Exception {
        int preinit = Integer.parseInt(a[0]), missing = Integer.parseInt(a[1]);
        int late = Integer.getInteger("fake.lateConfig", -1);
        boolean perJarSim = Boolean.getBoolean("fake.perJar");
        Path gameDir = Paths.get(System.getProperty("lads.boost.gameDir", System.getProperty("fake.gameDir", "."))).toAbsolutePath().normalize();
        AtomicInteger clCalls = new AtomicInteger();
        ClassLoader cl = new ClassLoader(null) {
            @Override public Class<?> loadClass(String n, boolean r) throws ClassNotFoundException {
                clCalls.incrementAndGet();
                throw new ClassNotFoundException(n);
            }
            @Override public URL getResource(String name) {
                if (!perJarSim || name == null || !name.endsWith(".class")) return null;
                try {
                    Path jar = null;
                    if (name.startsWith("mod/a/")) jar = gameDir.resolve("mods").resolve("a.jar");
                    else if (name.startsWith("mod/b/")) jar = gameDir.resolve("mods").resolve("b.jar");
                    else if (name.startsWith("mod/m/")) jar = gameDir.resolve("mods").resolve("m.jar");
                    else if (name.startsWith("mod/m2/")) jar = gameDir.resolve("mods").resolve("m2.jar");
                    else if (name.startsWith("net/minecraft/")) jar = gameDir.resolve("mc.jar");
                    if (jar != null && Files.exists(jar)) {
                        return new URL("jar:" + jar.toUri().toURL() + "!/" + name);
                    }
                } catch (Exception ignored) { }
                return null;
            }
        };
        KnotClassDelegate d = new KnotClassDelegate(cl);
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        int total = 2000;
        for (int i = 0; i < total; i++) {
            if (i == preinit) d.initializeTransformers();
            if (i == late) org.spongepowered.asm.mixin.Mixins.add("late.mixins.json");
            String n;
            if (perJarSim) {
                if (i == 700) n = "net.minecraft.client.main.Main";
                else if (i < 400) n = "mod.a.A" + i;
                else if (i < 1000) n = "mod.b.B" + i;
                else if (i < 1200) n = "mod.m.M" + i;
                else n = "net.minecraft.C" + i;
            } else {
                n = i == 700 ? "net.minecraft.client.main.Main" : i < preinit ? "net.fabricmc.loader.Pre" + i
                        : i % 40 == 0 && i / 40 < missing ? "missing.M" + i : "net.minecraft.C" + i;
            }
            byte[] b = d.tryLoad(n, false);
            md.update(b == null ? new byte[] {0} : b);
            if (i == 701) Thread.sleep(300); // give the preload thread time
        }
        StringBuilder h = new StringBuilder();
        for (byte x : md.digest()) h.append(String.format("%02x", x));
        System.out.println("RESULT orig=" + KnotClassDelegate.ORIG.get() + " sha=" + h + " cl=" + clCalls.get());
    }
}
