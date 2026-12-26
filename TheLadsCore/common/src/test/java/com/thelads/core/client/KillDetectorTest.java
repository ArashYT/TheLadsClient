package com.thelads.core.client;

import com.thelads.core.client.killbanner.KillBannerStyle;
import com.thelads.core.client.killbanner.KillDetector;
import com.thelads.core.client.killbanner.KillBanners;
import com.thelads.core.client.killbanner.KillDetector.Kind;
import com.thelads.core.modules.KillBannerModule;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Kills the client sees (KillDetector) and the banner each kill shows (KillBannerModule.next). */
class KillDetectorTest {
    private static final long S = 1_000_000_000L;
    private static final Set<String> ME = Set.of("Arash");

    @Test void deathOfWhatIHitLastIsOneKill() {
        var d = new KillDetector();
        assertNull(d.died(7, 0), "a stranger's death is not a kill");
        d.hitByMe(7, List.of(), Kind.MOB, true, S);
        var kill = d.died(7, 2 * S);
        assertNotNull(kill);
        assertEquals(Kind.MOB, kill.kind());
        assertTrue(kill.headshot(), "the last hit landed on the head");
        assertNull(d.died(7, 2 * S + 1), "death event plus zero health is one kill");
        d.hitByMe(8, List.of(), Kind.BOSS, false, S);
        assertNull(d.died(8, 7 * S), "credit lasts 5 seconds, as vanilla's");
        d.hitByMe(9, List.of(), Kind.MOB, false, S);
        d.hitByOther(9, 2 * S);
        assertNull(d.died(9, 3 * S), "someone else's later hit takes the credit");
        d.hitByMe(9, List.of(), Kind.MOB, false, 4 * S);
        assertNotNull(d.died(9, 5 * S), "hitting again takes it back");
    }

    @Test void pluginServerKillMessages() {
        var d = new KillDetector();
        d.hitByMe(3, List.of("Bob"), Kind.PLAYER, false, S);
        assertNull(d.chat("[MVP+] Bob: gg Arash", ME, 2 * S), "player chat naming both is not a kill");
        assertNull(d.chat("<Bob> Arash ez", ME, 2 * S));
        assertNull(d.chat("You were killed by Bob.", ME, 2 * S), "my own death is not a kill");
        assertNull(d.chat("Bob was killed by Steve.", ME, 2 * S), "someone else's kill");
        assertNull(d.chat("Bob was killed by Steve, assisted by Arash.", ME, 2 * S), "an assist is not a kill");
        assertNull(d.chat("Bob was killed by Steve. You have 3 kills", ME, 2 * S), "the killer named first after 'by' is not me");
        var kill = d.chat("\u00a7cBob \u00a77was spooked by \u00a7aArash\u00a77. \u00a7b\u00a7lFINAL KILL!", ME, 2 * S);
        assertNotNull(kill, "Hypixel's themed kill message, colour codes and all");
        assertEquals(Kind.PLAYER, kill.kind());
        assertNull(d.died(3, 2 * S), "the same kill's death event does not count again");
        assertNull(d.chat("Bob was killed by Arash.", ME, 3 * S), "nor a second message for it");
        d.hitByMe(4, List.of("Carl"), Kind.PLAYER, false, 10 * S);
        assertNotNull(d.chat("You killed Carl!", ME, 11 * S));
        d.hitByMe(5, List.of("Dave"), Kind.PLAYER, false, 10 * S);
        assertNotNull(d.chat("KILL! on [120] Dave +15 XP", ME, 11 * S), "The Pit");
        d.hitByMe(6, List.of("Erin"), Kind.PLAYER, false, 10 * S);
        assertNotNull(d.chat("Erin hit the ground too hard whilst trying to escape [VIP] Arash", ME, 12 * S), "vanilla wording");
        d.hitByMe(7, List.of("Finn"), Kind.PLAYER, false, 10 * S);
        assertNull(d.chat("Finn was killed by Arash.", ME, 21 * S), "kill messages count for 10 seconds after my hit");
        d.hitByMe(8, List.of("Gus"), Kind.MOB, false, 30 * S);
        assertNull(d.chat("Gus was killed by Arash.", ME, 31 * S), "only players have kill messages");
    }

    private enum Seen { KILL, DEATH, NONE }

    /**
     * Real chat lines, as servers send them (colour codes included), with the local player "Arash" (shown nicked as "Nick")
     * and "Bob" (nicked "Bobby") hit a moment ago: KILL is Arash's kill of Bob, DEATH Arash's own death.
     */
    private static final Object[][] LINES = {
        // Vanilla 1.8.9 (en_US) death messages with a player killer.
        {Seen.KILL, "Bob was slain by Arash"},
        {Seen.KILL, "Bob was slain by Arash using [Diamond Sword]"},
        {Seen.KILL, "Bob was shot by Arash"},
        {Seen.KILL, "Bob was shot by Arash using [Bow]"},
        {Seen.KILL, "Bob was fireballed by Arash"},
        {Seen.KILL, "Bob was pummeled by Arash"},
        {Seen.KILL, "Bob was killed by Arash using magic"},
        {Seen.KILL, "Bob was blown up by Arash"},
        {Seen.KILL, "Bob was doomed to fall by Arash"},
        {Seen.KILL, "Bob fell too far and was finished by Arash"},
        {Seen.KILL, "Bob walked into fire whilst fighting Arash"},
        {Seen.KILL, "Bob was burnt to a crisp whilst fighting Arash"},
        {Seen.KILL, "Bob tried to swim in lava to escape Arash"},
        {Seen.KILL, "Bob drowned whilst trying to escape Arash"},
        {Seen.KILL, "Bob walked into a cactus whilst trying to escape Arash"},
        {Seen.NONE, "Bob fell from a high place"},
        {Seen.NONE, "Bob was slain by Zombie"},
        {Seen.NONE, "Bob was slain by Steve"},
        {Seen.NONE, "Bob was slain by Arashi"},
        {Seen.DEATH, "Arash was slain by Bob"},
        {Seen.DEATH, "Arash was slain by Zombie"},
        {Seen.DEATH, "Arash fell from a high place"},
        {Seen.DEATH, "Arash fell out of the world"},
        {Seen.DEATH, "Arash drowned"},
        // Vanilla 26.x.
        {Seen.KILL, "Bob was slain by Arash using [Netherite Sword]"},
        {Seen.KILL, "Bob was shot by Arash using [Crossbow]"},
        {Seen.KILL, "Bob was impaled by Arash"},
        {Seen.KILL, "Bob was smashed by Arash"},
        {Seen.KILL, "Bob was stung to death by Arash"},
        {Seen.KILL, "Bob didn't want to live in the same world as Arash"},
        {Seen.KILL, "Bob walked into the danger zone due to Arash"},
        {Seen.KILL, "Bob hit the ground too hard whilst trying to escape Arash"},
        {Seen.KILL, "Bob experienced kinetic energy whilst trying to escape Arash"},
        {Seen.KILL, "Bob was squashed by a falling anvil whilst fighting Arash"},
        {Seen.KILL, "Bob went off with a bang due to a firework fired from [Crossbow] by Arash"},
        {Seen.KILL, "Bob was killed while trying to hurt Arash"},
        {Seen.DEATH, "Arash was slain by Bob using [Mace]"},
        {Seen.DEATH, "Arash didn't want to live in the same world as Bob"},
        {Seen.DEATH, "Arash hit the ground too hard"},
        // Hypixel Bed Wars.
        {Seen.KILL, "Bob was killed by Arash."},
        {Seen.KILL, "Bob was killed by Arash. FINAL KILL!"},
        {Seen.KILL, "Bob was knocked into the void by Arash. FINAL KILL!"},
        {Seen.KILL, "Bob was shot by Arash."},
        {Seen.KILL, "\u00a79Bob \u00a77was spooked by \u00a7cArash\u00a77. \u00a7b\u00a7lFINAL KILL!"},
        {Seen.KILL, "Bob was hit off by a love bomb from Arash."},
        {Seen.KILL, "Bob was given the cold shoulder by Arash."},
        {Seen.KILL, "Bob was glazed in BBQ sauce by Arash."},
        {Seen.KILL, "\u00a7c[RED] \u00a7cBob \u00a77was killed by \u00a79[BLUE] \u00a79Arash\u00a77. \u00a7b\u00a7lFINAL KILL!"},
        {Seen.NONE, "Bob fell into the void."},
        {Seen.NONE, "BED DESTRUCTION > Red Bed was destroyed by Arash!"},
        {Seen.KILL, "+10 coins! (Final Kill)"}, // the killer's own reward line (KillDetector.reward)
        {Seen.NONE, "[MVP+] Bob: gg Arash"},
        {Seen.DEATH, "Arash was killed by Bob."},
        {Seen.DEATH, "Arash fell into the void."},
        {Seen.DEATH, "Arash was knocked into the void by Bob. FINAL KILL!"},
        // Hypixel SkyWars, Mega Walls (ranks and class tags), Duels and The Bridge.
        {Seen.KILL, "Bob was thrown into the void by Arash."},
        {Seen.KILL, "Bob was knocked off a cliff by Arash."},
        {Seen.KILL, "[MVP+] Bob was killed by [VIP] Arash."},
        {Seen.KILL, "[HUN] Bob was killed by [ZOM] Arash"},
        {Seen.KILL, "Bob was slain by Arash."},
        {Seen.NONE, "Bob was killed by Steve, assisted by Arash."},
        {Seen.NONE, "Bob was killed by Steve. You have 3 kills"},
        // Hypixel The Pit.
        {Seen.KILL, "KILL! on [120] Bob +15.00XP +10.00g"},
        {Seen.NONE, "ASSIST! 50% on [80] Bob +5.00XP"},
        {Seen.DEATH, "DEATH! by [100] Bob"},
        // Minemen Club, PvP Legacy and other practice / FFA servers.
        {Seen.KILL, "Bob (4.5\u2764) was killed by Arash (10.0\u2764)"},
        {Seen.KILL, "Bob was killed by Arash [12.5\u2764]"},
        {Seen.KILL, "[FFA] Bob was killed by Arash"},
        {Seen.KILL, "\u00bb Bob was killed by Arash."},
        {Seen.KILL, "Bob has been slain by Arash"},
        {Seen.KILL, "Arash killed Bob"},
        {Seen.KILL, "Arash has killed Bob!"},
        {Seen.KILL, "Arash eliminated Bob"},
        {Seen.KILL, "You killed Bob!"},
        {Seen.KILL, "You have killed Bob"},
        {Seen.DEATH, "You were killed by Bob"},
        {Seen.DEATH, "You died!"},
        {Seen.NONE, "<Bob> Arash killed me"},
        {Seen.NONE, "From [VIP] Bob: you killed me Arash"},
        {Seen.NONE, "You were spawned in Limbo."},
        // Nicknames: the local player's tab-list name, the victim's.
        {Seen.KILL, "Bob was killed by Nick."},
        {Seen.KILL, "Bobby was killed by Arash."},
    };

