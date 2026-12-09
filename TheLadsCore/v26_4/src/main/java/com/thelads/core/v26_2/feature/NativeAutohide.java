package com.thelads.core.v26_2.feature;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiPipeline;
/** Independent native implementation. No Auto Hide HUD code or engine is included. */
public final class NativeAutohide {
    private static Object player;
    private static long activity,frame;
    private static float health,opacity=1;
    private static int food,air,slot,xp;
    public static float scopeOpacity=1;
    /** Picture-in-picture states (Xaero's minimap) submitted while faded, with their opacity for the blit; weak, so skipped blits never pile up. */
    public static final java.util.Map<Object,Float> PICTURES=new java.util.WeakHashMap<>();
    private NativeAutohide(){}
    /** A blit at the given opacity; premultiplied-alpha blits (item atlas, picture-in-picture) scale every channel instead of brightening. */
    public static net.minecraft.client.renderer.state.gui.BlitRenderState fade(net.minecraft.client.renderer.state.gui.BlitRenderState b,float alpha){
        int color=b.pipeline()==net.minecraft.client.renderer.GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA?com.thelads.core.client.hud.AutohideFade.tintPremultiplied(b.color(),alpha):tint(b.color(),alpha);
        return new net.minecraft.client.renderer.state.gui.BlitRenderState(b.pipeline(),b.textureSetup(),b.pose(),b.x0(),b.y0(),b.x1(),b.y1(),b.u0(),b.u1(),b.v0(),b.v1(),color,b.scissorArea(),b.bounds());
    }
    /** Share the hotbar fade with every native Lads draw, including deferred text/items. */
    public static void renderLadsHud(net.minecraft.client.gui.GuiGraphicsExtractor graphics){
        var mc=Minecraft.getInstance();
        if(mc.gui.screen() instanceof com.thelads.core.v26_2.gui.DraggableHudScreen26)return;
        float previous=scopeOpacity;
        try{
            float shown=update();
            scopeOpacity=NativeQualityOfLife.bool("Autohide","Fade Lads HUD",true)?shown:1;
            if(scopeOpacity>0)com.thelads.core.client.hud.HudManager.getInstance().render(new com.thelads.core.v26_2.adapter.GuiGraphicsExtractorLadsAdapter(graphics,mc.font));
            scopeOpacity=1;
            if(com.thelads.core.client.qa.QaProgress.on())com.thelads.core.client.qa.QaProgress.draw(new com.thelads.core.v26_2.adapter.GuiGraphicsExtractorLadsAdapter(graphics,mc.font)); // QA only (nothing for players)
        }finally{scopeOpacity=previous;}
    }
    /** QA only: the QA progress bar over the screens that show without a world (with one, the HUD draws it). */
    public static void registerQaBarScreens(){
        if(!com.thelads.core.client.qa.QaProgress.on())return;
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((client,screen,width,height)->
            net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterExtract(screen).register((s,graphics,mouseX,mouseY,delta)->{
                if(client.level==null)com.thelads.core.client.qa.QaProgress.draw(new com.thelads.core.v26_2.adapter.GuiGraphicsExtractorLadsAdapter(graphics,client.font));
            }));
    }
    /** QA (Hud170Capture): idle for a minute, at this opacity now. */
    static void idle(float now){activity=System.nanoTime()-60_000_000_000L;frame=System.nanoTime();opacity=now;}
    static float level(){return opacity;}
    public static float update(){
        var mc=Minecraft.getInstance();long now=System.nanoTime();
        if(mc.player==null||!NativeQualityOfLife.enabled("Autohide")){player=null;activity=frame=now;return opacity=1;}
        var p=mc.player;
        int nextFood=p.getFoodData().getFoodLevel(),nextSlot=p.getInventory().getSelectedSlot();
        boolean changed=player!=p||health!=p.getHealth()||food!=nextFood||air!=p.getAirSupply()||slot!=nextSlot||xp!=p.totalExperience;
        player=p;health=p.getHealth();food=nextFood;air=p.getAirSupply();slot=nextSlot;xp=p.totalExperience;
        boolean action=mc.gui.screen()!=null;
        // Swinging, placing and using items bring the HUD back only when asked to.
        if(NativeQualityOfLife.bool("Autohide","Show when swinging or placing",false))action|=p.isUsingItem()||mc.options.keyAttack.isDown()||mc.options.keyUse.isDown();
        if(NativeQualityOfLife.bool("Autohide","Show while moving",false))action|=p.getDeltaMovement().lengthSqr()>.001;
        if(NativeQualityOfLife.bool("Autohide","Show when hurt or hungry",true))action|=health<p.getMaxHealth()||food<20||air<p.getMaxAirSupply();
        if(changed||action||activity==0)activity=now;
        float target=(now-activity)/1e9<NativeQualityOfLife.number("Autohide","Hide after seconds",4)?1:(float)NativeQualityOfLife.number("Autohide","Faded opacity",0)/100f;
        double duration=NativeQualityOfLife.number("Autohide","Fade milliseconds",350)/1000;
        // Called by the hotbar and again by the Lads HUD each frame; each call steps by its own elapsed time, so a frame steps once.
        opacity=com.thelads.core.client.hud.AutohideFade.step(opacity,target,(now-frame)/1e9,duration);frame=now;
        return opacity;
    }
    /** The opacity of the vanilla hotbar group: Auto Hide's, or 1 when "Fade vanilla HUD" is off. */
    public static float vanillaOpacity(){float shown=update();return NativeQualityOfLife.bool("Autohide","Fade vanilla HUD",true)?shown:1;}
    public static int tint(int color,float alpha){return (color&0xFFFFFF)|(Math.round((color>>>24)*alpha)<<24);}
}
