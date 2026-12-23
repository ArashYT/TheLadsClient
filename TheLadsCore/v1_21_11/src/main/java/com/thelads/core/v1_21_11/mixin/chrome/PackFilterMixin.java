package com.thelads.core.v1_21_11.mixin.chrome;
import com.llamalad7.mixinextras.sugar.Local;
import com.thelads.core.client.pack.PackFilterHelper;
import com.thelads.core.client.pack.PackFolderHelper;
import com.thelads.core.client.pack.PackMenuSettings;
import com.thelads.core.modules.OldAnimationsModule;
import com.thelads.core.v1_21_11.gui.FolderNav12111;
import com.thelads.core.v1_21_11.gui.FolderPackEntry12111;
import com.thelads.core.v1_21_11.mixin.AbstractSelectionListAccessor;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.packs.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.repository.PackCompatibility;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** The 26.x pack filter, sort, search, folders and overlay toggles. 1.21.x Resourcify draws its icons in the top-right corner, so the filter buttons get a header row. */
@Mixin(PackSelectionScreen.class)
public abstract class PackFilterMixin extends Screen implements FolderNav12111 {
    @Shadow @Final private HeaderAndFooterLayout layout;
    @Shadow private EditBox search;
    @Shadow protected abstract void updateFilteredEntries(String value);
    @Shadow @Final private Path packDir;
    @Shadow private TransferableSelectionList availablePackList;
    @Shadow @Final private static Component OPEN_PACK_FOLDER_TITLE;
    @Unique private int ladsFilter;
    @Unique private boolean ladsSort;
    @Unique private String ladsCurrentSubfolder="";
    @Unique private String ladsCachedSubfoldersDir;
    @Unique private List<Path> ladsCachedSubfolders=List.of();
    protected PackFilterMixin(){super(Component.empty());}
    @Inject(method="init",at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/layouts/HeaderAndFooterLayout;addToFooter(Lnet/minecraft/client/gui/layouts/LayoutElement;)Lnet/minecraft/client/gui/layouts/LayoutElement;"),require=1)
    private void ladsFilters(CallbackInfo ci,@Local LinearLayout header){
        ladsCachedSubfoldersDir=null;
        var row=header.addChild(LinearLayout.horizontal().spacing(8));
        row.addChild(Button.builder(Component.literal(ladsFilterLabel()),b->{ladsFilter=(ladsFilter+1)%3;b.setMessage(Component.literal(ladsFilterLabel()));updateFilteredEntries(search.getValue());}).width(112).build());
        row.addChild(Button.builder(Component.literal(ladsSort?"Sort: name":"Sort: default"),b->{ladsSort=!ladsSort;b.setMessage(Component.literal(ladsSort?"Sort: name":"Sort: default"));updateFilteredEntries(search.getValue());}).width(112).build());
        layout.setHeaderHeight(layout.getHeaderHeight()+24);
    }
    /** Low Fire / Low Shield go in a second footer row under [Open Pack Folder][Done]; the footer grows by that row. */
    @Redirect(method="init",at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/layouts/HeaderAndFooterLayout;addToFooter(Lnet/minecraft/client/gui/layouts/LayoutElement;)Lnet/minecraft/client/gui/layouts/LayoutElement;"),require=1)
    private LayoutElement ladsFooterRows(HeaderAndFooterLayout footer,LayoutElement buttonRow){
        LinearLayout rows=LinearLayout.vertical().spacing(4);
        rows.defaultCellSetting().alignHorizontallyCenter();
        rows.addChild(buttonRow);
        LinearLayout overlays=rows.addChild(LinearLayout.horizontal().spacing(8));
        overlays.addChild(ladsOverlayButton(OldAnimationsModule.Feature.LOW_FIRE));
        overlays.addChild(ladsOverlayButton(OldAnimationsModule.Feature.LOW_SHIELD));
        footer.addToFooter(rows);
        footer.setFooterHeight(HeaderAndFooterLayout.DEFAULT_HEADER_AND_FOOTER_HEIGHT+24);
        return buttonRow;
    }
    @Unique private Button ladsOverlayButton(OldAnimationsModule.Feature feature){
        Button button=Button.builder(Component.literal(PackMenuSettings.overlayLabel(feature)),b->{
            PackMenuSettings.toggleOverlay(feature);
            b.setMessage(Component.literal(PackMenuSettings.overlayLabel(feature)));
        }).build();
        button.active=PackMenuSettings.overlayAvailable();
        return button;
    }
    @Unique private String ladsFilterLabel(){return switch(ladsFilter){case 1->"Version: compatible";case 2->"Version: incompatible";default->"Version: all";};}
    @Redirect(method="init",at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/components/Button;builder(Lnet/minecraft/network/chat/Component;Lnet/minecraft/client/gui/components/Button$OnPress;)Lnet/minecraft/client/gui/components/Button$Builder;"),require=1)
    private Button.Builder ladsOpenSubfolder(Component message,Button.OnPress original){
        if(!message.equals(OPEN_PACK_FOLDER_TITLE))return Button.builder(message,original);
        return Button.builder(message,b->net.minecraft.util.Util.getPlatform().openPath(ladsCurrentSubfolder.isEmpty()?packDir:packDir.resolve(ladsCurrentSubfolder)));
    }
    @Override public void renderBackground(GuiGraphics graphics,int mouseX,int mouseY,float partialTick){
        if(PackMenuSettings.isTransparent()){
            if(minecraft.level==null)renderPanorama(graphics,partialTick);
            return;
        }
        super.renderBackground(graphics,mouseX,mouseY,partialTick);
    }
    @Override public void render(GuiGraphics graphics,int mouseX,int mouseY,float partialTick){
        super.render(graphics,mouseX,mouseY,partialTick);
        if(availablePackList!=null)graphics.drawString(minecraft.font,"Folder: /"+ladsCurrentSubfolder,availablePackList.getX()+2,availablePackList.getY()-11,0xFFFFFF55);
    }
    @Inject(method="filterEntries",at=@At("HEAD"),cancellable=true,require=1)
    private void ladsFilterEntries(String query,Stream<PackSelectionModel.Entry> stream,TransferableSelectionList list,CallbackInfo ci){
        if(list==null)return;
        ci.cancel();
        boolean isAvailable=list==availablePackList;
        boolean searching=query!=null&&!query.isBlank();
        Stream<PackSelectionModel.Entry> filtered=stream.filter(e->{
            if(isAvailable&&!e.isSelected()&&PackMenuSettings.ignoreIncompatible()&&e.getCompatibility()!=PackCompatibility.COMPATIBLE)return false;
            if(!e.isSelected()&&ladsFilter!=0&&(e.getCompatibility()==PackCompatibility.COMPATIBLE)!=(ladsFilter==1))return false;
            if(isAvailable){
                String id=e.getId();
                if(id.startsWith("file/")){
                    if(!PackFolderHelper.isInsideFolder(id.substring(5),ladsCurrentSubfolder,searching))return false;
                }else if(!ladsCurrentSubfolder.isEmpty())return false;
            }
            return !searching||PackFilterHelper.matches(query,e.getTitle().getString(),e.getDescription().getString())
                ||e.getId().toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));
        });
        // Selected pack ordering is precedence, so never sort that list.
        if(ladsSort&&isAvailable)filtered=filtered.sorted((a,b)->String.CASE_INSENSITIVE_ORDER.compare(a.getTitle().getString(),b.getTitle().getString()));
        list.updateList(filtered,null);
        if(!isAvailable)return;
        int insertIndex=1;
        var accessor=(AbstractSelectionListAccessor)list;
        if(!ladsCurrentSubfolder.isEmpty())insertIndex=ladsInsert(list,insertIndex,"..",true);
        if(!ladsCurrentSubfolder.equals(ladsCachedSubfoldersDir)){
            ladsCachedSubfolders=PackFolderHelper.findSubfolders(ladsCurrentSubfolder.isEmpty()?packDir:packDir.resolve(ladsCurrentSubfolder));
            ladsCachedSubfoldersDir=ladsCurrentSubfolder;
        }
        for(Path sub:ladsCachedSubfolders){
            String folderName=sub.getFileName().toString();
            if(!searching||folderName.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))insertIndex=ladsInsert(list,insertIndex,folderName,false);
        }
        accessor.ladsInvokeRepositionEntries();
    }
    @SuppressWarnings("unchecked")
    @Unique private int ladsInsert(TransferableSelectionList list,int index,String name,boolean back){
        var entry=new FolderPackEntry12111(list,minecraft,name,back,this);
        entry.setX(list.getRowLeft());
        entry.setWidth(list.getRowWidth());
        entry.setHeight(36);
        ((AbstractSelectionListAccessor)list).ladsGetChildren().add(index,entry);
        return index+1;
    }
    @Override public void ladsCd(String folderName){
        if(folderName==null||folderName.isEmpty())return;
        ladsCurrentSubfolder=ladsCurrentSubfolder.isEmpty()?folderName:ladsCurrentSubfolder+"/"+folderName;
        updateFilteredEntries(search.getValue());
    }
    @Override public void ladsCdUp(){
        String parent=PackFolderHelper.getParentRelativePath(ladsCurrentSubfolder);
        ladsCurrentSubfolder=parent==null?"":parent;
        updateFilteredEntries(search.getValue());
    }
}
