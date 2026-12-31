package com.thelads.core.v26_2.qol.mixin;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.thelads.core.v26_2.qol.FastAdvancementLoad26;
import com.thelads.core.v26_2.qol.SlowGrant26;
import net.minecraft.network.chat.Component;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(PlayerAdvancements.class)
abstract class SlowGrantAdvancementsMixin26 {
    @Shadow private ServerPlayer player;

    /** The chat announcement (in award's display lambda): none while a slow grant works, also not for the ones other mods award meanwhile. */
    @Redirect(method = "lambda$award$0", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"), require = 0)
    private void lads$slowGrantAnnounce(PlayerList list, Component message, boolean overlay) {
        if (!SlowGrant26.suppress && !SlowGrant26.quiet(player.getUUID())) list.broadcastSystemMessage(message, overlay);
    }

    /** The boolean is the update packet's show-toasts flag. */
    @ModifyVariable(method = "flushDirty", at = @At("HEAD"), argsOnly = true, require = 0)
    private boolean lads$slowGrantNoToasts(boolean showToasts) {
        return showToasts && !SlowGrant26.quiet(player.getUUID());
    }

    /** A file with a huge number of entries is decoded in pieces (the vanilla map codec is quadratic). */
    @SuppressWarnings("rawtypes")
    @Redirect(method = "load", at = @At(value = "INVOKE", target = "Lcom/mojang/serialization/Codec;parse(Lcom/mojang/serialization/DynamicOps;Ljava/lang/Object;)Lcom/mojang/serialization/DataResult;"), require = 0)
    private DataResult lads$fastAdvancementLoad(Codec codec, DynamicOps ops, Object input) {
        return FastAdvancementLoad26.parse(codec, ops, input);
    }
}
