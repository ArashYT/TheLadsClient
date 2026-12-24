package com.thelads.core.v1_21_11.cosmetics.anim;

import com.thelads.core.client.cosmetics.anim.EmotePose;
import java.util.UUID;

/** AvatarRenderState carries the player's emote pose and UUID from render to the model/layers (EmoteAvatarStateMixin12111). */
public interface EmoteState12111 {
    EmotePose lads$emote();
    void lads$setEmote(EmotePose pose);

    UUID lads$uuid();
    void lads$setEmoteUuid(UUID uuid);

    /** The local player drawn in first person while emoting (EmoteBody): no head, moved back from the camera. */
    boolean lads$body();
    void lads$setBody(boolean body);
}