    private static Seen seen(String line, java.util.function.Consumer<KillDetector> setup, Map<Integer, Set<String>> players) {
        var d = new KillDetector();
        setup.accept(d);
        boolean kill = d.chat(line, Set.of("Arash", "Nick"), () -> players, 2 * S) != null;
        boolean death = KillDetector.myDeath(line, Set.of("Arash", "Nick"));
        assertFalse(kill && death, line + ": both a kill and a death");
        return kill ? Seen.KILL : death ? Seen.DEATH : Seen.NONE;
    }

    @Test void serverFormats() {
        List<String> wrong = new ArrayList<>();
        for (Object[] row : LINES) {
            String line = (String) row[1];
            Seen got = seen(line, d -> d.hitByMe(3, List.of("Bob", "Bobby"), Kind.PLAYER, false, S), Map.of());
            if (got != row[0]) wrong.add(line + " -> " + got + ", expected " + row[0]);
        }
        assertEquals(List.of(), wrong);
    }

    /** Vanilla death messages by translation key and arguments: the same verdicts in any client language. */
    @Test void translatedDeathMessages() {
        assertNull(KillDetector.deathLine("chat.type.text", List.of("Bob", "hello")), "only death messages");
        assertNull(KillDetector.deathLine("death.attack.player", List.of()));
        var hit = (java.util.function.Consumer<KillDetector>) d -> d.hitByMe(3, List.of("Bob"), Kind.PLAYER, false, S);
        assertEquals(Seen.KILL, seen(KillDetector.deathLine("death.attack.player", List.of("Bob", "Arash")), hit, Map.of()));
        assertEquals(Seen.KILL, seen(KillDetector.deathLine("death.attack.arrow.item", List.of("Bob", "Arash", "[Bow]")), hit, Map.of()));
        assertEquals(Seen.KILL, seen(KillDetector.deathLine("death.fell.assist", List.of("[Red] Bob", "[Blue] Arash")), hit, Map.of()));
        assertEquals(Seen.NONE, seen(KillDetector.deathLine("death.attack.mob", List.of("Bob", "Zombie")), hit, Map.of()));
        assertEquals(Seen.DEATH, seen(KillDetector.deathLine("death.attack.player", List.of("Arash", "Bob")), hit, Map.of()));
        assertEquals(Seen.DEATH, seen(KillDetector.deathLine("death.fell.accident.generic", List.of("Arash")), hit, Map.of()));
    }

    /** A player in the world the client saw no hit on (1.8.9 arrows, a rod or fireball knock-off): plain kill words only. */
    @Test void killsWithoutAHitNeedPlainWords() {
        Map<Integer, Set<String>> world = Map.of(3, Set.of("Bob"), 4, Set.of("Carl"));
        java.util.function.Consumer<KillDetector> none = d -> {};
        assertEquals(Seen.KILL, seen("Bob was shot by Arash.", none, world));
        assertEquals(Seen.KILL, seen("Bob was knocked into the void by Arash. FINAL KILL!", none, world));
        assertEquals(Seen.KILL, seen("Carl was slain by Arash using [Bow]", none, world));
        assertEquals(Seen.KILL, seen("Bob was spooked by Arash.", none, world), "a cosmetic line shaped like a kill counts too");
        assertEquals(Seen.NONE, seen("Bob was spooked by Arash. You have 3 kills", none, world), "but only with nothing after the killer");
        assertEquals(Seen.NONE, seen("Bob was kicked from the guild by Arash!", none, world));
        assertEquals(Seen.NONE, seen("Dave was shot by Arash.", none, world), "not a player in the world");
        assertEquals(Seen.NONE, seen("Bob was shot by Arash.", none, Map.of()));
    }

