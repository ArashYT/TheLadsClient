package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.perf.ZipCentralDirIndex;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Eliminates the duplicate {@code pack.getNamespaces(type)} scan in
 * {@link MultiPackResourceManager#MultiPackResourceManager(PackType, List)} (B13 / R7).
 *
 * <p>Vanilla streams all packs calling {@code getNamespaces(type)} to build the distinct
 * namespace list, then immediately loops over the same packs calling {@code getNamespaces(type)}
 * a second time. Caching the first pass in a short-lived {@link IdentityHashMap} cleared at
 * constructor return halves namespace scanning across every pack implementation (including
 * mod packs and vanilla packs).
 *
 * <p>Kill switch: {@code -Dlads.zipIndexCache=false}.
 */
@Mixin(MultiPackResourceManager.class)
public abstract class MultiPackResourceManagerMixin12111 {
    @Unique
    private IdentityHashMap<PackResources, Set<String>> lads$initNamespaces;

    @Redirect(
        method = "<init>",
        at = @At(
            value = "INVOKE",
            target = "Ljava/util/stream/Stream;flatMap(Ljava/util/function/Function;)Ljava/util/stream/Stream;"
        )
    )
    private Stream<String> ladsMemoizeNamespacesPass1(
            Stream<PackResources> stream,
            Function<PackResources, Stream<String>> mapper,
            PackType type,
            List<PackResources> packs) {
        if (!ZipCentralDirIndex.isEnabled()) {
            return stream.flatMap(mapper);
        }
        IdentityHashMap<PackResources, Set<String>> cache = new IdentityHashMap<>(packs.size());
        this.lads$initNamespaces = cache;
        return stream.flatMap(pack -> {
            Set<String> ns = pack.getNamespaces(type);
            cache.put(pack, ns);
            return ns.stream();
        });
    }

    @Redirect(
        method = "<init>",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/packs/PackResources;getNamespaces(Lnet/minecraft/server/packs/PackType;)Ljava/util/Set;"
        )
    )
    private Set<String> ladsReuseNamespacesPass2(PackResources pack, PackType type) {
        IdentityHashMap<PackResources, Set<String>> cache = this.lads$initNamespaces;
        if (cache != null) {
            Set<String> cached = cache.get(pack);
            if (cached != null) {
                return cached;
            }
        }
        return pack.getNamespaces(type);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ladsClearInitNamespaces(PackType type, List<PackResources> packs, CallbackInfo ci) {
        this.lads$initNamespaces = null;
    }
}
