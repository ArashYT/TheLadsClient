package com.thelads.core.v1_21_1.hud.chat.mixin;

import com.thelads.core.v1_21_1.hud.chat.SystemChatPurple121;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The modpack's purple accents on system messages; signed and unsigned player chat comes another way and is never touched. */
@Mixin(ChatListener.class)
public abstract class SystemChatColorMixin {
    @ModifyVariable(method = "handleSystemMessage", at = @At("HEAD"), argsOnly = true, require = 1)
    private Component lads$purple(Component value, Component message, boolean overlay) {
        return overlay ? value : SystemChatPurple121.recolor(value);
    }
}
