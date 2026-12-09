package com.thelads.core.v26_2.embedded.etf.utils;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;

import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import com.thelads.core.v26_2.embedded.etf.ETF;
import com.thelads.core.v26_2.embedded.etf.config.ETFConfigWarning;
import com.thelads.core.v26_2.embedded.etf.config.ETFConfigWarnings;
import com.thelads.core.v26_2.embedded.etf.features.ETFManager;
import com.thelads.core.v26_2.embedded.etf.features.state.ETFEntityRenderState;
import com.thelads.core.v26_2.embedded.etf.features.state.ETFState;
import com.thelads.core.v26_2.embedded.etf.features.texture_handlers.ETFTexture;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;

import net.minecraft.ChatFormatting;
import net.minecraft.IdentifierException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import java.util.concurrent.CompletableFuture;
import net.minecraft.network.chat.MutableComponent;

import net.minecraft.util.ARGB;

import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;


public abstract class ETFUtils2 {

    public static @NotNull Identifier res(String fullPath){
        return Identifier.parse(fullPath);
    }

    public static @NotNull Identifier res(String namespace, String path){
        return Identifier.fromNamespaceAndPath(namespace, path);
    }

    public static void setPixel(NativeImage image, int x, int y, int color) {
        image.setPixel(x, y, ARGB.toABGR(color));
    }

    public static int getPixel(NativeImage image, int x, int y) {
        return ARGB.fromABGR( image.getPixel(x, y));
    }

    public static final int FULL_BRIGHT = 15728880;

    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static int packLight(int sky, int block) {
        return sky << 4 | block << 20;
    }

    public static void submitModelPart(final PoseStack matrixStack, final SubmitNodeCollector submit, final int light, final ModelPart modelPart, final ETFTexture etfTexture, @Nullable ETFEntityRenderState state) {
        var texture = etfTexture.getTextureIdentifier(state);
        var emissive = etfTexture.getEmissiveIdentifierOfCurrentState();
        var enchanted = etfTexture.getEnchantIdentifierOfCurrentState();
        submitModelPart(matrixStack, submit, light, modelPart, texture, emissive, enchanted);
    }

    public static void submitModelPart(final PoseStack matrixStack, final SubmitNodeCollector submit, final int light, final ModelPart modelPart, @NotNull final Identifier texture, @Nullable final Identifier emissive, @Nullable final Identifier enchanted) {
        submit.submitModelPart(modelPart, matrixStack,
                net.minecraft.client.renderer.rendertype.RenderTypes
                        .entityTranslucent(texture), light, OverlayTexture.NO_OVERLAY, null);
        if (emissive != null) {
            submitEmissiveModelPart(matrixStack, submit, modelPart, emissive);
        }
    }

    public static void submitEmissiveModelPart(final PoseStack matrixStack, final SubmitNodeCollector submit, final ModelPart modelPart, final @NotNull Identifier emissive) {
        submit.submitModelPart(modelPart, matrixStack,
                net.minecraft.client.renderer.rendertype.RenderTypes
                        .entityTranslucent(emissive), ETF.EMISSIVE_FEATURE_LIGHT_VALUE, OverlayTexture.NO_OVERLAY, null);
    }

    public static void submitEnchantedModelPart(final PoseStack matrixStack, final SubmitNodeCollector submit, final int light, final ModelPart modelPart, final @NotNull Identifier enchanted) {
        submit.submitModelPart(modelPart, matrixStack,
                net.minecraft.client.renderer.rendertype.RenderTypes.armorCutoutNoCullGlint(enchanted), light, OverlayTexture.NO_OVERLAY, null);
    }

    public static int optifineHashing(int x) {
        // OptiFine integer hashing algorithm
        x ^= 0x3D ^ x >> 16;
        x += x << 3;
        x ^= x >> 4;
        x *= 668265261;
        x ^= x >> 15;
        return x;
    }

    @Deprecated // just to ide highlight usages
    public static void printDebugImage(NativeImage image) {
        if ((ETF.isFabric() == ETF.FABRIC_API) && ETF.getConfigDirectory() != null) {
            Path outputDirectory = Path.of(ETF.getConfigDirectory().toFile().getParent(), "\\ETF_debug_printout.png");
            try {
                image.writeToFile(outputDirectory);
                ETFUtils2.logMessage("printed debug image to: " + outputDirectory, false);
            } catch (Exception e) {
                ETFUtils2.logError(e.toString(), false);
            }
        }
    }

