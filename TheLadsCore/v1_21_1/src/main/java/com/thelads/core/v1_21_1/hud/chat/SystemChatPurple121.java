package com.thelads.core.v1_21_1.hud.chat;

import com.thelads.core.client.SystemChatColors;
import com.thelads.core.client.SystemChatColors.Part;
import com.thelads.core.config.PackProfile;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.slf4j.LoggerFactory;

/**
 * Recolours a system message by {@link SystemChatColors}' rule in the modpack. Only translated messages (commands, advancements,
 * joins, deaths, a datapack's translate tellraw) are touched: a server's plain text chat stays as sent.
 */
public final class SystemChatPurple121 {
    private static boolean warned;

    private SystemChatPurple121() { }

    public static Component recolor(Component message) {
        if (!PackProfile.active()) return message;
        try {
            boolean translated = false;
            for (Component part : Stream.concat(Stream.of(message), message.getSiblings().stream()).toList()) {
                if (SystemChatColors.red(rgb(part.getStyle()))) return message;
                if (part.getContents() instanceof TranslatableContents text) {
                    if (!SystemChatColors.rewrites(text.getKey())) return message;
                    translated = true;
                }
            }
            return translated ? copy(message, Part.ROOT, 0) : message;
        } catch (RuntimeException | StackOverflowError failure) {
            if (!warned) LoggerFactory.getLogger("TheLadsCore").warn("Cannot recolour a system message", failure);
            warned = true;
            return message;
        }
    }

    /** Text, click and hover events and the other style flags stay; only colours change. */
    private static MutableComponent copy(Component component, Part part, int depth) {
        if (depth > 32) return component.copy();
        MutableComponent copy;
        if (component.getContents() instanceof TranslatableContents text) {
            Object[] args = text.getArgs().clone();
            for (int i = 0; i < args.length; i++) {
                // An operator's echo "[Name: feedback]": the feedback is wording with its own variables.
                Part inner = i == 1 && text.getKey().equals("chat.type.admin") ? Part.TEXT : Part.VARIABLE;
                Component arg = args[i] instanceof Component c ? c : Component.literal(String.valueOf(args[i]));
                args[i] = copy(arg, part == Part.VARIABLE ? part : inner, depth + 1);
            }
            copy = MutableComponent.create(new TranslatableContents(text.getKey(), text.getFallback(), args));
        } else {
            copy = MutableComponent.create(component.getContents());
        }
        Style style = component.getStyle();
        Integer color = SystemChatColors.color(rgb(style), part);
        if (color != null) style = style.withColor(color.intValue());
        else style = style.withColor((TextColor) null);
        copy.setStyle(style);
        Part below = part == Part.ROOT ? Part.TEXT : part;
        for (Component sibling : component.getSiblings()) copy.append(copy(sibling, below, depth + 1));
        return copy;
    }

    private static Integer rgb(Style style) {
        TextColor color = style.getColor();
        return color == null ? null : color.getValue();
    }
}
