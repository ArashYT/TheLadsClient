package com.thelads.core.v26_2.embedded.etf.features;


import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import com.thelads.core.v26_2.embedded.etf.ETF;
import com.thelads.core.v26_2.embedded.etf.ETFApi;
import com.thelads.core.v26_2.embedded.etf.config.ETFConfig;
import com.thelads.core.v26_2.embedded.etf.config.screens.skin.ETFConfigScreenSkinTool;
import com.thelads.core.v26_2.embedded.etf.features.player.ETFPlayerEntity;
import com.thelads.core.v26_2.embedded.etf.features.player.ETFPlayerTexture;
import com.thelads.core.v26_2.embedded.etf.features.state.ETFEntityRenderState;
import com.thelads.core.v26_2.embedded.etf.features.state.ETFState;
import com.thelads.core.v26_2.embedded.etf.features.texture_handlers.ETFDirectory;
import com.thelads.core.v26_2.embedded.etf.features.texture_handlers.ETFTexture;
import com.thelads.core.v26_2.embedded.etf.features.texture_handlers.ETFTextureVariator;
import com.thelads.core.v26_2.embedded.etf.utils.ETFLruCache;
import com.thelads.core.v26_2.embedded.etf.utils.ETFUtils2;

import java.util.*;
import java.util.concurrent.CompletableFuture;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import com.thelads.core.v26_2.embedded.etf.utils.UScreen;

import static com.thelads.core.v26_2.embedded.etf.ETF.MOD_ID;
import static com.thelads.core.v26_2.embedded.etf.features.player.ETFPlayerTexture.SKIN_NAMESPACE;


public class ETFManager {

    private static final ETFTexture ETF_ERROR_TEXTURE = getErrorETFTexture();
    private static ETFManager instance;
    public final Set<String> EMISSIVE_SUFFIX_LIST = new HashSet<>();
    public final ETFLruCache<ETFPlayerTexture.Key, @Nullable ETFPlayerTexture> PLAYER_TEXTURE_MAP = new ETFLruCache<>();
    private final Set<ETFPlayerTexture.Key> PENDING_PLAYER_TEXTURES = new HashSet<>();
    public final ArrayList<String> KNOWN_RESOURCEPACK_ORDER = new ArrayList<>();
    public final Set<EntityType<?>> ENTITY_TYPE_IGNORE_PARTICLES = new HashSet<>();
    // this is a cache of all known ETFTexture versions of any existing resource-pack texture, used to prevent remaking objects
    public final HashMap<@NotNull Identifier, @Nullable ETFTexture> ETF_TEXTURE_CACHE = new HashMap<>();
    public final ETFLruCache.UUIDInteger LAST_SUFFIX_OF_ENTITY = new ETFLruCache.UUIDInteger();
    public final ETFLruCache.UUIDInteger LAST_RULE_INDEX_OF_ENTITY = new ETFLruCache.UUIDInteger();
    public final HashMap<@NotNull Identifier, @NotNull ETFDirectory> ETF_DIRECTORY_CACHE = new HashMap<>();// = new Object2ReferenceOpenHashMap<>();
    private final HashMap<Identifier, ETFTextureVariator> VARIATOR_MAP = new HashMap<>();
    public UUID ENTITY_DEBUG = null;
    public Boolean mooshroomBrownCustomShroomExists = null;
    public Boolean mooshroomRedCustomShroomExists = null;
    public ETFTexture redMooshroomAlt = null;
    public ETFTexture brownMooshroomAlt = null;

    private ETFManager() {
        for (PackResources pack :
                Minecraft.getInstance().getResourceManager().listPacks().toList()) {
            KNOWN_RESOURCEPACK_ORDER.add(pack.packId());
        }
        try {
            List<Properties> props = new ArrayList<>();
            String[] paths = {"optifine/emissive.properties", "textures/emissive.properties", "etf/emissive.properties"};
            for (String path :
                    paths) {
                // retrieve all layered resources
                var prop = ETFUtils2.readAndReturnAllLayeredPropertiesElseNull(ETFUtils2.res(path));
                if (prop != null)
                    props.addAll(prop);
            }
            for (Properties prop :
                    props) {
                // not an optifine property that I know of but this has come up in a few packs, so I am supporting it
                String[] keys = {"entities.suffix.emissive", "suffix.emissive"};
                for (String key : keys) {
                    String value = prop.getProperty(key);
                    if (value != null) EMISSIVE_SUFFIX_LIST.add(value);
                }
            }
            if (ETF.config().getConfig().alwaysCheckVanillaEmissiveSuffix) {
                EMISSIVE_SUFFIX_LIST.add("_e");
            }

            if (EMISSIVE_SUFFIX_LIST.isEmpty()) {
                ETFUtils2.logMessage("no emissive suffixes found: default emissive suffix '_e' used");
                EMISSIVE_SUFFIX_LIST.add("_e");
            } else {
                ETFUtils2.logMessage("emissive suffixes loaded: " + EMISSIVE_SUFFIX_LIST);
            }
        } catch (Exception e) {
            ETFUtils2.logError("emissive suffixes could not be read: default emissive suffix '_e' used");
            EMISSIVE_SUFFIX_LIST.add("_e");
        }


    }

