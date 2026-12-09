package com.thelads.core.v26_2.feature.packs.mixin;

import com.thelads.core.client.pack.PackAssetMask;
import com.thelads.core.perf.SameShaPackMatcher;
import com.thelads.core.v26_2.feature.packs.SameShaPackBridge;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.server.DownloadedPackSource;
import net.minecraft.client.resources.server.PackReloadConfig;
import net.minecraft.client.resources.server.ServerPackManager;
import net.minecraft.network.Connection;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.RepositorySource;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Short-circuits {@link Minecraft#reloadResourcePacks()} in {@link DownloadedPackSource#startReload}
 * when a proxy server switch requests the exact same verified SHA-1 pack stack that is already
 * active in {@link Minecraft#getResourceManager()}.
 *
 * <p>All {@code ServerboundResourcePackPacket} status packets ({@code ACCEPTED}, {@code DOWNLOADED},
 * {@code SUCCESSFULLY_LOADED}) continue to be emitted by vanilla's {@link ServerPackManager} in the
 * exact same order; no packets are added, removed, or spoofed.
 *
 * <p>Kill switch: {@code -Dlads.sameShaPackSkip=false}.
 */
@Mixin(DownloadedPackSource.class)
public abstract class DownloadedPackSourceMixin {
    @Shadow @Final private static RepositorySource EMPTY_SOURCE;
    @Shadow @Final private Minecraft minecraft;
    @Shadow private RepositorySource packSource;
    @Shadow private PackReloadConfig.Callbacks pendingReload;
    @Shadow @Final private ServerPackManager manager;

    @Shadow
    private List<Pack> loadRequestedPacks(List<PackReloadConfig.IdAndPath> packs) {
        throw new AssertionError();
    }

    @Shadow
    private static RepositorySource configureSource(List<Pack> packs) {
        throw new AssertionError();
    }

    @Shadow
    public abstract void onReloadSuccess();

    @Unique private SameShaPackMatcher.ActiveStack lads$activeStack;
    @Unique private List<String> lads$pendingSha1s;
    @Unique private SameShaPackMatcher.ActiveStack lads$pendingStack;
    @Unique private List<Path> lads$activeServerPackPaths = List.of();
    @Unique private List<Path> lads$pendingServerPackPaths;

    @Inject(method = "configureForServerControl", at = @At("HEAD"))
    private void lads$onConfigureServer(Connection connection, ServerPackManager.PackPromptStatus promptStatus, CallbackInfo ci) {
        if (this.lads$activeServerPackPaths == null) {
            this.lads$activeServerPackPaths = List.of();
        }
        if (this.manager instanceof SameShaPackBridge.ManagerControl ctl) {
            ctl.lads$setConnected(true);
        }
    }

    @Inject(method = "cleanupAfterDisconnect", at = @At("HEAD"))
    private void lads$onDisconnect(CallbackInfo ci) {
        this.lads$activeStack = null;
        this.lads$pendingSha1s = null;
        this.lads$pendingStack = null;
        if (this.manager instanceof SameShaPackBridge.ManagerControl ctl) {
            ctl.lads$setConnected(false);
            ctl.lads$flushDeferredUnload();
        }
    }

    @Inject(method = "configureForLocalWorld", at = @At("HEAD"))
    private void lads$onLocalWorld(CallbackInfo ci) {
        this.lads$activeStack = null;
        this.lads$pendingSha1s = null;
        this.lads$pendingStack = null;
        if (this.manager instanceof SameShaPackBridge.ManagerControl ctl) {
            ctl.lads$setConnected(false);
            ctl.lads$flushDeferredUnload();
        }
    }

    @Inject(method = "onRecovery", at = @At("HEAD"))
    private void lads$onRecovery(CallbackInfo ci) {
        this.lads$activeStack = null;
        this.lads$pendingSha1s = null;
        this.lads$pendingStack = null;
        this.lads$activeServerPackPaths = null;
        this.lads$pendingServerPackPaths = null;
    }

    @Inject(method = "onRecoveryFailure", at = @At("HEAD"))
    private void lads$onRecoveryFailure(CallbackInfo ci) {
        this.lads$activeStack = null;
        this.lads$pendingSha1s = null;
        this.lads$pendingStack = null;
        this.lads$activeServerPackPaths = null;
        this.lads$pendingServerPackPaths = null;
    }

    @Inject(method = "onReloadSuccess", at = @At("HEAD"))
    private void lads$onReloadSuccess(CallbackInfo ci) {
        if (this.pendingReload != null) {
            if (this.lads$pendingStack != null) {
                this.lads$activeStack = this.lads$pendingStack.sha1s().isEmpty() ? null : this.lads$pendingStack;
                this.lads$pendingStack = null;
            }
            if (this.lads$pendingServerPackPaths != null) {
                this.lads$activeServerPackPaths = this.lads$pendingServerPackPaths;
                this.lads$pendingServerPackPaths = null;
            }
        }
    }

    @Inject(method = "startReload", at = @At("HEAD"), cancellable = true)
    private void lads$trySkipSameShaReload(PackReloadConfig.Callbacks callbacks, CallbackInfo ci) {
        this.lads$pendingSha1s = null;
        this.lads$pendingStack = null;
        this.lads$pendingServerPackPaths = null;

        List<PackReloadConfig.IdAndPath> requested = callbacks.packsToLoad();
        List<Path> requestedPaths = lads$extractRequestedPaths(requested);
        List<String> requestedSha1s = lads$resolveVerifiedSha1s(requested);
        if (requestedSha1s == null) {
            this.lads$pendingServerPackPaths = requestedPaths;
            return;
        }

        if (SameShaPackMatcher.isEnabled()
            && this.lads$activeStack != null
            && this.minecraft.gui.overlay() == null
            && this.packSource != EMPTY_SOURCE) {
            Set<String> livePackIds = this.minecraft.getResourceManager()
                .listPacks()
                .map(PackResources::packId)
                .collect(Collectors.toSet());

            if (SameShaPackMatcher.canSkipReload(this.lads$activeStack, requestedSha1s, livePackIds)) {
                List<Pack> loaded = this.loadRequestedPacks(requested);
                if (loaded != null && loaded.size() == requestedSha1s.size()) {
                    Set<String> newConfiguredIds = new LinkedHashSet<>();
                    for (Pack pack : loaded) {
                        newConfiguredIds.add(pack.getId());
                    }
                    this.packSource = configureSource(loaded);
                    this.lads$activeStack = this.lads$activeStack.withConfiguredPackIds(newConfiguredIds);
                    if (requestedPaths != null) {
                        this.lads$activeServerPackPaths = requestedPaths;
                    }
                    this.pendingReload = callbacks;
                    final PackReloadConfig.Callbacks expected = callbacks;
                    this.minecraft.execute(() -> {
                        if (this.pendingReload == expected) {
                            this.onReloadSuccess();
                        }
                    });
                    LoggerFactory.getLogger("TheLadsCore").info(
                        "[Lads] same-SHA-1 server pack reload skipped ({} pack(s), sha1={})",
                        requestedSha1s.size(),
                        String.join(",", requestedSha1s)
                    );
                    ci.cancel();
                    return;
                }
            }
        }

        // Real reload path: stash verified SHA-1s and paths so configureSource observation captures them.
        this.lads$pendingSha1s = requestedSha1s;
        this.lads$pendingServerPackPaths = requestedPaths;
    }

    @Inject(method = "startReload", at = @At("RETURN"))
    private void lads$afterStartReload(PackReloadConfig.Callbacks callbacks, CallbackInfo ci) {
        PackAssetMask.clearPendingIfNotStarted();
    }

    @ModifyArg(
        method = "startReload",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/resources/server/DownloadedPackSource;configureSource(Ljava/util/List;)Lnet/minecraft/server/packs/repository/RepositorySource;"
        ),
        index = 0
    )
    private List<Pack> lads$observeConfiguredPacks(List<Pack> loaded) {
        List<String> pendingSha1s = this.lads$pendingSha1s;
        this.lads$pendingSha1s = null;
        if (loaded == null || loaded.isEmpty()) {
            this.lads$pendingStack = SameShaPackMatcher.ActiveStack.EMPTY;
        } else if (pendingSha1s != null && pendingSha1s.size() == loaded.size()) {
            Set<String> packIds = new LinkedHashSet<>();
            for (Pack pack : loaded) {
                packIds.add(pack.getId());
            }
            this.lads$pendingStack = new SameShaPackMatcher.ActiveStack(pendingSha1s, packIds, packIds);
        } else {
            this.lads$pendingStack = SameShaPackMatcher.ActiveStack.EMPTY;
        }

        if (PackAssetMask.isEnabled() && this.lads$activeServerPackPaths != null && this.lads$pendingServerPackPaths != null) {
            int loadedCount = loaded == null ? 0 : loaded.size();
            if (loadedCount == this.lads$pendingServerPackPaths.size()) {
                List<String> oldKeys = new ArrayList<>(this.lads$activeServerPackPaths.size());
                for (Path p : this.lads$activeServerPackPaths) {
                    oldKeys.add(p.toAbsolutePath().normalize().toString());
                }
                List<String> newKeys = new ArrayList<>(this.lads$pendingServerPackPaths.size());
                int newSelectedMask = 0;
                for (Path p : this.lads$pendingServerPackPaths) {
                    newKeys.add(p.toAbsolutePath().normalize().toString());
                    newSelectedMask |= PackAssetMask.getMask(p);
                }
                Path packDir = this.minecraft.getResourcePackDirectory();
                Collection<Pack> selectedFilePacks = this.minecraft.getResourcePackRepository().getSelectedPacks();
                if (packDir != null && selectedFilePacks != null) {
                    for (Pack pack : selectedFilePacks) {
                        String id = pack.getId();
                        if (id != null && id.startsWith("file/")) {
                            newSelectedMask |= PackAssetMask.getMask(packDir.resolve(id.substring(5)));
                        }
                    }
                }
                int diffMask = PackAssetMask.computeDiffMask(oldKeys, newKeys, key -> PackAssetMask.getMask(Path.of(key)));
                PackAssetMask.beginPackSwitchReload(diffMask, newSelectedMask);
            }
        }
        return loaded;
    }

    @Unique
    private static List<Path> lads$extractRequestedPaths(List<PackReloadConfig.IdAndPath> requested) {
        if (requested == null || requested.isEmpty()) {
            return List.of();
        }
        List<Path> paths = new ArrayList<>(requested.size());
        for (PackReloadConfig.IdAndPath item : requested) {
            if (item == null || item.path() == null || !Files.isRegularFile(item.path())) {
                return null;
            }
            paths.add(item.path());
        }
        return List.copyOf(paths);
    }

    @Unique
    private List<String> lads$resolveVerifiedSha1s(List<PackReloadConfig.IdAndPath> requested) {
        if (requested == null || requested.isEmpty()) return null;
        if (!(this.manager instanceof SameShaPackBridge.ManagerControl ctl)) return null;
        List<String> result = new ArrayList<>(requested.size());
        for (PackReloadConfig.IdAndPath item : requested) {
            if (item == null || item.path() == null || !Files.isRegularFile(item.path())) {
                return null;
            }
            String sha1 = ctl.lads$getVerifiedSha1(item.id(), item.path());
            if (sha1 == null) {
                return null;
            }
            result.add(sha1);
        }
        return result;
    }
}
