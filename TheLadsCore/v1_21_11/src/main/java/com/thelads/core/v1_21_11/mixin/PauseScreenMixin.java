package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.v1_21_11.gui.LadsSettingsScreen12111;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The 26.x pause menu: Lads theme and logo, a 1-2 column grid, Essential's actions in a row above the account name, other extras behind "Extras...", Lads/Multiplayer/Replays rows. */
@Mixin(PauseScreen.class)
public abstract class PauseScreenMixin extends Screen {
    @Unique private GridLayout.RowHelper ladsPauseRows;
    @Unique private final java.util.List<AbstractWidget> ladsExtras=new java.util.ArrayList<>();
    @Unique private Button ladsExtrasButton;
    @Unique private Button ladsFullscreenButton,ladsSwitchButton;
    @Unique private boolean ladsLayoutReady;
    @Unique private final java.util.Map<Button,com.thelads.core.client.title.PauseMenuLayout.Slot> ladsRecording=new java.util.HashMap<>();

    protected PauseScreenMixin() {
        super(Component.empty());
    }

    @Unique private void ladsLayout() {
        if(!((PauseScreen)(Object)this).showsPauseMenu())return;
        boolean changed=!ladsLayoutReady;
        for(var child:java.util.List.copyOf(children()))if(child instanceof AbstractWidget widget
            &&widget!=ladsFullscreenButton&&widget!=ladsSwitchButton) {
            if(widget.getClass().getName().equals(com.thelads.core.client.title.RecordingControls.CAPTION_CLASS)){removeWidget(widget);changed=true;continue;}
            // Flashback's controls become Lads buttons that press the originals, instead of landing in Extras.
            if(widget instanceof Button original&&original.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents words
                &&com.thelads.core.client.title.RecordingControls.slot(words.getKey())!=null){
                removeWidget(original);changed=true;
                Button own=Button.builder(Component.literal(com.thelads.core.client.title.RecordingControls.label(words.getKey())),b->original.onPress(null)).width(204).build();
                ladsRecording.put(own,com.thelads.core.client.title.RecordingControls.slot(words.getKey()));addRenderableWidget(own);
                continue;
            }
            if(widget.getClass().getName().startsWith("gg.essential.")
                ||widget.getClass().getName().startsWith("io.github.lgatodu47.screenshot_viewer.")) {
                widget.visible=false;removeWidget(widget);changed=true;
            } else if(widget instanceof Button&&widget!=ladsExtrasButton&&widget.getWidth()<=30) {
                if(!ladsExtras.contains(widget))ladsExtras.add(widget);widget.visible=false;removeWidget(widget);changed=true;
            }
        }
        if(!changed)return;
        ladsLayoutReady=true;
        if(!ladsExtras.isEmpty()&&ladsExtrasButton==null)ladsExtrasButton=addRenderableWidget(Button.builder(Component.literal("Extras..."),b->minecraft.setScreen(new com.thelads.core.v1_21_11.gui.TitleExtrasScreen12111(this,ladsExtras))).bounds(0,0,204,20).build());
        var buttons=children().stream().filter(c->c instanceof Button&&c!=ladsFullscreenButton&&c!=ladsSwitchButton).map(c->(Button)c).toList();
        // In groups: Back to Game, then Advancements/Statistics, Options/Lads Client, Multiplayer/world options, Screenshots/Replays/Extras, Save and Quit apart.
        int bottom=height-32;
        int top=Math.max(62,12+Math.min(64,height/6)+18);
        var slots=buttons.stream().map(this::ladsSlot).toList();
        var boxes=com.thelads.core.client.title.PauseMenuLayout.arrange(slots,width,top,bottom);
        for(int i=0;i<buttons.size();i++) {
            var widget=buttons.get(i);var box=boxes.get(i);
            widget.setX(box.x());widget.setY(box.y());widget.setWidth(box.width());widget.setHeight(box.height());
            String icon=widget.getMessage().getString().startsWith("Friends")?"friends":widget.getMessage().getString().equals("Resume")?"play":com.thelads.core.client.title.PauseMenuLayout.icon(slots.get(i));
            com.thelads.core.client.title.ButtonLift.enable(widget,icon);
        }
    }
    @Unique private com.thelads.core.client.title.PauseMenuLayout.Slot ladsSlot(Button button){
        if(ladsRecording.containsKey(button))return ladsRecording.get(button);
        String text=button.getMessage().getString();
        if(text.equals("Server List"))return com.thelads.core.client.title.PauseMenuLayout.Slot.MULTIPLAYER;
        if(button==ladsExtrasButton)return com.thelads.core.client.title.PauseMenuLayout.Slot.EXTRAS;
        if(text.equals("Lads Client"))return com.thelads.core.client.title.PauseMenuLayout.Slot.LADS;
        if(text.equals("Screenshots"))return com.thelads.core.client.title.PauseMenuLayout.Slot.SCREENSHOTS;
        if(text.equals(com.thelads.core.client.LadsNetwork.TITLE_LABEL)||text.equals(com.thelads.core.client.LadsNetwork.HUB_LABEL))return com.thelads.core.client.title.PauseMenuLayout.Slot.NETWORK;
        if(text.startsWith("Friends")||text.equals("Cosmetics"))return com.thelads.core.client.title.PauseMenuLayout.Slot.COSMETICS;
        if(text.equals("Multiplayer Options")||text.contains("Host")||text.contains("Invite"))return com.thelads.core.client.title.PauseMenuLayout.Slot.WORLD;
        if(text.equals("Replays"))return com.thelads.core.client.title.PauseMenuLayout.Slot.REPLAYS;
        String[][] keys={{"menu.returnToGame","BACK"},{"gui.advancements","ADVANCEMENTS"},{"gui.stats","STATS"},{"menu.options","OPTIONS"},
            {"menu.multiplayer","MULTIPLAYER"},{"menu.multiplayerOptions.button","WORLD"},{"options.worldOptions.button","WORLD"},{"menu.worldOptions","WORLD"},{"menu.shareToLan","WORLD"},{"menu.returnToMenu","QUIT"},{"menu.disconnect","QUIT"}};
        for(String[] key:keys)if(text.equals(Component.translatable(key[0]).getString()))
            return com.thelads.core.client.title.PauseMenuLayout.Slot.valueOf(key[1]);
        return com.thelads.core.client.title.PauseMenuLayout.Slot.OTHER;
    }
    @Inject(method="render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V",at=@At("HEAD"),cancellable=true,require=1)
    private void ladsPauseTheme(GuiGraphics g,int mx,int my,float dt,CallbackInfo ci){
        if(!((PauseScreen)(Object)this).showsPauseMenu())return;
        ladsLayout();
        g.fill(0,0,width,height,0xB8100B10);
        g.fill(0,0,width,2,0xFFCF1535);
        var adapter=new com.thelads.core.v1_21_11.adapter.GuiGraphicsLadsAdapter(g,font);
        com.thelads.core.client.title.TitleScreenTheme.renderLogo(adapter,width/2,12,Math.min(64,height/6));
        com.thelads.core.client.title.RecordingControls.draw(adapter,width/2,16+Math.min(64,height/6));
        g.fill(16,height-29,width-16,height-28,0x2944202A);
        com.thelads.core.client.title.TitleScreenTheme.renderAccount(adapter,height,minecraft.getUser().getName(),Math.min(170,width-32));
        var switchBox=com.thelads.core.client.title.TitleScreenTheme.pauseSwitch(adapter,ladsFullscreenButton.getX());
        ladsSwitchButton.setRectangle(switchBox.width(),switchBox.height(),switchBox.x(),switchBox.y());
        if(!com.thelads.core.client.ConfirmDisconnectHelper.isConfirming(System.currentTimeMillis()))
            for(var child:children())if(child instanceof Button b&&b.getMessage().getString().contains("Confirm Disconnect?"))
                b.setMessage(Component.translatable(minecraft!=null&&!minecraft.isLocalServer()?"menu.disconnect":"menu.returnToMenu"));
        super.render(g,mx,my,dt);
        ci.cancel();
    }

