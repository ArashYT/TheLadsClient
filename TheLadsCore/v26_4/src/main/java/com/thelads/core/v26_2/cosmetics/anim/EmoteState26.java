package com.thelads.core.v26_2.cosmetics.anim;

import com.thelads.core.client.cosmetics.anim.EmotePose;
import java.util.UUID;

/** AvatarRenderState carries the player's emote pose and UUID from extractRenderState to the model/layers (EmoteAvatarStateMixin26). */
public interface EmoteState26 {
    EmotePose lads$emote();
    void lads$setEmote(EmotePose pose);

    UUID lads$emoteUuid();
    void lads$setEmoteUuid(UUID uuid);

    /** The local player drawn in first person while emoting (EmoteBody): no head, moved back from the camera. */
    boolean lads$body();
    void lads$setBody(boolean body);
}
