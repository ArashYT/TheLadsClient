package com.thelads.core.v26_2.speed.memb;

import com.mojang.datafixers.DSL;
import com.mojang.datafixers.DataFixer;
import com.mojang.datafixers.DataFixerBuilder;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.memb.mixin.DataFixersAccessor;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.util.filefix.FileFixException;
import net.minecraft.util.filefix.FileFixerUpper;
import net.minecraft.util.worldupdate.UpgradeProgress;
import net.minecraft.world.level.storage.LevelStorageSource;

/**
 * Stand-ins for the game's two converters. The real pair is built the first time something older than this game version
 * is handed in; data of the current version passes through without it, exactly as the real converter would pass it.
 */
public final class LazyFixers {
    /** Set only when the game's own start-up build really was left out; without that the game's converters are used. */
    private static volatile boolean deferred;
    private static volatile Real real;
    private static DataFixer data;
    private static FileFixerUpper files;

    private record Real(DataFixer data, FileFixerUpper files) {}

    private LazyFixers() {}

    public static void markDeferred() { deferred = true; }

    public static boolean deferred() { return deferred; }

    public static boolean built() { return real != null; }

    private static int now() { return SharedConstants.getCurrentVersion().dataVersion().version(); }

    private static Real real() {
        Real made = real;
        if (made != null) return made;
        synchronized (LazyFixers.class) {
            if (real == null) {
                try {
                    DataFixerBuilder builder = new DataFixerBuilder(now());
                    FileFixerUpper.Builder fileBuilder = new FileFixerUpper.Builder(now());
                    DataFixersAccessor.lads$speed$memb$addFixers(builder, fileBuilder);
                    DataFixerBuilder.Result result = builder.build();
                    real = new Real(result.fixer(), fileBuilder.build(result));
                } catch (RuntimeException | Error e) {
                    // The game would have failed the same way at start; there is no converter to fall back to.
                    SpeedFeature.fail(SpeedFeature.MEM_FIXERS, e);
                    throw e;
                }
            }
            return real;
        }
    }

    public static synchronized DataFixer data() {
        if (data == null) data = new DataFixer() {
            @Override
            public <T> Dynamic<T> update(DSL.TypeReference type, Dynamic<T> input, int version, int newVersion) {
                return version >= newVersion ? input : real().data().update(type, input, version, newVersion);
            }

            @Override
            public Schema getSchema(int key) { return real().data().getSchema(key); }
        };
        return data;
    }

    public static synchronized FileFixerUpper files() {
        if (files == null) files = new Files(new EmptyResult(new DataFixerBuilder(0)));
        return files;
    }

    /** What the file converter's constructor asks for. {@link Files#fix} converts level.dat with {@link #data()} from here. */
    private static final class EmptyResult extends DataFixerBuilder.Result {
        EmptyResult(DataFixerBuilder builder) {
            builder.super(null);
        }

        @Override
        public DataFixer fixer() { return data(); }

        @Override
        public CompletableFuture<?> optimize(Set<DSL.TypeReference> types, Executor executor) {
            return CompletableFuture.completedFuture(null);
        }
    }

    private static final class Files extends FileFixerUpper {
        Files(DataFixerBuilder.Result result) {
            super(result, List.of(), 0);
        }

        @Override
        public boolean requiresFileFixing(int version) {
            return version < now() && real().files().requiresFileFixing(version);
        }

        @Override
        public Dynamic<?> fix(LevelStorageSource.LevelStorageAccess access, Dynamic<?> tag, UpgradeProgress progress, int target)
                throws FileFixException {
            return requiresFileFixing(NbtUtils.getDataVersion(tag))
                ? real().files().fix(access, tag, progress, target)
                : super.fix(access, tag, progress, target);
        }

        @Override
        public void applyFileFixers(UpgradeProgress progress, int from, int to, Path world) throws IOException {
            real().files().applyFileFixers(progress, from, to, world);
        }
    }
}
