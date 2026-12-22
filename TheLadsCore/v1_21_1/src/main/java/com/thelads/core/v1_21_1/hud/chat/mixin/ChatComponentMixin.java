package com.thelads.core.v1_21_1.hud.chat.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.client.ChatAnimation;
import com.thelads.core.client.ChatHistory;
import com.thelads.core.client.ChatServerHistory;
import com.thelads.core.client.ChatTweaks;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.thelads.core.v1_21_1.hud.Hud121;
import com.thelads.core.v1_21_1.hud.Raised121;
import com.thelads.core.v1_21_1.hud.chat.ChatFeatures121;
import com.thelads.core.v1_21_1.hud.chat.ChatTweaks121;
import com.thelads.core.v1_21_1.hud.chat.NativeChatHeads121;
import com.thelads.core.v1_21_1.hud.chat.NativeHudInfo121;
import com.thelads.core.v1_21_1.hud.chat.NativeNicknames121;
import java.util.List;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The Chat module on 1.21.1 (the 26.3 ChatTweaksMixin26): size, line backgrounds, the newest message's slide and fade,
 * timestamps, Raised, Infinite History and Text Shadow; and the parity-1023 tweaks (ChatTweaks121): Compact Chat, tab and search
 * filters, mentions and profanity, Translate Chat, Chat Peek, Toggle Chat and History per Server. Display only: signed packets,
 * signatures and report logs stay intact.
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin implements ChatTweaks121.Access {
    @Unique private static final String ADD3 = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V";
    @Unique private static final String DISPLAY = "addMessageToDisplayQueue(Lnet/minecraft/client/GuiMessage;)V";
    @Unique private static final String QUEUE = "addMessageToQueue(Lnet/minecraft/client/GuiMessage;)V";
    @Unique private static final String DRAW_COMPONENT = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)I";

    @Unique private final ChatAnimation ladsAnimation = new ChatAnimation();
    @Unique private boolean ladsAnimating;
    @Unique private GuiMessage.Line ladsLine;
    @Unique private float ladsProgress = 1f;
    @Unique private int ladsWidthKey = Integer.MIN_VALUE;
    /** Infinite History: allMessages[0, ladsLaidOut) have their lines in trimmedMessages; -1 while every message has (vanilla). */
    @Unique private int ladsLaidOut = -1;
    /** The newest stored message (Compact Chat stacks onto it), the message being added passes the tab/search filter, and its translation. */
    @Unique private GuiMessage ladsNewest;
    @Unique private boolean ladsShown = true;
    @Unique private ChatTweaks121.Pending ladsPending;
    /** Copy and Delete Buttons: the lines the message being added got (they learn their stored message as it ends), the content as it arrived (for the log), the hovered line. */
    @Unique private final List<GuiMessage.Line> ladsAdded = new java.util.ArrayList<>(4);
    @Unique private int ladsHoverTop, ladsHoverRight;
    @Unique private Component ladsOriginal;
    @Unique private boolean ladsSlid;
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private List<GuiMessage> allMessages;
    @Shadow @Final private List<GuiMessage.Line> trimmedMessages;
    @Shadow private int chatScrollbarPos;
    @Shadow public abstract int getWidth();
    @Shadow public abstract double getScale();
    @Shadow public abstract int getLinesPerPage();
    @Shadow public abstract void rescaleChat();
    @Shadow private void refreshTrimmedMessages() { throw new AssertionError(); }
    @Shadow private int getLineHeight() { throw new AssertionError(); }

    @Override public int lads$hoverTop() { return ladsHoverTop; }
    @Override public int lads$hoverRight() { return ladsHoverRight; }

    /** As render lays the open chat out (scaled, 4 in from the left, above Raised's lift): the line row at mouseY. */
    @Override public GuiMessage lads$hovered(double mouseY) {
        double scale = getScale();
        int bottom = Mth.floor((minecraft.getWindow().getGuiScaledHeight() - Raised121.chatLift() - 40) / scale), entry = getLineHeight();
        int row = Mth.floor((bottom - mouseY / scale) / entry);
        if (row < 0 || row >= Math.min(getLinesPerPage(), trimmedMessages.size() - chatScrollbarPos)) return null;
        ladsHoverTop = (int) Math.floor((bottom - (row + 1) * entry) * scale);
        ladsHoverRight = (int) Math.ceil((Mth.ceil(getWidth() / scale) + 12) * scale);
        return ((ChatTweaks121.Parent) (Object) trimmedMessages.get(row + chatScrollbarPos)).lads$parent();
    }

    @Override public List<GuiMessage> lads$messages() { return allMessages; }

    @Override public void lads$relayout() {
        ladsNewest = null;
        ChatTweaks.breakRepeat();
        refreshTrimmedMessages();
    }

    /** History per Server: the messages are kept for the server they came from before vanilla clears them (disconnect). */
    @Inject(method = "clearMessages", at = @At("HEAD"), require = 1)
    private void lads$keepHistory(boolean history, CallbackInfo ci) {
        ChatServerHistory.clearing(allMessages);
        ladsNewest = null;
        ChatTweaks.breakRepeat();
    }

    /** Chat Peek: while its key is held the chat shows as if open (every line, no fade). */
    @Inject(method = "isChatFocused", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$peek(CallbackInfoReturnable<Boolean> cir) {
        if (ChatTweaks.peeking) cir.setReturnValue(true);
    }

    /** Toggle Chat: the hidden chat still shows while typing in it or peeking. */
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$hidden(GuiGraphics graphics, int tick, int mouseX, int mouseY, boolean focused, CallbackInfo ci) {
        if (ChatTweaks.hidden && !ChatTweaks.peeking && !(minecraft.screen instanceof net.minecraft.client.gui.screens.ChatScreen)) ci.cancel();
    }

    /** Chat Tabs and Chat Search: a message outside the chosen tab or search is stored but not laid out. */
    @Inject(method = DISPLAY, at = @At("HEAD"), require = 1)
    private void lads$filter(GuiMessage message, CallbackInfo ci) {
        ladsShown = ChatTweaks121.shown(message.content());
        ladsAdded.clear();
    }

    @WrapWithCondition(method = DISPLAY, at = @At(value = "INVOKE", target = "Ljava/util/List;add(ILjava/lang/Object;)V", ordinal = 0), require = 1)
    private boolean lads$filteredLine(List<?> lines, int index, Object line) {
        if (ladsShown) ladsAdded.add((GuiMessage.Line) line);
        return ladsShown;
    }

    /** Infinite History (ChatHistory): the 100-message and 100-line caps become the ceiling. */
    @ModifyConstant(method = {DISPLAY, QUEUE}, constant = @Constant(intValue = 100), require = 2)
    private int lads$historyCap(int vanilla) {
        return ChatFeatures121.historyLimit(vanilla);
    }

    /** The lines learn their stored message, as it arrives and as it is wrapped again. */
    @Inject(method = DISPLAY, at = @At("RETURN"), require = 1)
    private void lads$linesLaidOut(GuiMessage message, CallbackInfo ci) {
        for (GuiMessage.Line line : ladsAdded) ((ChatTweaks121.Parent) (Object) line).lads$parent(message);
        ladsAdded.clear();
    }

    @Inject(method = ADD3, at = @At("RETURN"), require = 1)
    private void lads$newMessageStored(CallbackInfo ci) {
        if (ladsLaidOut >= 0) ladsLaidOut = Math.min(ladsLaidOut + 1, allMessages.size());
        ladsNewest = allMessages.isEmpty() ? null : allMessages.get(0);
        if (ladsPending != null) ladsPending.message = ladsNewest;
        ladsPending = null;
    }

    /** A resize or deleted message lays out only the lines near the scroll position, not the whole history. */
    @Inject(method = "refreshTrimmedMessages", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$lazyRefresh(CallbackInfo ci) {
        if (!ChatFeatures121.lazyHistory()) {
            ladsLaidOut = -1;
            return;
        }
        ci.cancel();
        trimmedMessages.clear();
        ladsLaidOut = 0;
        lads$layOut(chatScrollbarPos + getLinesPerPage() + ChatHistory.AHEAD);
    }

    @Inject(method = "scrollChat", at = @At("HEAD"), require = 1)
    private void lads$layOutOlder(int dir, CallbackInfo ci) {
        if (ChatFeatures121.lazyHistory()) lads$layOut(chatScrollbarPos + dir + getLinesPerPage() + ChatHistory.AHEAD);
    }

    @Unique
    private void lads$layOut(int lines) {
        if (ladsLaidOut < 0) return;
        int width = Mth.floor(getWidth() / getScale());
        ladsLaidOut = ChatHistory.layOut(allMessages, ladsLaidOut, trimmedMessages, lines, message -> ChatTweaks121.shown(message.content()),
            message -> {
                List<GuiMessage.Line> parts = NativeChatHeads121.split(minecraft.font, message, width);
                for (GuiMessage.Line part : parts) ((ChatTweaks121.Parent) (Object) part).lads$parent(message);
                return parts;
            });
    }

    /** The newest message starts sliding in as it is added. */
    @Inject(method = ADD3, at = @At("HEAD"), require = 1)
    private void lads$newestMessage(CallbackInfo ci) {
        ladsAnimation.start(minecraft.gui.getGuiTicks());
    }

    /**
     * Nametags renames, the chat tweaks (ChatTweaks121: Compact Chat removes the copy before and counts, mentions, profanity,
     * translation) and Timestamps, written once as the message arrives; then the sender its chat head is for (Chat Heads).
     */
    @ModifyArg(method = ADD3, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/GuiMessage;<init>(ILnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V"), index = 1, require = 1)
    private Component lads$message(Component content) {
        ladsOriginal = content;
        Component renamed = NativeNicknames121.rename(content);
        ChatTweaks121.server(this);
        String plain = renamed.getString();
        long now = System.currentTimeMillis();
        int repeat = ChatTweaks.repeat(plain, now);
        if (repeat > 1 && ladsNewest != null && !allMessages.isEmpty() && allMessages.get(0) == ladsNewest) {
            allMessages.remove(0);
            refreshTrimmedMessages();
        } else if (repeat > 1) { // the copy before is gone (deleted, cleared): this one starts a new count
            ChatTweaks.breakRepeat();
            repeat = ChatTweaks.repeat(plain, now);
        }
        ladsPending = ChatTweaks121.translate(plain);
        Component message = NativeHudInfo121.timestamp(ChatTweaks121.incoming(renamed, plain, repeat));
        NativeChatHeads121.prepare(message);
        return message;
    }

    /** The chat log keeps the message as it arrived, without timestamps or repeat counts. */
    @ModifyArg(method = ADD3, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;logChatMessage(Lnet/minecraft/client/GuiMessage;)V"), require = 1)
    private GuiMessage lads$logged(GuiMessage message) {
        return new GuiMessage(message.addedTime(), ladsOriginal, message.signature(), message.tag());
    }

    @Inject(method = "getWidth(D)I", at = @At("HEAD"), cancellable = true, require = 1)
    private static void lads$chatWidth(double widthOption, CallbackInfoReturnable<Integer> cir) {
        if (Hud121.enabled("Chat")) cir.setReturnValue((int) Hud121.number("Chat", "Chat Width", 320));
    }

    @Inject(method = "getHeight(D)I", at = @At("HEAD"), cancellable = true, require = 1)
    private static void lads$chatHeight(double heightOption, CallbackInfoReturnable<Integer> cir) {
        if (Hud121.enabled("Chat")) cir.setReturnValue((int) Hud121.number("Chat", "Chat Height", 180));
    }

    @Inject(method = "render", at = @At("HEAD"), require = 1)
    private void lads$beginChat(CallbackInfo ci) {
        // Chat Width moved with the slider (or the module was switched): lines are wrapped again, as vanilla's own width option does.
        int key = Hud121.enabled("Chat") ? (int) Hud121.number("Chat", "Chat Width", 320) : -1;
        if (ladsWidthKey != Integer.MIN_VALUE && ladsWidthKey != key) rescaleChat();
        ladsWidthKey = key;
        ladsAnimating = Hud121.enabled("Chat") && Hud121.bool("Chat", "Message Animations", true) && ladsAnimation.running();
        ladsProgress = 1f;
        ladsLine = null;
    }

    /** The line the loop is on: its age keys the slide-in. */
    @ModifyVariable(method = "render", at = @At("STORE"), ordinal = 0, require = 1)
    private GuiMessage.Line lads$currentLine(GuiMessage.Line line) {
        ladsLine = line;
        return line;
    }

    /**
     * The line's fade factor, render's fourth double (after the chat opacity, the background opacity and the line spacing): only the
     * newest message fades in, and its background, text and sign indicator fade with it.
     */
    @ModifyVariable(method = "render", at = @At("STORE"), ordinal = 3, require = 1)
    private double lads$fade(double factor) {
        ladsProgress = ladsAnimating && ladsLine != null ? ladsAnimation.progress(ladsLine.addedTime()) : 1f;
        return ladsProgress >= 1f ? factor : factor * ChatAnimation.fade(ladsProgress);
    }

    /** The slide: 1.21.1 has no pose of its own per line, so one is pushed before the line's background and popped after its text. */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 0), require = 1)
    private void lads$slide(GuiGraphics graphics, int tick, int mouseX, int mouseY, boolean focused, CallbackInfo ci) {
        ladsSlid = ladsProgress < 1f;
        if (!ladsSlid) return;
        graphics.pose().pushPose();
        graphics.pose().translate(ChatAnimation.slide(ladsProgress), 0f, 0f);
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V", ordinal = 0, shift = At.Shift.AFTER), require = 1)
    private void lads$slid(GuiGraphics graphics, int tick, int mouseX, int mouseY, boolean focused, CallbackInfo ci) {
        if (ladsSlid) graphics.pose().popPose();
        ladsSlid = false;
    }

    /** Second option read in the render body is textBackgroundOpacity; zero hides only the black line boxes. */
    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;", ordinal = 1), require = 1)
    private Object lads$chatBackground(Object opacity) {
        return Hud121.enabled("Chat") && !Hud121.bool("Chat", "Chat Background", true) ? (Object) 0.0D : opacity;
    }

    /** The queued-messages text ("chat.queue") with the Chat module's Text Shadow; chat lines are handled by ChatHeadsComponentMixin. */
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = DRAW_COMPONENT), require = 1)
    private int lads$queueText(GuiGraphics graphics, Font font, Component text, int x, int y, int color, Operation<Integer> original) {
        return ChatHistory.shadow() ? original.call(graphics, font, text, x, y, color) : graphics.drawString(font, text, x, y, color, false);
    }

    /** Raised, and Above Armor Bar: chat lays out above a shorter screen, so it is drawn, hovered and clicked that much higher. */
    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;guiHeight()I"), require = 1)
    private int lads$raiseChat(int height) {
        return height - Raised121.chatLift();
    }

    @ModifyExpressionValue(method = {"screenToChatY", "handleChatQueueClicked"}, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;getGuiScaledHeight()I"), require = 2)
    private int lads$raiseChatPointer(int height) {
        return height - Raised121.chatLift();
    }
}