    /**
     * Hypixel kill lines about a player the client saw no hit on (a fireball, a rod, a snowball, a long fall): every cosmetic
     * kill-message pack's wording counts when the line is shaped like a kill (the victim first, the player last after a
     * linking word); lines about players that are no kill do not, whatever their shape.
     */
    @Test void hypixelCosmeticKillsWithoutAHit() {
        Map<Integer, Set<String>> world = Map.of(3, Set.of("Bob"), 4, Set.of("Carl"));
        java.util.function.Consumer<KillDetector> none = d -> {};
        String[] kills = {
            "Bob was filled full of lead by Arash.", "Bob lost the draw to Arash.", "Bob was sent to the undertaker by Arash.",
            "Bob was struck down by Arash.", "Bob was turned to ash by Arash.", "Bob was melted by Arash. FINAL KILL!",
            "Bob was struck with Cupid's arrow by Arash.", "Bob was given the cold shoulder by Arash.",
            "Bob was hit off by a love bomb from Arash. FINAL KILL!", "Bob fell in honorable combat to Arash.",
            "Bob fell to the superior marksmanship of Arash.", "Bob was conceded to the abyss by Arash.",
            "Bob was glazed in BBQ sauce by Arash.", "Bob was skewered on the spit by Arash.", "Bob was tossed into the fire pit by Arash.",
            "Bob was frightened into the void by Arash.", "Bob was made to walk the plank by Arash.", "Bob was broadsided by Arash.",
            "Bob was sent to Davy Jones' locker by Arash.", "Bob was bitten by Arash.", "Bob was out-squealed by Arash.",
            "Bob was vaporized by Arash.", "Bob was lost in deep space by Arash.",
            "§cBob §7was killed by §9Arash§7's Iron Golem. §b§lFINAL KILL!", // Bed Wars golem / bed bug
            "Bob disconnected while fighting with Arash. FINAL KILL!", "Bob was sniped by Arash.",
            "[ZOM] Bob was killed by [HUN] Arash", "Bob was killed by Arash with AK-47.", "Bob was headshot by Arash with AK-47.", // Mega Walls, Cops and Crims
            "Bob was critically killed by Arash!", "Bob was smashed by Arash!", "Bob was knocked off the map by Arash!", // Warlords, Smash Heroes
            "Bob was assassinated by Arash (+50 Points)", "Bob was knocked into water by Arash.", "Bob was obliterated by Arash's Blitz Star!",
        };
        for (String line : kills) assertEquals(Seen.KILL, seen(line, none, world), line);
        String[] others = {
            "Bob was kicked from the guild by Arash!", "Bob was revived by Arash!", "Bob was promoted to Officer by Arash",
            "Bob joined Arash's party!", "Bob was found by Arash!", "Bob was spooked by Steve.", "Bob: was spooked by Arash",
            "Arash was spooked by Bob.", "Bob was spooked by Arash, assisted by Carl", "Dave was spooked by Arash.",
            "BED DESTRUCTION > Bob Bed was destroyed by Arash!", "Carl killed Bob, assisted by Arash", "Bob fell into the void.",
        };
        for (String line : others) assertNotEquals(Seen.KILL, seen(line, none, world), line);
        assertEquals(Seen.DEATH, seen("Arash lost the draw to Bob.", none, world), "the player's own death in a cosmetic pack's words");
    }

    /** Lines from the 1.9.1 review: another killer named first, "Name »" chat, players called like notice words. */
    @Test void reviewedLines() {
        java.util.function.Consumer<KillDetector> hit = d -> d.hitByMe(3, List.of("Bob"), Kind.PLAYER, false, S);
        assertEquals(Seen.NONE, seen("Bob was killed by Carl whilst escaping Arash", hit, Map.of()), "Carl's kill");
        assertEquals(Seen.NONE, seen("Bob was blown up by Carl while fighting with Arash", hit, Map.of()));
        assertEquals(Seen.KILL, seen("Bob was killed by magic whilst trying to escape Arash", hit, Map.of()), "vanilla: no one after 'by'");
        assertEquals(Seen.KILL, seen("Bob was struck by lightning whilst fighting Arash", hit, Map.of()));
        assertEquals(Seen.NONE, seen("Steve » Bob was killed by Arash", hit, Map.of()), "player chat written 'Name »'");
        assertEquals(Seen.NONE, seen("[VIP] Steve > Bob was killed by Arash.", hit, Map.of()));
        Map<Integer, Set<String>> world = Map.of(3, Set.of("Gift"), 4, Set.of("Lobby"));
        java.util.function.Consumer<KillDetector> none = d -> {};
        assertEquals(Seen.KILL, seen("Gift was killed by Arash.", none, world), "a player called Gift");
        assertEquals(Seen.KILL, seen("Lobby was spooked by Arash.", none, world));
        assertEquals(Seen.NONE, seen("Gift was kicked from the guild by Arash!", none, world));
        assertEquals(Seen.DEATH, seen("Arash was killed by Gift.", none, world));
    }

    /** The Pit's multi kills, after a hit. */
    @Test void pitMultiKills() {
        java.util.function.Consumer<KillDetector> hit = d -> d.hitByMe(3, List.of("Bob"), Kind.PLAYER, false, S);
        for (String line : new String[] {"DOUBLE KILL! on [120] Bob +15.00XP +10.00g", "TRIPLE KILL! on [I-45] Bob +12XP +9.5g",
            "§a§lMULTI KILL! §7(6) on §7[§b120§7] §7Bob §b+15XP §6+11.50g"})
            assertEquals(Seen.KILL, seen(line, hit, Map.of()), line);
        assertEquals(Seen.NONE, seen("BOUNTY CLAIMED! on [120] Bob +250g", hit, Map.of()), "a bounty claimed rides on the KILL! line");
        assertEquals(Seen.NONE, seen("STREAK! of 5 kills by Arash", hit, Map.of()));
    }

    /**
     * Reward lines only the killer gets: a kill of their own when nothing else counted it, else that kill's; a kill's coins and
     * experience lines are one kill, two kills' lines two; a message after its reward line is the same kill.
     */
    @Test void rewardLinesConfirmOrMakeKills() {
        var d = new KillDetector();
        Map<Integer, Set<String>> world = Map.of(3, Set.of("Bob"), 4, Set.of("Carl"), 5, Set.of("Dave"));
        assertNotNull(d.chat("§6+10 coins! (Kill)", ME, () -> world, S), "a reward line alone is a kill");
        assertNull(d.chat("+10 Bed Wars Experience (Kill)", ME, () -> world, S + 10), "the same kill's experience line");
        assertNull(d.chat("Bob was killed by Arash.", ME, () -> world, S + 20), "and its message, after it");

        assertNotNull(d.chat("Carl was killed by Arash. FINAL KILL!", ME, () -> world, 10 * S));
        assertNull(d.chat("+20 coins! (Bob's Network Booster) (Final Kill)", ME, () -> world, 10 * S + 1), "the kill's reward line");
        assertNull(d.chat("+25 Bed Wars Experience (Final Kill)", ME, () -> world, 10 * S + 2));

        // Two kills at once (a fireball): two messages, each with coins and experience.
        int kills = 0;
        for (String line : new String[] {"Bob was blown up by Arash.", "Dave was blown up by Arash.", "+10 coins! (Kill)",
            "+10 Bed Wars Experience (Kill)", "+10 coins! (Kill)", "+10 Bed Wars Experience (Kill)"})
            if (d.chat(line, ME, () -> world, 20 * S) != null) kills++;
        assertEquals(2, kills, "two kills, two banners");
        // Two kills whose messages say nothing known: their reward lines are two kills.
        kills = 0;
        for (String line : new String[] {"+10 coins! (Kill)", "+10 SkyWars Experience (Kill)", "+10 coins! (Kill)", "+10 SkyWars Experience (Kill)"})
            if (d.chat(line, ME, () -> world, 30 * S) != null) kills++;
        assertEquals(2, kills);

        assertNull(d.chat("+5 coins! (Assist)", ME, () -> world, 40 * S), "an assist");
        assertNull(d.chat("+50 coins! (Win)", ME, () -> world, 40 * S));
        assertNull(d.chat("[MVP+] Bob: +10 coins! (Kill)", ME, () -> world, 40 * S), "player chat");
        assertNotNull(d.chat("Bob was killed by Arash.", ME, () -> world, 50 * S));
        assertNotNull(d.chat("+10 coins! (Kill)", ME, () -> world, 53 * S + 1), "a reward line long after is another kill's");
    }

