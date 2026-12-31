package com.thelads.core.v1_21_1.gui;

import com.thelads.core.client.gui.LadsPalette;
import com.thelads.core.client.title.ButtonLift;
import com.thelads.core.client.title.TitleScreenTheme;
import com.thelads.core.v1_21_1.adapter.GuiGraphicsLadsAdapter121;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** A Lads-styled button with the soft pink label of the Skin screens (26.3's LadsButton). */
public final class LadsButton121 extends Button {
    public LadsButton121(int x, int y, int width, int height, Component label, OnPress action) {
        super(x, y, width, height, label, action, DEFAULT_NARRATION);
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
        TitleScreenTheme.renderButtonSurface(new GuiGraphicsLadsAdapter121(g), getX(), getY(), getWidth(), getHeight(),
            isHoveredOrFocused(), isFocused(), active, alpha, ButtonLift.eased(this));
        g.drawCenteredString(Minecraft.getInstance().font, getMessage(), getX() + getWidth() / 2,
            getY() + (getHeight() - 9) / 2, active ? LadsPalette.pack(0xFFF3ECFC, 0xFFFCECF3) : LadsPalette.pack(0xFF77718B, 0xFF86717B));
    }
}
