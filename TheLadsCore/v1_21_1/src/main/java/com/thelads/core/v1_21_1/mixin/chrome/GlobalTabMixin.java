package com.thelads.core.v1_21_1.mixin.chrome;

import com.thelads.core.client.title.TitleScreenTheme;
import com.thelads.core.v1_21_1.adapter.GuiGraphicsLadsAdapter;
import com.thelads.core.v1_21_1.gui.MessageIcons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.TabButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A tab (Create World's Game, World, More) with its label's icon before the text, the two centred together, when the tab is wide enough. */
@Mixin(TabButton.class)
public abstract class GlobalTabMixin {
    /** The icon this tab's label gets, or null (no icon for it, or the tab is too narrow for both). */
    @Unique
    private String ladsTabIcon() {
        TabButton tab = (TabButton) (Object) this;
        String icon = MessageIcons.of(tab.getMessage());
        return icon != null && TitleScreenTheme.iconFits(tab.getWidth(), Minecraft.getInstance().font.width(tab.getMessage())) ? icon : null;
    }

    @Inject(method = "renderWidget(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("TAIL"), require = 1)
    private void ladsTabIcon(GuiGraphics g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        String icon = ladsTabIcon();
        if (icon == null) return;
        TabButton tab = (TabButton) (Object) this;
        int top = tab.getY() + (tab.isSelected() ? 0 : 3); // where vanilla centres the label
        TitleScreenTheme.renderLabelIcon(new GuiGraphicsLadsAdapter(g), icon, tab.getX(), top, tab.getWidth(), tab.getHeight() - (tab.isSelected() ? 0 : 3),
            Minecraft.getInstance().font.width(tab.getMessage()), tab.active ? 0xFFFFFFFF : 0xFFA0A0A0);
    }

    @Inject(method = "renderString(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;I)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void ladsTabLabel(GuiGraphics g, Font font, int color, CallbackInfo ci) {
        if (ladsTabIcon() == null) return;
        TabButton tab = (TabButton) (Object) this;
        int width = font.width(tab.getMessage()), left = TitleScreenTheme.iconLabelX(tab.getX(), tab.getWidth(), width);
        int top = tab.getY() + (tab.isSelected() ? 0 : 3);
        AbstractWidgetScrollingInvoker.lads$renderScrolling(g, font, tab.getMessage(), left, top,
            Math.min(left + width, tab.getX() + tab.getWidth() - 4), tab.getY() + tab.getHeight(), color);
        ci.cancel();
    }
}
