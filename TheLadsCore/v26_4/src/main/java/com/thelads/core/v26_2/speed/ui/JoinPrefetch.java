package com.thelads.core.v26_2.speed.ui;

import com.thelads.core.perf.speed.SpeedFeature;

/**
 * Loads the classes of common screens, mobs and particles on a background thread at the title screen, so the first minutes in a
 * world do not stop to load them. Loaded and linked only: no static initializer runs, nothing is created.
 */
public final class JoinPrefetch {
    private static boolean started;

    private JoinPrefetch() {}

    /** Game thread; only the first call does anything. */
    public static void start() {
        if (started || !SpeedFeature.UI_JOIN_PREFETCH.on()) return;
        started = true;
        Thread thread = new Thread(JoinPrefetch::load, "Lads join prefetch");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    private static void load() {
        try {
            ClassLoader loader = JoinPrefetch.class.getClassLoader();
            for (String[] group : CLASSES) {
                for (String name : group[1].split(" ")) {
                    if (!SpeedFeature.UI_JOIN_PREFETCH.on()) return;
                    try {
                        Class.forName("net.minecraft.client." + group[0] + "." + name, false, loader).getDeclaredConstructors();
                    } catch (ClassNotFoundException missing) {
                        // another game version or removed by a mod: nothing to warm
                    }
                }
            }
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.UI_JOIN_PREFETCH, t);
        }
    }

    /** Package under net.minecraft.client, then class names. */
    private static final String[][] CLASSES = {
        {"gui.screens",
            "ChatScreen DeathScreen InBedChatScreen PauseScreen"},
        {"gui.screens.advancements",
            "AdvancementsScreen"},
        {"gui.screens.inventory",
            "AbstractCommandBlockEditScreen AbstractContainerScreen AbstractFurnaceScreen AbstractMountInventoryScreen "
            + "AbstractRecipeBookScreen AbstractSignEditScreen AnvilScreen BeaconScreen BlastFurnaceScreen BookEditScreen "
            + "BookSignScreen BookViewScreen BrewingStandScreen CartographyTableScreen CommandBlockEditScreen "
            + "ContainerScreen CrafterScreen CraftingScreen CreativeModeInventoryScreen DispenserScreen EnchantmentScreen "
            + "FurnaceScreen GrindstoneScreen HangingSignEditScreen HopperScreen HorseInventoryScreen InventoryScreen "
            + "ItemCombinerScreen JigsawBlockEditScreen JukeboxScreen LecternScreen LoomScreen MerchantScreen "
            + "MinecartCommandBlockEditScreen NautilusInventoryScreen ShulkerBoxScreen SignEditScreen SmithingScreen "
            + "SmokerScreen StonecutterScreen StructureBlockEditScreen TestBlockEditScreen TestInstanceBlockEditScreen"},
        {"model.animal.chicken",
            "AdultChickenModel BabyChickenModel ChickenModel ColdChickenModel"},
        {"model.animal.cow",
            "BabyCowModel ColdCowModel CowModel WarmCowModel"},
        {"model.animal.equine",
            "AbstractEquineModel BabyDonkeyModel BabyHorseModel DonkeyModel EquineSaddleModel HorseModel"},
        {"model.animal.fish",
            "CodModel PufferfishBigModel PufferfishMidModel PufferfishSmallModel SalmonModel TropicalFishLargeModel "
            + "TropicalFishSmallModel"},
        {"model.animal.pig",
            "BabyPigModel ColdPigModel PigModel"},
        {"model.animal.sheep",
            "BabySheepModel SheepFurModel SheepModel"},
        {"model.animal.squid",
            "BabySquidModel SquidModel"},
        {"model.animal.wolf",
            "AdultWolfModel BabyWolfModel WolfModel"},
        {"model.monster.creeper",
            "CreeperModel"},
        {"model.monster.enderman",
            "EndermanModel"},
        {"model.monster.skeleton",
            "BoggedModel SkeletonModel"},
        {"model.monster.slime",
            "MagmaCubeModel SlimeModel SmallSulfurCubeModel SulfurCubeModel"},
        {"model.monster.spider",
            "SpiderModel"},
        {"model.monster.zombie",
            "BabyDrownedModel BabyFrostbiteModel BabyZombieModel BabyZombieVillagerModel DrownedModel FrostbiteModel "
            + "GiantZombieModel ZombieModel ZombieVillagerModel"},
        {"particle",
            "BaseAshSmokeParticle BreakingItemParticle BubbleColumnUpParticle BubbleParticle BubblePopParticle "
            + "CampfireSmokeParticle CritParticle DripParticle ExplodeParticle FlameParticle HeartParticle "
            + "HugeExplosionParticle HugeExplosionSeedParticle LargeSmokeParticle NoteParticle PortalParticle "
            + "ReversePortalParticle SmokeParticle SplashParticle SulfurBubbleParticle SuspendedParticle "
            + "SuspendedTownParticle TerrainParticle WaterDropParticle WhiteSmokeParticle"},
        {"renderer.entity",
            "ArmorStandRenderer BatRenderer ChickenRenderer CodRenderer CowRenderer CreeperRenderer EndermanRenderer "
            + "ExperienceOrbRenderer FallingBlockRenderer HorseRenderer IronGolemRenderer ItemEntityRenderer PigRenderer "
            + "SalmonRenderer SheepRenderer SkeletonRenderer SlimeRenderer SpiderRenderer SquidRenderer "
            + "TippableArrowRenderer VillagerRenderer WolfRenderer ZombieRenderer"},
    };
}
