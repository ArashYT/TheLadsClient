package com.thelads.core.client.hud;

import com.thelads.core.client.HudText;
import com.thelads.core.client.Stopwatch;
import com.thelads.core.client.bridge.LadsGraphics;
import com.thelads.core.config.ModuleSupport;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/** Native, opt-in utility HUDs using the same editor, colours and scaling as existing HUDs. */
public final class ToolsHudElement extends TextHudElement {
    private static final DateTimeFormatter CLOCK_24 = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter CLOCK_12 = DateTimeFormatter.ofPattern("h:mm:ss a", java.util.Locale.ROOT);
    private String clockText = "";
    private long clockSecond = Long.MIN_VALUE;
    private boolean clock12;
    private long timerSecond = Long.MIN_VALUE;
    private boolean timerRunning;
    private String timerText = "";
    public ToolsHudElement() { super(70); }
    @Override public boolean isAvailable() {
        if ("ReachDisplay".equalsIgnoreCase(moduleName) && com.thelads.core.client.HypixelSafetyManager.isHypixel()) {
            return false;
        }
        return ModuleSupport.isBuiltIn(moduleName);
    }
    @Override protected String updateText(LadsGraphics g) {
        var game = g.getGame();
        return switch (moduleName) {
            case "Clock" -> {
                long second = System.currentTimeMillis() / 1000;
                boolean twelve = optBool("12-hour clock", false);
                if (second != clockSecond || twelve != clock12) {
                    clockSecond = second; clock12 = twelve;
                    clockText = LocalTime.now().format(twelve ? CLOCK_12 : CLOCK_24);
                }
                yield clockText;
            }
            case "Stopwatch" -> {
                long second = Stopwatch.SHARED.millis() / 1000;
                boolean running = Stopwatch.SHARED.running();
                if (second != timerSecond || running != timerRunning) {
                    timerSecond = second; timerRunning = running;
                    timerText = (running ? "Timer " : "Paused ") + HudText.duration(second * 1000);
                }
                yield timerText;
            }
            case "ItemCounter" -> {
                int sel = optCycle("Item", 0);
                String s = game.getItemCountText(sel);
                if (editor && (s == null || s.contains(": 0"))) {
                    yield switch (sel) {
                        case 1 -> "Arrows: 64";
                        case 2 -> "Totems: 2";
                        case 3 -> "Rockets: 64";
                        case 4 -> "Golden Apples: 12";
                        case 5 -> "Ender Pearls: 16";
                        case 6 -> "Potions: 6";
                        case 7 -> "Soups: 4";
                        default -> "Held item: 64";
                    };
                }
                yield s != null ? s : "Items: 0";
            }
            case "ReachDisplay" -> {
                String s = game.getRecentReachText();
                yield (editor && (s == null || s.contains("--"))) ? "Reach: 3.42m" : s;
            }
            case "ServerAddress" -> optBool("Hide address", false) ? "Server hidden" : (editor && ("Singleplayer".equals(game.getServerAddress()) || "Unknown".equalsIgnoreCase(game.getServerAddress()) || game.getServerAddress().isEmpty())) ? "mc.thelads.net"
                : com.thelads.core.client.LadsNetwork.game() != null ? game.getServerAddress() + " - " + com.thelads.core.client.LadsNetwork.game() : game.getServerAddress();
            case "PortalCoordinates" -> {
                String target = HudText.portal(game.getDimensionId(), game.getPlayerX(), game.getPlayerZ());
                yield target.isEmpty() ? (editor ? "Portal: X: 120, Z: -85" : "Portal: unavailable here") : target;
            }
            default -> "";
        };
    }
}
