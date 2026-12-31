package com.thelads.core.v1_21_1.mixin.menus;

import com.thelads.core.client.gui.SunflowerDecor;
import com.thelads.core.client.gui.LadsPalette;
import com.thelads.core.client.title.ButtonLift;
import com.thelads.core.client.title.PauseMenuLayout;
import com.thelads.core.client.title.RecordingControls;
import com.thelads.core.client.title.TitleScreenTheme;
import com.thelads.core.v1_21_1.adapter.GuiGraphicsLadsAdapter121;
import com.thelads.core.v1_21_1.cosmetics.anim.CosmeticsScreen121;
import com.thelads.core.v1_21_1.gui.CompactButton121;
import com.thelads.core.v1_21_1.gui.LadsSettingsScreen121;
import com.thelads.core.v1_21_1.gui.PauseMultiplayer121;
import com.thelads.core.v1_21_1.gui.ReplayScreens121;
import com.thelads.core.v1_21_1.gui.TitleExtrasScreen121;
import com.thelads.core.v1_21_1.gui.Widgets121;
import com.thelads.core.v1_21_1.social.FriendsScreen121;
import com.thelads.core.v1_21_1.social.HostScreen121;
import com.thelads.core.v1_21_1.social.SocialBridge121;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The Lads pause menu on 1.21.1 (same grouping as 26.3's, PauseMenuLayout): Lads Client and Multiplayer (and Replays) added
 * to vanilla's grid, other mods' small icon buttons gathered under Extras, everything laid out in
 * pairs over the Lads backdrop. Other mods' full-width buttons (Forge/Quark/Create/...) stay reachable as ordinary rows.
 */
@Mixin(PauseScreen.class)
public abstract class PauseScreenMixin extends Screen {
    @Shadow @Final private boolean showPauseMenu;
    @Unique private final List<AbstractWidget> ladsExtras = new ArrayList<>();
    @Unique private Button ladsExtrasButton;
    @Unique private CompactButton121 ladsFullscreenButton;
    @Unique private CompactButton121 ladsSwitchButton;
    @Unique private boolean ladsLayoutReady;
    @Unique private final java.util.Map<Button, PauseMenuLayout.Slot> ladsRecording = new java.util.HashMap<>();

    protected PauseScreenMixin() {
        super(Component.empty());
    }

    @Unique
    private void ladsLayout() {
        if (!showPauseMenu) return;
        boolean changed = !ladsLayoutReady;

        for (var child : List.copyOf(children())) {
            if (child instanceof AbstractWidget widget && widget != ladsFullscreenButton && widget != ladsSwitchButton) {
                if (widget.getClass().getName().equals(RecordingControls.CAPTION_CLASS)) {
                    removeWidget(widget);
                    changed = true;
                    continue;
                }
                // Flashback's controls become Lads buttons that press the originals, instead of landing in Extras.
                if (widget instanceof Button original && original.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents words
                    && RecordingControls.slot(words.getKey()) != null) {
                    removeWidget(original);
                    changed = true;
                    Button own = Button.builder(Component.literal(RecordingControls.label(words.getKey())), b -> original.onPress()).width(204).build();
                    ladsRecording.put(own, RecordingControls.slot(words.getKey()));
                    addRenderableWidget(own);
                    continue;
                }
                if (widget.getClass().getName().startsWith("gg.essential.")) {
                    widget.visible = false;
                    removeWidget(widget);
                    changed = true;
                } else if (widget instanceof Button btn && btn != ladsExtrasButton && btn.getWidth() <= 30) {
                    if (!ladsExtras.contains(btn)) ladsExtras.add(btn);
                    btn.visible = false;
                    removeWidget(btn);
                    changed = true;
                } else if (widget instanceof Button btn && btn.getMessage().getString().equals(Component.translatable("menu.shareToLan").getString())) {
                    btn.visible = false;
                    removeWidget(btn);
                    changed = true;
                }
            }
        }

        if (!changed) return;
        ladsLayoutReady = true;
        if (!ladsExtras.isEmpty() && ladsExtrasButton == null) {
            ladsExtrasButton = addRenderableWidget(Button.builder(Component.literal("Extras..."),
                b -> minecraft.setScreen(new TitleExtrasScreen121(this, ladsExtras))).bounds(0, 0, 204, 20).build());
        }
        var buttons = children().stream().filter(c -> c instanceof Button && c != ladsFullscreenButton && c != ladsSwitchButton).map(c -> (Button) c).toList();
        int bottom = height - 32;
        int top = Math.max(62, 12 + Math.min(64, height / 6) + 18);
        var slots = buttons.stream().map(this::ladsSlot).toList();
        var boxes = PauseMenuLayout.arrange(slots, width, top, bottom);
        for (int i = 0; i < buttons.size(); i++) {
            var widget = buttons.get(i);
            var box = boxes.get(i);
            Widgets121.setBounds(widget, box.x(), box.y(), box.width(), box.height());
            String icon = slots.get(i) == PauseMenuLayout.Slot.OTHER && buttons.get(i).getMessage().getString().startsWith("Friends")
                ? "user" : buttons.get(i).getMessage().getString().equals("Resume") ? "play" : PauseMenuLayout.icon(slots.get(i));
            ButtonLift.enable(widget, icon);
        }
    }

    @Unique
    private PauseMenuLayout.Slot ladsSlot(Button button) {
        if (ladsRecording.containsKey(button)) return ladsRecording.get(button);
        String text = button.getMessage().getString();
        if (text.equals("Server List")) return PauseMenuLayout.Slot.MULTIPLAYER;
        if (button == ladsExtrasButton) return PauseMenuLayout.Slot.EXTRAS;
        if (text.equals("Lads Client")) return PauseMenuLayout.Slot.LADS;
        if (text.equals("Cosmetics")) return PauseMenuLayout.Slot.COSMETICS;
        if (text.equals("Screenshots")) return PauseMenuLayout.Slot.SCREENSHOTS;
        if (text.equals(com.thelads.core.client.LadsNetwork.TITLE_LABEL) || text.equals(com.thelads.core.client.LadsNetwork.HUB_LABEL)) return PauseMenuLayout.Slot.NETWORK;
        if (text.equals("Replays")) return PauseMenuLayout.Slot.REPLAYS;
        if (text.contains("Host") || text.contains("Invite") || text.equals("Multiplayer Options")) return PauseMenuLayout.Slot.WORLD;
        String[][] keys = {{"menu.returnToGame", "BACK"}, {"gui.advancements", "ADVANCEMENTS"}, {"gui.stats", "STATS"}, {"menu.options", "OPTIONS"},
            {"menu.multiplayer", "MULTIPLAYER"}, {"menu.multiplayerOptions.button", "WORLD"}, {"options.worldOptions.button", "WORLD"},
            {"menu.worldOptions", "WORLD"}, {"menu.shareToLan", "WORLD"}, {"menu.returnToMenu", "QUIT"}, {"menu.disconnect", "QUIT"}};
        for (String[] key : keys) {
            if (text.equals(Component.translatable(key[0]).getString())) return PauseMenuLayout.Slot.valueOf(key[1]);
        }
        return PauseMenuLayout.Slot.OTHER;
    }

    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void ladsPauseTheme(GuiGraphics g, int mx, int my, float dt, CallbackInfo ci) {
        if (!showPauseMenu) return;
        ladsLayout();
        // 1.21.1 blurs whatever is already on screen when a screen background draws: the world first, the Lads chrome after it.
        renderBackground(g, mx, my, dt);
        ladsBackgroundDrawn = true;
        g.fill(0, 0, width, height, LadsPalette.pack(0xB8100B16, 0xB8100B10));
        g.fill(0, 0, width, 2, LadsPalette.pack(0xFF9C7FD6, 0xFFCF1535));
        var adapter = new GuiGraphicsLadsAdapter121(g, font);
        int logoHeight = Math.min(64, height / 6);
        TitleScreenTheme.renderLogo(adapter, width / 2, 12, logoHeight);
        RecordingControls.draw(adapter, width / 2, 16 + logoHeight);
        // Right of the logo's widest line.
        int logoHalf = Math.round(Math.max(font.width("LADS") * 2, font.width("C L I E N T")) * Math.max(.5f, logoHeight / 42f) / 2);
        SunflowerDecor.corner(adapter, width / 2 + logoHalf + 6, 12 + (logoHeight - 12) / 2, 12);
        g.fill(16, height - 29, width - 16, height - 28, LadsPalette.pack(0x2933224A, 0x2944202A));
        TitleScreenTheme.renderAccount(adapter, height, minecraft.getUser().getName(), Math.min(170, width - 32));
        var switchBox = TitleScreenTheme.pauseSwitch(adapter, ladsFullscreenButton.getX());
        ladsSwitchButton.setBounds(switchBox.x(), switchBox.y(), switchBox.width(), switchBox.height());
        if (!com.thelads.core.client.ConfirmDisconnectHelper.isConfirming(System.currentTimeMillis())) {
            for (var child : children()) {
                if (child instanceof Button b && b.getMessage().getString().contains("Confirm Disconnect?")) {
                    b.setMessage(Component.translatable(minecraft != null && !minecraft.isLocalServer() ? "menu.disconnect" : "menu.returnToMenu"));
                }
            }
        }
        try {
            super.render(g, mx, my, dt);
        } finally {
            ladsBackgroundDrawn = false;
        }
        ci.cancel();
    }

    @Unique private boolean ladsBackgroundDrawn;

    /** Vanilla's rule (only with the pause menu showing), and only once a frame: the themed menu draws it before its own chrome. */
    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float dt) {
        if (showPauseMenu && !ladsBackgroundDrawn) super.renderBackground(g, mx, my, dt);
    }

    @Inject(method = "init()V", at = @At("TAIL"), require = 1)
    private void ladsRemoveReportButtons(CallbackInfo ci) {
        ladsLayoutReady = false;
        ladsExtras.clear();
        ladsRecording.clear();
        ladsExtrasButton = null;
        ladsFullscreenButton = null;
        if (showPauseMenu) {
            ladsFullscreenButton = addRenderableWidget(CompactButton121.fullscreen());
            ladsFullscreenButton.placeFullscreen(font, width);
            ladsSwitchButton = addRenderableWidget(new CompactButton121(0, 0, 1, 1, Component.literal(TitleScreenTheme.PAUSE_SWITCH),
                () -> "switch", button -> minecraft.setScreen(new com.thelads.core.v1_21_1.gui.AccountSwitcherScreen121(this))));
        }
        for (var child : List.copyOf(children())) {
            if (child instanceof AbstractWidget widget) {
                String text = widget.getMessage().getString();
                if (widget instanceof StringWidget) {
                    removeWidget(widget);
                    continue;
                }
                if (text.equals(Component.translatable("menu.sendFeedback").getString())
                    || text.equals(Component.translatable("menu.reportBugs").getString())
                    || text.equals(Component.translatable("menu.playerReporting").getString())) {
                    removeWidget(widget);
                }
            }
        }
        for (var child : List.copyOf(children())) {
            if (child instanceof Button btn && ladsSlot(btn) == PauseMenuLayout.Slot.QUIT) {
                removeWidget(btn);
                addRenderableWidget(Button.builder(btn.getMessage(), b -> {
                    boolean isMultiplayer = minecraft != null && !minecraft.isLocalServer();
                    com.thelads.core.config.Module mod = com.thelads.core.config.ModuleManager.getInstance().getModule("ConfirmDisconnect");
                    boolean enabled = mod instanceof com.thelads.core.modules.ConfirmDisconnectModule cdm && cdm.isEnabled();
                    long timeout = mod instanceof com.thelads.core.modules.ConfirmDisconnectModule cdm ? cdm.getTimeoutMillis() : 3000L;
                    if (!com.thelads.core.client.ConfirmDisconnectHelper.onClickDisconnect(System.currentTimeMillis(), timeout, isMultiplayer, enabled)) {
                        b.setMessage(Component.literal("\u00a7cConfirm Disconnect?"));
                        return;
                    }
                    btn.onPress();
                }).bounds(btn.getX(), btn.getY(), btn.getWidth(), btn.getHeight()).build());
            }
        }
    }

    @Inject(method = "createPauseMenu()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/layouts/GridLayout;arrangeElements()V"),
        require = 1)
    private void ladsAddPauseButton(CallbackInfo ci, @Local GridLayout.RowHelper ladsPauseRows) {
        ladsPauseRows.addChild(Button.builder(Component.literal("Lads Client"),
            button -> minecraft.setScreen(new LadsSettingsScreen121(this))).width(204).build(), 2);
        ladsPauseRows.addChild(Button.builder(Component.literal("Server List"),
            button -> PauseMultiplayer121.open(this)).width(204).build(), 2);
        String ladsNetwork = com.thelads.core.client.LadsNetwork.pauseLabel(PauseMultiplayer121::serverHas);
        if (ladsNetwork != null)
            ladsPauseRows.addChild(Button.builder(Component.literal(ladsNetwork),
                button -> PauseMultiplayer121.network(this)).width(204).build(), 2);
        ladsPauseRows.addChild(Button.builder(Component.literal("Screenshots"),
            button -> com.thelads.core.v1_21_1.feature.screenshots.ScreenshotViewer121.openFromMenu(this)).width(204).build(), 2);
        ladsPauseRows.addChild(Button.builder(Component.literal("Cosmetics"),
            button -> minecraft.setScreen(new CosmeticsScreen121(this))).width(204).build(), 2);
        ladsPauseRows.addChild(Button.builder(SocialBridge121.friendsButtonLabel(),
            button -> minecraft.setScreen(new FriendsScreen121(this))).width(204).build(), 2);
        // Always there for the world's owner: vanilla leaves "Open to LAN" out once the world is open.
        if (minecraft.hasSingleplayerServer()) {
            ladsPauseRows.addChild(Button.builder(Component.literal("Multiplayer Options"),
                button -> minecraft.setScreen(new HostScreen121(this))).width(204).build(), 2);
        }
        if (ReplayScreens121.available()) {
            ladsPauseRows.addChild(Button.builder(Component.literal("Replays"),
                button -> ReplayScreens121.open(this)).width(204).build(), 2);
        }
        LoggerFactory.getLogger("TheLadsCore").info("Lads Client pause-menu button initialized");
    }
}
