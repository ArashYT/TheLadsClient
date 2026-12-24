package com.thelads.core.v1_21_11.cosmetics.anim.mixin;

import com.thelads.core.client.cosmetics.anim.EmotePose;
import com.thelads.core.v1_21_11.cosmetics.anim.EmoteState12111;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import java.util.UUID;

@Mixin(AvatarRenderState.class)
public class EmoteAvatarStateMixin12111 implements EmoteState12111 {
    @Unique private EmotePose ladsEmote;
    @Unique private UUID ladsUuid;
    @Unique private boolean ladsBody;

    @Override public EmotePose lads$emote() { return ladsEmote; }
    @Override public void lads$setEmote(EmotePose pose) { ladsEmote = pose; }

    @Override public UUID lads$uuid() { return ladsUuid; }
    @Override public void lads$setEmoteUuid(UUID uuid) { ladsUuid = uuid; }

    @Override public boolean lads$body() { return ladsBody; }
    @Override public void lads$setBody(boolean body) { ladsBody = body; }
}
