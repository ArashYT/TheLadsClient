package lads.boost;

import java.nio.charset.StandardCharsets;

/** BoostHooks.refsGenerated: classes naming Mixin runtime-generated classes are never cached. */
public final class RefsCheck {
    static int fail = 0;
    static void check(String what, String text, boolean expect) {
        boolean got = BoostHooks.refsGenerated(("xx" + text + "yy").getBytes(StandardCharsets.US_ASCII));
        System.out.println((got == expect ? "PASS " : "FAIL ") + what);
        if (got != expect) fail++;
    }
    public static void main(String[] a) {
        check("MixinExtras generated", "com/llamalad7/mixinextras/ref/generated/Foo", true);
        check("Mixin synthetic Args", "org/spongepowered/asm/synthetic/args/Args$1", true);
        check("Mixin merged member", "lads$status_$md$3f2a9c$12", true);
        check("Mixin anonymous inner", "net/minecraft/client/renderer/MovingBlockFeatureRenderer$Anonymous$3f2a9c1d5b7e4a60", true);
        check("plain class", "net/minecraft/client/renderer/MovingBlockFeatureRenderer$1", false);
        check("short input", "", false);
        if (fail != 0) System.exit(1);
    }
}
