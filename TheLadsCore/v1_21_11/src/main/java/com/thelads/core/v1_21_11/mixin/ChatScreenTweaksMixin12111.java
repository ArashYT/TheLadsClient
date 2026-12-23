package com.thelads.core.v1_21_11.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.InputConstants;
import com.thelads.core.client.ChatTweaks;
import com.thelads.core.v1_21_11.feature.ChatTweaks12111;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The chat screen's parity-1023 tweaks on 26.3 (ChatTweaks12111): the tab row and the search box just above the input bar (Ctrl+F
 * focuses the search, Enter goes back to the message), Shift+Enter sends and keeps the chat open,
 * Shortcuts expand the typed line, and Unlimited Command Length lifts the 256-character input and trim in singleplayer only.
 */
@Mixin(ChatScreen.class)
public abstract class ChatScreenTweaksMixin12111 extends Screen {
    @Shadow protected EditBox input;
    @Shadow private int historyPos;
    @Shadow protected ChatScreen.ExitReason exitReason;
    @Unique private EditBox ladsSearch;

    private ChatScreenTweaksMixin12111(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"), require = 1)
    private void lads$init(CallbackInfo ci) {
        if (ChatTweaks.longCommands(minecraft.hasSingleplayerServer())) input.setMaxLength(ChatTweaks.LONG_COMMAND_LIMIT);
        ladsSearch = null;
        if (!ChatTweaks.search) return;
        Component hint = Component.literal("Search chat");
        ladsSearch = new EditBox(font, width - 2 - ChatTweaks.SEARCH_WIDTH, height - ChatTweaks.BAR_BOTTOM - ChatTweaks.BAR_HEIGHT,
            ChatTweaks.SEARCH_WIDTH, ChatTweaks.BAR_HEIGHT, hint);
        ladsSearch.setHint(hint.copy().withStyle(ChatFormatting.DARK_GRAY));
        ladsSearch.setValue(ChatTweaks.query());
        ladsSearch.setResponder(text -> { if (ChatTweaks.setQuery(text)) ChatTweaks12111.refilter(); });
        addRenderableWidget(ladsSearch);
    }

    @Inject(method = "removed", at = @At("TAIL"), require = 1)
    private void lads$closed(CallbackInfo ci) {
        if (ChatTweaks.setQuery("")) ChatTweaks12111.refilter();
    }

    /** Drawn first, so a command's suggestion list (drawn last, over this row) stays on top. */
    @Inject(method = "render", at = @At("HEAD"), require = 1)
    private void lads$tabs(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        int y = height - ChatTweaks.BAR_BOTTOM - ChatTweaks.BAR_HEIGHT, x = 2;
        for (int i = 0; i < ChatTweaks.tabCount(); i++) {
            String name = ChatTweaks.tabName(i);
            int w = font.width(name) + 8;
            boolean active = i == ChatTweaks.activeTab(), hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + ChatTweaks.BAR_HEIGHT;
            graphics.fill(x, y, x + w, y + ChatTweaks.BAR_HEIGHT, active ? 0xC0000000 : hover ? 0xA0000000 : 0x60000000);
            graphics.drawString(font, name, x + 4, y + 2, active ? 0xFFFFFF55 : 0xFFC0C0C0, false);
            x += w + 2;
        }
        if (!ChatTweaks.buttons || minecraft.gui == null) return;
        ChatTweaks12111.Access chat = (ChatTweaks12111.Access) minecraft.gui.getChat();
        if (mouseX < 0 || chat.lads$hovered(height, mouseY) == null || mouseX >= chat.lads$hoverRight() + 3 * ChatTweaks.BUTTON + 2) return;
        int right = chat.lads$hoverRight(), top = chat.lads$hoverTop(), button = ChatTweaks.button(mouseX, right);
        for (int i = 0; i < 3; i++) {
            int left = right + i * (ChatTweaks.BUTTON + 1);
            graphics.fill(left, top, left + ChatTweaks.BUTTON, top + 9, button == i ? 0xE0303030 : 0xA0000000);
            graphics.drawString(font, i == 0 ? ChatTweaks.COPY_LABEL : i == 1 ? ChatTweaks.DELETE_LABEL : ChatTweaks.IMAGE_LABEL, left + 3, top + 1, button == i ? 0xFFFFFF55 : 0xFFC0C0C0, false);
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$click(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (ladsSearch != null && ladsSearch.isFocused() && !ladsSearch.isMouseOver(event.x(), event.y())) setFocused(input);
        if (input.getValue().startsWith("/")) return; // a command's suggestion list may cover the tabs and buttons: it gets the click
        if (ChatTweaks.buttons && event.button() == InputConstants.MOUSE_BUTTON_LEFT && minecraft.gui != null) {
            ChatTweaks12111.Access chat = (ChatTweaks12111.Access) minecraft.gui.getChat();
            var message = chat.lads$hovered(height, event.y());
            int button = message == null ? -1 : ChatTweaks.button((int) event.x(), chat.lads$hoverRight());
            if (button >= 0) {
                ChatTweaks12111.messageButton(message, button);
                cir.setReturnValue(true);
                return;
            }
        }
        int y = height - ChatTweaks.BAR_BOTTOM - ChatTweaks.BAR_HEIGHT, x = 2;
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || event.y() < y || event.y() >= y + ChatTweaks.BAR_HEIGHT) return;
        for (int i = 0; i < ChatTweaks.tabCount(); i++) {
            int w = font.width(ChatTweaks.tabName(i)) + 8;
            if (event.x() >= x && event.x() < x + w) {
                if (ChatTweaks.selectTab(i)) ChatTweaks12111.refilter();
                cir.setReturnValue(true);
                return;
            }
            x += w + 2;
        }
    }

    /** Typing in the search box: every key goes to it (Enter returns to the message); Ctrl+F jumps to it. */
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$searchKeys(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (ladsSearch == null || event.isEscape()) return;
        if (ladsSearch.isFocused()) {
            if (event.isConfirmation()) setFocused(input);
            else ladsSearch.keyPressed(event);
            cir.setReturnValue(true);
        } else if (event.key() == InputConstants.KEY_F && event.hasControlDown()) {
            setFocused(ladsSearch);
            cir.setReturnValue(true);
        }
    }

    /** Up, Down and Tab never move the focus (the search box is a second widget): Up/Down walk the sent history, Tab completes. */
    @WrapOperation(method = "keyPressed", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;keyPressed(Lnet/minecraft/client/input/KeyEvent;)Z"), require = 1)
    private boolean lads$noFocusKeys(ChatScreen self, KeyEvent event, Operation<Boolean> original) {
        return (event.key() != InputConstants.KEY_UP && event.key() != InputConstants.KEY_DOWN && event.key() != InputConstants.KEY_TAB) && original.call(self, event);
    }

    /**
     * Shift+Enter Keeps Chat Open: the close after a send is skipped and the input cleared; the history position goes past the new
     * line, and the exit reason goes back to what init set, so a later forced close still keeps the draft.
     */
    @WrapOperation(method = "keyPressed", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"), require = 1)
    private void lads$keepOpen(Minecraft client, Screen next, Operation<Void> original) {
        if (!ChatTweaks.keepOpen || !client.hasShiftDown()) {
            original.call(client, next);
            return;
        }
        input.setValue("");
        historyPos = client.gui.getChat().getRecentChat().size();
        exitReason = ChatScreen.ExitReason.INTERRUPTED;
    }

    /** Shortcuts: the typed line's first word expands ("/l" to "/lobby") before it is sent and kept in the history. */
    @ModifyVariable(method = "handleChatInput", at = @At("HEAD"), argsOnly = true, require = 1)
    private String lads$shortcut(String typed) {
        return ChatTweaks.expand(typed);
    }

    /** Unlimited Command Length: a command is not cut at 256 characters in singleplayer (the game's own server takes it). */
    @WrapOperation(method = "normalizeChatMessage", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/StringUtil;trimChatMessage(Ljava/lang/String;)Ljava/lang/String;"), require = 1)
    private String lads$longCommand(String message, Operation<String> original) {
        return message.startsWith("/") && ChatTweaks.longCommands(minecraft.hasSingleplayerServer()) ? message : original.call(message);
    }
}
