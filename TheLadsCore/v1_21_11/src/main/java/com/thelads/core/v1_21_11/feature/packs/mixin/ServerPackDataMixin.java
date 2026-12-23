package com.thelads.core.v1_21_11.feature.packs.mixin;

import com.google.common.hash.HashCode;
import com.thelads.core.v1_21_11.feature.packs.SameShaPackBridge;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.client.resources.server.ServerPackManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Exposes package-private {@code ServerPackManager$ServerPackData} fields safely to {@link ServerPackManagerMixin}. */
@Mixin(targets = "net.minecraft.client.resources.server.ServerPackManager$ServerPackData")
public abstract class ServerPackDataMixin implements SameShaPackBridge.PackDataView {
    @Shadow @Final private UUID id;
    @Shadow @Final private HashCode hash;
    @Shadow private Path path;
    @Shadow private boolean promptAccepted;

    @Shadow
    public abstract boolean isRemoved();

    // Shadowed (access-widened types), not reflected: field names are obfuscated at runtime on 1.21.11.
    @Shadow private ServerPackManager.PackDownloadStatus downloadStatus;
    @Shadow private ServerPackManager.ActivationStatus activationStatus;

    @Override
    public UUID lads$id() {
        return this.id;
    }

    @Override
    public HashCode lads$hash() {
        return this.hash;
    }

    @Override
    public Path lads$path() {
        return this.path;
    }

    @Override
    public boolean lads$promptAccepted() {
        return this.promptAccepted;
    }

    @Override
    public boolean lads$isRemoved() {
        return this.isRemoved();
    }

    @Override
    public String lads$downloadStatusName() {
        return this.downloadStatus == null ? "" : this.downloadStatus.name();
    }

    @Override
    public String lads$activationStatusName() {
        return this.activationStatus == null ? "" : this.activationStatus.name();
    }
}