    public static ETFManager getInstance() {
        if (instance == null)
            instance = new ETFManager();
        return instance;
    }

    /**
     * The Lads 1.9.12 perf: false while no loaded resource pack has anything ETF/EMF act on (OptiFine/ETF/EMF folders, or entity
     * textures with an emissive/blink/enchant suffix). Then non-player entities skip ETF/EMF's per-entity state, which is all
     * pass-through work on vanilla textures (+16 % FPS with 200 mobs in the Legion bench). Players keep it (skin features).
     * -Dthelads.etfPackGate=false keeps the full path always.
     */
    public static volatile boolean packData = true;
    /**
     * The Lads 1.9.12 perf round 2: an entity's render without pack data and without an ETF state of its own (every non-player then)
     * has nothing for ETF/EMF to act on, so their per-submit state stack pushes and pops are skipped too (5-8 % of the render thread
     * with 200 mobs). Decided from the render state alone, so a skipped push is always a skipped pop. -Dlads.etfIdle=false = old path.
     */
    private static final boolean IDLE = Boolean.parseBoolean(System.getProperty("lads.etfIdle", "true"));
    public static boolean idle(Object renderState) {
        return IDLE && !packData && !(renderState instanceof com.thelads.core.v26_2.embedded.etf.features.state.HoldsETFRenderState holds && holds.etf$getState() != null);
    }
    /** OptiFine "true random" variants (cow2.png): an entity texture whose name ends in digits, from a pack other than vanilla. */
    private static final java.util.regex.Pattern NUMBERED = java.util.regex.Pattern.compile(".*[^/]\\d+\\.png");
    private static boolean scanPackData() {
        if (!Boolean.parseBoolean(System.getProperty("thelads.etfPackGate", "true"))) return true;
        String why = null;
        try {
            if (!ETF.config().getConfig().entityRenderLayerOverrides.isEmpty()) why = "render layer overrides in the ETF config";
            var manager = Minecraft.getInstance().getResourceManager();
            for (String root : new String[]{"optifine/random", "optifine/mob", "optifine/cem", "etf", "emf"})
                if (why == null && !manager.listResources(root, id -> true).isEmpty()) why = root;
            if (why == null && !manager.listResources("optifine", id -> id.getPath().equals("optifine/emissive.properties")).isEmpty()) why = "optifine/emissive.properties";
            if (why == null && !manager.listResources("textures", id -> id.getPath().equals("textures/emissive.properties")).isEmpty())
                why = "textures/emissive.properties";
            for (String root : new String[]{"textures/entity", "textures/models/armor", "textures/trims", "textures/painting"}) {
                if (why != null) break;
                var hit = manager.listResources(root, id -> {
                    String path = id.getPath();
                    return path.endsWith("_e.png") || path.endsWith("_blink.png") || path.endsWith("_blink2.png") || path.endsWith("_enchant.png")
                            || path.endsWith(".properties");
                });
                if (!hit.isEmpty()) why = hit.keySet().iterator().next().toString();
            }
            if (why == null) {
                for (var pack : manager.listPacks().toList()) {
                    if ("vanilla".equals(pack.packId())) continue;
                    for (String namespace : pack.getNamespaces(net.minecraft.server.packs.PackType.CLIENT_RESOURCES)) {
                        String[] found = {null};
                        for (String root : new String[]{"textures/entity", "textures/models/armor", "textures/trims", "textures/painting"})
                            pack.listResources(net.minecraft.server.packs.PackType.CLIENT_RESOURCES, namespace, root, (id, stream) -> {
                                if (found[0] == null && NUMBERED.matcher(id.getPath()).matches()) found[0] = id.toString();
                            });
                        if (found[0] != null && why == null) why = pack.packId() + " " + found[0];
                    }
                }
            }
        } catch (RuntimeException e) {
            why = "scan failed: " + e; // unknown: keep the full path
        }
        ETFUtils2.logMessage("pack data for ETF/EMF: " + (why != null) + (why != null ? " (" + why + ")" : ""));
        return why != null;
    }

