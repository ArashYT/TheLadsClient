package com.thelads.core.v26_2.utility.mixin;

import com.thelads.core.client.pack.PackMenuSettings;
import com.thelads.core.v26_2.utility.PackProfilesScreen26;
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

/** Pack Profiles: a Profiles button top right in the pack screen header, under the corner Resourcify uses for its icons. */
@Mixin(PackSelectionScreen.class)
abstract class PackScreenMixin26 extends Screen {
    @Shadow @Final private PackSelectionModel model;
    @Unique private Button lads$profiles;

    private PackScreenMixin26(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void lads$addProfiles(CallbackInfo ci) {
        if (!PackMenuSettings.profiles()) return;
        lads$profiles = addRenderableWidget(Button.builder(Component.literal("Profiles"),
            b -> minecraft.setScreenAndShow(new PackProfilesScreen26((PackSelectionScreen) (Object) this, (PackModelAccessor26) model)))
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
