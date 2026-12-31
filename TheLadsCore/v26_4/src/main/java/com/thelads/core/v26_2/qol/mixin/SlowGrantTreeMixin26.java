package com.thelads.core.v26_2.qol.mixin;

import net.minecraft.advancements.AdvancementTree;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * "Forgot about advancement X" is one INFO line per removed advancement. A revoke of a few hundred thousand fills the log queue and
 * the render thread waits on it for minutes; the line goes to debug.
 */
@Mixin(AdvancementTree.class)
abstract class SlowGrantTreeMixin26 {
    @Redirect(method = "remove(Lnet/minecraft/advancements/AdvancementNode;)V", at = @At(value = "INVOKE", target = "Lorg/slf4j/Logger;info(Ljava/lang/String;Ljava/lang/Object;)V"), require = 0)
    private void lads$quietForget(Logger logger, String message, Object id) {
        logger.debug(message, id);
    }

    /** Children went with their parent, so vanilla warns "Told to remove advancement X but I don't know what that is" once per child. */
    @Redirect(method = "remove(Ljava/util/Set;)V", at = @At(value = "INVOKE", target = "Lorg/slf4j/Logger;warn(Ljava/lang/String;Ljava/lang/Object;)V"), require = 0)
    private void lads$quietUnknown(Logger logger, String message, Object id) {
        logger.debug(message, id);
    }
}