    public static void resetInstance() {
        ETFState.clear();
        ETF.config().loadFromFile();
        packData = scanPackData();

        // instance based format solves the issue of hashmaps and arrays being clearing while also being accessed
        // as now those rare transitional (reading during clearing) occurrences will simply read from the previous instance of manager
        instance = new ETFManager();
    }

    public static @NotNull ETFTexture getErrorETFTexture() {
        ETFUtils2.registerNativeImageToIdentifier(ETFUtils2.emptyNativeImage(), ETFUtils2.res(MOD_ID, "error.png"));
        return new ETFTexture(ETFUtils2.res(MOD_ID, "error.png")/*, false*/ );//, ETFTexture.TextureSource.GENERIC_DEBUG);
    }

    public static ETFConfig.EmissiveRenderModes getEmissiveMode() {
        var mode = ETF.config().getConfig().getEmissiveRenderMode();
        if (mode == ETFConfig.EmissiveRenderModes.BRIGHT) {
            var state = ETFState.state();
            if (state != null && !state.canRenderBright()) {
                return ETFConfig.EmissiveRenderModes.DULL;
            }
        }
        return mode;
    }

    public String getGeneralPrintout() {
        return "§aGeneral: §r" +
                "\n§2 - amount of 'base' textures: §r" + VARIATOR_MAP.size() +
                "\n§2 - total textures including variants: §r" + ETF_TEXTURE_CACHE.size()
                ;
    }

    public void doTheBigBoyPrintoutKronk() {
        StringBuilder out = new StringBuilder();

        out.append("\n||||||||||||||-ETF EVERYTHING LOG START-|||||||||||||||")
                .append("\n----------------------------------------")
                .append("\n-----------General stats-------------")
                .append("\n----------------------------------------")
                .append("\n known emissive suffixes: \n - ").append(EMISSIVE_SUFFIX_LIST)
                .append("\n player textures: \n - ").append(PLAYER_TEXTURE_MAP.size())
//                .append("\n image files read: \n - ").append(KNOWN_NATIVE_IMAGES.size())
//                .append("\n - known resource-pack order: §r\n   ").append(KNOWN_RESOURCEPACK_ORDER.size())
                .append("\n----------------------------------------")
                .append("\n----------Texture totals----------------")
                .append("\n----------------------------------------")
                .append("\n amount of textures that have or can variate: \n - ").append(VARIATOR_MAP.size())
                .append("\n amount of textures seen by ETF total (not including emissives): \n - ").append(ETF_TEXTURE_CACHE.size());

        StringBuilder textureLoopVariates = new StringBuilder();
        StringBuilder textureLoopNormal = new StringBuilder();
        int totalEmissive = 0;
        int totalEnchant = 0;
        for (ETFTexture texture :
                ETF_TEXTURE_CACHE.values()) {
            if (texture != null) {
                if (texture.isEmissive()) totalEmissive++;
                if (texture.isEnchanted()) totalEnchant++;
                if (VARIATOR_MAP.containsKey(texture.thisIdentifier)) {
                    textureLoopVariates.append("\n - ").append(
                            VARIATOR_MAP.get(texture.thisIdentifier).getPrintout().replaceAll("\n", "\n      "));
                }
                textureLoopNormal.append("\n - ").append(texture);

            }
        }
        out.append("\n total emissives: \n - ").append(totalEmissive)
                .append("\n total enchanted: \n - ").append(totalEnchant)
                .append("\n----------------------------------------")
                .append("\n----------ALL texture groups-------------")
                .append("\n----------------------------------------")
                .append("\n (Note: all of these can be varied via random entity rules)")
                .append(textureLoopVariates.toString().replaceAll("§.", ""))
                .append("\n----------------------------------------")
                .append("\n----------ALL Textures Seen-------------")
                .append("\n----------------------------------------")
                .append("\n (Note: these are not all variable by random entity rules, but can usually be emissive)")
                .append(textureLoopNormal)
                .append("\n----------------------------------------");


        out.append("\n----------------------------------------")
                .append("\n||||||||||||||-ETF EVERYTHING LOG END-|||||||||||||||");

        ETFUtils2.logMessage(out.toString());
    }