    /** One kill is one banner, whichever records name the player: their entity hit, their tab-list entry, a record forgotten. */
    @Test void oneKillAcrossRecords() {
        var d = new KillDetector();
        d.hitByMe(3, List.of("Bob"), Kind.PLAYER, false, S);
        Map<Integer, Set<String>> tab = Map.of(Integer.MIN_VALUE + 7, Set.of("Bob"));
        assertNotNull(d.chat("Bob was killed by Arash.", ME, () -> tab, 2 * S));
        assertNull(d.chat("Bob was killed by Arash.", ME, () -> tab, 2 * S + 1), "the tab-list record is the same player");
        assertNull(d.died(3, 2 * S + 2), "and the entity's death event");

        var e = new KillDetector();
        assertNotNull(e.chat("Bob was shot by Arash.", ME, () -> tab, S));
        e.hitByMe(9, List.of("Zed"), Kind.PLAYER, false, S + S / 2); // a hit cleans up records no hit made
        assertNull(e.chat("Bob was shot by Arash.", ME, () -> tab, 2 * S), "the counted record outlives the clean-up");
    }

    /**
     * Antigravity's Hypixel chat lines (test resource killbanner/hypixel-chat-fixtures.json, local player "Arash"; leads, not
     * ground truth): every kill of Arash's counts, after a hit on the victim and with no hit (the victim only in the world),
     * every death of Arash's ends the streak, and nothing else is a kill: other players' kills, chat, game ends, tips, lobby
     * lines. Reward lines (their "spam" group) are kills by design (rewardLinesConfirmOrMakeKills). Left out, with the reason:
     */
    private static final Map<String, String> FIXTURE_SKIPS = Map.of(
        "Arash harvested Steve_42's head!", "UHC's golden head harvest comes after a death, it is not the kill line",
        "Steve_42 was infected!", "names no killer",
        "You killed an innocent player! You died!", "Murder Mystery's misfire: no kill and no streak to keep",
        "Boom! Arash blew up!", "TNT Tag: no kills to banner");

    @Test void hypixelChatFixtures() throws Exception {
        com.google.gson.JsonArray fixtures;
        try (var in = KillDetectorTest.class.getResourceAsStream("/killbanner/hypixel-chat-fixtures.json")) {
            fixtures = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonArray();
        }
        List<String> wrong = new ArrayList<>();
        int checked = 0;
        for (var element : fixtures) {
            var fixture = element.getAsJsonObject();
            String raw = fixture.get("raw").getAsString(), plain = fixture.get("plain").getAsString(), kind = fixture.getAsJsonObject("expect").get("kind").getAsString();
            if (FIXTURE_SKIPS.containsKey(plain) || plain.startsWith("+")) continue;
            Seen want = kind.equals("kill") || kind.equals("final_kill") ? Seen.KILL : kind.equals("death") ? Seen.DEATH : Seen.NONE;
            Map<Integer, Set<String>> world = Map.of(3, Set.of("Steve_42"), 4, Set.of("Bob"), 5, Set.of("xX_Nick_Xx"));
            java.util.function.Consumer<KillDetector> hit = d -> d.hitByMe(3, List.of("Steve_42"), Kind.PLAYER, false, S), none = d -> {};
            for (var setup : List.of(hit, none)) {
                var d = new KillDetector();
                setup.accept(d);
                boolean kill = d.chat(raw, Set.of("Arash"), () -> world, 2 * S) != null, death = KillDetector.myDeath(raw, Set.of("Arash"));
                Seen got = kill && death ? null : kill ? Seen.KILL : death ? Seen.DEATH : Seen.NONE;
                if (got != want) wrong.add(plain + (setup == hit ? " (after a hit)" : " (no hit)") + " -> " + got + ", expected " + want);
                checked++;
            }
        }
        assertTrue(checked > 250, "fixtures read: " + checked);
        assertEquals(List.of(), wrong);
    }

    /** Every kill counts once: the same death's signals once, a new death after a new hit again, five deaths at once five times. */
    @Test void rapidKillsAllCountDuplicatesDoNot() {
        var d = new KillDetector();
        d.hitByMe(3, List.of("Bob"), Kind.PLAYER, false, S);
        assertNotNull(d.died(3, 2 * S));
        assertNull(d.chat("Bob was killed by Arash.", ME, 2 * S), "the kill message of the death already counted");
        assertNull(d.died(3, 2 * S + 1), "and its zero health update");
        d.hitByMe(3, List.of("Bob"), Kind.PLAYER, false, 3 * S); // respawned in place (The Bridge, The Pit): the same entity
        assertNotNull(d.chat("Bob was killed by Arash.", ME, 3 * S + 1), "killed again 1 s later: a second kill");
        d.hitByMe(9, List.of("Bob"), Kind.PLAYER, false, 4 * S); // respawned as a new entity with the same name
        assertNotNull(d.chat("Bob was killed by Arash.", ME, 4 * S + 1), "the old record's kill does not hide the new one");
        assertNull(d.chat("Bob was killed by Arash.", ME, 4 * S + 2), "the same message twice is one kill");

        var mobs = new KillDetector();
        for (int id = 10; id < 15; id++) mobs.hitByMe(id, List.of(), Kind.MOB, false, S);
        int kills = 0;
        for (int id = 10; id < 15; id++) if (mobs.died(id, 2 * S) != null) kills++;
        for (int id = 10; id < 15; id++) if (mobs.died(id, 2 * S) != null) kills++; // each one's zero health update too
        assertEquals(5, kills, "five deaths in the same tick are five kills");
    }

    @Test void namesDropRanksAndTags() {
        assertEquals(Set.of("Arash", "Nick"), KillDetector.names("Arash", "\u00a76[MVP\u00a7c+\u00a76] Nick \u00a77[GUILD]"));
        assertEquals(Set.of("Arash"), KillDetector.names("Arash", "Arash"));
    }

    /** 1.6.0 saved Style, Custom Banner and Custom Sound as indices: they keep meaning Base, Reaver, Rogue and Custom. */
    @Test void savedIndicesKeepTheirSkins() {
        var module = new KillBannerModule();
        assertArrayEquals(new String[] {"Base", "Reaver", "Rogue", "Custom"}, java.util.Arrays.copyOf(module.bannerStyle.getChoices(), 4));
        assertArrayEquals(new String[] {"Base", "Reaver", "Rogue"}, java.util.Arrays.copyOf(module.customVisual.getChoices(), 3));
        assertArrayEquals(new String[] {"Base", "Reaver", "Rogue"}, java.util.Arrays.copyOf(module.customSound.getChoices(), 3));
        assertEquals(KillBannerStyle.DEFAULT, KillBannerModule.skin(KillBannerModule.BASE));
        assertEquals(KillBannerStyle.REAVER, KillBannerModule.skin(KillBannerModule.REAVER));
        assertEquals(KillBannerStyle.ROGUE, KillBannerModule.skin(KillBannerModule.ROGUE));
        for (KillBannerStyle style : KillBannerStyle.values()) {
            assertEquals(style, KillBannerModule.skin(KillBannerModule.styleIndexOf(style)), style + " round-trips through its Style index");
            if (style.ordinal() > 2) assertEquals(style.displayName, module.bannerStyle.getChoices()[KillBannerModule.styleIndexOf(style)]);
            assertEquals(style, KillBannerModule.visualOrSoundSkin(style.ordinal()));
        }
        module.skinVariants.setValue("aemondir:3,nosuchskin:2,phaseguard:9");
        assertEquals(3, module.getVariant(KillBannerStyle.AEMONDIR));
        assertEquals(0, module.getVariant(KillBannerStyle.DEFAULT), "an unknown skin id is ignored");
        assertEquals(KillBannerStyle.PHASEGUARD.variantNames.length - 1, module.getVariant(KillBannerStyle.PHASEGUARD), "an out-of-range variant is clamped");
        module.skinVariants.setValue("");
        assertEquals(0, module.getVariant(KillBannerStyle.AEMONDIR), "a reset clears the saved variants");
    }

