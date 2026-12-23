package com.thelads.core.v1_21_1.mixin.menus;

import com.thelads.core.client.pack.PackFilterHelper;
import com.thelads.core.client.pack.PackFolderHelper;
import com.thelads.core.client.pack.PackMenuSettings;
import com.thelads.core.client.title.TitleScreenTheme;
import com.thelads.core.modules.OldAnimationsModule;
import com.thelads.core.v1_21_1.adapter.GuiGraphicsLadsAdapter121;
import com.thelads.core.v1_21_1.gui.FolderNav121;
import com.thelads.core.v1_21_1.gui.FolderPackEntry121;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PackSelectionScreen.class)
public abstract class PackSelectionScreenMixin extends Screen implements FolderNav121 {
    @Shadow private TransferableSelectionList availablePackList;
    @Shadow private TransferableSelectionList selectedPackList;
    @Shadow @Final private PackSelectionModel model;
    @Shadow @Final private Path packDir;
    @Shadow private Button doneButton;
    @Shadow private void populateLists() {}

    @Unique private EditBox ladsSearch;
    @Unique private Button ladsLowFire, ladsLowShield;
    @Unique private String ladsCurrentFolder = "";
    @Unique private String ladsCachedSubfoldersDir = null;
    @Unique private List<Path> ladsCachedSubfolders = java.util.Collections.emptyList();

    protected PackSelectionScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void ladsInit(CallbackInfo ci) {
        ladsCachedSubfoldersDir = null;
        // The vanilla title and drag-and-drop subtitle are header widgets; hidden so they don't collide with the search bar.
        for (var child : children()) {
            if (child instanceof StringWidget header) header.visible = false;
        }

        ladsSearch = new EditBox(font, width / 2 - 100, 8, 200, 16, Component.literal("Search"));
        ladsSearch.setHint(Component.literal("Search packs..."));
        ladsSearch.setResponder(query -> populateLists());
        addRenderableWidget(ladsSearch);

        // Under vanilla's Open Pack Folder / Done row.
        ladsLowFire = ladsOverlayButton(OldAnimationsModule.Feature.LOW_FIRE);
        ladsLowShield = ladsOverlayButton(OldAnimationsModule.Feature.LOW_SHIELD);
        ladsLayout();
    }

    @Inject(method = "repositionElements", at = @At("TAIL"), require = 1)
    private void ladsReposition(CallbackInfo ci) {
        ladsLayout();
    }

    /** The lists end 51 pixels above the bottom to leave room for the overlay buttons under vanilla's button row. */
    @Unique
    private void ladsLayout() {
        if (ladsSearch == null || availablePackList == null || selectedPackList == null) return; // init's own reposition
        availablePackList.updateSizeAndPosition(200, height - 32 - 51, 32);
        availablePackList.setX(width / 2 - 15 - 200);
        selectedPackList.updateSizeAndPosition(200, height - 32 - 51, 32);
        selectedPackList.setX(width / 2 + 15);
        int row = doneButton.getY();
        for (var child : children()) {
            if (child instanceof Button button && button != ladsLowFire && button != ladsLowShield && button.getY() == row) button.setY(height - 48);
        }
        ladsSearch.setPosition(width / 2 - 100, 8);
        ladsLowFire.setPosition(width / 2 - 154, height - 25);
        ladsLowShield.setPosition(width / 2 + 4, height - 25);
    }

