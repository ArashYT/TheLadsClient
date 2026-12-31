package com.thelads.core.v1_21_1.packcompat.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashMap;
import java.util.Map;

// Cobblemon's Molang tokenizer looks every one- and two-character piece of an expression up by walking a
// fresh copy of all 38 token types. Parsing the animation files at start does that millions of times
// (about 1 s). Same answers from a map: the first type with that symbol, or null.
@Pseudo
@Mixin(targets = "com.bedrockk.molang.parser.tokenizer.TokenType", remap = false)
public abstract class CobblemonMolangTokenMixin {
    @Unique private static Map<String, Object> lads$bySymbol;
    @Unique private static boolean lads$broken;

    @Inject(method = "bySymbol", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void lads$fastBySymbol(String symbol, CallbackInfoReturnable<Object> cir) {
        Map<String, Object> map = lads$bySymbol;
        if (map == null) {
            if (lads$broken) {
                return;
            }
            try {
                Class<?> type = Class.forName("com.bedrockk.molang.parser.tokenizer.TokenType");
                java.lang.reflect.Field field = type.getField("symbol");
                Map<String, Object> built = new HashMap<>();
                for (Object constant : type.getEnumConstants()) {
                    built.putIfAbsent((String) field.get(constant), constant);
                }
                lads$bySymbol = map = built;
            } catch (Throwable t) {
                lads$broken = true;
                return;
            }
        }
        cir.setReturnValue(map.get(symbol));
    }
}
