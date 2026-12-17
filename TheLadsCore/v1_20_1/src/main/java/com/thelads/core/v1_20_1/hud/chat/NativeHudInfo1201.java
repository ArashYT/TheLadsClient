package com.thelads.core.v1_20_1.hud.chat;

import com.mojang.blaze3d.platform.InputConstants;
import com.thelads.core.client.Stopwatch;
import com.thelads.core.config.ActionOption;
import com.thelads.core.v1_20_1.feature.NativeKeyBindings1201;
import com.thelads.core.v1_20_1.hud.Hud1201;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;

/**
 * Clock, Stopwatch, ItemCounter and ReachDisplay on 1.20.1 (the 26.3 NativeHudInfo): the Stopwatch keys and actions, and what the
 * ItemCounter and ReachDisplay HUD elements show. Client observations only: it never
 * sends chat, inventory edits or interaction packets. The owner wires {@code LadsGameBridge.getItemCountText} to
 * {@link #itemCount} and {@code getRecentReachText} to {@link #reachText}.
 */
public final class NativeHudInfo1201 {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static LocalPlayer player;
    private static Object level;
    private static KeyMapping timer, reset;
    private static int countTick = Integer.MIN_VALUE, countSelection = -1;
    private static String countText = "Items: 0";
    private static long hitAt;
    private static String hitText = "Reach: --";

    private NativeHudInfo1201() {}

    public static void register() {
        // The 26.x key names, so a shared options.txt keeps the bindings.
        timer = key("key.thelads.stopwatch");
        reset = key("key.thelads.stopwatch_reset");
        action("Stopwatch", "Start or pause", Stopwatch.SHARED::toggle);
        action("Stopwatch", "Reset", Stopwatch.SHARED::reset);
    }

    private static KeyMapping key(String name) {
        return KeyBindingHelper.registerKeyBinding(new KeyMapping(name, InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), NativeKeyBindings1201.CATEGORY));
    }

    private static void action(String module, String option, Runnable run) {
        var m = Hud1201.module(module);
        if (m != null && m.getOption(option) instanceof ActionOption action) action.setAction(run);
    }

    public static void tick() {
        var mc = Minecraft.getInstance();
        if (player != mc.player || level != mc.level) {
            player = mc.player;
            level = mc.level;
            countTick = Integer.MIN_VALUE;
            hitAt = 0;
            hitText = "Reach: --";
        }
        boolean playing = player != null && mc.screen == null;
        while (timer.consumeClick()) if (playing && Hud1201.enabled("Stopwatch")) Stopwatch.SHARED.toggle();
        while (reset.consumeClick()) if (playing && Hud1201.enabled("Stopwatch")) Stopwatch.SHARED.reset();
    }

    /** The ItemCounter HUD text for its Item option (0 held item, 1 arrows, 2 totems, 3 rockets): the inventory's 36 slots and the offhand. */
    public static String itemCount(int selection) {
        var current = Minecraft.getInstance().player;
        if (current == null) return "Items: 0";
        if (current == player && countTick == current.tickCount && countSelection == selection) return countText;
        countTick = current.tickCount;
        countSelection = selection;
        Item target = switch (selection) {
            case 1 -> Items.ARROW;
            case 2 -> Items.TOTEM_OF_UNDYING;
            case 3 -> Items.FIREWORK_ROCKET;
            case 4 -> Items.GOLDEN_APPLE;
            case 5 -> Items.ENDER_PEARL;
            case 6 -> Items.POTION;
            case 7 -> Items.MUSHROOM_STEW;
            default -> current.getMainHandItem().getItem();
        };
        int count = 0;
        // The 36 storage slots and the offhand, not worn armor.
        for (int i = 0; i < 37; i++) {
            var stack = i == 36 ? current.getOffhandItem() : current.getInventory().getItem(i);
            if (!stack.isEmpty()) {
                if (selection == 1 && (stack.is(Items.ARROW) || stack.is(Items.SPECTRAL_ARROW) || stack.is(Items.TIPPED_ARROW))) count += stack.getCount();
                else if (selection == 4 && (stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE))) count += stack.getCount();
                else if (selection == 6 && (stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION))) count += stack.getCount();
                else if (selection == 7 && (stack.is(Items.MUSHROOM_STEW) || stack.is(Items.SUSPICIOUS_STEW) || stack.is(Items.RABBIT_STEW))) count += stack.getCount();
                else if (stack.is(target)) count += stack.getCount();
            }
        }
        String label = switch (selection) {
            case 1 -> "Arrows";
            case 2 -> "Totems";
            case 3 -> "Rockets";
            case 4 -> "Golden Apples";
            case 5 -> "Ender Pearls";
            case 6 -> "Potions";
            case 7 -> "Soups";
            default -> current.getMainHandItem().isEmpty() ? "Held item" : current.getMainHandItem().getHoverName().getString();
        };
        return countText = label + ": " + count;
    }

    /** The local player attacked {@code entity} (ReachAttackMixin): ReachDisplay keeps the distance for three seconds. */
    public static void attacked(Entity entity) {
        var mc = Minecraft.getInstance();
        if (!Hud1201.enabled("ReachDisplay") || mc.player == null) return;
        if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == entity) {
            hitAt = System.nanoTime();
            hitText = String.format(Locale.ROOT, "Reach: %.2f blocks", mc.player.getEyePosition().distanceTo(hit.getLocation()));
        }
    }

    public static String reachText() {
        return hitAt != 0 && System.nanoTime() - hitAt < 3_000_000_000L ? hitText : "Reach: --";
    }

    /** Chat's Timestamps: "[HH:mm] " in gray before a new message, on an unstyled root so the message keeps its own style. */
    public static Component timestamp(Component original) {
        if (!Hud1201.enabled("Chat") || !Hud1201.bool("Chat", "Timestamps", false)) return original;
        var prefix = Component.literal("[" + LocalTime.now().format(CLOCK) + "] ").withStyle(ChatFormatting.GRAY);
        return Component.empty().append(prefix).append(original);
    }
}