    public void grabSpecialProperties(Properties props, ETFEntityRenderState entity) {
        if (entity == null) return;

        if (props.containsKey("vanillaBrightnessOverride")) {
            String value = props.getProperty("vanillaBrightnessOverride").trim();

            try {
                int tryNumber = Integer.parseInt(value.replaceAll("\\D", ""));
                if (tryNumber >= 16) tryNumber = 15;
                if (tryNumber < 0) tryNumber = 0;
                ETF.config().getConfig().entityLightOverrides.put(entity.entityKey(), tryNumber);
            } catch (NumberFormatException ignored) {
            }
        }

        if (props.containsKey("suppressParticles")
                && "true".equals(props.getProperty("suppressParticles"))) {
            ENTITY_TYPE_IGNORE_PARTICLES.add(entity.entityType());
        }

        if (props.containsKey("entityRenderLayerOverride")) {
            String layer = props.getProperty("entityRenderLayerOverride");
            switch (layer) {
                case "translucent":
                    ETF.config().getConfig().entityRenderLayerOverrides.put(entity.entityKey(), ETFConfig.RenderLayerOverride.TRANSLUCENT);
                    break;
                case "translucent_cull":
                    ETF.config().getConfig().entityRenderLayerOverrides.put(entity.entityKey(), ETFConfig.RenderLayerOverride.TRANSLUCENT_CULL);
                    break;
                case "end_portal":
                    ETF.config().getConfig().entityRenderLayerOverrides.put(entity.entityKey(), ETFConfig.RenderLayerOverride.END);
                    break;
                case "outline":
                    ETF.config().getConfig().entityRenderLayerOverrides.put(entity.entityKey(), ETFConfig.RenderLayerOverride.OUTLINE);
                    break;
            }
        }
    }


    public void markEntityForDebugPrint(UUID uuid) {
        if (ETF.config().getConfig().debugLoggingMode != ETFConfig.DebugLogMode.None) {
            ENTITY_DEBUG = uuid;
        }
    }

    @Nullable
    public ETFTexture parseETFTexture(@NotNull Identifier vanillaIdentifier) {
        return parseETFTexture(vanillaIdentifier, null);
    }

    @Nullable
    public ETFTexture parseETFTexture(@NotNull Identifier vanillaIdentifier, @Nullable ETFEntityRenderState entity) {
        if (!vanillaIdentifier.getPath().endsWith(".png")) {
            return null;
        }
        if (entity == null) {
            return getETFTextureNoVariation(vanillaIdentifier);
        }
        return getETFTextureVariant(vanillaIdentifier, entity);
    }

    @NotNull
    public ETFTexture getETFTextureNoVariation(Identifier vanillaIdentifier) {
        return getOrCreateETFTexture(vanillaIdentifier);
    }

    @NotNull
    public ETFTexture getETFTextureVariant(@NotNull Identifier vanillaIdentifier, @Nullable ETFEntityRenderState entity) {
        var variator = VARIATOR_MAP.get(vanillaIdentifier);
        if (ENTITY_DEBUG == null && variator instanceof ETFTextureVariator.ETFTextureSingleton singleton) {
            return singleton.texture();
        }
        if (entity == null
                || entity.uuid() == ETFApi.ETF_GENERIC_UUID
                || (entity.blockPos().equals(Vec3i.ZERO) && entity.uuid().getLeastSignificantBits() != ETFApi.ETF_SPAWNER_MARKER)) {
            return getETFTextureNoVariation(vanillaIdentifier);
        }
        if (variator == null) {
            if (SKIN_NAMESPACE.equals(vanillaIdentifier.getNamespace())) {
                return getETFTextureNoVariation(vanillaIdentifier);
            } else {
                variator = ETFTextureVariator.of(vanillaIdentifier);
                VARIATOR_MAP.put(vanillaIdentifier, variator);
                if (ETF.config().getConfig().logTextureDataInitialization) {
                    ETFUtils2.logMessage(
                            "Processed texture: " + vanillaIdentifier +
                            "\n - Amount of 'base' textures: " + VARIATOR_MAP.size() +
                            "\n - Total textures including variants: " + ETF_TEXTURE_CACHE.size()
                    );
                }
            }
        }
        return variator.getVariantOf(entity);
    }


    @NotNull
    private ETFTexture getOrCreateETFTexture(Identifier ofIdentifier) {
        try {
            ETFTexture texture = ETF_TEXTURE_CACHE.get(ofIdentifier);
            if (texture != null) return texture;

            // computeIfAbsent() is broken af in fastutil
            ETFTexture texture2 = new ETFTexture(ofIdentifier);
            ETF_TEXTURE_CACHE.put(ofIdentifier, texture2);
            return texture2;
        } catch (ArrayIndexOutOfBoundsException e) {
            // you keep letting me down fastutil
            return new ETFTexture(ofIdentifier);
        }
    }

