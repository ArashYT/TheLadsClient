package com.thelads.core.v1_21_11.utility.mixin;

import com.thelads.core.client.pack.PackMenuSettings;
import com.thelads.core.v1_21_11.utility.PackProfilesScreen12111;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pack Profiles: a Profiles button under the pack screen's Sort button (PackFilterMixin), top right in the header. */
@Mixin(PackSelectionScreen.class)
abstract class PackScreenMixin12111 extends Screen {
    @Shadow @Final private PackSelectionModel model;
    @Unique private Button lads$profiles;

    private PackScreenMixin12111(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void lads$addProfiles(CallbackInfo ci) {
        if (!PackMenuSettings.profiles()) return;
        lads$profiles = addRenderableWidget(Button.builder(Component.literal("Profiles"),
            b -> minecraft.setScreen(new PackProfilesScreen12111((PackSelectionScreen) (Object) this, (PackModelAccessor12111) model)))
            .bounds(PackMenuSettings.profilesLeft(width), PackMenuSettings.profilesTop(width), width - 6 - PackMenuSettings.profilesLeft(width), 20).build());
    }

    /** A resize only repositions this screen's layout, so the button follows the new width here. */
    @Inject(method = "repositionElements", at = @At("TAIL"), require = 1)
    private void lads$placeProfiles(CallbackInfo ci) {
        if (lads$profiles != null) {
            lads$profiles.setPosition(PackMenuSettings.profilesLeft(width), PackMenuSettings.profilesTop(width));
            lads$profiles.setWidth(width - 6 - PackMenuSettings.profilesLeft(width));
        }
    }
}
