package com.thelads.core.v1_21_1.game.misc.mixin;

import java.util.Map;
import java.util.UUID;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** For AdvancementCleanup121. */
@Mixin(PlayerList.class)
public interface PlayerListAdvancementsAccessor121 {
    @Accessor("advancements")
    Map<UUID, PlayerAdvancements> lads$advancements();
}