    @Test void randomizerModes() {
        var module = new KillBannerModule();
        module.bannerStyle.setIndex(KillBannerModule.ROGUE);
        module.rogueVariant.setIndex(2);
        assertEquals(new KillBannerModule.Pick(KillBannerStyle.ROGUE, 2, KillBannerStyle.ROGUE), module.next(), "randomize off");

        module.bannerStyle.setIndex(KillBannerModule.CUSTOM);
        module.customVisual.setIndex(KillBannerModule.REAVER);
        module.customSound.setIndex(KillBannerModule.ROGUE);
        module.reaverVariant.setIndex(3);
        assertEquals(new KillBannerModule.Pick(KillBannerStyle.REAVER, 3, KillBannerStyle.ROGUE), module.next(), "custom: Reaver's banner, Rogue's sound");

        module.randomize.setIndex(KillBannerModule.RANDOM_VARIANT);
        Set<Integer> variants = new HashSet<>();
        KillBannerModule.Pick previous = null;
        for (int i = 0; i < 200; i++) {
            var pick = module.next();
            assertEquals(KillBannerStyle.REAVER, pick.style());
            assertEquals(KillBannerStyle.ROGUE, pick.soundStyle(), "custom sound kept while the variant changes");
            assertNotEquals(previous, pick, "never the same twice in a row");
            variants.add(pick.variant());
            previous = pick;
        }
        assertEquals(5, variants.size(), "Reaver: its four and the EP 5 one");

        module.randomize.setIndex(KillBannerModule.RANDOM_SKIN);
        Set<KillBannerStyle> skins = new HashSet<>();
        for (int i = 0; i < 200; i++) { var pick = module.next(); skins.add(pick.style()); assertEquals(pick.style(), pick.soundStyle()); }
        assertTrue(skins.size() > 2, "random skin picks from all available skins");
        assertTrue(skins.contains(KillBannerStyle.REAVER) || skins.contains(KillBannerStyle.ROGUE));

        module.randomize.setIndex(KillBannerModule.RANDOM_CHOSEN);
        module.randomPool.setValue("");
        module.togglePool(KillBannerStyle.ROGUE, 1);
        module.togglePool(KillBannerStyle.REAVER, 2);
        module.togglePool(KillBannerStyle.REAVER, 2);
        for (int i = 0; i < 20; i++) assertEquals(new KillBannerModule.Pick(KillBannerStyle.ROGUE, 1, KillBannerStyle.ROGUE), module.next(), "one chosen entry");
        module.randomPool.setValue("");
        assertEquals(module.chosen(), module.next(), "an empty pool falls back to the chosen banner");
    }

    @Test void randomizerPerLife() {
        KillBannerModule module = new KillBannerModule();
        module.randomize.setIndex(KillBannerModule.RANDOM_PER_LIFE);

        // 1. Same skin across kills 1..n
        KillBannerModule.Pick life1 = module.next();
        assertNotNull(life1.style(), "first kill gets a skin");
        for (int i = 0; i < 20; i++) {
            KillBannerModule.Pick kill = module.next();
            assertEquals(life1.style(), kill.style(), "same skin across kills 1..n");
            assertEquals(life1.variant(), kill.variant(), "same variant across kills 1..n");
        }

        // 2. New skin after death
        module.death();
        KillBannerModule.Pick life2 = module.next();
        assertNotEquals(life1.style(), life2.style(), "new skin after death");
        for (int i = 0; i < 10; i++) {
            KillBannerModule.Pick kill = module.next();
            assertEquals(life2.style(), kill.style(), "same skin across kills in life 2");
        }

        // 3. New skin after the streak timer reset
        // (a) explicit streak reset
        module.resetStreak();
        KillBannerModule.Pick life3 = module.next();
        assertNotEquals(life2.style(), life3.style(), "new skin after streak reset");

        // (b) streak timer expiration via time delta (streakReset is 45s)
        long t = 10_000_000_000L;
        KillBannerModule.Pick timed1 = module.next(t);
        KillBannerModule.Pick timed2 = module.next(t + 20_000_000_000L); // 20s later (within 45s)
        assertEquals(timed1.style(), timed2.style(), "same skin within streak reset window");
        KillBannerModule.Pick timed3 = module.next(t + 70_000_000_000L); // 50s later (> 45s streak reset window)
        assertNotEquals(timed2.style(), timed3.style(), "new skin after streak timer reset");

        // 4. No immediate repeat across many lives
        KillBannerStyle prevStyle = timed3.style();
        for (int i = 0; i < 100; i++) {
            module.death();
            KillBannerModule.Pick nextLife = module.next();
            assertNotEquals(prevStyle, nextLife.style(), "no immediate repeat of the skin across lives");
            prevStyle = nextLife.style();
        }

        // 5. Per life (Chosen)
        module.randomize.setIndex(KillBannerModule.RANDOM_PER_LIFE_CHOSEN);
        module.randomPool.setValue("");
        module.togglePool(KillBannerStyle.ROGUE, 1);
        module.togglePool(KillBannerStyle.REAVER, 2);
        module.resetStreak();
        KillBannerModule.Pick chosen1 = module.next();
        for (int i = 0; i < 10; i++) assertEquals(chosen1, module.next(), "Per life (Chosen) keeps skin across kills");
        module.death();
        KillBannerModule.Pick chosen2 = module.next();
        assertNotEquals(chosen1.style(), chosen2.style(), "Per life (Chosen) alternates styles");

        // Single skin in chosen pool with multiple variants avoids immediate variant repeat
        module.randomPool.setValue("");
        module.togglePool(KillBannerStyle.REAVER, 0);
        module.togglePool(KillBannerStyle.REAVER, 1);
        module.resetStreak();
        KillBannerModule.Pick reaver1 = module.next();
        module.death();
        KillBannerModule.Pick reaver2 = module.next();
        assertEquals(KillBannerStyle.REAVER, reaver1.style());
        assertEquals(KillBannerStyle.REAVER, reaver2.style());
        assertNotEquals(reaver1.variant(), reaver2.variant(), "Per life (Chosen) with 1 skin avoids immediate variant repeat");
    }

    @Test void headshotOptionsStartOn() {
        KillBannerModule module = new KillBannerModule();
        assertTrue(module.headshotBanner.get(), "the HEADSHOT banner shows from the start");
        assertTrue(module.killMark.get(), "and so does the headshot mark");
        assertEquals(KillBannerModule.HEADSHOTS_HEAD_HITS, module.headshots.getIndex(), "headshots mean head hits");
    }

    /** A hit at (x, y, z) from the feet of a mob {@code w} wide and {@code h} tall, eyes {@code eye} up, standing at (100.5, 64, -20.5) and facing {@code yaw}. */
    private static boolean head(double w, double h, double eye, float yaw, double x, double y, double z) {
        return head(w, h, eye, yaw, x, y, z, x, y, z);
    }

    /** The same, the hit coming from (fx, fy, fz) through (x, y, z). */
    private static boolean head(double w, double h, double eye, float yaw, double fx, double fy, double fz, double x, double y, double z) {
        double cx = 100.5, cz = -20.5, foot = 64;
        return KillDetector.headHit(cx + fx, foot + fy, cz + fz, cx + x, foot + y, cz + z, cx - w / 2, foot, cz - w / 2, cx + w / 2, foot + h, cz + w / 2, foot + eye, yaw);
    }

    @Test void uprightBodiesWearTheHeadOnTopAllRound() {
        // A player (0.6 x 1.8, eyes 1.62) facing south (+z): its top quarter, as before, from any side.
        assertTrue(head(.6, 1.8, 1.62, 0, 0, 1.6, .3), "the face");
        assertTrue(head(.6, 1.8, 1.62, 0, 0, 1.4, .3), "the chin");
        assertFalse(head(.6, 1.8, 1.62, 0, 0, 1.3, .3), "the chest");
        assertFalse(head(.6, 1.8, 1.62, 0, 0, .5, .3), "the legs");
        assertTrue(head(.6, 1.8, 1.62, 0, 0, 1.5, -.3), "the back of the head");
        assertTrue(head(.6, 1.8, 1.62, 0, .3, 1.45, 0), "its side");
        assertTrue(head(.6, 1.8, 1.62, 0, .1, 1.8, -.1), "its top, from above");
        assertFalse(head(.6, 1.8, 1.62, 0, 0, 1.0, -.3), "its back");
        assertTrue(head(.6, 1.95, 1.74, 90, 0, 1.8, .3), "a zombie's head, whichever way it faces");
        assertFalse(head(.6, 1.95, 1.74, 0, 0, 1.3, .3), "a zombie's chest");
        assertTrue(head(.6, 2.9, 2.55, 0, 0, 2.85, .3), "an enderman's head");
        assertFalse(head(.6, 2.9, 2.55, 0, 0, 2.2, .3), "an enderman's shoulders (they were its top quarter)");
        assertTrue(head(.4, 3, 2.7, 0, 0, 2.95, .2), "a tall thin modded mob's top");
        assertFalse(head(.4, 3, 2.7, 0, 0, 2.4, .2), "and its neck");
    }

