package com.thelads.core.client;

import com.thelads.core.config.PackProfile;

/**
 * The pack's look for Minecraft's own chat messages: white text with the variable parts (names, items, numbers, advancement
 * titles) and vanilla's coloured spans in the pack's purple. Red errors and anything a player wrote are left alone.
 */
public final class SystemChatColors {
    public static final int WHITE = 0xFFFFFF, PURPLE = PackProfile.PURPLE & 0xFFFFFF;

    /** Where a piece of a message sits: the line itself, more of its wording, or something filled into it. */
    public enum Part { ROOT, TEXT, VARIABLE }

    private SystemChatColors() { }

    public static boolean red(Integer color) { return color != null && (color == 0xFF5555 || color == 0xAA0000); }

    /** Whether a translation key is a game message: not player chat, /say, /me, team chat or a whisper. */
    public static boolean rewrites(String key) {
        return !(key.startsWith("chat.type.text") || key.startsWith("chat.type.team.") || key.startsWith("commands.message.")
            || key.equals("chat.type.emote") || key.equals("chat.type.announcement"));
    }

    /** The colour (RGB) a piece is drawn in; null keeps what it inherits. */
    public static Integer color(Integer color, Part part) {
        if (red(color)) return color;
        if (part == Part.VARIABLE) return PURPLE;
        if (color == null) return part == Part.ROOT ? WHITE : null;
        // Vanilla's grey (admin echoes) and white are wording; join yellow on the line itself too.
        if (part == Part.ROOT || color == WHITE || color == 0xAAAAAA) return part == Part.ROOT ? WHITE : null;
        return PURPLE;
    }
}
