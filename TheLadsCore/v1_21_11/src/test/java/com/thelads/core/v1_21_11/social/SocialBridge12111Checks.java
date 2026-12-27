package com.thelads.core.v1_21_11.social;

import com.thelads.core.client.social.SocialBridge;
import java.util.UUID;

public final class SocialBridge12111Checks {
    private static int passed;

    public static void main(String[] args) {
        try {
            net.minecraft.SharedConstants.tryDetectVersion();
            net.minecraft.server.Bootstrap.bootStrap();
        } catch (Throwable ignored) {
        }

        SocialBridge12111 bridge = new SocialBridge12111();

        // 1. Loopback scope flag
        require(!SocialBridge12111.isLoopbackScope(), "initial loopback scope is false");
        SocialBridge12111.setLoopbackScope(true);
        require(SocialBridge12111.isLoopbackScope(), "loopback scope sets to true");
        SocialBridge12111.setLoopbackScope(false);
        require(!SocialBridge12111.isLoopbackScope(), "loopback scope resets to false");

        // 2. Login filter predicate
        require(SocialBridge12111.getLoginFilter() == null, "initial login filter is null");
        UUID allowed = UUID.randomUUID();
        UUID denied = UUID.randomUUID();
        bridge.setLoginFilter(id -> id != null && id.equals(allowed));
        require(SocialBridge12111.getLoginFilter() != null, "login filter set");
        require(SocialBridge12111.getLoginFilter().test(allowed), "login filter allows invited UUID");
        require(!SocialBridge12111.getLoginFilter().test(denied), "login filter rejects uninvited UUID");
        require(!SocialBridge12111.getLoginFilter().test(null), "login filter rejects null UUID");
        bridge.setLoginFilter(null);

        // 3. GameInfo
        SocialBridge.GameInfo info = bridge.gameInfo();
        require(info != null, "gameInfo non-null");
        require("fabric".equals(info.loader()), "loader is fabric");
        require("plain".equals(info.profileKind()), "profileKind is plain");

        // 4. Friends button text
        require("Friends".equals(SocialBridge12111.friendsButtonText().getString()), "friendsButtonText default");

        // 5. Clicks carrying raw action ids (what any server could print) are unknown tokens: nothing happens, nothing throws
        String[] frozenActions = {
            "invite_accept:inv_123",
            "invite_decline:inv_123",
            "join_accept:req_456",
            "join_deny:req_456",
            "friend_accept:00000000-0000-0000-0000-000000000001",
            "friend_decline:00000000-0000-0000-0000-000000000001",
            "open_friends",
            "dm:00000000-0000-0000-0000-000000000001"
        };
        for (String act : frozenActions) {
            SocialBridge12111.onChatActionClicked(act);
            passed++;
        }

        // 6. Mute set clearing on disconnect
        UUID mutedGuest = UUID.randomUUID();
        SocialBridge12111.onWorldDisconnect();
        require(!SocialBridge12111.isMuted(mutedGuest), "initially unmuted");
        P2PHostState12111.muteGuest(mutedGuest);
        require(SocialBridge12111.isMuted(mutedGuest), "guest marked muted");
        SocialBridge12111.onWorldDisconnect();
        require(!SocialBridge12111.isMuted(mutedGuest), "guest unmuted on world disconnect");

        System.out.println("PASS " + passed + " SocialBridge12111 checks");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        passed++;
    }
}
