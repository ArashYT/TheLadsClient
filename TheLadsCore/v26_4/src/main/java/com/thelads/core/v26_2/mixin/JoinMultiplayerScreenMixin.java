package com.thelads.core.v26_2.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.thelads.core.client.LadsNetwork;
import com.thelads.core.client.ServerAddressInput;
import com.thelads.core.client.ServerListColumns;
import com.thelads.core.client.ServerListDrag;
import com.thelads.core.client.ServerListEntryUi;
import com.thelads.core.client.ViaForce;
import com.thelads.core.client.gui.ListContextMenu;
import com.thelads.core.client.title.TitleScreenTheme;
import com.thelads.core.v26_2.adapter.GuiGraphicsExtractorLadsAdapter;
import com.thelads.core.v26_2.gui.OneServerScreen;
import com.thelads.core.v26_2.gui.ServerDiscoveryScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ManageServerScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/**
 * Multiplayer: Discover Servers, the columns control, the pinned network's Edit and Delete off, and the right-click menu of a server row,
 * whose items press vanilla's own buttons. Essential's overlay buttons are removed.
 */
@Mixin(value = JoinMultiplayerScreen.class, priority = 1100)
public abstract class JoinMultiplayerScreenMixin extends Screen {
    @Shadow protected ServerSelectionList serverSelectionList;
    @Shadow @Final private Screen lastScreen;
    @Shadow private Button editButton;
    @Shadow private Button deleteButton;
    @Shadow private void refreshServerList() {}
    @Shadow public abstract void join(ServerData data);
    @Shadow public abstract ServerList getServers();
    @Shadow private ServerData editingServer;
    @Shadow private void addServerCallback(boolean ok) {}
    @Unique private Button ladsDiscoverButton;
    @Unique private Button ladsColumnsButton;
    @Unique private Button ladsFriendsButton;
    @Unique private final ListContextMenu ladsMenu = new ListContextMenu();

