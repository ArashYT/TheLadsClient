package com.thelads.core.v1_21_1.gui;

import com.thelads.core.client.gui.LadsPalette;
import com.thelads.core.v1_21_1.feature.LocalSkins121;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Skin changer: a username, UUID, skin URL or PNG file becomes this client's own skin (LocalSkins121). */
public final class SkinChangerScreen121 extends Screen {
    private final Screen parent;
    private EditBox source;
    private LadsButton121 modelButton;
    private boolean slim, busy;
    private String status = "Skins are applied locally to your client.";

    public SkinChangerScreen121(Screen parent) {
        super(Component.literal("Skin changer"));
        this.parent = parent;
        slim = LocalSkins121.current() != null && LocalSkins121.current().slim();
    }

    /** The signed-in account's own skin texture (a default skin for offline accounts) and model. */
    static ResourceLocation accountSkin() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        return mc.getSkinManager().getInsecureSkin(mc.getGameProfile()).texture();
    }

    static boolean accountSlim() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        return mc.getSkinManager().getInsecureSkin(mc.getGameProfile()).model() == net.minecraft.client.resources.PlayerSkin.Model.SLIM;
    }

    @Override
    protected void init() {
        var preview = new PlayerPreview121(110, Math.max(70, Math.min(220, height - 140)),
            () -> LocalSkins121.current() == null ? accountSkin() : LocalSkins121.current().texture(),
            () -> LocalSkins121.current() == null ? accountSlim() : LocalSkins121.current().slim());
        preview.setX(Math.max(8, width / 2 - 200));
        preview.setY(60);
        addRenderableWidget(preview);
        int x = Math.max(128, width / 2 - 60), w = Math.min(245, width - x - 12);
        source = new EditBox(font, x, 57, w, 20, Component.literal("Username, UUID or skin URL"));
        source.setMaxLength(2048);
        source.setHint(Component.literal("Username, UUID or URL"));
        addRenderableWidget(source);
        addRenderableWidget(new LadsButton121(x, 85, w, 20, Component.literal("Load skin"), b -> load(source.getValue())));
        addRenderableWidget(new LadsButton121(x, 113, w, 20, Component.literal("Add File"), b -> {
            if (busy) return;
            busy = true;
            status = "Choose a skin PNG in the file dialog";
            com.thelads.core.client.util.FileDialogs.openFile("Add skin PNG", "Skins (PNG)", "png").whenComplete((file, error) -> minecraft.execute(() -> {
                busy = false;
                if (error != null) status = "File dialog failed";
                else if (file != null) load(file.toString());
                else status = "Selection canceled";
            }));
        }));
        modelButton = new LadsButton121(x, 141, w, 20, Component.literal("Model: " + (slim ? "Slim" : "Classic")), b -> {
            if (busy) return;
            slim = !slim;
            LocalSkins121.setModel(slim);
            b.setMessage(Component.literal("Model: " + (slim ? "Slim" : "Classic")));
        });
        addRenderableWidget(modelButton);
        addRenderableWidget(new LadsButton121(x, 169, w, 20, Component.literal("Use account skin"), b -> {
            LocalSkins121.reset();
            status = "Using account skin";
        }));
        addRenderableWidget(new LadsButton121(width / 2 - 60, height - 28, 120, 20, Component.literal("Done"), b -> onClose()));
    }

    private void load(String input) {
        if (busy || input.isBlank()) return;
        busy = true;
        status = "Loading skin...";
        LocalSkins121.load(input, slim, true).whenComplete((message, error) -> minecraft.execute(() -> {
            busy = false;
            if (error == null && LocalSkins121.current() != null) {
                slim = LocalSkins121.current().slim();
                if (modelButton != null) modelButton.setMessage(Component.literal("Model: " + (slim ? "Slim" : "Classic")));
            }
            status = error == null ? message : "Could not load skin: " + error.getMessage();
        }));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        g.fill(0, 0, width, height, LadsPalette.pack(0xFF100B16, 0xFF100B10));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float dt) {
        super.render(g, mx, my, dt); // paints the background first
        g.drawCenteredString(font, title, width / 2, 18, -1);
        g.drawCenteredString(font, Component.literal(status), width / 2, height - 46, LadsPalette.pack(0xFFC3B5D6, 0xFFCFB5BF));
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
