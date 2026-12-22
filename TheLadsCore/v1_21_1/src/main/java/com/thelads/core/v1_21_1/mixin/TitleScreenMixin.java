package com.thelads.core.v1_21_1.mixin;

import com.thelads.core.client.LadsNetwork;
import com.thelads.core.client.title.TitleNoir;
import com.thelads.core.client.title.TitleScreenTheme;
import com.thelads.core.modules.TitleScreenModule;
import com.thelads.core.v1_21_1.adapter.GuiGraphicsLadsAdapter;
import com.thelads.core.v1_21_1.gui.AccountSwitcherScreen121;
import com.thelads.core.v1_21_1.gui.CompactButton121;
import com.thelads.core.v1_21_1.gui.LadsSettingsScreen121;
import com.thelads.core.v1_21_1.gui.TitleExtrasScreen121;
import com.thelads.core.v1_21_1.gui.TitleWidgetRegistry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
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

/** The 26.x Lads title screen: themed artwork, the main actions as Lads buttons, every secondary action behind More. */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {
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
    @Unique private Button ladsAccountsButton;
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
        com.thelads.core.v1_21_1.feature.SharedContentProbe.runOnce();
        com.thelads.core.mods.ModInventoryModel.requestAtFirstTitleScreen();
        com.thelads.core.mods.ModInventoryModel.logAtFirstTitleScreen();
        for (AbstractWidget widget : ladsTitleWidgets) TitleWidgetRegistry.unregister(widget);
        ladsTitleWidgets = new ArrayList<>();
        ladsTitleLayout = null;
        ladsExtraWidgets = new ArrayList<>();
        ladsCustomTitle = com.thelads.core.v1_21_1.feature.NativeFeatures.enabled("TitleScreen");
        if (!ladsCustomTitle) return;
        ladsSettingsButton = addRenderableWidget(Button.builder(Component.literal("Lads Mods"),
            button -> minecraft.setScreen(new LadsSettingsScreen121(this))).bounds(0, 0, 1, 1).build());
        ladsAccountsButton = addRenderableWidget(Button.builder(Component.literal("Accounts"),
            button -> minecraft.setScreen(new AccountSwitcherScreen121(this))).bounds(0, 0, 1, 1).build());
        ladsMoreButton = addRenderableWidget(Button.builder(Component.literal("More..."),
            button -> minecraft.setScreen(new TitleExtrasScreen121(this, ladsExtraWidgets))).bounds(0, 0, 1, 1).build());
        ladsNetworkButton = !LadsNetwork.titleButton() ? null : addRenderableWidget(Button.builder(Component.literal(LadsNetwork.TITLE_LABEL),
            button -> com.thelads.core.v1_21_1.gui.PauseMultiplayer.joinNetwork(new JoinMultiplayerScreen(this)))
            .tooltip(Tooltip.create(Component.literal(LadsNetwork.TOOLTIP))).bounds(0, 0, 1, 1).build());
        // Beside the account name (placed each frame after it)
        ladsSwitchButton = addRenderableWidget(new CompactButton121(0, 0, 1, 1, Component.literal(TitleScreenTheme.SWITCH),
            () -> "switch", button -> minecraft.setScreen(new AccountSwitcherScreen121(this))));
        ladsSwitchButton.setTooltip(Tooltip.create(Component.literal("Switch account")));
        ladsSwitchButton.setTabOrderGroup(200);
        ladsLayoutToggle = addRenderableWidget(new CompactButton121(0, 6, 20, 20, Component.literal(TitleScreenTheme.layoutToggleLabel()),
            () -> "layout", button -> com.thelads.core.client.title.TitleOverlay.openLayout(button.getX(), button.getY(), button.getWidth(), button.getHeight())));
        ladsLayoutToggle.setTabOrderGroup(203);
        ladsPanoramaButton = addRenderableWidget(new CompactButton121(0, 6, 20, 20, Component.literal(TitleScreenTheme.CHANGE_PANORAMA),
            () -> "mountain", button -> com.thelads.core.client.title.TitleOverlay.openPanorama(button.getX(), button.getY(), button.getWidth(), button.getHeight())));
        ladsPanoramaButton.setTabOrderGroup(204);
        ladsUpdateButton = addRenderableWidget(new CompactButton121(0, 6, 20, 20, Component.literal(TitleScreenTheme.UPDATE),
            () -> "refresh", button -> com.thelads.core.client.LauncherUpdate.press(() -> minecraft.stop())));
        ladsUpdateButton.setTabOrderGroup(205);
        ladsUpdateButton.setTooltip(Tooltip.create(Component.literal(TitleScreenTheme.UPDATE_TOOLTIP)));
        ladsUpdateButton.visible = false;

        // Fabric screen events and other init mixins may still add or move widgets after this callback.
        // Leave their native geometry intact until the first draw has the complete widget set.
        com.thelads.core.client.title.TitleOverlay.reset(); // the Panorama list starts closed
        ladsLastFrameNanos = 0;
        com.thelads.core.config.BuiltInIntegrations.verifyLoadedAdapters();
        com.thelads.core.config.IntegrationRuntimeProbe.run();
    }

    /** Legacy: the GUI's own coordinates; the new layout picks its own canvas. */
    @Unique
    private int ladsTargetWidth() {
        if (ladsLegacy || minecraft.getWindow().getWidth() <= 0) return width;
        return (int) Math.round(minecraft.getWindow().getWidth() / TitleNoir.windowPerCanvasPixel(minecraft.getWindow().getWidth(), minecraft.getWindow().getHeight()));
    }

    @Unique
    private int ladsTargetHeight() {
        if (ladsLegacy || minecraft.getWindow().getHeight() <= 0) return height;
        return (int) Math.round(minecraft.getWindow().getHeight() / TitleNoir.windowPerCanvasPixel(minecraft.getWindow().getWidth(), minecraft.getWindow().getHeight()));
    }

    @Unique
    private float ladsMatrixScale() {
        return ladsLegacy ? 1.0f : (float) height / (float) Math.max(1, ladsTargetHeight());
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
                if (!(child instanceof AbstractWidget widget) || ladsOverlayTool(widget) || widget == ladsLayoutToggle || widget == ladsPanoramaButton || widget == ladsUpdateButton || widget == ladsSwitchButton) continue;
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
            if (child instanceof AbstractWidget widget && !ladsOverlayTool(widget) && widget != ladsLayoutToggle && widget != ladsPanoramaButton && widget != ladsUpdateButton && widget != ladsSwitchButton) ladsTitleWidgets.add(widget);
        }
        // Keep the home screen focused. All secondary native/mod actions remain in More.
        for (AbstractWidget widget : List.copyOf(ladsTitleWidgets)) {
            String key = ladsMessageKey(widget);
            boolean main = widget == ladsSettingsButton || widget == ladsMoreButton || widget == ladsNetworkButton
                || key.equals("menu.singleplayer") || key.equals("menu.playdemo")
                || key.equals("menu.multiplayer") || key.equals("menu.options") || key.equals("menu.quit");
            if (!main) {
                ladsTitleWidgets.remove(widget);
                removeWidget(widget);
                // The Lads theme draws its own artwork: FancyMenu's widgetified vanilla logo, splash, branding and Realms icons go.
                if (ladsVanillaArtwork(widget)) { widget.visible = false; continue; }
                if (widget.getClass().getName().startsWith("gg.essential.")) {
                    widget.visible = false;
                } else if (!ladsExtraWidgets.contains(widget)) ladsExtraWidgets.add(widget);
            }
        }
        ladsTitleWidgets.sort(Comparator.comparingInt(this::ladsButtonOrder));
        int networkIndex = ladsTitleWidgets.indexOf(ladsNetworkButton);
        ladsTitleLayout = TitleScreenTheme.layout(targetW, targetH, ladsTitleWidgets.size(), networkIndex);
        ladsNoirLayout = legacy ? null : TitleNoir.layout(targetW, targetH, ladsTitleWidgets.size(), networkIndex);
        ladsLayoutWidth = targetW;
        ladsLayoutHeight = targetH;
        Component toggleLabel = Component.literal(TitleScreenTheme.layoutToggleLabel());
        int toggleWidth = TitleScreenTheme.layoutToggleWidth(targetW, font.width(TitleScreenTheme.LAYOUT));
        ladsLayoutToggle.setMessage(toggleLabel);
        ladsLayoutToggle.setRectangle(toggleWidth, 20, targetW - 6 - toggleWidth, 6);
        ladsLayoutToggle.setTooltip(toggleWidth <= 20 ? Tooltip.create(toggleLabel) : null);
        Component panoramaLabel = Component.literal(TitleScreenTheme.CHANGE_PANORAMA);
        int panoramaWidth = TitleScreenTheme.panoramaButtonWidth(targetW, font.width(panoramaLabel), legacy);
        ladsPanoramaButton.setRectangle(panoramaWidth, 20, targetW - 6 - toggleWidth - TitleScreenTheme.HEADER_GAP - panoramaWidth, 6);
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
        LoggerFactory.getLogger("TheLadsCore-1.21.1").info(
            "custom title initialized for Minecraft 1.21.1: {} native widgets", ladsTitleWidgets.size());
    }

    @Unique
    private static String ladsMessageKey(AbstractWidget widget) {
        Component message = widget.getMessage();
        return message != null && message.getContents() instanceof TranslatableContents contents ? contents.getKey() : "";
    }

    @Unique
    private int ladsButtonOrder(AbstractWidget widget) {
        if (widget == ladsNetworkButton) return 1; // after Multiplayer: the stable sort keeps the vanilla button (added first) ahead
        if (widget == ladsSettingsButton) return 3;
        if (widget == ladsMoreButton) return 7;
        if (widget == ladsAccountsButton) return 4;
        if (ladsIsModMenuWidget(widget)) return 3;
        return switch (ladsMessageKey(widget)) {
            case "menu.singleplayer", "menu.playdemo" -> 0;
            case "menu.multiplayer" -> 1;
            case "menu.online" -> 2;
            case "modmenu.title", "fml.menu.mods" -> 3;
            case "menu.options" -> 5;
            case "options.language" -> 6;
            case "options.accessibility", "accessibility.onboarding.accessibility.button" -> 7;
            case "menu.quit" -> 8;
            default -> 9;
        };
    }

    @Unique
    private String ladsButtonIcon(AbstractWidget widget) {
        if (widget == ladsNetworkButton) return "server";
        if (widget == ladsSettingsButton) return "mods";
        if (widget == ladsAccountsButton) return "user";
        if (widget == ladsNetworkButton) return "server";
        if (ladsIsModMenuWidget(widget)) return "mods";
        return switch (ladsMessageKey(widget)) {
            case "menu.singleplayer", "menu.playdemo" -> "play";
            case "menu.multiplayer" -> "server";
            case "menu.online" -> "realms";
            case "modmenu.title", "fml.menu.mods" -> "mods";
            case "menu.options" -> "settings";
            case "options.language" -> "language";
            case "options.accessibility", "accessibility.onboarding.accessibility.button" -> "access";
            case "menu.quit" -> "quit";
            default -> "more";
        };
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
        return type.equals("com.terraformersmc.modmenu.gui.widget.ModMenuButtonWidget")
            || type.equals("com.terraformersmc.modmenu.gui.widget.SmallModMenuButtonWidget");
    }

    /** Panorama Version: the picked release's six images under the panorama's own names (they outlive a resource reload), or the normal ones back. */
    @Unique
    private static void ladsApplyPanorama() {
        var textures = net.minecraft.client.Minecraft.getInstance().getTextureManager();
        byte[][] images = com.thelads.core.client.title.PanoramaPicker.images();
        for (int i = 0; i < 6; i++) {
            var location = net.minecraft.resources.ResourceLocation.withDefaultNamespace("textures/gui/title/background/panorama_" + i + ".png");
            try {
                textures.register(location, images == null ? new net.minecraft.client.renderer.texture.SimpleTexture(location)
                    : new net.minecraft.client.renderer.texture.DynamicTexture(com.mojang.blaze3d.platform.NativeImage.read(new java.io.ByteArrayInputStream(images[i]))));
            } catch (java.io.IOException | RuntimeException failure) {
                textures.register(location, new net.minecraft.client.renderer.texture.SimpleTexture(location));
            }
        }
    }

    @Unique private java.util.List<net.minecraft.util.FormattedCharSequence> ladsTooltip;
    @Unique private net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner ladsTooltipPositioner;

    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V",
        at = @At("HEAD"), cancellable = true, require = 1)
    private void ladsRenderTitle(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (!ladsCustomTitle) return;
        long now = System.nanoTime();
        ladsEnsureTitleLayout();
        if (com.thelads.core.client.title.PanoramaPicker.update()) ladsApplyPanorama();
        float elapsed = ladsLastFrameNanos == 0 ? 0 : (float) Math.clamp((now - ladsLastFrameNanos) / 1.0e9, 0.0, 0.1);
        ladsLastFrameNanos = now;
        double panoramaSpeed = minecraft.options.panoramaSpeed().get();
        boolean reducedMotion = panoramaSpeed <= 0 || minecraft.options.screenEffectScale().get() <= 0;
        if (!reducedMotion) ladsAnimationSeconds += elapsed * panoramaSpeed;
        var adapter = new GuiGraphicsLadsAdapter(graphics, font);
        String version = "1.21.1" + (minecraft.isDemo() ? " Demo" : "");
        float matrixScale = ladsMatrixScale();
        int scaledMouseX = Math.round(mouseX / matrixScale), scaledMouseY = Math.round(mouseY / matrixScale);
        if (ladsNoirLayout != null && TitleScreenModule.panorama()) renderPanorama(graphics, partialTick);
        boolean pushed = ladsNoirLayout != null;
        if (pushed) graphics.pose().pushPose();
        try {
            TitleScreenTheme.Rect switchBox;
            if (pushed) {
                graphics.pose().scale(matrixScale, matrixScale, 1.0f);
                switchBox = TitleNoir.renderBackdrop(adapter, ladsNoirLayout, minecraft.getUser().getName(), version, true, ladsAnimationSeconds);
            } else {
                switchBox = TitleScreenTheme.renderBackground(adapter, ladsTitleLayout, minecraft.getUser().getName(), version, false, ladsAnimationSeconds, true);
            }
            if (switchBox != null) ladsSwitchButton.setRectangle(switchBox.width(), switchBox.height(), switchBox.x(), switchBox.y());
            TitleWidgetRegistry.beginFrame(this, adapter, elapsed, reducedMotion);
            TitleNoir.beginFrame(ladsNoirLayout);
            try {
                // Calls Screen, not TitleScreen: only native widgets and extra renderables, never vanilla artwork
                // (TitleScreen's renderBackground, which Screen.render calls first, draws nothing on 1.21.1).
                super.render(graphics, scaledMouseX, scaledMouseY, partialTick);
            } finally {
                TitleNoir.endFrame();
                TitleWidgetRegistry.endFrame();
            }
            com.thelads.core.client.title.TitleOverlay.render(adapter, ladsLayoutWidth, ladsLayoutHeight, scaledMouseX, scaledMouseY, elapsed, reducedMotion);
            if (ladsTooltip != null) { // inside the canvas pose, at the canvas pointer, kept on the canvas
                var positioner = ladsTooltipPositioner;
                graphics.renderTooltip(font, ladsTooltip, (screenWidth, screenHeight, x, y, w, h) -> positioner.positionTooltip(ladsLayoutWidth, ladsLayoutHeight, x, y, w, h), scaledMouseX, scaledMouseY);
                ladsTooltip = null;
            }
        } finally {
            if (pushed) graphics.pose().popPose();
        }
        ci.cancel();
    }

    /** The title's tooltips wait for ladsRenderTitle: Screen would draw them after its pose. */
    @Override
    public void setTooltipForNextRenderPass(java.util.List<net.minecraft.util.FormattedCharSequence> lines, net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner positioner, boolean replace) {
        if (!ladsCustomTitle) {
            super.setTooltipForNextRenderPass(lines, positioner, replace);
        } else if (ladsTooltip == null || replace) {
            ladsTooltip = lines;
            ladsTooltipPositioner = positioner;
        }
    }

    /** A popup (the Panorama list, the chat sidebar) is out: it takes the keys, typed text and the wheel. */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (ladsCustomTitle && com.thelads.core.client.title.TitleOverlay.keyPressed(keyCode)) return true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (ladsCustomTitle && com.thelads.core.client.title.TitleOverlay.charTyped(codePoint)) return true;
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (ladsCustomTitle && com.thelads.core.client.title.TitleOverlay.mouseScrolled(verticalAmount)) return true;
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Inject(method = "mouseClicked(DDI)Z", at = @At("HEAD"), cancellable = true, require = 1)
    private void ladsClickVisibleTitle(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        if (ladsCustomTitle) {
            ladsEnsureTitleLayout();
            // Vanilla also forwards clicks to its separate, now hidden Realms notification overlay.
            float matrixScale = ladsMatrixScale();
            double sx = mouseX / matrixScale, sy = mouseY / matrixScale;
            if (com.thelads.core.client.title.TitleOverlay.mouseClicked(sx, sy, button, ladsLayoutWidth, ladsLayoutHeight)) {
                cir.setReturnValue(true);
                return;
            }
            if (button == 0 && ladsNoirLayout != null && TitleNoir.clickNetworkPill(sx, sy)) {
                com.thelads.core.client.gui.LadsSettingsScreen.requestOpenNetworkHub();
                minecraft.setScreen(new LadsSettingsScreen121(this));
                cir.setReturnValue(true);
                return;
            }
            cir.setReturnValue(super.mouseClicked(sx, sy, button));
        }
    }
}