    protected JoinMultiplayerScreenMixin() {
        super(Component.empty());
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void ladsAddDiscoverButton(CallbackInfo ci) {
        // An Experience with one server of its own shows that screen instead. After init: vanilla's removed() needs it done.
        if (OneServerScreen.active() && minecraft != null) {
            minecraft.gui.setScreen(new OneServerScreen(lastScreen));
            return;
        }
        ladsPurgeEssential();
        ladsMenu.close();
        ladsDiscoverButton = addRenderableWidget(Button.builder(Component.literal("Discover Servers"), b -> {
            if (minecraft != null) {
                minecraft.setScreenAndShow(new ServerDiscoveryScreen(this));
            }
        }).bounds(width - 124, 8, 116, 20).build());
        ladsColumnsButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
            ServerListColumns.cycle(width);
            serverSelectionList.setScrollAmount(serverSelectionList.scrollAmount());
            ladsUpdateColumns();
        }).bounds(8, 8, 84, 20).build());
        // Friends: the invites friends sent (Invites tab) and the friends list, without going back to the title screen
        ladsFriendsButton = addRenderableWidget(Button.builder(ladsFriendsLabel(), b -> {
            if (minecraft == null) return;
            com.thelads.core.v26_2.social.FriendsScreen26 friends = new com.thelads.core.v26_2.social.FriendsScreen26(this);
            friends.ui().setTab(com.thelads.core.client.social.ui.FriendsScreenLogic.Tab.INVITES);
            minecraft.setScreenAndShow(friends);
        }).bounds(48, 8, 76, 20).build());
        ladsFriendsButton.setTooltip(Tooltip.create(Component.literal("Invites from friends, and your friends list")));
        ladsUpdateColumns();
        ladsPlaceDiscover();
    }

    @Unique
    private static Component ladsFriendsLabel() {
        var social = com.thelads.core.client.social.SocialState.get();
        int invites = social == null ? 0 : social.invites().size();
        return Component.literal(invites > 0 ? "Friends (" + invites + ")" : "Friends");
    }

    /** 26.x has no extractRenderState here: every relayout (resize) ends in repositionElements, after ViaFabricPlus' hook (priority). */
    @Inject(method = "repositionElements", at = @At("RETURN"), require = 1)
    private void ladsAfterLayout(CallbackInfo ci) {
        ladsPurgeEssential();
        ladsUpdateColumns();
        ladsPlaceDiscover();
    }

    /** Hidden when only one column fits; its icon is drawn over it in extractRenderState. */
    @Unique
    private void ladsUpdateColumns() {
        if (ladsColumnsButton == null) return;
        int columns = ServerListColumns.fit(ServerListColumns.wanted(), width);
        ladsColumnsButton.setVisible(ServerListColumns.most(width) > 1);
        ladsColumnsButton.setMessage(Component.literal((ladsColumnsButton.getWidth() < 84 ? "    " : "    Columns: ") + columns));
        ladsColumnsButton.setTooltip(Tooltip.create(Component.literal("Server list columns: " + columns + ". Click to change.")));
    }

    /** Top right, unless another button (ViaFabricPlus' default spot) is there: then top left, the columns control next to it. Friends top left. */
    @Unique
    private void ladsPlaceDiscover() {
        if (ladsDiscoverButton == null) return;
        ladsDiscoverButton.setPosition(width - 124, 8);
        ladsColumnsButton.setPosition(8, 8);
        if (ladsFriendsButton != null) { ladsFriendsButton.setWidth(76); ladsFriendsButton.setPosition(ladsColumnsButton.isVisible() ? 96 : 8, 8); } // top left: clear of the title
        int cover = ladsCoverX();
        if (cover >= 0) { // Friends goes left of the button that took the corner, clear of the centred title
            ladsDiscoverButton.setPosition(8, 8);
            ladsColumnsButton.setPosition(128, 8);
            if (ladsFriendsButton != null) {
                int fx = Math.max(cover - 80, width / 2 + minecraft.font.width(title) / 2 + 4); // never over the centred title
                ladsFriendsButton.setPosition(fx, 8);
                ladsFriendsButton.setWidth(Math.max(54, Math.min(76, cover - 4 - fx)));
            }
        }
        // Icon and number only where the whole label would cover the centred title
        int columnsWidth = ladsColumnsButton.getX() + 84 > width / 2 - minecraft.font.width(title) / 2 - 4 ? 36 : 84;
        if (ladsColumnsButton.getWidth() != columnsWidth) { ladsColumnsButton.setWidth(columnsWidth); ladsUpdateColumns(); }
    }

    /** The x of another button on Discover's spot (ViaFabricPlus' default), else -1. */
    @Unique
    private int ladsCoverX() {
        Button d = ladsDiscoverButton;
        for (var child : children()) {
            if (child instanceof Button b && b != d && b != ladsColumnsButton && b != ladsFriendsButton && b.isVisible()
                && b.getX() < d.getX() + d.getWidth() && d.getX() < b.getX() + b.getWidth()
                && b.getY() < d.getY() + d.getHeight() && d.getY() < b.getY() + b.getHeight()) {
                b.setY(8); // same row and height as ours (ViaFabricPlus sits a few px higher)
                b.setHeight(20);
                return b.getX();
            }
        }
        return -1;
    }

    @Unique
    private void ladsPurgeEssential() {
        for (var child : List.copyOf(children())) {
            if (child instanceof AbstractWidget widget && widget != ladsDiscoverButton && widget != ladsFriendsButton) {
                if (widget.getClass().getName().startsWith("gg.essential.")) {
                    widget.setVisible(false);
                    widget.active = false;
                    removeWidget(widget);
                }
            }
        }
    }

    /** The pinned network can't be edited or deleted from here. */
    @Inject(method = "onSelectedChange", at = @At("TAIL"))
    private void ladsPinnedStays(CallbackInfo ci) {
        if (serverSelectionList.getSelected() instanceof ServerSelectionList.OnlineServerEntry entry && LadsNetwork.isPinned(entry.getServerData().ip)) {
            editButton.active = false;
            deleteButton.active = false;
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (ladsMenu.mouseClicked(event.x(), event.y())) return true;
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && ladsOpenMenu((int) event.x(), (int) event.y())) return true;
        return super.mouseClicked(event, doubleClick);
    }

    /** Right click selects the row and opens its menu. False off the rows (the LAN header has none). */
    @Unique
    private boolean ladsOpenMenu(int x, int y) {
        if (!serverSelectionList.isMouseOver(x, y)) return false;
        GuiEventListener row = serverSelectionList.getChildAt(x, y).orElse(null);
        if (row instanceof ServerSelectionList.OnlineServerEntry entry) {
            serverSelectionList.setSelected(entry);
            ServerData data = entry.getServerData();
            boolean change = data.state() == ServerData.State.INCOMPATIBLE && ViaForce.supports(data.protocol);
            ladsMenu.open(x, y, ServerListEntryUi.serverMenu(LadsNetwork.isPinned(data.ip), change), id -> ladsPickServer(id, data));
            return true;
        }
        if (row instanceof ServerSelectionList.NetworkServerEntry entry) {
            serverSelectionList.setSelected(entry);
            ladsMenu.open(x, y, ServerListEntryUi.lanMenu(), id -> entry.join());
            return true;
        }
        return false;
    }

    @Unique
    private void ladsPickServer(String id, ServerData data) {
        KeyEvent press = new KeyEvent(InputConstants.KEY_RETURN, 0, 0, false);
        switch (id) {
            case "join" -> join(data);
            case "edit" -> editButton.onPress(press);
            case "delete" -> deleteButton.onPress(press);
            case "copy" -> minecraft.keyboardHandler.setClipboard(data.ip);
            case "refresh" -> refreshServerList();
            case "version" -> {
                if (ViaForce.force(data, data.protocol)) {
                    getServers().save();
                    join(data);
                }
            }
            default -> {}
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void ladsMenuKeys(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (!ladsMenu.isOpen()) return;
        if (event.isEscape()) ladsMenu.close();
        cir.setReturnValue(true);
    }

    /** Ctrl+V adds the clipboard's address, Ctrl+C copies the selected IP, Ctrl+A opens Add Server, Del asks to delete. Not while a text field has focus. */
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void ladsShortcuts(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (ladsMenu.isOpen() || getFocused() instanceof EditBox || minecraft == null) return;
        if (event.isPaste()) {
            if (ladsPasteServer()) cir.setReturnValue(true);
        } else if (event.isCopy()) {
            if (serverSelectionList.getSelected() instanceof ServerSelectionList.OnlineServerEntry entry) {
                minecraft.keyboardHandler.setClipboard(entry.getServerData().ip);
                cir.setReturnValue(true);
            }
        } else if (event.isSelectAll()) {
            editingServer = new ServerData(I18n.get("selectServer.defaultName"), "", ServerData.Type.OTHER);
            minecraft.setScreenAndShow(new ManageServerScreen(this, Component.translatable("manageServer.add.title"), ok -> addServerCallback(ok), editingServer));
            cir.setReturnValue(true);
        } else if (event.key() == InputConstants.KEY_DELETE && !event.hasControlDown() && deleteButton.active
            && serverSelectionList.getSelected() instanceof ServerSelectionList.OnlineServerEntry) {
            deleteButton.onPress(event); // vanilla's own confirm screen
            cir.setReturnValue(true);
        }
    }

    /** Adds the clipboard's address as a new server (or selects the saved one with the same address). False when it is not an address. */
    @Unique
    private boolean ladsPasteServer() {
        String ip = ServerAddressInput.clean(minecraft.keyboardHandler.getClipboard());
        if (ip == null || !ServerAddress.isValidAddress(ip)) return false;
        ServerList list = getServers();
        List<String> saved = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) saved.add(list.get(i).ip);
        int at = ServerAddressInput.indexOf(saved, ip);
        ServerData data;
        if (at >= 0) {
            data = list.get(at);
        } else {
            data = new ServerData(I18n.get("selectServer.defaultName"), ip, ServerData.Type.OTHER);
            ServerData hidden = list.unhide(ip); // vanilla's add does the same
            if (hidden != null) data.copyNameIconFrom(hidden);
            list.add(data, false);
            list.save();
            serverSelectionList.updateOnlineServers(list);
        }
        int row = 0;
        for (ServerSelectionList.Entry entry : serverSelectionList.children()) {
            if (entry instanceof ServerSelectionList.OnlineServerEntry online && online.getServerData() == data) {
                serverSelectionList.setSelected(entry);
                double top = row * 36.0, view = Math.max(36, serverSelectionList.getHeight()), now = serverSelectionList.scrollAmount(); // rows are 36 px
                if (top < now) serverSelectionList.setScrollAmount(top);
                else if (top + 36 > now + view) serverSelectionList.setScrollAmount(top + 36 - view);
                break;
            }
            row++;
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        ladsMenu.close();
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY();
        if (ServerListDrag.qaMouseX >= 0) {
            mouseX = ServerListDrag.qaMouseX;
            mouseY = ServerListDrag.qaMouseY;
        }
        boolean open = ladsMenu.isOpen();
        super.extractRenderState(graphics);
        var adapter = new GuiGraphicsExtractorLadsAdapter(graphics, font);
        if (ladsColumnsButton != null && ladsColumnsButton.isVisible()) {
            TitleScreenTheme.icon(adapter, "columns", ladsColumnsButton.getX() + 6, ladsColumnsButton.getY() + 5, 10, 0xFFFFFFFF);
        }
        ladsMenu.render(adapter, mouseX, mouseY);
    }
}
