// Derived from quick-pack 1.4.0 by Drex (commit b80dac1, MIT); see META-INF/lads-sources/quickpack/LICENSE.
package com.thelads.core.v26_2.embedded.quickpack.mixin;

import com.google.common.collect.Iterators;
import com.llamalad7.mixinextras.sugar.Local;
import com.thelads.core.perf.ZipCentralDirIndex;
import com.thelads.core.v26_2.embedded.quickpack.IFilePackResources;
import java.io.InputStream;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FilePackResources.class)
public abstract class FilePackResourcesMixin implements IFilePackResources {
    @Shadow
    protected abstract String addPrefix(String path);

    @Unique
    private ZipCentralDirIndex quick_pack$index = null;
    @Unique
    private String quick_pack$prefix = "";

    @Override
    public void quick_pack$initializeIndex(ZipCentralDirIndex index, String prefix) {
        this.quick_pack$index = index;
        this.quick_pack$prefix = prefix != null ? prefix : "";
    }

    @Inject(
        method = "getResource(Ljava/lang/String;)Lnet/minecraft/server/packs/resources/IoSupplier;",
        at = @At("HEAD"),
        cancellable = true
    )
    private void quick_pack$fastMissGetResource(String path, CallbackInfoReturnable<IoSupplier<InputStream>> cir) {
        ZipCentralDirIndex idx = this.quick_pack$index;
        if (idx != null && !idx.hasEntry(this.addPrefix(path))) {
            cir.setReturnValue(null);
        }
    }

    @Redirect(
        method = "listResources",
        at = @At(
            value = "INVOKE",
            target = "Ljava/util/zip/ZipFile;entries()Ljava/util/Enumeration;"
        )
    )
    public Enumeration<? extends ZipEntry> fastListResources(
        ZipFile instance,
        @Local(argsOnly = true) PackType packType,
        @Local(ordinal = 0, argsOnly = true) String namespace,
        @Local(ordinal = 1, argsOnly = true) String directory
    ) {
        ZipCentralDirIndex idx = this.quick_pack$index;
        if (idx == null) {
            return instance.entries();
        }
        String root = this.addPrefix(packType.getDirectory() + "/" + namespace + "/");
        String prefix = root + directory + "/";
        List<String> matched = idx.listPrefix(this.quick_pack$prefix, prefix);
        if (matched.isEmpty()) {
            return Collections.emptyEnumeration();
        }
        return Iterators.asEnumeration(Iterators.transform(matched.iterator(), instance::getEntry));
    }

    @Redirect(
        method = "getNamespaces",
        at = @At(
            value = "INVOKE",
            target = "Ljava/util/zip/ZipFile;entries()Ljava/util/Enumeration;"
        )
    )
    public Enumeration<? extends ZipEntry> fastGetNamespaces(ZipFile instance, PackType packType) {
        if (this.quick_pack$index == null) {
            return instance.entries();
        }
        return Collections.emptyEnumeration();
    }

    @Inject(
        method = "getNamespaces",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/packs/FilePackResources;addPrefix(Ljava/lang/String;)Ljava/lang/String;"
        )
    )
    public void fastGetNamespaces(
        PackType packType,
        CallbackInfoReturnable<Set<String>> cir,
        @Local(name = "namespaces") Set<String> namespaces
    ) {
        ZipCentralDirIndex idx = this.quick_pack$index;
        if (idx == null) {
            return;
        }
        namespaces.addAll(idx.getNamespaces(this.quick_pack$prefix, packType.getDirectory()));
    }

    @Inject(method = "close", at = @At("HEAD"))
    public void onClose(CallbackInfo ci) {
        this.quick_pack$index = null;
        this.quick_pack$prefix = "";
    }
}
