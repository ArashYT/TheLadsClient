package com.thelads.core.client.social;

import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * QA only, inert unless LADS_QA_SOCIAL=1 and the social backend is a local dev one (ws://): drives the friend list's actions that the
 * title scripts have no verb for, through the public SocialState API, against fake players (peers-b.py): add by name, accept,
 * decline, remove, block, unblock, nick, presence settings, a party invite accepted and one declined, then leaves the party.
 * Logs "Lads qa social step N name: PASS|FAIL detail" and "Lads qa social END: P passed, F failed". The backend's own rows are
 * dumped by the peer script, which is the ground truth for what the relay kept.
 */
final class SocialDriveQa {
    private static final boolean ON = "1".equals(System.getenv("LADS_QA_SOCIAL")), INVITE = "1".equals(System.getenv("LADS_QA_SOCIAL_INVITE"));
    private static final int DELAY = Integer.getInteger("lads.qa.socialDelay", Integer.parseInt(System.getenv().getOrDefault("LADS_QA_SOCIAL_DELAY", "0")));
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    private static final String[] NAMES = {"add by name", "accept request", "decline request", "remove friend", "block a friend",
        "unblock", "block (kept)", "nick", "appear offline on", "appear offline off", "hide server on", "hide server off",
        "request answered by peer", "dm received", "dm picture received", "dm sent, echoed", "dm screenshot sent, echoed", "accept party invite", "decline party invite", "leave party", "party invite (peer accepts)", "party kick", "party re-invite", "party promote", "party warp offered", "party warp ignore", "second warp", "party warp join offers the switch", "invite toast shown", "toast deny", "second invite toast", "toast accept", "launcher link command", "launcher link friends.json"};
    private static int sec, step, passed, failed, waited;
    private static boolean ended, acted;
    private static UUID target;

    private SocialDriveQa() {}

    /** Once a second (SocialState.tick). */
    static void second(SocialState s) {
        if (!ON || ended || !s.client().local() || !"Connected".equals(s.connectionStatus())) return;
        sec++;
        if (sec < 4 + DELAY) return; // the hello with the friend lists; DELAY: a script takes its before-shots first
        if (step == 0) { // the fake players have arrived in the lists
            if (find(s.friends(), "QaBob") == null || find(s.incoming(), "QaCarl") == null || find(s.incoming(), "QaDan") == null) {
                if (++waited > 40) {
                    LOGGER.info("Lads qa social END: 0 passed, 1 failed (peers never arrived: friends {} incoming {})", names(s.friends()), names(s.incoming()));
                    ended = true;
                }
                return;
            }
            step = 1;
            waited = 0;
        }
        if (!acted) {
            acted = act(s, step);
            if (acted) waited = 0;
            else if (++waited > 70) record(step, false, "nothing to act on");
            return;
        }
        if (++waited < 2) return; // let the backend answer
        String[] r = check(s, step);
        if (r != null) record(step, "PASS".equals(r[0]), r[1]);
        else if (waited > 70) record(step, false, "timed out");
    }

    private static void record(int n, boolean ok, String detail) {
        if (ok) passed++; else failed++;
        LOGGER.info("Lads qa social step {} {}: {} {}", n, NAMES[n - 1], ok ? "PASS" : "FAIL", detail);
        step++;
        acted = false;
        waited = 0;
        if (step > (INVITE ? NAMES.length : 20)) {
            ended = true;
            LOGGER.info("Lads qa social END: {} passed, {} failed", passed, failed);
        }
    }

    private static boolean act(SocialState s, int n) {
        switch (n) {
            case 1 -> s.addFriend("QaHal");
            case 2 -> { FriendEntry f = find(s.incoming(), "QaCarl"); if (f == null) return false; target = f.id(); s.accept(f.id()); }
            case 3 -> { FriendEntry f = find(s.incoming(), "QaDan"); if (f == null) return false; target = f.id(); s.decline(f.id()); }
            case 4 -> { FriendEntry f = find(s.friends(), "QaEve"); if (f == null) return false; target = f.id(); s.remove(f.id()); }
            case 5 -> { FriendEntry f = find(s.friends(), "QaIvy"); if (f == null) return false; target = f.id(); s.block(f.id()); }
            case 6 -> s.unblock(target);
            case 7 -> { FriendEntry f = find(s.friends(), "QaFay"); if (f == null) return false; target = f.id(); s.block(f.id()); }
            case 8 -> { FriendEntry f = find(s.friends(), "QaGus"); if (f == null) return false; target = f.id(); s.nick(f.id(), "Gusty"); }
            case 9 -> s.setAppearOffline(true);
            case 10 -> s.setAppearOffline(false);
            case 11 -> s.setShowServer(false);
            case 12 -> s.setShowServer(true);
            case 13 -> { }
            case 18 -> { SocialState.PartyInvite i = invite(s, "QaRed"); if (i == null) return false; s.acceptPartyInvite(i.from()); }
            case 19 -> { SocialState.PartyInvite i = invite(s, "QaGus"); if (i == null) return false; s.declinePartyInvite(i.from()); }
            case 14, 15 -> { }
            case 16 -> { UUID b = bob(s); if (b == null) return false; s.sendDm(b, "hello from the game"); }
            case 17 -> { UUID b = bob(s); if (b == null || !shot(s)) return false; s.sendScreenshot(b, shotFile(s)); }
            case 20 -> s.leaveParty();
            case 21, 23 -> { UUID b = bob(s); if (b == null) return false; s.inviteToParty(b); }
            case 22 -> { UUID b = bob(s); if (b == null || !s.isPartyLeader()) return false; s.kickFromParty(b); }
            case 24 -> { UUID b = bob(s); if (b == null || !s.isPartyLeader()) return false; s.promoteInParty(b); }
            case 25 -> { }
            case 26 -> { if (s.pendingPartyWarp() == null) return false; s.ignorePartyWarp(); }
            case 27 -> { UUID b = bob(s); if (b == null) return false; s.sendDm(b, "qa:warp"); }
            case 28 -> { if (s.pendingPartyWarp() == null) return false; s.joinPartyWarp(); }
            case 29 -> { UUID b = bob(s); if (b == null) return false; s.leaveParty(); s.sendDm(b, "qa:invite"); }
            case 30 -> { if (!com.thelads.core.client.social.ui.SocialToasts.denyNewest()) return false; }
            case 31 -> { UUID b = bob(s); if (b == null) return false; s.sendDm(b, "qa:invite2"); }
            case 32 -> { if (!com.thelads.core.client.social.ui.SocialToasts.acceptNewest()) return false; }
            case 33 -> { UUID b = bob(s); java.nio.file.Path g = s.gameDir(); if (b == null || g == null) return false; // what the launcher's Friends page writes: a DM through command.json
                try { java.nio.file.Path d = java.nio.file.Files.createDirectories(g.resolve(LauncherLink.FOLDER)); java.nio.file.Files.writeString(d.resolve(LauncherLink.COMMAND), "{\"t\":\"dm\",\"to\":\"" + b + "\",\"text\":\"launcher page hello\"}"); }
                catch (java.io.IOException e) { return false; } }
            case 34 -> { }
            default -> { return false; }
        }
        return true;
    }

    /** null = not yet. */
    private static String[] check(SocialState s, int n) {
        switch (n) {
            case 1 -> {
                String r = s.addFriendResult();
                String rl = r == null ? "" : r.toLowerCase(); // QaHal auto-accepts: the answer is "sent" or already "now your friend"
                boolean out = find(s.outgoing(), "QaHal") != null || find(s.friends(), "QaHal") != null || rl.contains("sent") || rl.contains("now your friend");
                return new String[] {out ? "PASS" : "FAIL", "result '" + r + "', outgoing " + names(s.outgoing())};
            }
            case 2 -> { return find(s.friends(), "QaCarl") != null ? new String[] {"PASS", "QaCarl is a friend"} : null; }
            case 3 -> { return new String[] {find(s.incoming(), "QaDan") == null && find(s.friends(), "QaDan") == null ? "PASS" : "FAIL", "incoming " + names(s.incoming())}; }
            case 4 -> { return new String[] {find(s.friends(), "QaEve") == null ? "PASS" : "FAIL", "friends " + names(s.friends())}; }
            case 5, 7 -> {
                boolean ok = s.blockedUuids().contains(target) && s.friends().stream().noneMatch(e -> e.id().equals(target));
                return new String[] {ok ? "PASS" : "FAIL", "blocked " + names(s.blocked())};
            }
            case 6 -> { return new String[] {!s.blockedUuids().contains(target) ? "PASS" : "FAIL", "blocked " + names(s.blocked())}; }
            case 8 -> { FriendEntry f = find(s.friends(), "QaGus"); return new String[] {f != null && "Gusty".equals(f.nick()) ? "PASS" : "FAIL", "entry " + f}; }
            case 9 -> { return new String[] {s.appearOffline() ? "PASS" : "FAIL", "appearOffline " + s.appearOffline()}; }
            case 10 -> { return new String[] {!s.appearOffline() ? "PASS" : "FAIL", "appearOffline " + s.appearOffline()}; }
            case 11 -> { return new String[] {!s.showServer() ? "PASS" : "FAIL", "showServer " + s.showServer()}; }
            case 12 -> { return new String[] {s.showServer() ? "PASS" : "FAIL", "showServer " + s.showServer()}; }
            case 13 -> { return find(s.friends(), "QaHal") != null ? new String[] {"PASS", "QaHal accepted the game's request: " + names(s.friends())} : null; }
            case 18 -> { return s.party() != null ? new String[] {"PASS", "party leader " + s.party().leader() + ", members " + s.party().members()} : null; }
            case 19 -> { return new String[] {invite(s, "QaGus") == null ? "PASS" : "FAIL", "invites " + s.partyInvites()}; }
            case 14 -> { return dm(s, d -> "hi from QaBob (text)".equals(d.text())) ? new String[] {"PASS", "text DM from QaBob in the thread"} : null; }
            case 15 -> { return dm(s, d -> d.img() != null && d.from().equals(bob(s))) ? new String[] {"PASS", "picture DM from QaBob in the thread"} : null; }
            case 16 -> { return dm(s, d -> d.text() != null && d.text().startsWith("echo: hello from the game")) ? new String[] {"PASS", "QaBob's echo of the game's text DM"} : null; }
            case 17 -> { return dm(s, d -> d.text() != null && d.text().startsWith("echo: " + DmMedia.SCREENSHOT_TEXT)) ? new String[] {"PASS", "QaBob's echo of the game's screenshot DM"} : null; }
            case 33 -> { return dm(s, d -> d.text() != null && d.text().startsWith("echo: launcher page hello")) ? new String[] {"PASS", "command.json DM sent, QaBob echoed it"} : null; }
            case 34 -> { try { String j = java.nio.file.Files.readString(s.gameDir().resolve(LauncherLink.FOLDER).resolve(LauncherLink.FRIENDS)); return j.contains("\"connected\":true") && j.contains("QaBob") ? new String[] {"PASS", "friends.json has QaBob, connected true (" + j.length() + " bytes)"} : null; } catch (java.io.IOException | RuntimeException e) { return null; } }
            case 20 -> { return s.party() == null ? new String[] {"PASS", "no party"} : null; }
            case 21, 23 -> { return inParty(s, true) ? new String[] {"PASS", "party leader " + s.party().leader() + ", members " + s.party().members()} : null; }
            case 22 -> { return new String[] {!inParty(s, true) ? "PASS" : "FAIL", "party " + s.party()}; }
            case 24 -> { UUID b = bob(s); return s.party() != null && s.party().leader().equals(b) ? new String[] {"PASS", "leader is QaBob now"} : null; }
            case 25 -> { SocialState.PartyWarp w = s.pendingPartyWarp(); return w != null ? new String[] {"PASS", "warp offered by " + w.leaderName() + " to " + w.server() + " (" + w.serverName() + ")"} : null; }
            case 26 -> { return new String[] {s.pendingPartyWarp() == null ? "PASS" : "FAIL", "pending warp " + s.pendingPartyWarp()}; }
            case 27 -> { return s.pendingPartyWarp() != null ? new String[] {"PASS", "second warp from the leader: " + s.pendingPartyWarp().server()} : null; }
            case 28 -> {
                SocialState.SwitchConfirm sw = s.takePendingSwitch(); // the Friends screen usually took it already: lastSwitchQuestion remembers
                String q = sw != null ? sw.question() : s.lastSwitchQuestion();
                return q != null || s.connectingTo() != null ? new String[] {"PASS", "join offered: " + (q != null ? q : "connecting to " + s.connectingTo())} : null;
            }
            case 29, 31 -> { return toasts().isEmpty() ? null : new String[] {"PASS", "toasts " + toasts() + ", invites " + s.invites().size()}; }
            case 30 -> { return new String[] {s.invites().isEmpty() ? "PASS" : "FAIL", "toasts " + toasts() + ", invites " + s.invites().size()}; }
            case 32 -> { String q = s.lastSwitchQuestion(); // in a QA world the accept asks "Leave ... and join QaBob's world?" first (the invite stays until Join)
                return s.connectingTo() != null || s.isGuestSessionActive() || s.invites().isEmpty() || q != null && q.contains("Bob")
                ? new String[] {"PASS", "connectingTo " + s.connectingTo() + " (" + s.connectingStatus() + "), invites " + s.invites().size() + ", toasts " + toasts()} : null; }
            default -> { return new String[] {"FAIL", "?"}; }
        }
    }

    private static boolean inParty(SocialState s, boolean withBob) {
        SocialState.Party p = s.party();
        if (p == null) return false;
        UUID b = bob(s);
        for (SocialState.PartyMember m : p.members()) if (m.id().equals(b)) return withBob;
        return !withBob;
    }

    private static java.util.List<String> toasts() {
        return com.thelads.core.client.social.ui.SocialToasts.activeToasts().stream().map(x -> x.title() + ": " + x.body()).toList();
    }

    private static UUID bob(SocialState s) {
        FriendEntry f = find(s.friends(), "QaBob");
        return f == null ? null : f.id();
    }

    private static boolean dm(SocialState s, java.util.function.Predicate<SocialState.Dm> p) {
        UUID b = bob(s);
        if (b != null) for (SocialState.Dm d : s.dms(b)) if (p.test(d)) return true;
        return false;
    }

    private static java.nio.file.Path shotFile(SocialState s) {
        return s.gameDir().resolve("screenshots").resolve("qa-dm-picture.png");
    }

    /** A small PNG in the game's screenshots folder (the folder the picker reads). */
    private static boolean shot(SocialState s) {
        try {
            java.nio.file.Path f = shotFile(s);
            java.nio.file.Files.createDirectories(f.getParent());
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(320, 180, java.awt.image.BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < 180; y++) for (int x = 0; x < 320; x++) img.setRGB(x, y, (x * 255 / 320) << 16 | (y * 255 / 180) << 8 | 0x90);
            return javax.imageio.ImageIO.write(img, "png", f.toFile());
        } catch (java.io.IOException | RuntimeException e) {
            LOGGER.warn("SocialDriveQa: no picture: {}", e.toString());
            return false;
        }
    }

    private static SocialState.PartyInvite invite(SocialState s, String name) {
        for (SocialState.PartyInvite i : s.partyInvites()) if (name.equalsIgnoreCase(i.name())) return i;
        return null;
    }

    private static FriendEntry find(List<FriendEntry> list, String name) {
        for (FriendEntry f : list) if (name.equalsIgnoreCase(f.name())) return f;
        return null;
    }

    private static String names(List<FriendEntry> list) {
        StringBuilder b = new StringBuilder("[");
        for (FriendEntry f : list) b.append(f.name()).append(f.nick() != null && !f.nick().isEmpty() ? "(" + f.nick() + ")" : "").append(' ');
        return b.append(']').toString();
    }
}
