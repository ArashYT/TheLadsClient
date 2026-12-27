package com.thelads.core.v26_2.cosmetics.anim.mixin;

import com.thelads.core.client.cosmetics.anim.EmotePose;
import com.thelads.core.v26_2.cosmetics.anim.EmoteState26;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import java.util.UUID;

@Mixin(AvatarRenderState.class)
public class EmoteAvatarStateMixin26 implements EmoteState26 {
    @Unique private EmotePose ladsEmote;
    @Unique private UUID ladsUuid;
    @Unique private boolean ladsBody;

    @Override public EmotePose lads$emote() { return ladsEmote; }
    @Override public void lads$setEmote(EmotePose pose) { ladsEmote = pose; }

    @Override public UUID lads$emoteUuid() { return ladsUuid; }
    @Override public void lads$setEmoteUuid(UUID uuid) { ladsUuid = uuid; }

    @Override public boolean lads$body() { return ladsBody; }
    @Override public void lads$setBody(boolean body) { ladsBody = body; }
}