    @Inject(method="init",at=@At("TAIL"),require=1)
    private void ladsRemoveReportButtons(CallbackInfo ci){
        ladsLayoutReady=false;ladsExtras.clear();ladsRecording.clear();ladsExtrasButton=null;
        ladsFullscreenButton=null;ladsSwitchButton=null;
        if(((PauseScreen)(Object)this).showsPauseMenu()){
            ladsFullscreenButton=addRenderableWidget(new com.thelads.core.v1_21_11.gui.CompactButton12111(width-26,6,20,20,Component.translatable("options.fullscreen"),
                ()->minecraft.options.fullscreen().get()?"windowed":"fullscreen",com.thelads.core.v1_21_11.gui.CompactButton12111::toggleFullscreen));
            ladsSwitchButton=addRenderableWidget(new com.thelads.core.v1_21_11.gui.CompactButton12111(0,0,1,1,Component.literal(com.thelads.core.client.title.TitleScreenTheme.PAUSE_SWITCH),
                ()->"switch",b->minecraft.setScreen(new com.thelads.core.v1_21_11.gui.AccountSwitcherScreen12111(this))));
        }
        for(var child:java.util.List.copyOf(children()))if(child instanceof AbstractWidget widget){
            String text=widget.getMessage().getString();
            // The "Game Menu" title, and any mod caption (Flashback's), would sit at vanilla grid positions under the Lads grid.
            if(widget instanceof net.minecraft.client.gui.components.AbstractStringWidget){removeWidget(widget);continue;}
            if(text.equals(Component.translatable("menu.sendFeedback").getString())
                ||text.equals(Component.translatable("menu.reportBugs").getString())
                ||text.equals(Component.translatable("menu.playerReporting").getString())
                // Replaced by "Multiplayer Options" (HostScreen12111) below.
                ||text.equals(Component.translatable("menu.shareToLan").getString()))removeWidget(widget);
        }
        // Confirm Disconnect: the vanilla quit button is replaced by one that asks twice when the module is on.
        for(var child:java.util.List.copyOf(children()))if(child instanceof Button btn&&ladsSlot(btn)==com.thelads.core.client.title.PauseMenuLayout.Slot.QUIT){
            removeWidget(btn);
            addRenderableWidget(Button.builder(btn.getMessage(),b->{
                boolean isMultiplayer=minecraft!=null&&!minecraft.isLocalServer();
                com.thelads.core.config.Module mod=com.thelads.core.config.ModuleManager.getInstance().getModule("ConfirmDisconnect");
                boolean enabled=mod instanceof com.thelads.core.modules.ConfirmDisconnectModule cdm&&cdm.isEnabled();
                long timeout=mod instanceof com.thelads.core.modules.ConfirmDisconnectModule cdm?cdm.getTimeoutMillis():3000L;
                if(!com.thelads.core.client.ConfirmDisconnectHelper.onClickDisconnect(System.currentTimeMillis(),timeout,isMultiplayer,enabled)){
                    b.setMessage(Component.literal("\u00a7cConfirm Disconnect?"));
                    return;
                }
                btn.onPress(null);
            }).bounds(btn.getX(),btn.getY(),btn.getWidth(),btn.getHeight()).build());
        }
    }

