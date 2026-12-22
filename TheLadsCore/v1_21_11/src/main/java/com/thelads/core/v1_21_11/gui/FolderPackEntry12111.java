package com.thelads.core.v1_21_11.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.repository.PackSource;

public class FolderPackEntry12111 extends TransferableSelectionList.PackEntry {
    private final String folderName;
    private final boolean isBack;
    private final FolderNav12111 nav;

    public FolderPackEntry12111(TransferableSelectionList list, Minecraft mc, String folderName, boolean isBack, FolderNav12111 nav) {
        list.super(mc, list, new FolderModelEntry(folderName, isBack));
        this.folderName = folderName;
        this.isBack = isBack;
        this.nav = nav;
    }

    @Override
    public void renderContent(GuiGraphics graphics, int mouseX, int mouseY, boolean isHovered, float partialTick) {
        int left = getContentX();
        int top = getContentY();
        int width = getContentWidth();
        int height = getContentHeight();
        boolean hovered = isHovered || (mouseX >= left && mouseX <= left + width && mouseY >= top && mouseY <= top + height);
        int iconBg = isBack ? (hovered ? 0x5500AAFF : 0x3300AAFF) : (hovered ? 0x55FFAA00 : 0x33FFAA00);
        graphics.fill(left, top, left + 32, top + 32, iconBg);
        if (isBack) {
            graphics.drawString(this.minecraft.font, "§b..", left + 12, top + 12, 0xFFFFFFFF);
            graphics.drawString(this.minecraft.font, "§b.. (Up)", left + 36, top + 4, 0xFFFFFFFF);
            graphics.drawString(this.minecraft.font, "§7Go up to parent folder", left + 36, top + 18, 0xFFAAAAAA);
        } else {
            graphics.drawString(this.minecraft.font, "§6DIR", left + 8, top + 12, 0xFFFFFFAA);
            graphics.drawString(this.minecraft.font, "§e[Folder] §f" + folderName, left + 36, top + 4, 0xFFFFFFFF);
            graphics.drawString(this.minecraft.font, "§7Folder - Click to view packs", left + 36, top + 18, 0xFFAAAAAA);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDouble) {
        if (event.button() == 0 && nav != null) {
            if (isBack) {
                nav.ladsCdUp();
            } else {
                nav.ladsCd(folderName);
            }
            return true;
        }
        return false;
    }

    @Override
    public void keyboardSelection() {
        if (nav != null) {
            if (isBack) {
                nav.ladsCdUp();
            } else {
                nav.ladsCd(folderName);
            }
        }
    }

    @Override
    public Component getNarration() {
        return Component.literal(isBack ? "Back" : folderName);
    }

    private static class FolderModelEntry implements PackSelectionModel.Entry {
        private final String name;
        private final boolean isBack;

        public FolderModelEntry(String name, boolean isBack) {
            this.name = name;
            this.isBack = isBack;
        }

        @Override public Identifier getIconTexture() { return Identifier.withDefaultNamespace("textures/misc/unknown_pack.png"); }
        @Override public PackCompatibility getCompatibility() { return PackCompatibility.COMPATIBLE; }
        @Override public String getId() { return "folder/" + name; }
        @Override public Component getTitle() { return Component.literal(isBack ? ".." : name); }
        @Override public Component getDescription() { return Component.empty(); }
        @Override public PackSource getPackSource() { return PackSource.DEFAULT; }
        @Override public boolean isFixedPosition() { return false; }
        @Override public boolean isRequired() { return false; }
        @Override public void select() {}
        @Override public void unselect() {}
        @Override public void moveUp() {}
        @Override public void moveDown() {}
        @Override public boolean isSelected() { return false; }
        @Override public boolean canSelect() { return false; }
        @Override public boolean canUnselect() { return false; }
        @Override public boolean canMoveUp() { return false; }
        @Override public boolean canMoveDown() { return false; }
    }
}
