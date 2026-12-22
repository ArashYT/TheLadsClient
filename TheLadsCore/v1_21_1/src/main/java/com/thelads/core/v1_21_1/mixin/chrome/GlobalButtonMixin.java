package com.thelads.core.v1_21_1.mixin.chrome;
import com.thelads.core.client.title.ButtonLift;
import com.thelads.core.client.title.TitleScreenTheme;
import com.thelads.core.v1_21_1.gui.MessageIcons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/**
 * Every vanilla and mod button draws the Lads title-screen surface instead of the vanilla sprite (26.x extractDefaultSprite),
 * and an icon before its label where its text maps to one. 1.21.1 has no sprite method to replace, so this swaps the sprite
 * blit in renderWidget. The widget alpha is already the shader colour there (setColor before the blit), so the surface is
 * drawn opaque and faded by it once.
 */
@Mixin(AbstractButton.class)
public class GlobalButtonMixin {
    /**
     * The icon drawn before the button's label: the one its screen gave it (the pause menu's), else the one its text maps to
     * (ButtonIcons: vanilla's keys, the Lads' own labels); null for none, or for a button too narrow for both.
     */
    @Unique
    private static String ladsIcon(AbstractWidget button){
        if(button instanceof SpriteIconButton)return null; // already draws its own sprite beside (or instead of) its label
        if(MessageIcons.packIcon(button.getMessage()))return null; // the resource pack draws its own icon in the label
        String icon=ButtonLift.icon(button);
        if(icon==null)icon=MessageIcons.of(button.getMessage());
        return icon!=null&&TitleScreenTheme.iconFits(button.getWidth(),Minecraft.getInstance().font.width(button.getMessage()))?icon:null;
    }

    @Redirect(method="renderWidget",at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lnet/minecraft/resources/ResourceLocation;IIII)V"),require=1)
    private void ladsButton(GuiGraphics g,ResourceLocation sprite,int x,int y,int width,int height){
        var button=(AbstractWidget)(Object)this;
        var adapter=new com.thelads.core.v1_21_1.adapter.GuiGraphicsLadsAdapter(g);
        TitleScreenTheme.renderButtonSurface(adapter,x,y,width,height,button.isHoveredOrFocused(),button.isFocused(),button.active,1,ButtonLift.eased(button));
        // An icon before the label, the two centred together (ladsIconLabel).
        String icon=ladsIcon(button);
        if(icon!=null)TitleScreenTheme.renderLabelIcon(adapter,icon,x,y,width,height,
            Minecraft.getInstance().font.width(button.getMessage()),button.active?0xFFFFFFFF:0xFFA0A0A0);
    }

    @Inject(method="renderString",at=@At("HEAD"),cancellable=true,require=1)
    private void ladsIconLabel(GuiGraphics g,Font font,int color,CallbackInfo ci){
        var button=(AbstractWidget)(Object)this;
        if(ladsIcon(button)==null)return;
        int width=font.width(button.getMessage()),left=TitleScreenTheme.iconLabelX(button.getX(),button.getWidth(),width);
        g.drawString(font,button.getMessage(),left,button.getY()+(button.getHeight()-8)/2,color);
        ci.cancel();
    }
}