    @Redirect(method = "createPauseMenu()V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/layouts/GridLayout;createRowHelper(I)Lnet/minecraft/client/gui/layouts/GridLayout$RowHelper;"),
        require = 1)
    private GridLayout.RowHelper ladsCapturePauseRows(GridLayout grid, int columns) {
        ladsPauseRows = grid.createRowHelper(columns);
        return ladsPauseRows;
    }

    @Inject(method = "createPauseMenu()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/layouts/GridLayout;arrangeElements()V"),
        require = 1)
    private void ladsAddPauseButton(CallbackInfo ci) {
        // Let vanilla lay out and register the extra row with all original buttons.
        // This method is not called by PauseScreen(false), which intentionally has no menu.
        ladsPauseRows.addChild(Button.builder(Component.literal("Lads Client"),
            button -> minecraft.setScreen(new LadsSettingsScreen12111(this))).width(204).build(), 2);
        ladsPauseRows.addChild(Button.builder(Component.literal("Server List"),
            button -> com.thelads.core.v1_21_11.gui.PauseMultiplayer.open(this)).width(204).build(), 2);
        String ladsNetwork=com.thelads.core.client.LadsNetwork.pauseLabel(com.thelads.core.v1_21_11.gui.PauseMultiplayer::serverHas);
        if(ladsNetwork!=null)
            ladsPauseRows.addChild(Button.builder(Component.literal(ladsNetwork),
                button -> com.thelads.core.v1_21_11.gui.PauseMultiplayer.network(this)).width(204).build(),2);
        ladsPauseRows.addChild(Button.builder(Component.literal("Screenshots"),
            button -> {
                // The built-in gallery; with the external Screenshot Viewer mod installed it stands down and that one opens.
                if(com.thelads.core.v1_21_11.feature.screenshots.ScreenshotViewer.available())
                    com.thelads.core.v1_21_11.feature.screenshots.ScreenshotViewer.openFromMenu(this);
                else com.thelads.core.v1_21_11.gui.Screenshots12111.open(this);
            }).width(204).build(), 2);
        ladsPauseRows.addChild(Button.builder(com.thelads.core.v1_21_11.social.SocialBridge12111.friendsButtonText(),
            button -> minecraft.setScreen(new com.thelads.core.v1_21_11.social.FriendsScreen12111(this))).width(204).build(), 2);
        ladsPauseRows.addChild(Button.builder(Component.literal("Cosmetics"),
            button -> minecraft.setScreen(new com.thelads.core.v1_21_11.cosmetics.anim.CosmeticsScreen12111(this))).width(204).build(), 2);
        // The world's own options (26.x HostScreen26): only the machine running the world has them.
        if(minecraft.hasSingleplayerServer())
            ladsPauseRows.addChild(Button.builder(Component.literal("Multiplayer Options"),
                button -> minecraft.setScreen(new com.thelads.core.v1_21_11.social.HostScreen12111(this))).width(204).build(), 2);
        if(com.thelads.core.v1_21_11.gui.FlashbackScreens.available())
            ladsPauseRows.addChild(Button.builder(Component.literal("Replays"),
                button -> com.thelads.core.v1_21_11.gui.FlashbackScreens.open(this)).width(204).build(),2);
        ladsPauseRows = null;
        LoggerFactory.getLogger("TheLadsCore").info("Lads Client pause-menu button initialized");
    }
}