    @Test void anyOtherBodyWearsTheHeadAtItsFront() {
        // A pig (0.9 x 0.9, eyes 0.765) facing south (+z): the old top quarter made every hit on its back from above a headshot.
        assertTrue(head(.9, .9, .765, 0, 0, .7, .45), "its face");
        assertTrue(head(.9, .9, .765, 0, .1, .9, .35), "the top of its head, from above");
        assertFalse(head(.9, .9, .765, 0, 0, .9, -.1), "its back, from above");
        assertFalse(head(.9, .9, .765, 0, 0, .9, -.4), "its rump, from above");
        assertFalse(head(.9, .9, .765, 0, 0, .6, -.45), "its rear");
        assertFalse(head(.9, .9, .765, 0, 0, .2, .45), "its front legs");
        assertFalse(head(.9, .9, .765, 0, .45, .8, 0), "its flank");
        assertTrue(head(.9, .9, .765, 90, -.45, .7, 0), "facing west (yaw 90, toward -x): its face is the west side");
        assertFalse(head(.9, .9, .765, 90, .45, .7, 0), "and the east side its rear");
        assertTrue(head(.9, .9, .765, 45, -.4, .8, .4), "turned half way: the box's corner it faces");
        // A spider (1.4 x 0.9, eyes 0.65): the head between the front legs, not the legs' ends at the sides.
        assertTrue(head(1.4, .9, .65, 0, 0, .6, .7), "a spider's face");
        assertFalse(head(1.4, .9, .65, 0, .7, .6, .5), "its legs");
        assertFalse(head(1.4, .9, .65, 0, 0, .9, 0), "its back");
        // A cow (0.9 x 1.4, eyes 1.19): stocky, not upright.
        assertTrue(head(.9, 1.4, 1.19, 0, 0, 1.2, .45), "a cow's face");
        assertFalse(head(.9, 1.4, 1.19, 0, 0, 1.4, -.2), "its back");
    }

    @Test void moddedBoxesWideFlatBigAndTiny() {
        // A wide flat crawler (2 x 0.5, eyes 0.425): its whole top was a head; now only its snout end.
        assertFalse(head(2, .5, .425, 0, 0, .5, 0), "the middle of its top");
        assertFalse(head(2, .5, .425, 0, .6, .5, .9), "its front corner");
        assertTrue(head(2, .5, .425, 0, 0, .4, 1), "its snout");
        assertFalse(head(2, .5, .425, 0, 0, .1, 1), "under its snout");
        // A bear-sized beast (1.6 x 1.8, eyes 1.53) and a boss (4 x 5, eyes 4.25).
        assertTrue(head(1.6, 1.8, 1.53, 180, 0, 1.4, -.8), "a bear facing north: its face");
        assertFalse(head(1.6, 1.8, 1.53, 180, 0, 1.8, .6), "its back, from above");
        assertFalse(head(1.6, 1.8, 1.53, 180, 0, .8, -.8), "its chest");
        assertTrue(head(4, 5, 4.25, 0, 0, 4, 2), "a boss's face");
        assertFalse(head(4, 5, 4.25, 0, 0, 2, 2), "its belly");
        assertFalse(head(4, 5, 4.25, 0, 1.8, 4.5, 0), "its shoulder");
        // A tiny bug (0.3 x 0.3): only its front top.
        assertTrue(head(.3, .3, .25, 0, 0, .25, .15), "a bug's head");
        assertFalse(head(.3, .3, .25, 0, 0, .3, -.1), "its back");
        // Eyes outside the box (a mod's odd eye height) stay within the box.
        assertTrue(head(.9, .9, 3, 0, 0, .8, .45), "eyes above the box: its top front");
        assertFalse(head(.9, .9, -1, 0, 0, .8, .45), "eyes under it: only its bottom");
    }

    @Test void uncertainHitsAreNoHeadshots() {
        assertFalse(KillDetector.headHit(0, 3, -5, 0, 1, 0, 0, 0, 0, 0, 0, 0, .5, 0), "no box");
        assertFalse(KillDetector.headHit(0, 3, -5, Double.NaN, 1, 0, -1, 0, -1, 1, 2, 1, 1.7, 0), "no point");
        assertFalse(KillDetector.headHit(0, 3, -5, 0, 1.9, 0, -1, 0, -1, 1, 2, 1, Double.NaN, 0), "no eyes");
        assertTrue(head(.6, 1.8, 1.62, 0, 0, 2.1, .3), "a point just over a player's head (its box grown by 0.3) is on its top");
        assertFalse(head(.9, .9, .765, 0, 0, 1.2, -.3), "a point just over a pig's back is on its back");
    }

    @Test void theHitIsWhereItsLineEntersTheBoxItself() {
        // 1.8.9's crosshair point lies on the box grown by 0.1: looking down at a pig's back from 2.5 blocks in front of it
        // (it faces the player), the line meets the grown top 0.37 blocks nearer than the pig's own top, over its head.
        double ex = 0, ey = 1.62, ez = 2.5, tz = -.225, ty = .88; // eyes, and the aim: its back, behind its middle
        double t = (ey - 1.0) / (ey - ty), gz = ez + (tz - ez) * t; // where the line meets the grown top (y 1.0)
        assertTrue(head(.9, .9, .765, 0, 0, 1.0, gz), "that point, moved onto the box, would be over its head");
        assertFalse(head(.9, .9, .765, 0, ex, ey, ez, 0, 1.0, gz), "the line enters the pig's back");
        assertTrue(head(.9, .9, .765, 0, ex, ey, ez, 0, .75, .55), "a face hit through the grown front stays a face hit");
        // An arrow coming down onto a pig's back crosses its box grown by 0.3 well in front of where it hits.
        assertFalse(head(.9, .9, .765, 0, 0, 2.2, 1.5, 0, 1.2, .3), "an arrow dropping onto its back");
        assertTrue(head(.6, 1.8, 1.62, 0, 0, 2.6, 2, 0, 2.1, .6), "an arrow dropping onto a player's head");
        assertTrue(head(.6, 1.8, 1.62, 0, 0, 2.6, 2, 0, 2.1, .5), "a line that only grazes the grown box: its point, on the box (the top of the head)");
        assertFalse(head(.6, 1.8, 1.62, 0, 0, 1.0, 0, 0, 1.0, 0), "the eye inside the box: its own height (the chest)");
    }

    @Test void multipartMobsCountTheirHeadPartOnly() {
        assertTrue(KillDetector.headPart("head"), "the ender dragon's head");
        assertTrue(KillDetector.headPart("headPart"), "Alex's Mobs' cachalot head part");
        for (String part : new String[] {"neck", "body", "tail1", "wing1", "neckPart1", "tail1Part", "bodyFrontPart", "", null})
            assertFalse(KillDetector.headPart(part), part);
        Whale whale = new Whale();
        assertTrue(KillDetector.part(whale.headPart));
        assertFalse(KillDetector.part(whale), "the mob itself is no part");
        assertFalse(KillDetector.part("a string"));
        assertSame(whale, KillDetector.parentOf(whale.headPart));
        assertEquals("headPart", KillDetector.partName(whale, whale.headPart));
        assertEquals("tail1Part", KillDetector.partName(whale, whale.tail1Part));
        assertEquals("", KillDetector.partName(whale, new Part(whale)), "a part it holds in no field of its own");
        Part segment = new Part(null); // Alex's Mobs' snake segments only know their mob on the server
        assertTrue(KillDetector.part(segment));
        assertNull(KillDetector.parentOf(segment));
        assertFalse(KillDetector.headPart(KillDetector.partName(KillDetector.parentOf(segment), segment)), "an unknown part is body");
        assertNull(KillDetector.parentOf(whale));
    }

