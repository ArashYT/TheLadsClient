package com.thelads.core.v1_21_11.pvp;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.thelads.core.client.CustomSky;
import com.thelads.core.config.ModuleManager;
import com.thelads.core.modules.CustomSkyModule;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Custom Skies on 26.x: the resource packs' OptiFine sky layers (client.CustomSky), loaded (textures included) on every resource
 * reload and drawn in the sky's render pass over the sky colour and sunrise, before the sun, moon and stars (CustomSkyMixin12111), turned
 * with the sun. One pipeline per blend mode on vanilla's position_tex_color shader, the brightness as its colour modulator; Stands aside while an Iris shader pack renders the world (it draws its own sky).
 */
public final class CustomSky12111 {
    private static final boolean IRIS = FabricLoader.getInstance().isModLoaded("iris");
    private static final RenderPipeline[] PIPELINES = new RenderPipeline[CustomSky.Blend.values().length];
    private static final Matrix4f MATRIX = new Matrix4f();
    private static final Vector4f COLOR = new Vector4f();
    private static final float[] RGBA = new float[4];
    private static volatile List<CustomSky.Layer> layers = List.of();
    private static volatile Identifier[] textures = new Identifier[0];
    private static GpuBuffer cube;
    private static CustomSkyModule module;

    static {
        for (CustomSky.Blend blend : CustomSky.Blend.values()) {
            PIPELINES[blend.ordinal()] = RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("theladscore", "pipeline/custom_sky_" + blend.name().toLowerCase(Locale.ROOT)))
                .withUniform("Projection", UniformType.UNIFORM_BUFFER)
                .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                .withVertexShader("core/position_tex_color")
                .withFragmentShader("core/position_tex_color")
                .withSampler("Sampler0")
                .withBlend(new BlendFunction(source(blend.source), destination(blend.destination)))
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false)
                .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS)
                .build();
        }
    }

    private CustomSky12111() {}

    static void register() {
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloader(Identifier.fromNamespaceAndPath("theladscore", "custom_sky"),
            (ResourceManagerReloadListener) CustomSky12111::load);
    }

    private static SourceFactor source(int gl) {
        return switch (gl) {
            case 0 -> SourceFactor.ZERO;
            case 1 -> SourceFactor.ONE;
            case 0x300 -> SourceFactor.SRC_COLOR;
            case 0x301 -> SourceFactor.ONE_MINUS_SRC_COLOR;
            case 0x302 -> SourceFactor.SRC_ALPHA;
            case 0x303 -> SourceFactor.ONE_MINUS_SRC_ALPHA;
            case 0x306 -> SourceFactor.DST_COLOR;
            case 0x307 -> SourceFactor.ONE_MINUS_DST_COLOR;
            default -> throw new IllegalArgumentException("blend factor " + gl);
        };
    }

    private static DestFactor destination(int gl) {
        return switch (gl) {
            case 0 -> DestFactor.ZERO;
            case 1 -> DestFactor.ONE;
            case 0x300 -> DestFactor.SRC_COLOR;
            case 0x301 -> DestFactor.ONE_MINUS_SRC_COLOR;
            case 0x302 -> DestFactor.SRC_ALPHA;
            case 0x303 -> DestFactor.ONE_MINUS_SRC_ALPHA;
            case 0x306 -> DestFactor.DST_COLOR;
            case 0x307 -> DestFactor.ONE_MINUS_DST_COLOR;
            default -> throw new IllegalArgumentException("blend factor " + gl);
        };
    }

    /** Resource reload, on the render thread: the layers, their textures (loaded here, outside any render pass) and the cube. */
    private static void load(ResourceManager resources) {
        List<CustomSky.Layer> found = CustomSky.load(name -> read(resources, name), name -> {
            Identifier id = Identifier.tryParse(name);
            return id != null && resources.getResource(id).isPresent();
        });
        Identifier[] ids = new Identifier[found.size()];
        var textureManager = Minecraft.getInstance().getTextureManager();
        for (int i = 0; i < ids.length; i++) {
            ids[i] = Identifier.parse(found.get(i).texture);
            textureManager.getTexture(ids[i]);
        }
        if (!found.isEmpty() && cube == null) buildCube();
        textures = ids;
        layers = found;
    }

    private static String read(ResourceManager resources, String name) {
        Identifier id = Identifier.tryParse(name);
        if (id == null || resources.getResource(id).isEmpty()) return null;
        try (BufferedReader reader = resources.openAsReader(id)) {
            return reader.lines().collect(Collectors.joining("\n"));
        } catch (IOException unreadable) {
            return null;
        }
    }

    private static void buildCube() {
        float[] faces = CustomSky.FACES;
        try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(faces.length / 5 * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize())) {
            BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int v = 0; v < faces.length; v += 5) builder.addVertex(faces[v], faces[v + 1], faces[v + 2]).setUv(faces[v + 3], faces[v + 4]).setColor(-1);
            try (MeshData mesh = builder.buildOrThrow()) {
                cube = RenderSystem.getDevice().createBuffer(() -> "Lads custom sky", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, mesh.vertexBuffer());
            }
        }
    }

    /** Just before SkyRenderer.renderSunMoonAndStars, in a pass of its own on the main target (as vanilla draws the sky bodies): {@code sunAngle} is the sun's turn in radians. */
    public static void render(float sunAngle) {
        List<CustomSky.Layer> sky = layers;
        if (sky.isEmpty() || cube == null) return;
        if (module == null) module = (CustomSkyModule) ModuleManager.getInstance().getModule(CustomSkyModule.NAME);
        ClientLevel level = Minecraft.getInstance().level;
        if (!module.isEnabled() || level == null || level.dimension() != Level.OVERWORLD
            || IRIS && net.irisshaders.iris.api.v0.IrisApi.getInstance().isShaderPackInUse()) return;
        Identifier[] ids = textures;
        float celestial = (float) (sunAngle / (2 * Math.PI)), rain = level.getRainLevel(1), thunder = level.getThunderLevel(1);
        long time = level.getDayTime();
        var indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        var textureManager = Minecraft.getInstance().getTextureManager();
        for (int i = 0; i < sky.size() && i < ids.length; i++) {
            CustomSky.Layer layer = sky.get(i);
            float brightness = layer.brightness(time, rain, thunder);
            if (brightness < 1e-4F) continue;
            layer.blend.color(brightness, RGBA);
            MATRIX.set(RenderSystem.getModelViewStack()).rotateY((float) (-Math.PI / 2));
            if (layer.rotate) MATRIX.rotate((float) Math.toRadians(layer.angle(celestial)), layer.axisX, layer.axisY, layer.axisZ);
            GpuBufferSlice transform = RenderSystem.getDynamicUniforms().writeTransform(MATRIX,
                COLOR.set(RGBA[0], RGBA[1], RGBA[2], RGBA[3]), new Vector3f(), new Matrix4f());
            AbstractTexture texture = textureManager.getTexture(ids[i]);
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Lads custom sky",
                    Minecraft.getInstance().getMainRenderTarget().getColorTextureView(), OptionalInt.empty())) {
                pass.setPipeline(PIPELINES[layer.blend.ordinal()]);
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("DynamicTransforms", transform);
                pass.bindTexture("Sampler0", texture.getTextureView(), texture.getSampler());
                pass.setVertexBuffer(0, cube);
                pass.setIndexBuffer(indices.getBuffer(36), indices.type());
                pass.drawIndexed(0, 0, 36, 1);
            }
        }
    }
}
