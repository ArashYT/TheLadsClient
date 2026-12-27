package com.thelads.core.v1_21_1.utility.mixin;

import com.thelads.core.client.pack.PackMenuSettings;
import com.thelads.core.v1_21_1.utility.PackProfilesScreen121;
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

/** Pack Profiles: a Profiles button in the pack screen, placed by {@link PackMenuSettings#profilesButton}. */
@Mixin(PackSelectionScreen.class)
abstract class PackScreenMixin121 extends Screen {
    @Shadow @Final private PackSelectionModel model;
    @Unique private Button lads$profiles;

    private PackScreenMixin121(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void lads$addProfiles(CallbackInfo ci) {
        if (!PackMenuSettings.profiles()) return;
        int[] at = PackMenuSettings.profilesButton(width, height);
        lads$profiles = addRenderableWidget(Button.builder(Component.literal("Profiles"),
            b -> minecraft.setScreen(new PackProfilesScreen121((PackSelectionScreen) (Object) this, (PackModelAccessor121) model)))
            .bounds(at[0], at[1], at[2], 20).build());
    }

    /** A resize only repositions this screen's layout, so the button follows the new width here. */
    @Inject(method = "repositionElements", at = @At("TAIL"), require = 1)
    private void lads$placeProfiles(CallbackInfo ci) {
        if (lads$profiles != null) {
            int[] at = PackMenuSettings.profilesButton(width, height);
            lads$profiles.setPosition(at[0], at[1]);
            lads$profiles.setWidth(at[2]);
        }
    }
}