    public static Identifier getETFVariantNotNullForInjector(Identifier identifier) {
        // do not modify texture
        if (identifier == null
                || !ETFState.isStateActive()
                || !ETFState.isAllowedToRenderLayerTextureModify())
            return identifier;

        // get etf modified texture
        ETFTexture etfTexture = ETFManager.getInstance().parseETFTexture(identifier, ETFState.state());
        if (etfTexture == null) return identifier;

        if (ETFState.allowTexturePatching) {
            etfTexture.assertPatchedTextures();
        }
        Identifier modified = etfTexture.getTextureIdentifier(ETFState.state());

        // check not null just to be safe, it shouldn't be however
        //noinspection ConstantValue
        return modified == null ? identifier : modified;
    }

    public static boolean renderEmissive(ETFTexture texture, URenderTypeToVertexConsumer provider, RenderMethodForOverlay renderer) {
        if (!ETF.config().getConfig().canDoEmissiveTextures()) return false;
        Identifier emissive = texture.getEmissiveIdentifierOfCurrentState();
        if (emissive != null) {
            ETFState.pushRenderLayerModifyState(false);

            VertexConsumer emissiveConsumer = provider.getBuffer(
                    ETFState.canRenderInBrightMode() ?

                            net.minecraft.client.renderer.rendertype.RenderTypes
                                    .beaconBeam(emissive, true) :
                                ETFState.shouldEmissiveUseCullingLayer() ?
                                    net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentCull(emissive) :

                            net.minecraft.client.renderer.rendertype.RenderTypes
                                    .entityTranslucent(emissive));

            ETFState.popRenderLayerModifyState();

            ETFState.startSpecialRenderOverlayPhase();
            try {
                renderer.render(emissiveConsumer, ETF.EMISSIVE_FEATURE_LIGHT_VALUE);
            } finally {
                ETFState.endSpecialRenderOverlayPhase();
            }
            return true;
        }
        return false;
    }

    public static VertexConsumer getFoilBuffer(URenderTypeToVertexConsumer multiBufferSource, Identifier location) {
        return multiBufferSource.getBuffer(RenderTypes.armorCutoutNoCullGlint(location));
    }

    public static boolean renderEnchanted(ETFTexture texture, URenderTypeToVertexConsumer provider, int light, RenderMethodForOverlay renderer) {
        // Attempt enchanted render
        Identifier enchanted = texture.getEnchantIdentifierOfCurrentState();
        if (enchanted != null) {


            ETFState.pushRenderLayerModifyState(false);
            VertexConsumer enchantedVertex =
                    getFoilBuffer(provider, enchanted);
            ETFState.popRenderLayerModifyState();

            ETFState.startSpecialRenderOverlayPhase();
            try {
                renderer.render(enchantedVertex, light);
            } finally {
                ETFState.endSpecialRenderOverlayPhase();
            }
            return true;
        }
        return false;
    }

    @Nullable
    public static Identifier addVariantNumberSuffix(@NotNull Identifier identifier, int variant) {
        var changed = ETFUtils2.res(addVariantNumberSuffix(identifier.toString(), variant));
        return identifier.equals(changed) ? null : changed;
    }

    @NotNull
    public static String addVariantNumberSuffix(String identifierString, int variant) {
        if (variant < 2) return identifierString;

        String file = identifierString.endsWith(".png") ? "png" : identifierString.substring(identifierString.lastIndexOf('.') + 1);

        if (identifierString.matches("\\D+\\d+\\." + file)) {
            return identifierString.replace("." + file, "." + variant + "." + file);
        }
        return identifierString.replace("." + file, variant + "." + file);
    }

    @Nullable
    public static Identifier replaceIdentifier(Identifier id, String regex, String replace) {
        if (id == null) return null;
        try {
            return ETFUtils2.res(id.getNamespace(), id.getPath().replaceFirst(regex, replace));
        } catch (IdentifierException idFail) {
            ETFUtils2.logError(ETF.getTextFromTranslation("config.entity_texture_features.illegal_path_recommendation").getString() + "\n" + idFail);
        } catch (Exception ignored) {}
        return null;
    }

