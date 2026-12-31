package com.thelads.core.v26_2.qol.mixin;

import com.thelads.core.v26_2.qol.SlowGrant26;
import java.util.Collection;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.AdvancementCommands;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AdvancementCommands.class)
abstract class SlowGrantCommandMixin26 {
    /** Every whole-advancement grant / revoke ends here. Action is package private, hence the coerced Object. */
    @Inject(method = "perform(Lnet/minecraft/commands/CommandSourceStack;Ljava/util/Collection;Lnet/minecraft/server/commands/AdvancementCommands$Action;Ljava/util/Collection;Z)I",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void lads$slowGrant(CommandSourceStack source, Collection<ServerPlayer> targets, @Coerce Object action,
                                       Collection<AdvancementHolder> advancements, boolean showToasts, CallbackInfoReturnable<Integer> cir) {
        if (SlowGrant26.tryQueue(source, targets, ((Enum<?>) action).name().equals("GRANT"), advancements)) {
            cir.setReturnValue((int) Math.min(Integer.MAX_VALUE, (long) targets.size() * advancements.size()));
        }
    }
}
