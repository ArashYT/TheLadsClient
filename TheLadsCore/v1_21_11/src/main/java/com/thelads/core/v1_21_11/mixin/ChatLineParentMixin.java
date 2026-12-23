package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.v1_21_11.feature.NativeChatHeads;
import net.minecraft.client.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** The message a chat line was split from, which 26.x's GuiMessage.Line carries itself (NativeChatHeads.Parented). */
@Mixin(GuiMessage.Line.class)
public class ChatLineParentMixin implements NativeChatHeads.Parented {
    @Unique private GuiMessage lads$parent;

    @Override public GuiMessage lads$parent() { return lads$parent; }

    @Override public void lads$parent(GuiMessage message) { lads$parent = message; }
}
