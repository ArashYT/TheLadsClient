package com.thelads.core.v26_2.world.mixin;

import com.thelads.core.perf.WorldGenPerfConfig;
import com.thelads.core.v26_2.world.WorldGenGate;
import it.unimi.dsi.fastutil.ints.IntArraySet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.ObjectArraySet;
import net.minecraft.CrashReport;
import net.minecraft.ReportedException;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.feature.FeatureCountTracker;
import net.minecraft.world.level.levelgen.placement.FeaturePlacer;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * B11 W2: Caches {@code structuresByStep} and per-(biome, step) sorted global feature indices
 * in {@link ChunkGenerator#applyBiomeDecoration}, and skips structure lookups when a chunk has
 * no references for that structure.
 *
 * <p>Integrated server only. Kill switch: {@code -Dlads.wg.featureCache=false}.
 */
@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorFeatureCacheMixin {
    @Shadow @Final protected BiomeSource biomeSource;
    @Shadow @Final private Supplier<List<FeatureSorter.StepFeatureData>> featuresPerStep;
    @Shadow @Final private Function<Holder<Biome>, BiomeGenerationSettings> generationSettingsGetter;

    @Shadow
    private static BoundingBox getWritableArea(ChunkAccess chunk) {
        throw new AssertionError();
    }

    @Unique
    private volatile StructuresByStepCache lads$structuresCache;

    @Unique
    private volatile BiomeFeatureIndexCache lads$featureCache;

    @Inject(method = "applyBiomeDecoration", at = @At("HEAD"), cancellable = true)
    private void lads$applyBiomeDecorationCached(
            WorldGenLevel level,
            ChunkAccess chunk,
            StructureManager structureManager,
            CallbackInfo ci) {
        if (!WorldGenPerfConfig.isFeatureCacheEnabled() || !WorldGenGate.isIntegratedServer(level)) {
            return;
        }
        ChunkPos centerPos = chunk.getPos();
        if (SharedConstants.debugVoidTerrain(centerPos)) {
            ci.cancel();
            return;
        }

        SectionPos sectionPos = SectionPos.of(centerPos, level.getMinSectionY());
        BlockPos minPos = sectionPos.origin();
        Registry<Structure> structureRegistry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        Structure[][] structuresByStep = lads$getStructuresByStep(structureRegistry);
        List<FeatureSorter.StepFeatureData> steps = this.featuresPerStep.get();
        BiomeFeatureIndexCache featureCache = lads$getFeatureCache(steps);

        WorldgenRandom random = new WorldgenRandom(new XoroshiroRandomSource(RandomSupport.generateUniqueSeed()));
        long decorationSeed = random.setDecorationSeed(level.getSeed(), minPos.getX(), minPos.getZ());

        ObjectArraySet<Holder<Biome>> possibleBiomes = new ObjectArraySet<>();
        int cx = centerPos.x();
        int cz = centerPos.z();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.getChunk(cx + dx, cz + dz).collectBiomesInPalette(possibleBiomes);
            }
        }
        possibleBiomes.retainAll(this.biomeSource.possibleBiomes());

        int featureSteps = steps.size();
        FeaturePlacer featurePlacer = new FeaturePlacer(level, (ChunkGenerator) (Object) this);

        try {
            Registry<PlacedFeature> placedFeatureRegistry = level.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE);
            int maxSteps = Math.max(GenerationStep.Decoration.values().length, featureSteps);
            Map<Structure, LongSet> allRefs = chunk.getAllReferences();
            boolean hasAnyRefs = allRefs != null && !allRefs.isEmpty();

            int biomeCount = possibleBiomes.size();
            Holder<Biome> singleBiome = biomeCount == 1 ? possibleBiomes.iterator().next() : null;
            long[] bitset = null;

            for (int step = 0; step < maxSteps; step++) {
                if (structureManager.shouldGenerateStructures() && hasAnyRefs && step < structuresByStep.length) {
                    Structure[] stepStructures = structuresByStep[step];
                    for (int featureIndex = 0; featureIndex < stepStructures.length; featureIndex++) {
                        Structure structure = stepStructures[featureIndex];
                        LongSet refs = allRefs.get(structure);
                        if (refs == null || refs.isEmpty()) {
                            continue;
                        }
                        random.setFeatureSeed(decorationSeed, featureIndex, step);
                        Supplier<String> nameSupplier = () -> structureRegistry.getResourceKey(structure)
                                .map(Object::toString)
                                .orElseGet(structure::toString);
                        try {
                            level.setCurrentlyGenerating(nameSupplier);
                            List<StructureStart> starts = structureManager.startsForStructure(
                                    sectionPos.x(), sectionPos.z(), structure);
                            for (int s = 0, n = starts.size(); s < n; s++) {
                                starts.get(s).placeInChunk(
                                        level,
                                        structureManager,
                                        (ChunkGenerator) (Object) this,
                                        random,
                                        getWritableArea(chunk),
                                        centerPos);
                            }
                        } catch (Exception e) {
                            CrashReport report = CrashReport.forThrowable(e, "Feature placement");
                            Objects.requireNonNull(nameSupplier);
                            report.addCategory("Feature").setDetail("Description", nameSupplier::get);
                            throw new ReportedException(report);
                        }
                    }
                }

                if (step < featureSteps && biomeCount > 0) {
                    FeatureSorter.StepFeatureData stepData = steps.get(step);
                    List<PlacedFeature> stepFeatures = stepData.features();
                    int stepFeatureCount = stepFeatures.size();
                    if (stepFeatureCount == 0) {
                        continue;
                    }

                    if (singleBiome != null) {
                        int[] indices = featureCache.indicesFor(singleBiome, step);
                        for (int k = 0; k < indices.length; k++) {
                            lads$placeFeature(
                                    level, placedFeatureRegistry, featurePlacer,
                                    stepFeatures, indices[k], step, decorationSeed, random, minPos);
                        }
                    } else {
                        int words = (stepFeatureCount + 63) >>> 6;
                        if (bitset == null || bitset.length < words) {
                            bitset = new long[words];
                        } else {
                            Arrays.fill(bitset, 0, words, 0L);
                        }
                        boolean anyFeature = false;
                        for (Holder<Biome> biome : possibleBiomes) {
                            int[] indices = featureCache.indicesFor(biome, step);
                            for (int k = 0; k < indices.length; k++) {
                                int idx = indices[k];
                                if (idx >= 0 && idx < stepFeatureCount) {
                                    bitset[idx >>> 6] |= (1L << (idx & 63));
                                    anyFeature = true;
                                }
                            }
                        }
                        if (anyFeature) {
                            for (int wIdx = 0; wIdx < words; wIdx++) {
                                long word = bitset[wIdx];
                                while (word != 0L) {
                                    int bit = Long.numberOfTrailingZeros(word);
                                    int idx = (wIdx << 6) | bit;
                                    word &= (word - 1L);
                                    lads$placeFeature(
                                            level, placedFeatureRegistry, featurePlacer,
                                            stepFeatures, idx, step, decorationSeed, random, minPos);
                                }
                            }
                        }
                    }
                }
            }

            level.setCurrentlyGenerating(null);
            if (SharedConstants.DEBUG_FEATURE_COUNT) {
                FeatureCountTracker.chunkDecorated(level.getLevel());
            }
        } catch (Exception e) {
            CrashReport report = CrashReport.forThrowable(e, "Biome decoration");
            report.addCategory("Generation")
                    .setDetail("CenterX", centerPos.x())
                    .setDetail("CenterZ", centerPos.z())
                    .setDetail("Decoration Seed", decorationSeed);
            throw new ReportedException(report);
        }

        ci.cancel();
    }

    @Unique
    private static void lads$placeFeature(
            WorldGenLevel level,
            Registry<PlacedFeature> placedFeatureRegistry,
            FeaturePlacer featurePlacer,
            List<PlacedFeature> stepFeatures,
            int featureIndex,
            int step,
            long decorationSeed,
            WorldgenRandom random,
            BlockPos minPos) {
        PlacedFeature placedFeature = stepFeatures.get(featureIndex);
        Supplier<String> nameSupplier = () -> placedFeatureRegistry.getResourceKey(placedFeature)
                .map(Object::toString)
                .orElseGet(placedFeature::toString);
        random.setFeatureSeed(decorationSeed, featureIndex, step);
        try {
            level.setCurrentlyGenerating(nameSupplier);
            featurePlacer.placeWithBiomeCheck(placedFeature, random, minPos);
        } catch (Exception e) {
            CrashReport report = CrashReport.forThrowable(e, "Feature placement");
            Objects.requireNonNull(nameSupplier);
            report.addCategory("Feature").setDetail("Description", nameSupplier::get);
            throw new ReportedException(report);
        }
    }

    @Unique
    private Structure[][] lads$getStructuresByStep(Registry<Structure> registry) {
        StructuresByStepCache cached = this.lads$structuresCache;
        if (cached != null && cached.registry == registry) {
            return cached.byStep;
        }
        int stepCount = GenerationStep.Decoration.values().length;
        @SuppressWarnings("unchecked")
        List<Structure>[] buckets = new List[stepCount];
        for (int i = 0; i < stepCount; i++) {
            buckets[i] = new ArrayList<>();
        }
        for (Structure structure : registry) {
            int ordinal = structure.step().ordinal();
            if (ordinal >= 0 && ordinal < stepCount) {
                buckets[ordinal].add(structure);
            }
        }
        Structure[][] byStep = new Structure[stepCount][];
        for (int i = 0; i < stepCount; i++) {
            byStep[i] = buckets[i].toArray(new Structure[0]);
        }
        this.lads$structuresCache = new StructuresByStepCache(registry, byStep);
        return byStep;
    }

    @Unique
    private BiomeFeatureIndexCache lads$getFeatureCache(List<FeatureSorter.StepFeatureData> steps) {
        BiomeFeatureIndexCache cached = this.lads$featureCache;
        if (cached != null && cached.steps == steps) {
            return cached;
        }
        BiomeFeatureIndexCache built = new BiomeFeatureIndexCache(steps, this.generationSettingsGetter);
        this.lads$featureCache = built;
        return built;
    }

    @Unique
    private record StructuresByStepCache(Registry<Structure> registry, Structure[][] byStep) {}

    @Unique
    private static final class BiomeFeatureIndexCache {
        private static final int[] EMPTY = new int[0];

        final List<FeatureSorter.StepFeatureData> steps;
        private final Function<Holder<Biome>, BiomeGenerationSettings> settingsGetter;
        private final ConcurrentHashMap<Holder<Biome>, int[][]> byBiome = new ConcurrentHashMap<>();

        BiomeFeatureIndexCache(
                List<FeatureSorter.StepFeatureData> steps,
                Function<Holder<Biome>, BiomeGenerationSettings> settingsGetter) {
            this.steps = steps;
            this.settingsGetter = settingsGetter;
        }

        int[] indicesFor(Holder<Biome> biome, int step) {
            int[][] perStep = byBiome.computeIfAbsent(biome, this::computeBiome);
            return step < perStep.length ? perStep[step] : EMPTY;
        }

        private int[][] computeBiome(Holder<Biome> biome) {
            List<HolderSet<PlacedFeature>> biomeFeatures = settingsGetter.apply(biome).features();
            int stepCount = Math.min(steps.size(), biomeFeatures.size());
            int[][] perStep = new int[stepCount][];
            IntArraySet scratch = new IntArraySet();
            for (int step = 0; step < stepCount; step++) {
                HolderSet<PlacedFeature> holders = biomeFeatures.get(step);
                if (holders.size() == 0) {
                    perStep[step] = EMPTY;
                    continue;
                }
                FeatureSorter.StepFeatureData stepData = steps.get(step);
                var mapping = stepData.indexMapping();
                scratch.clear();
                for (Holder<PlacedFeature> holder : holders) {
                    int idx = mapping.applyAsInt(holder.value());
                    if (idx >= 0) {
                        scratch.add(idx);
                    }
                }
                if (scratch.isEmpty()) {
                    perStep[step] = EMPTY;
                } else {
                    int[] arr = scratch.toIntArray();
                    Arrays.sort(arr);
                    perStep[step] = arr;
                }
            }
            return perStep;
        }
    }
}