    /** A pack that already lowers the fire overlay or shields stacks with Lads' own lowering, so the 1.7 Animations options are here too. */
    @Unique
    private Button ladsOverlayButton(OldAnimationsModule.Feature feature) {
        Button button = Button.builder(Component.literal(PackMenuSettings.overlayLabel(feature)), b -> {
            PackMenuSettings.toggleOverlay(feature);
            b.setMessage(Component.literal(PackMenuSettings.overlayLabel(feature)));
        }).bounds(0, 0, 150, 20).build();
        button.active = PackMenuSettings.overlayAvailable();
        return addRenderableWidget(button);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (!PackMenuSettings.isTransparent()) {
            super.renderBackground(graphics, mouseX, mouseY, partialTick);
        } else if (minecraft.level == null) {
            TitleScreenTheme.Layout layout = TitleScreenTheme.layout(width, height, 0, false);
            var adapter = new GuiGraphicsLadsAdapter121(graphics, font);
            TitleScreenTheme.renderBackground(adapter, layout, minecraft.getUser().getName(), "1.21.1", false,
                (System.currentTimeMillis() % 1000000L) / 1000.0, false);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawString(font, "§7Folder: §f/" + ladsCurrentFolder, width / 2 - 200, 12, 0xFFFFFF);
    }

    @Inject(method = "updateList", at = @At("HEAD"), cancellable = true)
    private void ladsUpdateList(TransferableSelectionList list, Stream<PackSelectionModel.Entry> entries, CallbackInfo ci) {
        list.children().clear();
        String query = ladsSearch == null ? "" : ladsSearch.getValue().trim();

        if (list == selectedPackList) {
            entries.forEach(entry -> {
                if (PackFilterHelper.matches(query, entry.getTitle().getString(), entry.getDescription().getString())) {
                    list.children().add(new TransferableSelectionList.PackEntry(minecraft, list, entry));
                }
            });
            ci.cancel();
            return;
        }

        if (list == availablePackList) {
            if (PackMenuSettings.ignoreIncompatible()) {
                entries = entries.filter(entry -> entry.getCompatibility() == net.minecraft.server.packs.repository.PackCompatibility.COMPATIBLE);
            }
            if (query.isEmpty()) {
                if (!ladsCurrentFolder.isEmpty()) {
                    list.children().add(new FolderPackEntry121(minecraft, list, "..", true, this));
                }
                if (!ladsCurrentFolder.equals(ladsCachedSubfoldersDir)) {
                    Path currentPath = ladsCurrentFolder.isEmpty() ? packDir : packDir.resolve(ladsCurrentFolder);
                    ladsCachedSubfolders = PackFolderHelper.findSubfolders(currentPath);
                    ladsCachedSubfoldersDir = ladsCurrentFolder;
                }
                for (Path sub : ladsCachedSubfolders) {
                    list.children().add(new FolderPackEntry121(minecraft, list, sub.getFileName().toString(), false, this));
                }
                entries.forEach(entry -> {
                    String rel = ladsGetRelPath(entry);
                    if (PackFolderHelper.isInsideFolder(rel, ladsCurrentFolder, false)) {
                        list.children().add(new TransferableSelectionList.PackEntry(minecraft, list, entry));
                    }
                });
            } else {
                entries.forEach(entry -> {
                    String rel = ladsGetRelPath(entry);
                    if (PackFolderHelper.isInsideFolder(rel, ladsCurrentFolder, true)) {
                        if (PackFilterHelper.matches(query, entry.getTitle().getString(), entry.getDescription().getString())) {
                            list.children().add(new TransferableSelectionList.PackEntry(minecraft, list, entry));
                        }
                    }
                });
            }
            ci.cancel();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (ladsSearch != null && ladsSearch.isFocused()) {
            if (keyCode == 256) { // Esc closes
                onClose();
                return true;
            }
            if (ladsSearch.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (ladsSearch != null && ladsSearch.isFocused()) {
            if (ladsSearch.charTyped(codePoint, modifiers)) {
                return true;
            }
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    /** Open Pack Folder opens the folder being browsed. */
    @Redirect(method = "method_29670", at = @At(value = "INVOKE", target = "Lnet/minecraft/Util$OS;openPath(Ljava/nio/file/Path;)V"), require = 1)
    private void ladsOpenSubfolder(Util.OS os, Path path) {
        if (ladsCurrentFolder != null && !ladsCurrentFolder.isEmpty()) {
            path = path.resolve(ladsCurrentFolder);
            try {
                if (!Files.exists(path)) Files.createDirectories(path);
            } catch (Exception ignored) {}
        }
        os.openPath(path);
    }

    @Override
    public void ladsCd(String folder) {
        if (ladsCurrentFolder == null || ladsCurrentFolder.isEmpty()) {
            ladsCurrentFolder = folder;
        } else {
            ladsCurrentFolder = ladsCurrentFolder + "/" + folder;
        }
        populateLists();
    }

    @Override
    public void ladsCdUp() {
        ladsCurrentFolder = PackFolderHelper.getParentRelativePath(ladsCurrentFolder);
        if (ladsCurrentFolder == null) {
            ladsCurrentFolder = "";
        }
        populateLists();
    }

    @Unique
    private String ladsGetRelPath(PackSelectionModel.Entry entry) {
        String id = entry.getId();
        if (id != null && id.startsWith("file/")) {
            return id.substring(5);
        }
        return id != null ? id : "";
    }
}