    @Nullable
    public static String returnNameOfHighestPackFromTheseMultiple(String[] packNameList) {
        ArrayList<String> packNames = new ArrayList<>(Arrays.asList(packNameList));
        // loop through and remove the one from the lowest pack of the first 2 entries
        // this iterates over the whole array
        final ArrayList<String> knownResourcepackOrder = ETFManager.getInstance().KNOWN_RESOURCEPACK_ORDER;
        while (packNames.size() > 1) {
            packNames.remove(knownResourcepackOrder.indexOf(packNames.get(0)) >= knownResourcepackOrder.indexOf(packNames.get(1)) ? 1 : 0);
        }
        // here the array is down to 1 entry which should be the one in the highest pack
        return packNames.get(0);
    }

    @Nullable
    public static String returnNameOfHighestPackFromTheseTwo(@Nullable String pack1, @Nullable String pack2) {
        if (pack1 == null) return null;
        if (pack1.equals(pack2) || pack2 == null) return pack1;

        return ETFManager.getInstance().KNOWN_RESOURCEPACK_ORDER.indexOf(pack1) >= ETFManager.getInstance().KNOWN_RESOURCEPACK_ORDER.indexOf(pack2) ? pack1 : pack2;
    }

    public static void loadProperties(Properties properties, InputStream in) throws IOException {
        byte[] bytes = in.readAllBytes();
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            // not valid UTF-8, legacy ISO-8859-1 file
            properties.load(new ByteArrayInputStream(bytes));
            return;
        }
        // strip a UTF-8 byte order mark, otherwise it becomes part of the first key
        if (!text.isEmpty() && text.charAt(0) == 0xFEFF) text = text.substring(1);
        properties.load(new StringReader(text));
    }

    @Nullable
    public static Properties readAndReturnPropertiesElseNull(Identifier path) {
        Properties props = new Properties();
        try (InputStream in = Minecraft.getInstance().getResourceManager().getResource(path).get().open()) {
            loadProperties(props, in);
            return props;
        } catch (Exception e) {
            return null;
        }
    }

    @Nullable
    public static List<Properties> readAndReturnAllLayeredPropertiesElseNull(Identifier path) {
        List<Properties> props = new ArrayList<>();
        try {
            var resources = Minecraft.getInstance().getResourceManager().getResourceStack(path);
            for (Resource resource : resources) {
                if (resource == null) continue;
                try (InputStream in = resource.open()) {
                    Properties prop = new Properties();
                    loadProperties(prop, in);
                    if (!prop.isEmpty()) {
                        props.add(prop);
                    }
                } catch (Exception ignored) {}
            }
            return props.isEmpty() ? null : props;
        } catch (Exception e) {
            return null;
        }
    }

    public static NativeImage getNativeImageElseNull(@Nullable Identifier identifier) {

        try {
            // try catch is intended
            Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(identifier);
            if (resource.isPresent()) {
                try (InputStream in = resource.get().open()) {
                    return NativeImage.read(in);
                } catch (Exception e) {
                    return null;
                }
            } else {
                return getRegisteredNativeImageCopyElseNull(identifier);
            }
        } catch (Exception e) {
            return null;
        }
    }

    // improvements to logging by @Maximum#8760
    public static void logMessage(String obj) {
        logMessage(obj, false);
    }

    public static void logMessage(String obj, boolean inChat) {
        if (inChat) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                player.sendSystemMessage(MutableComponent.create(new PlainTextContents.LiteralContents(
                    "§a[INFO]§r [ETF]: " + obj)));
            } else {
                ETF.LOGGER.info("[ETF]: {}", obj);
            }
        } else {
            ETF.LOGGER.info("[ETF]: {}", obj);
        }
    }

    //improvements to logging by @Maximum#8760
    public static void logWarn(String obj) {
        logWarn(obj, false);
    }

    public static void logWarn(String obj, boolean inChat) {
        if (inChat) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                player.sendSystemMessage(MutableComponent.create(new PlainTextContents.LiteralContents(
                    "§e[WARN]§r [Entity Texture Features]: " + obj)).withStyle(ChatFormatting.YELLOW));
            } else {
                ETF.LOGGER.warn("[ETF]: {}", obj);
            }
        } else {
            ETF.LOGGER.warn("[ETF]: {}", obj);
        }
    }

    public static void logError(String obj) {
        logError(obj, false);
    }

    public static void logError(String obj, boolean inChat) {
        if (inChat) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                player.sendSystemMessage(MutableComponent.create(new PlainTextContents.LiteralContents(
                    "§4[ERROR]§r [Entity Texture Features]: " + obj)).withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
            } else {
                ETF.LOGGER.error("[ETF]: {}", obj);
            }
        } else {
            ETF.LOGGER.error("[ETF]: {}", obj);
        }
    }

    public static NativeImage emptyNativeImage() {
        return emptyNativeImage(64, 64);
    }

    public static NativeImage emptyNativeImage(int Width, int Height) {
        NativeImage empty = new NativeImage(Width, Height, false);
        empty.fillRect(0, 0, Width, Height, 0);
        return empty;
    }

    private static final Map<Identifier, TextureResources> REGISTERED_TEXTURES = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<Identifier, NativeImage> REGISTERED_IMAGES = new java.util.concurrent.ConcurrentHashMap<>();
    
    // used to keep pixels of textures vanilla registers itself, such as downloaded player skins
    public static void keepNativeImageCopy(Identifier identifier, NativeImage image) {
        NativeImage copy = new NativeImage(image.getWidth(), image.getHeight(), false);
        copy.copyFrom(image);
        NativeImage old = REGISTERED_IMAGES.put(identifier, copy);
        if (old != null) old.close();
    }
    
    public static boolean hasRegisteredNativeImage(@Nullable Identifier identifier) {
        return identifier != null && REGISTERED_IMAGES.containsKey(identifier);
    }
    
    public static @Nullable NativeImage getRegisteredNativeImageCopyElseNull(@Nullable Identifier identifier) {
        NativeImage image = REGISTERED_IMAGES.get(identifier);
        if (image == null) return null;
        NativeImage copy = new NativeImage(image.getWidth(), image.getHeight(), false);
        copy.copyFrom(image);
        return copy;
    }
    
    /**
     * Reads a registered texture's pixels back off the GPU, for textures ETF has no CPU copy of
     * (e.g. skins registered by other mods without going through vanilla's skin downloader).
     * <p>
     * Copying a texture into a buffer needs {@link GpuTexture#USAGE_COPY_SRC}, which vanilla's
     * {@link TextureResources#from2dImage} does not set. Such textures are first blitted into a temporary
     * copyable texture of the same size, sampling them like any other bound texture, then read back from that.
     * <p>
     * The read back image holds the texture exactly as it was uploaded, so any processing the registering code did
     * (e.g. vanilla's legacy skin conversion and alpha stripping) has already been applied.
     * <p>
     * Must be called on the render thread. The future completes on the render thread once the GPU has finished the
     * copy, usually within a frame or two, and the caller owns the returned image.
     */
    public static CompletableFuture<NativeImage> readTextureFromGpu(Identifier identifier) {
        RenderSystem.assertOnRenderThread();
        GpuTexture blitTexture = null;
        GpuTextureView blitTextureView = null;
        GpuBuffer buffer = null;
        try {
            GpuTextureView sourceView = Minecraft.getInstance().getTextureManager().getTexture(identifier).textureView();
            GpuTexture source = sourceView.texture();
            int sourceMip = sourceView.baseMipLevel();
            int width = source.getWidth(sourceMip);
            int height = source.getHeight(sourceMip);
    
            GpuDevice device = RenderSystem.getDevice();
            CommandEncoder encoder = device.createCommandEncoder();
    
            GpuTexture readTexture;
            int readMip;
            if ((source.usage() & GpuTexture.USAGE_COPY_SRC) != 0
                    && source.getFormat() == GpuFormat.RGBA8_UNORM
                    && source.getDepthOrLayers() == 1) {
                readTexture = source;
                readMip = sourceMip;
            } else {
                blitTexture = device.createTexture(() -> "ETF read back " + identifier,
                        GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_SRC,
                        GpuFormat.RGBA8_UNORM, width, height, 1, 1);
                blitTextureView = device.createTextureView(blitTexture);
                // a plain full screen copy, unblended and writing alpha, with matching sizes and nearest sampling each
                // output pixel takes exactly its source texel
                try (RenderPass pass = encoder.createRenderPass(() -> "ETF read back " + identifier, RenderPassLayouts.COLOR_ONLY, blitTextureView)) {
                    pass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.TRACY_BLIT, pass.activeSubpass()));
                    RenderSystem.bindDefaultUniforms(pass);
                    pass.setUniform("InSampler", sourceView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                    pass.draw(3, 1, 0, 0);
                }
                readTexture = blitTexture;
                readMip = 0;
            }
    
            int blockSize = readTexture.getFormat().blockSize();
            buffer = device.createBuffer(() -> "ETF read back " + identifier,
                    GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) width * height * blockSize);
            encoder.copyTextureToBuffer(readTexture, buffer, 0L, readMip);
    
            CompletableFuture<NativeImage> result = new CompletableFuture<>();
            final GpuBuffer finalBuffer = buffer;
            final GpuTexture finalBlitTexture = blitTexture;
            final GpuTextureView finalBlitTextureView = blitTextureView;
            RenderSystem.queueFencedTask(() -> {
                NativeImage image = null;
                try (GpuBufferSlice.MappedView read = finalBuffer.map(true, false)) {
                    image = new NativeImage(width, height, false);
                    for (int y = 0; y < height; y++) {
                        for (int x = 0; x < width; x++) {
                            image.setPixelABGR(x, y, read.data().getInt((x + y * width) * blockSize));
                        }
                    }
                    result.complete(image);
                } catch (Throwable e) {
                    if (image != null) image.close();
                    result.completeExceptionally(e);
                } finally {
                    closeReadBackResources(finalBuffer, finalBlitTextureView, finalBlitTexture);
                }
            });
            return result;
        } catch (Throwable e) {
            closeReadBackResources(buffer, blitTextureView, blitTexture);
            return CompletableFuture.failedFuture(e);
        }
    }
    
    private static void closeReadBackResources(@Nullable GpuBuffer buffer, @Nullable GpuTextureView view, @Nullable GpuTexture texture) {
        if (buffer != null) buffer.close();
        if (view != null) view.close();
        if (texture != null) texture.close();
    }

    public static boolean registerNativeImageToIdentifier(NativeImage image, Identifier identifier) {
        if (image == null || identifier == null) {
            logError("registering native image failed: " + image + ", " + identifier);
            return false;
        }
        try {
            Minecraft.getInstance().execute(() -> {
                try {
                    NativeImage closableImage = new NativeImage(image.getWidth(), image.getHeight(), true);
                    closableImage.copyFrom(image);

                    // 26.4+ textures no longer keep their pixels on the CPU, so ETF keeps its own copy for read back
                    // and owns the GPU resources it registers, closing them when replaced
                    TextureResources gpuTexture = TextureResources.from2dImage(identifier::toString, closableImage);
                    Minecraft.getInstance().getTextureManager().registerProvider(identifier, new ExternalTextureProvider(gpuTexture));
                    TextureResources oldGpuTexture = REGISTERED_TEXTURES.put(identifier, gpuTexture);
                    if (oldGpuTexture != null) oldGpuTexture.close();
                    NativeImage oldImage = REGISTERED_IMAGES.put(identifier, closableImage);
                    if (oldImage != null) oldImage.close();
                } catch (Exception e) {
                    logError("registering native image failed (inner): " + e);
                }
            });

            return true;
        } catch (Exception e) {
            logError("registering native image failed: " + e);
            return false;
        }

    }

    public static void checkModCompatibility() {
        for (ETFConfigWarning warning :
                ETFConfigWarnings.getRegisteredWarnings()) {
            warning.testWarningAndApplyFixIfEnabled();
        }
    }


    public interface RenderMethodForOverlay {
        void render(VertexConsumer consumer, int light);
    }

}
