package com.thelads.core.v1_21_1.hud.chat.mixin;

import com.thelads.core.config.PackProfile;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.options.ChatOptionsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Sunflower MC: remove the Narrator button from Chat Settings. */
@Mixin(ChatOptionsScreen.class)
public abstract class PackNarratorChatScreenMixin {
    @ModifyArg(
        method = "addOptions",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/OptionsList;addSmall([Lnet/minecraft/client/OptionInstance;)V"),
        index = 0,
        require = 1)
    private OptionInstance<?>[] lads$packHideNarratorChatOption(OptionInstance<?>[] entries) {
        if (!PackProfile.active() || entries == null) return entries;
        Options options = Minecraft.getInstance().options;
        OptionInstance<?> narrator = options.narrator();
        return Arrays.stream(entries)
            .filter(o -> o != narrator)
            .toArray(OptionInstance<?>[]::new);
    }
}
