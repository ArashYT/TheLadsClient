package lads.boost;

import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** args: jar written by DeltaJar. Prints what Delta reads from it and the hierarchy step. */
public class DeltaCheck {
    public static void main(String[] a) throws Exception {
        System.out.println("AFFECTED " + new TreeSet<>(Delta.affected(Paths.get(a[0]))));
        Map<String, String[]> sup = new HashMap<>();
        sup.put("a.Sub", new String[] {"a.Base", "a.Iface"});
        sup.put("a.SubSub", new String[] {"a.Sub"});
        sup.put("a.Impl", new String[] {"java.lang.Object", "a.Iface2"});
        sup.put("a.Other", new String[] {"java.lang.Object"});
        Set<String> bad = new HashSet<>(Arrays.asList("a.Base", "a.Iface2"));
        Delta.closure(bad, sup);
        System.out.println("CLOSURE " + new TreeSet<>(bad));
        System.out.println("OWNED " + Delta.owned("MOD:theladscore.jar") + Delta.owned("MOD:sub/TheLadsCore-1.2.jar") + Delta.owned("CP:theladscore.jar") + Delta.owned("MOD:sodium.jar"));
    }
}