    public static final class Part {
        private final Object parent;
        Part(Object parent) { this.parent = parent; }
        public Object getParent() { return parent; }
    }

    public static final class Whale {
        public final Part headPart = new Part(this), tail1Part = new Part(this);
        public final Part[] allParts = {headPart, tail1Part};
    }

    @Test void theKillingHitDecidesTheHeadshot() {
        var d = new KillDetector();
        d.hitByMe(1, List.of(), Kind.MOB, true, S);
        d.damagedByMe(1, List.of(), Kind.MOB, S + S / 20);
        d.hitByMe(1, List.of(), Kind.MOB, false, S + S * 6 / 10); // a body hit a cooldown later
        d.damagedByMe(1, List.of(), Kind.MOB, S + S * 7 / 10);
        assertFalse(d.died(1, S + S * 7 / 10).headshot(), "a head hit earlier in a quick chain no longer sticks to a body-shot kill");
        d.hitByMe(2, List.of(), Kind.MOB, false, S);
        d.hitByMe(2, List.of(), Kind.MOB, true, S + S / 2);
        d.damagedByMe(2, List.of(), Kind.MOB, S + S * 6 / 10);
        assertTrue(d.died(2, S + S * 6 / 10).headshot(), "the damage event confirms the killing head hit");
        d.damagedByMe(3, List.of(), Kind.MOB, S);
        assertFalse(d.died(3, S).headshot(), "a damage event alone does not know where it landed");
        d.hitByMe(4, List.of(), Kind.MOB, true, S);
        d.damagedByMe(4, List.of(), Kind.MOB, 3 * S);
        assertFalse(d.died(4, 3 * S).headshot(), "nor does one long after the last head hit (fire, an unseen arrow)");
    }

    /** Assists off: Bob, hit by Arash, dies at 2s. */
    private static KillDetector heldBob() {
        var d = new KillDetector();
        d.assists(false);
        d.hitByMe(3, List.of("Bob"), Kind.PLAYER, true, S);
        assertNull(d.died(3, 2 * S), "a player's death waits for chat");
        return d;
    }

    @Test void assistsOffSilenceCountsTheDeathAfterTheGrace() {
        var d = heldBob();
        assertNull(d.due(2 * S + S / 2), "still in its grace");
        var kill = d.due(2 * S + S);
        assertNotNull(kill, "death messages off: the kill still counts");
        assertEquals("bob", kill.victim());
        assertTrue(kill.headshot());
        assertNull(d.due(4 * S), "once");
        assertNull(d.died(3, 4 * S));
        assertNull(d.due(5 * S), "nor again from the same death's second event");
    }

    @Test void assistsOffMobsAndBossesCountAtOnce() {
        var d = new KillDetector();
        d.assists(false);
        d.hitByMe(7, List.of(), Kind.MOB, false, S);
        assertNotNull(d.died(7, 2 * S));
        d.hitByMe(8, List.of(), Kind.BOSS, false, S);
        assertNotNull(d.died(8, 2 * S));
    }

    @Test void assistsOffAnotherKillerTakesIt() {
        for (String line : List.of("Bob was killed by Steve.", "\u00a7cBob \u00a77was spooked by \u00a7aSteve\u00a77.", "Bob was killed by Steve, assisted by Arash.",
                "Bob was killed by Steve (Assist: Arash)", "Steve killed Bob!", "[RED] Bob was knocked into the void by [BLUE] Steve. FINAL KILL!",
                "Bob lost the draw to Steve.", "+5 coins! (Assist)", "+10 coins! (Final Kill Assist)", "+10 Bed Wars Experience (Final Assist)",
                "+15XP (Assist)", "ASSIST! 50% on [80] Bob +5.00XP")) {
            var after = heldBob();
            assertNull(after.chat(line, ME, () -> Map.of(9, Set.of("Steve")), 2 * S + S / 10), line);
            assertNull(after.due(4 * S), "the line after the death: " + line);

            var before = new KillDetector();
            before.assists(false);
            before.hitByMe(3, List.of("Bob"), Kind.PLAYER, false, S);
            assertNull(before.chat(line, ME, () -> Map.of(9, Set.of("Steve")), 2 * S), line);
            assertNull(before.died(3, 2 * S + S / 10));
            assertNull(before.due(4 * S), "the line before the death: " + line);
        }

        // Named ASSIST! cancels only the named victim, keeping another held kill intact.
        var multi = new KillDetector();
        multi.assists(false);
        multi.hitByMe(3, List.of("Bob"), Kind.PLAYER, false, S);
        multi.hitByMe(4, List.of("Carl"), Kind.PLAYER, true, S + 10);
        assertNull(multi.died(4, 2 * S));
        assertNull(multi.died(3, 2 * S + 10));
        assertNull(multi.chat("ASSIST! 50% on [80] Bob +5.00XP", ME, 2 * S + S / 10));
        var carlKill = multi.due(4 * S);
        assertNotNull(carlKill, "Carl's uncontested death still counts");
        assertEquals("carl", carlKill.victim());
        assertTrue(carlKill.headshot());
        assertNull(multi.due(4 * S), "Bob's death was cancelled");
    }

    @Test void assistsOffLinesThatSayNoOneElseKilledKeepIt() {
        for (String line : List.of("[MVP+] Steve: Bob was killed by Steve", "<Steve> Bob was killed by Steve", "Bob fell into the void.", "Bob died",
                "Bob was killed by a Zombie's lightning", "Steve was killed by Carl.", "Bob joined the party.", "+10 coins! (Tip)")) {
            var d = heldBob();
            assertNull(d.chat(line, ME, () -> Map.of(9, Set.of("Steve")), 2 * S + S / 10), line);
            assertNotNull(d.due(4 * S), "still mine after: " + line);
        }
    }

    @Test void assistsOffMyLineOrRewardCountsItNow() {
        var d = heldBob();
        var kill = d.chat("Bob was killed by Arash.", ME, 2 * S + S / 10);
        assertNotNull(kill, "named as the killer: no need to wait");
        assertTrue(kill.headshot());
        assertNull(d.due(4 * S), "once");

        d = heldBob();
        kill = d.chat("+10 coins! (Kill)", ME, 2 * S + S / 10);
        assertNotNull(kill, "a kill reward");
        assertEquals("bob", kill.victim(), "the held death's kill, name and all");
        assertNull(d.chat("+25 Bed Wars Experience (Kill)", ME, 2 * S + S / 10), "the same kill's other reward");
        assertNull(d.due(4 * S), "once");

        d = new KillDetector();
        d.assists(false);
        d.hitByMe(3, List.of("Bob"), Kind.PLAYER, false, S);
        assertNotNull(d.chat("Bob was killed by Arash.", ME, 2 * S), "the line before the death");
        assertNull(d.died(3, 2 * S + S / 10));
        assertNull(d.due(4 * S), "once");

        d = new KillDetector();
        d.assists(false);
        d.hitByMe(3, List.of("Bob"), Kind.PLAYER, false, S);
        assertNotNull(d.chat("+10 coins! (Kill)", ME, 2 * S), "the reward before the death");
        assertNull(d.died(3, 2 * S + S / 10));
        assertNull(d.due(4 * S), "once");
    }

