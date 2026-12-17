package com.thelads.core.client;

/** Text helpers of the Clock, Stopwatch and PortalCoordinates HUD elements. */
public final class HudText {
    private HudText() {}
    public static String portal(String dimension, int x, int z) {
        return switch (dimension) {
            case "minecraft:overworld" -> "Nether: " + Math.floorDiv(x, 8) + ", " + Math.floorDiv(z, 8);
            case "minecraft:the_nether" -> "Overworld: " + (long)x * 8 + ", " + (long)z * 8;
            default -> "";
        };
    }
    public static String duration(long millis) {
        long seconds = Math.max(0, millis) / 1000;
        return String.format(java.util.Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }
}
