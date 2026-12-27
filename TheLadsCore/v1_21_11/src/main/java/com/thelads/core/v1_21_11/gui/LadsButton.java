package com.thelads.core.v1_21_11.gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
public final class LadsButton extends Button {
    public LadsButton(int x,int y,int width,int height,Component label,OnPress action){super(x,y,width,height,label,action,DEFAULT_NARRATION);}
    @Override protected void renderContents(GuiGraphics g,int mouseX,int mouseY,float delta){
        renderDefaultSprite(g);
        var font=net.minecraft.client.Minecraft.getInstance().font;
        // The sprite draws an icon before the label (GlobalButtonMixin): the label then starts after it.
        int width=font.width(getMessage()),centre=MessageIcons.before(this)==null?getX()+getWidth()/2:com.thelads.core.client.title.TitleScreenTheme.iconLabelX(getX(),getWidth(),width)+width/2;
        g.drawCenteredString(font,getMessage(),centre,getY()+(getHeight()-9)/2,active?0xFFFCECF3:0xFF86717B);
    }
}
