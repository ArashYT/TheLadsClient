package com.thelads.core.v26_2.feature.packs.mixin;

import com.google.common.hash.HashCode;
import com.thelads.core.v26_2.feature.packs.SameShaPackBridge;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.UUID;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** Exposes package-private {@code ServerPackManager$ServerPackData} fields safely to {@link ServerPackManagerMixin}. */
@Mixin(targets = "net.minecraft.client.resources.server.ServerPackManager$ServerPackData")
public abstract class ServerPackDataMixin implements SameShaPackBridge.PackDataView {
    @Shadow @Final private UUID id;
    @Shadow @Final private HashCode hash;
    @Shadow private Path path;
    @Shadow private boolean promptAccepted;

    @Shadow
    public abstract boolean isRemoved();

    @Unique private static volatile Field lads$downloadStatusField;
    @Unique private static volatile Field lads$activationStatusField;
    @Unique private static volatile boolean lads$fieldsResolved;

    @Unique
    private void lads$ensureEnumFields() {
        if (lads$fieldsResolved) return;
        try {
            Class<?> cls = this.getClass();
            Field dl = cls.getDeclaredField("downloadStatus");
            dl.setAccessible(true);
            Field act = cls.getDeclaredField("activationStatus");
            act.setAccessible(true);
            lads$downloadStatusField = dl;
            lads$activationStatusField = act;
        } catch (Throwable ignored) {
            // Fall back safely: callers treat empty status names as non-matching.
        } finally {
            lads$fieldsResolved = true;
        }
    }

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
        lads$ensureEnumFields();
        Field f = lads$downloadStatusField;
        if (f == null) return "";
        try {
            Object val = f.get(this);
            return val instanceof Enum<?> e ? e.name() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    @Override
    public String lads$activationStatusName() {
        lads$ensureEnumFields();
        Field f = lads$activationStatusField;
        if (f == null) return "";
        try {
            Object val = f.get(this);
            return val instanceof Enum<?> e ? e.name() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }
}