    public void removePlayerTextures(UUID uuid) {
        PLAYER_TEXTURE_MAP.keySet().removeIf(key -> key.uuid().equals(uuid));
        PENDING_PLAYER_TEXTURES.removeIf(key -> key.uuid().equals(uuid));
    }

    @Nullable
    public ETFPlayerTexture getPlayerTexture(Player player, Identifier rendererGivenSkin) {
        return getPlayerTexture((ETFPlayerEntity) player, rendererGivenSkin);
    }

    @Nullable
    public ETFPlayerTexture getPlayerTexture(ETFPlayerEntity player, Identifier rendererGivenSkin) {
        try {
            UUID uuid = player.etf$getUuid();
            // the skin tool's texture always applies to the client player while it is open
            if (UScreen.currentScreen() instanceof ETFConfigScreenSkinTool tool
                    && tool.thisETFPlayerTexture != null
                    && Minecraft.getInstance().player != null
                    && uuid.equals(Minecraft.getInstance().player.getUUID())) {
                return tool.thisETFPlayerTexture;
            }

            // Note: uuid alone is insufficient, because of amendments skull piles having each head share the same ETF calculated uuid, but each head has a different skin.
            var key = new ETFPlayerTexture.Key(uuid, rendererGivenSkin);

            if (PLAYER_TEXTURE_MAP.containsKey(key)) {
                return getUsablePlayerTexture(key);
            }

            // the skin file is read / downloaded off the render thread, vanilla rendering is used until it is ready
            PLAYER_TEXTURE_MAP.put(key, null);
            final CompletableFuture<ETFPlayerTexture.LoadedSkin> skinLoad;
            try {
                skinLoad = ETFPlayerTexture.loadSkinAsync(player, rendererGivenSkin);
            } catch (Exception e) {
                // try again next frame if the skin manager just hasn't resolved this skin yet, otherwise leave it vanilla
                if (e == ETFPlayerTexture.TRY_AGAIN_LATER) PLAYER_TEXTURE_MAP.remove(key);
                return null;
            }
            PENDING_PLAYER_TEXTURES.add(key);
            // texture registration must happen on the render thread
            skinLoad.whenCompleteAsync((skin, error) -> finishPlayerTexture(key, player, rendererGivenSkin, skin), Minecraft.getInstance());
            return getUsablePlayerTexture(key);
        } catch (Exception e) {
            return null;
        }
    }

    @Nullable
    private ETFPlayerTexture getUsablePlayerTexture(ETFPlayerTexture.Key key) {
        ETFPlayerTexture possibleSkin = PLAYER_TEXTURE_MAP.get(key);
        return possibleSkin == null || possibleSkin.player == null ? null : possibleSkin;
    }

    // Render thread
    private void finishPlayerTexture(ETFPlayerTexture.Key key, ETFPlayerEntity player, Identifier rendererGivenSkin, @Nullable ETFPlayerTexture.LoadedSkin skin) {
        // drop the result if it is no longer wanted: player left, cache evicted, or resources were reloaded
        if (!PENDING_PLAYER_TEXTURES.remove(key) || instance != this || !PLAYER_TEXTURE_MAP.containsKey(key)) {
            if (skin != null) skin.image().close();
            return;
        }
        // failed to load, stays vanilla
        if (skin == null) return;
        // something else (e.g. the skin tool) has set this texture meanwhile
        if (PLAYER_TEXTURE_MAP.get(key) != null) {
            skin.image().close();
            return;
        }
        try {
            ETFPlayerTexture etfPlayerTexture = new ETFPlayerTexture(player, rendererGivenSkin, skin);
            var set = PLAYER_TEXTURE_MAP.get(key);
            if (set != null) {
                if (set.shouldRetryOnFail) { // todo tech debt, need to rewrite this whole player skin system
                    PLAYER_TEXTURE_MAP.remove(key);
                }
                return;
            }
            PLAYER_TEXTURE_MAP.put(key, etfPlayerTexture);
        } catch (Exception e) {
            PLAYER_TEXTURE_MAP.put(key, null);
        }
    }


    public enum TextureSource {
        ENTITY,
        BLOCK_ENTITY,
        ENTITY_FEATURE
    }


}
