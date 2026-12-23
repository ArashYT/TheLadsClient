package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.client.LadsNetwork;
import com.thelads.core.client.title.TitleNoir;
import com.thelads.core.client.title.TitleScreenTheme;
import com.thelads.core.modules.TitleScreenModule;
import com.thelads.core.v1_21_11.adapter.GuiGraphicsLadsAdapter;
import com.thelads.core.v1_21_11.gui.AccountSwitcherScreen12111;
import com.thelads.core.v1_21_11.gui.CompactButton12111;
import com.thelads.core.v1_21_11.gui.LadsSettingsScreen12111;
import com.thelads.core.v1_21_11.gui.TitleExtrasScreen12111;
import com.thelads.core.v1_21_11.gui.TitleWidgetRegistry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen implements com.thelads.core.v1_21_11.gui.InputCapture {
    @Unique private boolean ladsMouseSeen;
    @Unique private int ladsLastMouseX, ladsLastMouseY;
    @Unique private List<AbstractWidget> ladsTitleWidgets = new ArrayList<>();
    @Unique private TitleNoir.Layout ladsNoirLayout;
    @Unique private boolean ladsLegacy;
    @Unique private Button ladsLayoutToggle;
    @Unique private Button ladsPanoramaButton;
    @Unique private Button ladsUpdateButton;
    @Unique private TitleScreenTheme.Layout ladsTitleLayout;
    @Unique private boolean ladsCustomTitle;
    @Unique private int ladsLayoutWidth;
    @Unique private int ladsLayoutHeight;
    @Unique private Button ladsSettingsButton;
    @Unique private Button ladsCosmeticsButton;
    @Unique private Button ladsFriendsButton;
    @Unique private Button ladsFullscreenButton;
    @Unique private Button ladsLanguageButton;
    @Unique private Button ladsReplaysButton;
    @Unique private Button ladsQuitButton;
    @Unique private Button ladsSwitchVersionButton;
    @Unique private Button ladsNetworkButton;
    @Unique private Button ladsSwitchButton;
    @Unique private Button ladsMoreButton;
    @Unique private List<AbstractWidget> ladsExtraWidgets = new ArrayList<>();
    @Unique private long ladsLastFrameNanos;
    @Unique private double ladsAnimationSeconds;

    protected TitleScreenMixin() {
        super(Component.empty());
    }

    @Inject(method = "init()V", at = @At("TAIL"), require = 1)
    private void ladsArrangeTitle(CallbackInfo ci) {
        com.thelads.core.v1_21_11.feature.SharedContentProbe.runOnce();
        com.thelads.core.mods.ModInventoryModel.requestAtFirstTitleScreen();
        com.thelads.core.mods.ModInventoryModel.logAtFirstTitleScreen();
        for (AbstractWidget widget : ladsTitleWidgets) TitleWidgetRegistry.unregister(widget);
        ladsTitleWidgets = new ArrayList<>();
        ladsTitleLayout = null;
        ladsExtraWidgets = new ArrayList<>();
        ladsCustomTitle = com.thelads.core.v1_21_11.feature.NativeFeatures.enabled("TitleScreen");
        if (!ladsCustomTitle) return;
        ladsSettingsButton = addRenderableWidget(Button.builder(Component.literal("Lads Mods"),
            button -> minecraft.setScreen(new LadsSettingsScreen12111(this))).bounds(0, 0, 1, 1).build());
        ladsFriendsButton = addRenderableWidget(Button.builder(com.thelads.core.v1_21_11.social.SocialBridge12111.friendsButtonText(),
            button -> minecraft.setScreen(new com.thelads.core.v1_21_11.social.FriendsScreen12111(this))).bounds(0, 0, 1, 1).build());
        ladsCosmeticsButton = addRenderableWidget(Button.builder(Component.literal("Cosmetics"),
            button -> minecraft.setScreen(new com.thelads.core.v1_21_11.cosmetics.anim.CosmeticsScreen12111(this))).bounds(0, 0, 1, 1).build());
        ladsMoreButton = addRenderableWidget(Button.builder(Component.literal("More..."),
            button -> minecraft.setScreen(new TitleExtrasScreen12111(this, ladsExtraWidgets))).bounds(0, 0, 1, 1).build());
        ladsReplaysButton = addRenderableWidget(Button.builder(Component.literal("Replays"),
            button -> com.thelads.core.v1_21_11.gui.FlashbackScreens.open(this)).bounds(0, 0, 1, 1).build());
        ladsQuitButton = addRenderableWidget(Button.builder(Component.translatable("menu.quit"),
            button -> minecraft.setScreen(new com.thelads.core.v1_21_11.gui.QuitConfirmScreen12111(this))).bounds(0, 0, 1, 1).build());
        ladsSwitchVersionButton = addRenderableWidget(Button.builder(Component.literal("Switch Versions"),
            button -> minecraft.setScreen(new com.thelads.core.v1_21_11.gui.VersionSwitchScreen12111(this))).bounds(0, 0, 1, 1).build());
        ladsNetworkButton = !LadsNetwork.titleButton() ? null : addRenderableWidget(Button.builder(Component.literal(LadsNetwork.TITLE_LABEL),
            button -> com.thelads.core.v1_21_11.gui.PauseMultiplayer.joinNetwork(new JoinMultiplayerScreen(this)))
            .tooltip(Tooltip.create(Component.literal(LadsNetwork.TOOLTIP))).bounds(0, 0, 1, 1).build());
        // Beside the account name (placed each frame after it)
        ladsSwitchButton = addRenderableWidget(new CompactButton12111(0, 0, 1, 1, Component.literal(TitleScreenTheme.SWITCH),
            () -> "switch", button -> minecraft.setScreen(new AccountSwitcherScreen12111(this))));
        ladsSwitchButton.setTooltip(Tooltip.create(Component.literal("Switch account")));
        ladsSwitchButton.setTabOrderGroup(200);

        // Header controls (top right)
        ladsFullscreenButton = addRenderableWidget(new CompactButton12111(width - 26, 6, 20, 20, Component.translatable("options.fullscreen"),
            () -> minecraft.options.fullscreen().get() ? "windowed" : "fullscreen", CompactButton12111::toggleFullscreen));
        ladsFullscreenButton.setTabOrderGroup(201);
        ladsLanguageButton = addRenderableWidget(new CompactButton12111(width - 50, 6, 20, 20, Component.translatable("options.language"),
            () -> "globe", button -> minecraft.setScreen(new net.minecraft.client.gui.screens.options.LanguageSelectScreen(this, minecraft.options, minecraft.getLanguageManager()))));
        ladsLanguageButton.setTooltip(Tooltip.create(Component.translatable("options.language")));
        ladsLanguageButton.setTabOrderGroup(202);
        ladsLayoutToggle = addRenderableWidget(new CompactButton12111(0, 6, 20, 20, Component.literal(TitleScreenTheme.layoutToggleLabel()),
            () -> "layout", button -> com.thelads.core.client.title.TitleOverlay.openLayout(button.getX(), button.getY(), button.getWidth(), button.getHeight())));
        ladsLayoutToggle.setTabOrderGroup(203);
        ladsPanoramaButton = addRenderableWidget(new CompactButton12111(0, 6, 20, 20, Component.literal(TitleScreenTheme.CHANGE_PANORAMA),
            () -> "mountain", button -> com.thelads.core.client.title.TitleOverlay.openPanorama(button.getX(), button.getY(), button.getWidth(), button.getHeight())));
        ladsPanoramaButton.setTabOrderGroup(204);
        ladsUpdateButton = addRenderableWidget(new CompactButton12111(0, 6, 20, 20, Component.literal(TitleScreenTheme.UPDATE),
            () -> "refresh", button -> com.thelads.core.client.LauncherUpdate.press(() -> minecraft.stop())));
        ladsUpdateButton.setTabOrderGroup(205);
        ladsUpdateButton.setTooltip(Tooltip.create(Component.literal(TitleScreenTheme.UPDATE_TOOLTIP)));
        ladsUpdateButton.visible = false;

        // Fabric screen events and other init mixins may still add or move widgets after this callback.
        // Leave their native geometry intact until the first draw has the complete widget set.
        com.thelads.core.client.title.TitleOverlay.reset(); // the Panorama list starts closed
        com.thelads.core.client.title.TitleOverlay.enableChat();
        ladsLastFrameNanos = 0;
        com.thelads.core.config.BuiltInIntegrations.verifyLoadedAdapters();
        com.thelads.core.config.IntegrationRuntimeProbe.run();
    }

    /** Legacy: GUI scale 3 everywhere; the new layout picks its own. */
    @Unique
    private double ladsWindowPerPixel() {
        return ladsLegacy ? 3.0 : TitleNoir.windowPerCanvasPixel(minecraft.getWindow().getWidth(), minecraft.getWindow().getHeight());
    }

    @Unique
    private int ladsTargetWidth() {
        if (minecraft.getWindow().getWidth() <= 0) return width;
        return (int) Math.round(minecraft.getWindow().getWidth() / ladsWindowPerPixel());
    }

    @Unique
    private int ladsTargetHeight() {
        if (minecraft.getWindow().getHeight() <= 0) return height;
        return (int) Math.round(minecraft.getWindow().getHeight() / ladsWindowPerPixel());
    }

    @Unique
    private float ladsMatrixScale() {
        return (float) height / (float) Math.max(1, ladsTargetHeight());
    }

    @Unique
    private void ladsEnsureTitleLayout() {
        boolean legacy = TitleScreenModule.legacyLayout(), switched = legacy != ladsLegacy;
        ladsLegacy = legacy;
        ladsUpdateButton.visible = com.thelads.core.client.LauncherUpdate.available() != null;
        int targetW = ladsTargetWidth(), targetH = ladsTargetHeight();
        boolean changed = ladsTitleLayout == null || switched || ladsLayoutWidth != targetW || ladsLayoutHeight != targetH;
        if (!changed) {
            int index = 0;
            for (GuiEventListener child : children()) {
                if (!(child instanceof AbstractWidget widget) || ladsOverlayTool(widget) || ladsOwnControl(widget)) continue;
                if (index >= ladsTitleWidgets.size() || ladsTitleWidgets.get(index) != widget) {
                    changed = true;
                    break;
                }
                index++;
            }
            changed |= index != ladsTitleWidgets.size();
        }
        if (!changed) return;
        for (AbstractWidget widget : ladsTitleWidgets) TitleWidgetRegistry.unregister(widget);
        ladsTitleWidgets = new ArrayList<>();
        // Reuse every original widget, including restricted multiplayer, demo and late mod actions.
        for (GuiEventListener child : children()) {
            if (child instanceof AbstractWidget widget && !ladsOverlayTool(widget) && !ladsOwnControl(widget)) ladsTitleWidgets.add(widget);
        }
        // Keep the home screen focused. All secondary native/mod actions remain in More.
        for (AbstractWidget widget : List.copyOf(ladsTitleWidgets)) {
            String key = ladsMessageKey(widget);
            boolean main = widget == ladsSettingsButton || widget == ladsMoreButton
                || widget == ladsReplaysButton || widget == ladsCosmeticsButton || widget == ladsFriendsButton
                || widget == ladsQuitButton || widget == ladsSwitchVersionButton || widget == ladsNetworkButton
                || ladsIsModMenuWidget(widget)
                || key.equals("menu.singleplayer") || key.equals("menu.playdemo") || key.equals("menu.multiplayer")
                || key.equals("menu.options") || key.equals("screen.lads_screenshots.manage_screenshots");
            if (!main) {
                ladsTitleWidgets.remove(widget);
                removeWidget(widget);
                // The Lads theme draws its own artwork: FancyMenu's widgetified vanilla logo, splash, branding and Realms icons go.
                if (ladsVanillaArtwork(widget)) { widget.visible = false; continue; }
                if (widget.getClass().getName().startsWith("gg.essential.")) {
                    widget.visible = false;
                } else if (!ladsExtraWidgets.contains(widget) && !key.startsWith("fancymenu.widgetified_screens.") && !key.equals("menu.quit")) {
                    ladsExtraWidgets.add(widget);
                }
            }
        }
        ladsTitleWidgets.sort(Comparator.comparingInt(this::ladsButtonOrder));
        int networkIndex = ladsTitleWidgets.indexOf(ladsNetworkButton);
        ladsTitleLayout = TitleScreenTheme.layout(targetW, targetH, ladsTitleWidgets.size(), networkIndex);
        ladsNoirLayout = legacy ? null : TitleNoir.layout(targetW, targetH, ladsTitleWidgets.size(), networkIndex);
        ladsLayoutWidth = targetW;
        ladsLayoutHeight = targetH;
        ladsFullscreenButton.setRectangle(20, 20, targetW - 26, 6);
        ladsLanguageButton.setRectangle(20, 20, targetW - 50, 6);
        Component toggleLabel = Component.literal(TitleScreenTheme.layoutToggleLabel());
        int toggleWidth = TitleScreenTheme.layoutToggleWidth(targetW, font.width(TitleScreenTheme.LAYOUT));
        ladsLayoutToggle.setMessage(toggleLabel);
        ladsLayoutToggle.setRectangle(toggleWidth, 20, targetW - 50 - TitleScreenTheme.HEADER_GAP - toggleWidth, 6);
        ladsLayoutToggle.setTooltip(toggleWidth <= 20 ? Tooltip.create(toggleLabel) : null);
        Component panoramaLabel = Component.literal(TitleScreenTheme.CHANGE_PANORAMA);
        int panoramaWidth = TitleScreenTheme.panoramaButtonWidth(targetW, font.width(panoramaLabel), legacy);
        ladsPanoramaButton.setRectangle(panoramaWidth, 20, targetW - 50 - 2 * TitleScreenTheme.HEADER_GAP - toggleWidth - panoramaWidth, 6);
        ladsPanoramaButton.setTooltip(panoramaWidth <= 20 ? Tooltip.create(panoramaLabel) : null);
        ladsPanoramaButton.visible = TitleScreenModule.panorama();
        int updateWidth = TitleScreenTheme.panoramaButtonWidth(targetW, font.width(TitleScreenTheme.UPDATE), legacy);
        ladsUpdateButton.setRectangle(updateWidth, 20, TitleScreenTheme.updateButtonX(ladsPanoramaButton.getX(), panoramaWidth, ladsPanoramaButton.visible, updateWidth), 6);
        boolean primaryAssigned = false;
        for (AbstractWidget widget : ladsTitleWidgets) removeWidget(widget);
        for (int i = 0; i < ladsTitleWidgets.size(); i++) {
            AbstractWidget widget = ladsTitleWidgets.get(i);
            TitleScreenTheme.Rect rect = (ladsNoirLayout != null ? ladsNoirLayout.buttons() : ladsTitleLayout.buttons()).get(i);
            widget.setX(rect.x());
            widget.setY(rect.y());
            widget.setWidth(rect.width());
            widget.setHeight(rect.height());
            widget.setTabOrderGroup(i);
            addRenderableWidget(widget);
            boolean primary = !primaryAssigned && "menu.singleplayer".equals(ladsMessageKey(widget));
            primaryAssigned |= primary;
            TitleWidgetRegistry.register(this, widget, ladsButtonIcon(widget), primary);
        }
        ladsLastFrameNanos = 0;
        LoggerFactory.getLogger("TheLadsCore-1.21.11").info(
            "custom title initialized for Minecraft 1.21.11: {} native widgets", ladsTitleWidgets.size());
    }

    @Unique
    private static String ladsMessageKey(AbstractWidget widget) {
        Component message = widget.getMessage();
        return message != null && message.getContents() instanceof TranslatableContents contents ? contents.getKey() : "";
    }

    @Unique
    private int ladsButtonOrder(AbstractWidget widget) {
        if (widget == ladsNetworkButton) return 1; // after Multiplayer: the stable sort keeps the vanilla button (added first) ahead
        if (widget == ladsSettingsButton) return 2;
        if (ladsIsModMenuWidget(widget)) return 3;
        if (widget == ladsFriendsButton) return 4;
        if (widget == ladsCosmeticsButton) return 5;
        if (widget == ladsReplaysButton) return 7;
        if (widget == ladsMoreButton) return 8;
        if (widget == ladsQuitButton || "menu.quit".equals(ladsMessageKey(widget))) return 9;
        if (widget == ladsSwitchVersionButton) return 10;
        return switch (ladsMessageKey(widget)) {
            case "menu.singleplayer", "menu.playdemo" -> 0;
            case "menu.multiplayer" -> 1;
            case "menu.options" -> 5;
            case "screen.lads_screenshots.manage_screenshots" -> 6;
            default -> 11;
        };
    }

    @Unique
    private String ladsButtonIcon(AbstractWidget widget) {
        if (widget == ladsSettingsButton) return "lads";
        if (widget == ladsFriendsButton) return "friends";
        if (widget == ladsCosmeticsButton) return "wardrobe";
        if (widget == ladsMoreButton) return "dots";
        if (widget == ladsReplaysButton) return "replay";
        if (widget == ladsQuitButton) return "quit";
        if (widget == ladsSwitchVersionButton) return "switch";
        if (widget == ladsNetworkButton) return "server";
        if (ladsIsModMenuWidget(widget)) return "mods";
        return switch (ladsMessageKey(widget)) {
            case "menu.singleplayer", "menu.playdemo" -> "play";
            case "menu.multiplayer" -> "server";
            case "menu.options" -> "settings";
            case "screen.lads_screenshots.manage_screenshots" -> "camera";
            case "options.language" -> "globe";
            case "options.accessibility", "accessibility.onboarding.accessibility.button" -> "access";
            case "menu.quit" -> "quit";
            default -> "more";
        };
    }

    @Unique
    private boolean ladsOwnControl(AbstractWidget widget) {
        return widget == ladsSwitchButton || widget == ladsFullscreenButton || widget == ladsLanguageButton
            || widget == ladsLayoutToggle || widget == ladsPanoramaButton || widget == ladsUpdateButton;
    }

    /** 26.x Screen.isInputCaptured: the chat sidebar's filter box takes typed text. */
    @Override
    public boolean isInputCaptured() {
        return com.thelads.core.client.title.TitleOverlay.capturingText()
            || getFocused() instanceof net.minecraft.client.gui.components.EditBox box && box.canConsumeInput();
    }

    /**
     * FancyMenu customization-overlay tools (Drippy's edit tab, a player's FancyMenu layout elements) stay where their mods
     * keep them: Drippy re-adds its tab on every frame it is missing, which made the layout rebuild every frame (1.21.11).
     */
    @Unique
    private static boolean ladsOverlayTool(AbstractWidget widget) {
        return widget.getClass().getName().startsWith("de.keksuccino.") && !ladsVanillaArtwork(widget);
    }

    /** FancyMenu's widgetified vanilla title artwork (logo, splash, branding, Realms icons): not actions, hidden with the Lads theme. */
    @Unique
    private static boolean ladsVanillaArtwork(AbstractWidget widget) {
        return widget.getClass().getName().equals("de.keksuccino.fancymenu.util.rendering.ui.widget.RendererWidget");
    }

    @Unique
    private static boolean ladsIsModMenuWidget(AbstractWidget widget) {
        String type = widget.getClass().getName();
        return type.startsWith("com.terraformersmc.modmenu.") || ladsMessageKey(widget).equals("modmenu.title");
    }

    /** Panorama Version: the cube map reloads, and CubeMapTextureMixin hands it the picked release's images (or the normal ones). */
    @Unique
    private static void ladsApplyPanorama() {
        var location = net.minecraft.resources.Identifier.withDefaultNamespace("textures/gui/title/background/panorama");
        try {
            net.minecraft.client.Minecraft.getInstance().getTextureManager().registerAndLoad(location, new net.minecraft.client.renderer.texture.CubeMapTexture(location));
        } catch (RuntimeException failure) {
            org.slf4j.LoggerFactory.getLogger("TheLadsCore").warn("The picked panorama could not load", failure);
        }
    }

    /** A button clicked earlier keeps keyboard focus after its screen closes, and focus draws as hover: drop it once the mouse moves. */
    @Unique
    private void ladsDropStaleFocus(int mouseX, int mouseY) {
        boolean moved = ladsMouseSeen && (mouseX != ladsLastMouseX || mouseY != ladsLastMouseY);
        ladsMouseSeen = true;
        ladsLastMouseX = mouseX;
        ladsLastMouseY = mouseY;
        if (!moved || com.thelads.core.client.title.TitleOverlay.capturingText()) return;
        var focused = getFocused();
        if (focused == null || focused instanceof net.minecraft.client.gui.components.EditBox) return;
        setFocused(null);
        clearFocus();
    }

    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V",
        at = @At("HEAD"), cancellable = true, require = 1)
    private void ladsRenderTitle(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (!ladsCustomTitle) return;
        ladsDropStaleFocus(mouseX, mouseY);
        long now = System.nanoTime();
        ladsEnsureTitleLayout();
        if (com.thelads.core.client.title.PanoramaPicker.update()) ladsApplyPanorama();
        float elapsed = ladsLastFrameNanos == 0 ? 0 : (float) Math.clamp((now - ladsLastFrameNanos) / 1.0e9, 0.0, 0.1);
        ladsLastFrameNanos = now;
        double panoramaSpeed = minecraft.options.panoramaSpeed().get();
        boolean reducedMotion = panoramaSpeed <= 0 || minecraft.options.screenEffectScale().get() <= 0;
        if (!reducedMotion) ladsAnimationSeconds += elapsed * panoramaSpeed;
        var adapter = new GuiGraphicsLadsAdapter(graphics, font);
        String version = "1.21.11" + (minecraft.isDemo() ? " Demo" : "");
        float matrixScale = ladsMatrixScale();
        if (ladsNoirLayout != null && TitleScreenModule.panorama()) renderPanorama(graphics, partialTick);
        graphics.pose().pushMatrix();
        try {
            TitleScreenTheme.Rect switchBox;
            graphics.pose().scale(matrixScale, matrixScale);
            if (ladsNoirLayout != null) {
                switchBox = TitleNoir.renderBackdrop(adapter, ladsNoirLayout, minecraft.getUser().getName(), version, true, ladsAnimationSeconds);
            } else {
                switchBox = TitleScreenTheme.renderBackground(adapter, ladsTitleLayout, minecraft.getUser().getName(), version, false, ladsAnimationSeconds, true);
            }
            if (switchBox != null) ladsSwitchButton.setRectangle(switchBox.width(), switchBox.height(), switchBox.x(), switchBox.y());
            TitleWidgetRegistry.beginFrame(this, adapter, elapsed, reducedMotion);
            TitleNoir.beginFrame(ladsNoirLayout);
            try {
                // Calls Screen, not TitleScreen: only native widgets and extra renderables, never vanilla artwork.
                super.render(graphics, Math.round(mouseX / matrixScale), Math.round(mouseY / matrixScale), partialTick);
            } finally {
                TitleNoir.endFrame();
                TitleWidgetRegistry.endFrame();
            }
            com.thelads.core.client.title.TitleOverlay.render(adapter, ladsLayoutWidth, ladsLayoutHeight, Math.round(mouseX / matrixScale), Math.round(mouseY / matrixScale), elapsed, reducedMotion);
            TitleScreenTheme.flushTooltips(ladsLayoutWidth, ladsLayoutHeight, graphics::renderDeferredElements);
        } finally {
            graphics.pose().popMatrix();
        }
        ci.cancel();
    }

    /** The Panorama list is out: it takes the keys (Esc closes, Up/Down/Enter pick) and the wheel. */
    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (ladsCustomTitle && com.thelads.core.client.title.TitleOverlay.keyPressed(event.key())) return true;
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
        if (ladsCustomTitle && event.codepoint() <= 0xFFFF && com.thelads.core.client.title.TitleOverlay.charTyped((char) event.codepoint())) return true;
        return super.charTyped(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (ladsCustomTitle && com.thelads.core.client.title.TitleOverlay.mouseScrolled(verticalAmount)) return true;
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Inject(method = "mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z",
        at = @At("HEAD"), cancellable = true, require = 1)
    private void ladsClickVisibleTitle(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (ladsCustomTitle) {
            ladsEnsureTitleLayout();
            // Vanilla also forwards clicks to its separate, now hidden Realms notification overlay.
            float matrixScale = ladsMatrixScale();
            double sx = event.x() / matrixScale, sy = event.y() / matrixScale;
            if (com.thelads.core.client.title.TitleOverlay.mouseClicked(sx, sy, event.button(), ladsLayoutWidth, ladsLayoutHeight)) {
                cir.setReturnValue(true);
                return;
            }
            if (event.button() == 0 && ladsNoirLayout != null && TitleNoir.clickNetworkPill(sx, sy)) {
                com.thelads.core.client.gui.LadsSettingsScreen.requestOpenNetworkHub();
                minecraft.setScreen(new LadsSettingsScreen12111(this));
                cir.setReturnValue(true);
                return;
            }
            cir.setReturnValue(super.mouseClicked(matrixScale != 1.0f
                ? new MouseButtonEvent(sx, sy, event.buttonInfo()) : event, doubleClick));
        }
    }
}