    @Test void assistsOnADeathCountsAtOnceAsBefore() {
        var d = new KillDetector();
        d.hitByMe(3, List.of("Bob"), Kind.PLAYER, false, S);
        assertNull(d.chat("Bob was killed by Steve.", ME, 2 * S), "not my kill, by chat");
        assertNotNull(d.died(3, 2 * S), "but my hit, by the death");
        assertNull(d.due(4 * S), "nothing held");
    }

    @Test void heldDeathShowsItsBannerFromThePoll() {
        KillBannerModule module = new KillBannerModule();
        assertFalse(module.assistBanners.get(), "off by default");
        KillBanners.reset();
        KillBanners.poll(module, S);
        KillBanners.DETECTOR.hitByMe(3, List.of("Bob"), Kind.PLAYER, false, S);
        assertNull(KillBanners.DETECTOR.died(3, 2 * S));
        KillBanners.poll(module, 2 * S + S / 10);
        assertEquals(0, KillBanners.TIMELINE.sequence(), "in its grace");
        KillBanners.poll(module, 3 * S);
        assertEquals(1, KillBanners.TIMELINE.sequence(), "its grace over: the banner");

        KillBanners.reset();
        module.assistBanners.set(true);
        KillBanners.poll(module, S);
        KillBanners.DETECTOR.hitByMe(3, List.of("Bob"), Kind.PLAYER, false, S);
        assertNotNull(KillBanners.DETECTOR.died(3, 2 * S), "toggle on: at once");
        KillBanners.DETECTOR.assists(true);
        KillBanners.reset();
    }

    @Test void everyKillCanBeAHeadshot() {
        KillBannerModule module = new KillBannerModule();
        KillBanners.reset();
        long now = 1_000_000_000L;
        KillBanners.fire(module, new KillDetector.Kill(KillDetector.Kind.PLAYER, "bob", false), now); // starts the banner at once
        assertEquals(1, KillBanners.TIMELINE.sequence());
        assertFalse(KillBanners.TIMELINE.headshot(), "a body shot in Head hits mode");
        KillBanners.reset();
        module.headshots.setIndex(KillBannerModule.HEADSHOTS_EVERY_KILL);
        KillBanners.fire(module, new KillDetector.Kill(KillDetector.Kind.PLAYER, "bob", false), now);
        assertEquals(1, KillBanners.TIMELINE.sequence());
        assertTrue(KillBanners.TIMELINE.headshot(), "every kill in Every kill mode");
        KillBanners.reset();
    }

    @Test void resetClearsHeldDeathsOnWorldOrLobbyChange() {
        KillBannerModule module = new KillBannerModule();
        KillBanners.reset();
        KillBanners.poll(module, S); // syncs assists=false
        KillBanners.DETECTOR.hitByMe(3, List.of("Bob"), Kind.PLAYER, true, S);
        assertNull(KillBanners.DETECTOR.died(3, 2 * S), "held for grace window");
        // World/lobby change calls KillBanners.reset() before the 750ms grace expires
        KillBanners.reset();
        assertNull(KillBanners.poll(module, 4 * S), "no ghost banner fires in the lobby");
        assertEquals(0, KillBanners.TIMELINE.sequence());
        KillBanners.DETECTOR.assists(true);
        KillBanners.reset();
    }

    @Test void pvpArenaStreakProgressesOneToFive() {
        KillBannerModule module = new KillBannerModule();
        KillBanners.reset();
        String[] victims = {"Bob", "Carl", "Dave", "Erin", "Finn"};
        long now = 10 * S;
        for (int i = 0; i < 5; i++) {
            String v = victims[i];
            boolean hs = (i % 2 == 0);
            KillBanners.DETECTOR.hitByMe(100 + i, List.of(v), Kind.PLAYER, hs, now);
            now += S / 10;
            String[] chatLines = {
                "§5+5 Karma (Kill)",
                "§c§lDEATH! §e" + v + "§7 was killed by §eArash§7!",
                "§8[§c☠§8] §cArash §7(§ePvP§7) has killed §c" + v + " §7(§ePvP§7) §8[§c❤ 10.0§8]"
            };
            int fired = 0;
            for (String line : chatLines) {
                assertFalse(KillDetector.myDeath(line, ME), "broadcast kill line must not be treated as myDeath: " + line);
                var kill = KillBanners.DETECTOR.chat(line, ME, now);
                if (kill != null) {
                    fired++;
                    assertEquals(hs, kill.headshot(), "headshot preserved on kill " + (i + 1));
                    KillBanners.fire(module, kill, now);
                }
            }
            assertEquals(1, fired, "exactly one banner fired on kill " + (i + 1));
            KillBanners.poll(module, now);
            assertEquals(i + 1, KillBanners.TIMELINE.sequence(), "kill " + (i + 1) + " plays banner " + (i + 1));
            now += 3 * S;
        }
        // Bystander death does not reset streak
        assertFalse(KillDetector.myDeath("§c§lDEATH! §eBob§7 was killed by §eSteve§7!", ME));
        assertFalse(KillDetector.myDeath("§8[§c☠§8] §cBob §7(§ePvP§7) has died.", ME));
        // Local player's own deaths in PvP Arena properly match myDeath
        assertTrue(KillDetector.myDeath("§c§lDEATH! §eArash§7 was killed by §eBob§7!", ME));
        assertTrue(KillDetector.myDeath("§cYou were slain by Bob! §7Use your hotbar items to spectate or play again.", ME));
        assertTrue(KillDetector.myDeath("§cYou have been slain! §7Use your hotbar items to spectate or play again.", ME));
        assertTrue(KillDetector.myDeath("§cYou have slain yourself! §aAuto Play Again active...", ME));
        assertTrue(KillDetector.myDeath("§8[§c☠§8] §cArash §7(§ePvP§7) has died.", ME));
        KillBanners.reset();
    }

    @Test void assistsOffAFatalDamageEventNamingMeNeedsNoWait() {
        var d = new KillDetector();
        d.assists(false);
        d.hitByMe(5, List.of("Dave"), Kind.PLAYER, true, 10 * S);
        d.damagedByMe(5, List.of("Dave"), Kind.PLAYER, 10 * S + 20_000_000L);
        var kill = d.died(5, 10 * S + 50_000_000L);
        assertNotNull(kill, "the fatal tick's own packet names me");
        assertTrue(kill.headshot());
        assertNull(d.due(12 * S), "once");

        d.hitByMe(6, List.of("Erin"), Kind.PLAYER, false, 20 * S);
        d.damagedByMe(6, List.of("Erin"), Kind.PLAYER, 20 * S);
        assertNull(d.died(6, 21 * S), "a damage event long before the death says nothing of who finished them");
        d.hitByMe(7, List.of("Finn"), Kind.PLAYER, false, 30 * S);
        d.damagedByMe(7, List.of("Finn"), Kind.PLAYER, 30 * S);
        d.hitByOther(7, 30 * S + 10);
        assertNull(d.died(7, 30 * S + 20), "another player's hit came after it");
    }

    @Test void assistsOnTheServersAssistLinesCount() {
        for (String line : List.of("+5 coins! (Assist)", "+10 Bed Wars Experience (Final Assist)", "ASSIST! 50% on [80] Bob +5.00XP")) {
            var d = new KillDetector();
            d.assists(true);
            assertNotNull(d.chat(line, ME, S), "out of the client's sight, or hit over 5s ago: " + line);
            d = new KillDetector();
            d.assists(false);
            assertNull(d.chat(line, ME, S), "assists off: " + line);
        }
        var d = new KillDetector();
        d.assists(true);
        assertNull(d.chat("Steve: ASSIST! on Bob", ME, S), "a player's chat line");
        d.hitByMe(3, List.of("Bob"), Kind.PLAYER, true, S);
        var kill = d.died(3, 2 * S);
        assertNotNull(kill);
        assertNull(d.chat("+5 coins! (Assist)", ME, 2 * S + 10), "the death's own line: no second banner");
        assertNull(d.chat("+5 Bed Wars Experience (Assist)", ME, 2 * S + 20), "nor from its other reward");
    }
}
