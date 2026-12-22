package com.thelads.core.v1_21_1.gui;

import com.mojang.authlib.minecraft.UserApiService;
import com.mojang.authlib.yggdrasil.ProfileResult;
import com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService;
import com.mojang.realmsclient.client.RealmsClient;
import com.mojang.realmsclient.gui.RealmsDataFetcher;
import com.thelads.core.client.auth.LadsAccount;
import com.thelads.core.client.auth.LiveSession;
import com.thelads.core.v1_21_1.mixin.MinecraftSessionAccessor121;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.social.PlayerSocialManager;
import net.minecraft.client.multiplayer.ProfileKeyPairManager;
import net.minecraft.client.multiplayer.chat.report.ReportEnvironment;
import net.minecraft.client.multiplayer.chat.report.ReportingContext;
import net.minecraft.client.telemetry.ClientTelemetryManager;

/** Minecraft.user and everything built from it at startup, swapped in the running game. */
final class LiveSession121 implements LiveSession {
    private final Minecraft mc = Minecraft.getInstance();

    @Override
    public String username() {
        return mc.getUser().getName();
    }

    @Override
    public String uuid() {
        return mc.getUser().getProfileId().toString().replace("-", "");
    }

    @Override
    public boolean inWorld() {
        return mc.level != null;
    }

    @Override
    public Runnable prepare(LadsAccount target, String accessToken) throws Exception {
        boolean offline = target.isOffline();
        UserApiService api = offline ? UserApiService.OFFLINE : new YggdrasilAuthenticationService(mc.getProxy()).createUserApiService(accessToken);
        // Asks Mojang: a token it refuses throws here, before anything changed.
        UserApiService.UserProperties properties = offline ? UserApiService.OFFLINE_PROPERTIES : api.fetchProperties();
        User user = new User(target.getUsername(), target.sessionUuid(), accessToken, Optional.empty(), Optional.empty(),
            offline ? User.Type.LEGACY : User.Type.MSA);
        CompletableFuture<ProfileResult> profile = CompletableFuture.supplyAsync(
            () -> mc.getMinecraftSessionService().fetchProfile(user.getProfileId(), true), Util.nonCriticalIoPool());
        return () -> {
            if (mc.level != null) leaveWorld();
            MinecraftSessionAccessor121 game = (MinecraftSessionAccessor121) mc;
            game.lads$setUser(user);
            ((MinecraftSessionAccessor121.Splash) mc.getSplashManager()).lads$setUser(user);
            game.lads$setProfileFuture(profile);
            game.lads$setUserApiService(api);
            game.lads$setUserPropertiesFuture(CompletableFuture.completedFuture(properties));
            game.lads$setPlayerSocialManager(new PlayerSocialManager(mc, api));
            mc.getTelemetryManager().close();
            game.lads$setTelemetryManager(new ClientTelemetryManager(mc, api, user));
            game.lads$setProfileKeyPairManager(offline ? ProfileKeyPairManager.EMPTY_KEY_MANAGER : ProfileKeyPairManager.create(api, user, mc.gameDirectory.toPath()));
            game.lads$setReportingContext(ReportingContext.create(ReportEnvironment.local(), api));
            game.lads$setRealmsDataFetcher(new RealmsDataFetcher(RealmsClient.create(mc)));
        };
    }

    /** As the pause menu's Save and Quit / Disconnect: a singleplayer world is saved before this returns. */
    private void leaveWorld() {
        mc.level.disconnect();
        mc.disconnect();
        mc.setScreen(new TitleScreen());
    }
}
