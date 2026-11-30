package com.thelads.core.client;

import com.thelads.core.config.ModuleManager;
import com.thelads.core.modules.ToggleNametagsModule;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Nametags module renames: Your Display Name for the local player and Nicknames for others. Display-only: adapters rewrite
 * the text they draw (name tags, tab list) or a chat message once as it arrives; nothing is sent to the server.
 */
public final class Nicknames {
    private static String lastNicknames, lastDisplay, lastOwn, lastOthersNick;
    private static boolean lastHideOthers;
    private static long playersVersion = 0;
    private static long lastPlayersVersion = -1, lastNickVersion;
    private static Set<String> cachedPlayerSet = Collections.emptySet();
    private static List<String> cachedOnlinePlayers = Collections.emptyList();
    private static Map<String, String> active = Collections.emptyMap();
    private static ToggleNametagsModule cachedTagsModule;
    private Nicknames() {}

    /**
     * Polls online player names once per client tick instead of every render frame.
     * Uses Set comparison to invalidate cached renames whenever player identities change,
     * avoiding thousands of render-thread allocations per second.
     */
    public static void tick() {
        boolean hiderOn = NickHider.isEnabled();
        boolean hideOthers = hiderOn && NickHider.isHideOthersNames();
        if (!hideOthers) {
            if (!cachedOnlinePlayers.isEmpty()) {
                cachedOnlinePlayers = Collections.emptyList();
                cachedPlayerSet = Collections.emptySet();
                playersVersion++;
            }
            return;
        }

        List<String> current = com.thelads.core.client.bridge.LadsGameBridge.get().getOnlinePlayerNames();
        Set<String> set = new HashSet<>(current);
        if (!set.equals(cachedPlayerSet)) {
            cachedPlayerSet = set;
            cachedOnlinePlayers = new ArrayList<>(current);
            playersVersion++;
        }
    }

    /** "Name=Nick, Name2=Nick2" as lower-case name -> nick; pairs without both sides are skipped. */
    public static Map<String, String> parse(String spec) {
        Map<String, String> names = new LinkedHashMap<>();
        if (spec == null) return names;
        for (String pair : spec.split(",")) {
            int eq = pair.indexOf('=');
            if (eq < 0) continue;
            String name = pair.substring(0, eq).trim(), nick = pair.substring(eq + 1).trim();
            if (!name.isEmpty() && !nick.isEmpty()) names.put(name.toLowerCase(Locale.ROOT), nick);
        }
        return names;
    }

    /** The renames to apply now (empty while the module is off); ownName is the local player's username. */
    public static Map<String, String> active(String ownName) {
        ToggleNametagsModule tags = cachedTagsModule;
        if (tags == null) {
            if (ModuleManager.getInstance().getModule("Nametags") instanceof ToggleNametagsModule found) {
                cachedTagsModule = tags = found;
            } else {
                return Collections.emptyMap();
            }
        }
        boolean tagsOn = tags.isEnabled();
        boolean hiderOn = NickHider.isEnabled();
        Map<String, String> nickMarkers = com.thelads.core.client.hypixel.NickDetector.markers();
        if (!tagsOn && !hiderOn && nickMarkers.isEmpty())
            return Collections.emptyMap();
        String nicks = tagsOn ? tags.nicknames.getValue() : "";
        String display = tagsOn ? tags.displayName.getValue().trim() : "";
        if (hiderOn && NickHider.isHideOwnName()) {
            display = NickHider.getCustomNick();
        }
        boolean hideOthers = hiderOn && NickHider.isHideOthersNames();
        String othersNick = hideOthers ? NickHider.getOthersNick() : "";
        if (hideOthers && cachedPlayerSet.isEmpty() && playersVersion == 0) {
            tick();
        }
        if (!nicks.equals(lastNicknames) || !display.equals(lastDisplay) || !String.valueOf(ownName).equals(lastOwn)
            || hideOthers != lastHideOthers || !othersNick.equals(lastOthersNick) || (hideOthers && playersVersion != lastPlayersVersion)
            || com.thelads.core.client.hypixel.NickDetector.version() != lastNickVersion) {
            Map<String, String> names = parse(nicks);
            if (hideOthers && !othersNick.isEmpty()) {
                String ownLower = ownName != null ? ownName.toLowerCase(Locale.ROOT) : "";
                for (String player : cachedOnlinePlayers) {
                    if (player != null && !player.isEmpty()) {
                        String lower = player.toLowerCase(Locale.ROOT);
                        if (!lower.equals(ownLower)) {
                            names.put(lower, othersNick);
                        }
                    }
                }
            }
            if (!display.isEmpty() && ownName != null && !ownName.isEmpty()) names.put(ownName.toLowerCase(Locale.ROOT), display);
            for (Map.Entry<String, String> marked : nickMarkers.entrySet()) names.putIfAbsent(marked.getKey(), marked.getValue());
            active = names;
            lastNicknames = nicks; lastDisplay = display; lastOwn = String.valueOf(ownName);
            lastHideOthers = hideOthers; lastOthersNick = othersNick; lastPlayersVersion = playersVersion;
            lastNickVersion = com.thelads.core.client.hypixel.NickDetector.version();
        }
        return active;
    }

    /** One string; returns it unchanged when nothing matched. */
    public static String rename(String text, Map<String, String> names) {
        String[] renamed = rename(new String[] {text}, names);
        return renamed == null ? text : renamed[0];
    }

    /**
     * Replaces whole-word, case-insensitive names across styled segments, keeping one output string per segment so each keeps
     * its style. A name split over segments is written into the segment it starts in. A "§x" formatting code before a name
     * counts as a word boundary. Returns null when nothing matched.
     */
    public static String[] rename(String[] segments, Map<String, String> names) {
        if (names.isEmpty()) return null;
        String text = String.join("", segments);
        List<int[]> hits = new ArrayList<>(); // start, end
        List<String> nicks = new ArrayList<>();
        for (int i = 0; i < text.length(); i++) {
            if (i > 0 && word(text.charAt(i - 1)) && !(i > 1 && text.charAt(i - 2) == '§')) continue;
            for (Map.Entry<String, String> name : names.entrySet()) {
                int end = i + name.getKey().length();
                if (text.regionMatches(true, i, name.getKey(), 0, name.getKey().length()) && (end == text.length() || !word(text.charAt(end)))) {
                    int renamedEnd = i + name.getValue().length();
                    if (text.startsWith(name.getValue(), i) && (renamedEnd == text.length() || !word(text.charAt(renamedEnd)))) { // already renamed (a tab row passes through two hooks), as a marked name starts with the name; a nick that is only a prefix of the name is not
                        i += name.getValue().length() - 1;
                        break;
                    }
                    hits.add(new int[] {i, end});
                    nicks.add(name.getValue());
                    i = end - 1;
                    break;
                }
            }
        }
        if (hits.isEmpty()) return null;
        String[] out = new String[segments.length];
        int p = 0, hit = 0, segmentEnd = 0;
        for (int s = 0; s < segments.length; s++) {
            segmentEnd += segments[s].length();
            StringBuilder b = new StringBuilder();
            while (p < segmentEnd) {
                if (hit < hits.size() && hits.get(hit)[0] == p) { b.append(nicks.get(hit)); p = hits.get(hit++)[1]; }
                else b.append(text.charAt(p++));
            }
            out[s] = b.toString();
        }
        return out;
    }

    private static boolean word(char c) { return Character.isLetterOrDigit(c) || c == '_'; }
}
