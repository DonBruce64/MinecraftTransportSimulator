package mcinterface1211;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import javax.imageio.ImageIO;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;

import minecrafttransportsimulator.baseclasses.Point3D;
import minecrafttransportsimulator.baseclasses.TransformationMatrix;
import minecrafttransportsimulator.entities.components.AEntityC_Renderable;
import minecrafttransportsimulator.guis.components.AGUIBase;
import minecrafttransportsimulator.guis.components.GUIComponentItem;
import minecrafttransportsimulator.mcinterface.AWrapperWorld;
import minecrafttransportsimulator.mcinterface.IInterfaceDynamicLightingGL;
import minecrafttransportsimulator.mcinterface.IInterfaceRender;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.rendering.GIFParser.GIFImageFrame;
import minecrafttransportsimulator.rendering.GIFParser.ParsedGIF;
import minecrafttransportsimulator.rendering.RenderableData;
import minecrafttransportsimulator.rendering.dynamiclight.DynamicLightBlockShapes;
import minecrafttransportsimulator.rendering.dynamiclight.DynamicLightFrustum;
import minecrafttransportsimulator.rendering.dynamiclight.DynamicLightShadowAtlas;
import minecrafttransportsimulator.rendering.dynamiclight.DynamicLightSystem;
import minecrafttransportsimulator.rendering.dynamiclight.DynamicLightVoxelWindow;
import minecrafttransportsimulator.systems.ConfigSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Interface for the various MC rendering engines.  This class has functions for
 * binding textures, changing lightmap statuses, etc.
 *
 * @author don_bruce
 */
public class InterfaceRender implements IInterfaceRender {
    private static final Map<String, ResourceLocation> onlineTextures = new HashMap<>();
    private static final Map<String, ParsedGIF> animatedGIFs = new HashMap<>();
    private static final Map<ParsedGIF, Map<GIFImageFrame, ResourceLocation>> animatedGIFFrames = new LinkedHashMap<>();

    private static final List<GUIComponentItem> stacksToRender = new ArrayList<>();

    private static final ConcurrentHashMap<String, RenderType> renderTypes = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<RenderableData, BufferData> buffers = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<RenderType, List<RenderData>> queuedRenders = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<RenderType, Integer> renderTypeOrders = new ConcurrentHashMap<>();
    private static final ConcurrentLinkedQueue<BufferData> removedRenders = new ConcurrentLinkedQueue<>();
    private static final RenderStateShard.TexturingStateShard TRANSPARENT_BORDER_TEXTURING = new RenderStateShard.TexturingStateShard("mts_transparent_texture_border", InterfaceRender::setTransparentTextureBorder, InterfaceRender::restoreTextureWrapping);
    private static int priorTextureWrapS;
    private static int priorTextureWrapT;

    /**Cache for resolved TextureStateShards to avoid repeated classpath lookups via getPackResource().*/
    private static final ConcurrentHashMap<String, RenderStateShard.TextureStateShard> textureStateCache = new ConcurrentHashMap<>();

    private static final String WHITE_TEXTURE_NAME = "mts:textures/rendering/light.png";

    @SuppressWarnings("deprecation")
    private static final ResourceLocation BLOCK_TEXTURE_LOCATION = TextureAtlas.LOCATION_BLOCKS;
    private static RenderStateShard.TextureStateShard MISSING_STATE;
    private static RenderStateShard.TextureStateShard BLOCK_STATE;
    public static PoseStack matrixStack;
    public static Matrix4f projectionMatrix;
    public static Matrix4f viewMatrix;
    public static MultiBufferSource renderBuffer;
    public static Point3D renderCameraOffset = new Point3D();
    private static boolean renderingGUI;
    static boolean renderingParticles;
    private static boolean shaderPackActive;
    private static boolean collectEmissiveVertices;
    private static final LinkedHashMap<RenderType, ByteBufferBuilder> emissiveBuffers = new LinkedHashMap<>();
    private static final MultiBufferSource.BufferSource emissiveBufferSource = MultiBufferSource.immediateWithBuffers(emissiveBuffers, new ByteBufferBuilder(256));

    private static ShaderInstance entityLightsShader;
    private static ShaderInstance entityCutoutNoshadowsShader;

    public static void onIVRegisterShadersEvent(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), ResourceLocation.fromNamespaceAndPath(InterfaceLoader.MODID, "mts_entity_lights"), DefaultVertexFormat.NEW_ENTITY), (createdShader) -> entityLightsShader = createdShader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), ResourceLocation.fromNamespaceAndPath(InterfaceLoader.MODID, "mts_entity_cutout_noshadows"), DefaultVertexFormat.NEW_ENTITY), (createdShader) -> entityCutoutNoshadowsShader = createdShader);
        } catch (IOException e) {
            InterfaceManager.coreInterface.logError("COULD NOT LOAD SHADER FOR LIGHTS!  THIS WILL END BADLY FOR RENDERING!");
            e.printStackTrace();
        }
    }

    /**
     * Event that's called to setup the client.  We register our render wrapper
     * class here.
     */
    public static void onIVRegisterRenderersEvent(RegisterRenderers event) {
        //Register the global entity rendering class.
        event.registerEntityRenderer(BuilderEntityRenderForwarder.E_TYPE4.get(), manager -> new EntityRenderer<BuilderEntityRenderForwarder>(manager) {
            @Override
            public ResourceLocation getTextureLocation(BuilderEntityRenderForwarder builder) {
                return null;
            }

            @Override
            public boolean shouldRender(BuilderEntityRenderForwarder builder, Frustum camera, double camX, double camY, double camZ) {
                //Always render the forwarder, no matter where the camera is.
                return true;
            }

            @Override
            public void render(BuilderEntityRenderForwarder builder, float entityYaw, float partialTicks, PoseStack stack, MultiBufferSource buffer, int packedLight) {
                if (builder.playerFollowing == Minecraft.getInstance().player && !ConfigSystem.settings.general.forceRenderLastSolid.value) {
                    //Set camera offset point for later.
                    renderCameraOffset.set(Mth.lerp(partialTicks, builder.xOld, builder.getX()), Mth.lerp(partialTicks, builder.yOld, builder.getY()), Mth.lerp(partialTicks, builder.zOld, builder.getZ()));

                    //Set the stack variables and render.
                    matrixStack = stack;
                    renderBuffer = buffer;
                    doRenderCall(false, partialTicks);
                }
            }
        });

        //Register blank classes for the other builders.
        //If we don't, the game crashes when trying to render them.
        event.registerEntityRenderer(BuilderEntityExisting.E_TYPE2.get(), manager -> new BlankRender<BuilderEntityExisting>(manager));
        event.registerEntityRenderer(BuilderEntityLinkedSeat.E_TYPE3.get(), manager -> new BlankRender<BuilderEntityLinkedSeat>(manager));
    }

    @Override
    public float[] getBlockBreakTexture(AWrapperWorld world, Point3D position) {
        //Get normal model.
        BlockPos pos = BlockPos.containing(position.x, position.y, position.z);
        BlockState state = ((WrapperWorld) world).world.getBlockState(pos);
        TextureAtlasSprite sprite = Minecraft.getInstance().getBlockRenderer().getBlockModelShaper().getTexture(state, ((WrapperWorld) world).world, pos);
        return new float[] { sprite.getU0(), sprite.getU1(), sprite.getV0(), sprite.getV1() };
    }

    @Override
    public float[] getDefaultBlockTexture(String name) {
        TextureAtlasSprite sprite = Minecraft.getInstance().getBlockRenderer().getBlockModelShaper().getModelManager().getAtlas(BLOCK_TEXTURE_LOCATION).getSprite(ResourceLocation.parse(name.replace(":", ":blocks/")));
        return new float[] { sprite.getU0(), sprite.getU1(), sprite.getV0(), sprite.getV1() };
    }

    @Override
    public String getDefaultFontTextureFolder() {
        return "/assets/mts/textures/mcfont";
    }

    @Override
    public InputStream getTextureStream(String name) {
        try {
            String domain = name.substring("/assets/".length(), name.indexOf("/", "/assets/".length()));
            String location = name.substring("/assets/".length() + domain.length() + 1);
            return Minecraft.getInstance().getResourceManager().getResource(ResourceLocation.fromNamespaceAndPath(domain, location)).get().open();
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public void renderItemModel(GUIComponentItem component) {
        stacksToRender.add(component);
    }
    
    @Override
    public void renderVertices(RenderableData data, boolean changedSinceLastRender) {
        if (renderingParticles && WrapperParticle.queueTranslucent(data)) {
            return;
        }
        matrixStack.pushPose();
        Matrix4f matrix4f = convertMatrix4f(data.transform);
        Matrix3f matrix3f = new Matrix3f(matrix4f);
        PoseStack.Pose stackEntry = matrixStack.last();
        stackEntry.pose().mul(matrix4f);

        if (data.vertexObject.isLines) {
            stackEntry.normal().mul(matrix3f);
            VertexConsumer buffer = renderBuffer.getBuffer(RenderType.lines());
            while (data.vertexObject.vertices.hasRemaining()) {
                //Read both endpoints of the line segment to compute the direction normal.
                //RenderType.lines() uses the normal to determine screen-space line expansion,
                //so it must be the normalized direction of each line segment, not a fixed value.
                float x1 = data.vertexObject.vertices.get();
                float y1 = data.vertexObject.vertices.get();
                float z1 = data.vertexObject.vertices.get();
                float x2 = data.vertexObject.vertices.get();
                float y2 = data.vertexObject.vertices.get();
                float z2 = data.vertexObject.vertices.get();
                float dx = x2 - x1;
                float dy = y2 - y1;
                float dz = z2 - z1;
                float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (len > 0.0F) {
                    dx /= len;
                    dy /= len;
                    dz /= len;
                }
                buffer.addVertex(stackEntry.pose(), x1, y1, z1)
                    .setColor(data.color.red, data.color.green, data.color.blue, data.alpha)
                    .setNormal(stackEntry, dx, dy, dz);
                buffer.addVertex(stackEntry.pose(), x2, y2, z2)
                    .setColor(data.color.red, data.color.green, data.color.blue, data.alpha)
                    .setNormal(stackEntry, dx, dy, dz);
            }
            //Rewind buffer for next read.
            data.vertexObject.vertices.rewind();
        } else {
            boolean useShaderPack = shaderPackActive && !renderingGUI;
            int packedLight = data.lightingMode.disableWorldLighting ? LightTexture.FULL_BRIGHT : data.worldLightValue;
            String typeID = (renderingGUI ? "gui|" : renderingParticles ? "particle|" : "entity|") + data.texture + "|" + data.isTranslucent + "|" + data.lightingMode + "|" + data.enableBrightBlending + "|" + data.writeDepth + "|" + data.textureClampToTransparent + "|" + data.renderingOrder + "|" + useShaderPack;
            boolean replayEmissive = collectEmissiveVertices && !renderingParticles && !renderingGUI && data.lightingMode.disableWorldLighting && !data.isTranslucent && !data.enableBrightBlending;
            if (replayEmissive) {
                //Keep the solid depth in the shader pack and draw the emissive color before IV's transparent layers.
                RenderType emissiveType = renderTypes.computeIfAbsent(typeID + "|emissive", k -> CustomRenderType.createEmissive(data));
                emissiveBuffers.computeIfAbsent(emissiveType, k -> new ByteBufferBuilder(256));
                stackEntry.normal().mul(matrix3f);
                streamVertices(data, packedLight, stackEntry, emissiveBufferSource.getBuffer(emissiveType));
            }
            final RenderType renderType;
            if (data.vertexObject.cacheVertices && !renderingGUI && !renderingParticles && ConfigSystem.client.renderingSettings.renderingMode.value != 2) {
            	//Get the render type and data buffer for this entity.
                renderType = renderTypes.computeIfAbsent(typeID, k -> CustomRenderType.create("mts_entity", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.TRIANGLES, 2097152, true, data.isTranslucent, CustomRenderType.createForObject(data, useShaderPack).createCompositeState(false)));
                renderTypeOrders.put(renderType, data.renderingOrder);
                BufferData bufferData = buffers.computeIfAbsent(data, k -> new BufferData(renderType, data));
            
                //Shader packs extend entity vertices.  Rebuild when toggling packs changes
                //the layout, but keep the cache across main and shadow passes of one pack.
                VertexFormat shaderFormat = getShader(data.lightingMode.disableTextureShadows, data.lightingMode.disableWorldLighting, data.isTranslucent || data.enableBrightBlending, data.writeDepth, false, useShaderPack).getVertexFormat();
                if (changedSinceLastRender || bufferData.shaderFormat != shaderFormat || shaderPackActive != bufferData.shaderPackActive) {
                    bufferData.isReady = false;
                }
                if (!bufferData.isReady) {
                    bufferData.radius = 0;
                    BufferBuilder tempBuilder = new BufferBuilder(bufferData.byteBufferBuilder, VertexFormat.Mode.TRIANGLES, renderType.format());
                    while (data.vertexObject.vertices.hasRemaining()) {
                        //Need to parse these out first since our order differs.
                        float normalX = data.vertexObject.vertices.get();
                        float normalY = data.vertexObject.vertices.get();
                        float normalZ = data.vertexObject.vertices.get();
                        float texU = data.vertexObject.vertices.get() * data.textureScaleU + data.textureOffsetU;
                        float texV = data.vertexObject.vertices.get() * data.textureScaleV + data.textureOffsetV;
                        float posX = data.vertexObject.vertices.get();
                        float posY = data.vertexObject.vertices.get();
                        float posZ = data.vertexObject.vertices.get();
                        bufferData.radius = Math.max(bufferData.radius, posX * posX + posY * posY + posZ * posZ);
                        tempBuilder.addVertex(posX, posY, posZ).setColor(data.color.red, data.color.green, data.color.blue, data.alpha).setUv(texU, texV).setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(normalX, normalY, normalZ);
                    }
                    bufferData.isReady = true;
                    bufferData.shaderPackActive = shaderPackActive;
                    bufferData.radius = (float) Math.sqrt(bufferData.radius);
                    bufferData.buffer.bind();
                    bufferData.buffer.upload(tempBuilder.buildOrThrow());
                    bufferData.shaderFormat = shaderFormat;
                    data.vertexObject.vertices.rewind();
                    VertexBuffer.unbind();
                }
            
                //Add this buffer to the list to render later.
                List<RenderData> renders = queuedRenders.get(renderType);
                if (renders == null) {
                    renders = new ArrayList<>();
                    queuedRenders.put(renderType, renders);
                }
                renders.add(new RenderData(stackEntry.pose(), bufferData));
            } else {
                if (!replayEmissive) {
                    stackEntry.normal().mul(matrix3f);
                }
                //MC only sorts quads.  WrapperParticle orders translucent particle triangles before submission.
                renderType = renderTypes.computeIfAbsent(typeID, k -> CustomRenderType.create("mts_entity_" + typeID, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.TRIANGLES, 2097152, true, false, CustomRenderType.createForObject(data, useShaderPack).createCompositeState(false)));
                VertexConsumer buffer = renderBuffer.getBuffer(renderType);
                streamVertices(data, packedLight, stackEntry, buffer);
                if (data.vertexObject.cacheVertices && !renderingGUI && DynamicLightShadowAtlas.isCapturing()) {
                    int shadowTexture = InterfaceDynamicLightingGL.shadowTexture(renderType);
                    if (shadowTexture >= 0) {
                        DynamicLightShadowAtlas.captureVertices(data.vertexObject.vertices, new Matrix4f(RenderSystem.getModelViewMatrix()).mul(stackEntry.pose()).get(dynamicLightPose), shadowTexture);
                    }
                }
            }
        }
        matrixStack.popPose();
    }

    private static void streamVertices(RenderableData data, int packedLight, PoseStack.Pose stackEntry, VertexConsumer buffer) {
        while (data.vertexObject.vertices.hasRemaining()) {
            //Need to parse these out first since our order differs.
            float normalX = data.vertexObject.vertices.get();
            float normalY = data.vertexObject.vertices.get();
            float normalZ = data.vertexObject.vertices.get();
            float texU = data.vertexObject.vertices.get() * data.textureScaleU + data.textureOffsetU;
            float texV = data.vertexObject.vertices.get() * data.textureScaleV + data.textureOffsetV;
            float posX = data.vertexObject.vertices.get();
            float posY = data.vertexObject.vertices.get();
            float posZ = data.vertexObject.vertices.get();
            buffer.addVertex(stackEntry.pose(), posX, posY, posZ)
                .setColor(data.color.red, data.color.green, data.color.blue, data.alpha)
                .setUv(texU, texV)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(packedLight)
                .setNormal(stackEntry, normalX, normalY, normalZ);
        }
        //Rewind buffer for next read.
        data.vertexObject.vertices.rewind();
    }

    public static void doRenderCall(boolean blendingEnabled, float partialTicks) {
        if (blendingEnabled) {
            emissiveBufferSource.endBatch();
        }
        collectEmissiveVertices = shaderPackActive && !blendingEnabled && !DynamicLightSystem.isShaderShadowPass();
        AWrapperWorld world = InterfaceManager.clientInterface.getClientWorld();
        ConcurrentLinkedQueue<AEntityC_Renderable> allEntities = world.renderableEntities;
        if (allEntities != null) {
            world.beginProfiling("MTSRendering_Setup", true);
            boolean captureBodies = !blendingEnabled && DynamicLightSystem.getMode() == DynamicLightSystem.Mode.DEFERRED && ConfigSystem.client.renderingSettings.DynL_shadows.value;

            //NOTE: this operation occurs on a ConcurrentLinkedQueue.  Therefore, updates will
            //not occur one after another.  Sanitize your inputs!
            //The Slow mode draws its vertices here, without buffers: dynamic light shadows copy them as they go.
            DynamicLightShadowAtlas.setCapturing(captureBodies && ConfigSystem.client.renderingSettings.renderingMode.value == 2);
            for (AEntityC_Renderable entity : allEntities) {
                matrixStack.pushPose();
                matrixStack.translate(entity.position.x - renderCameraOffset.x, entity.position.y - renderCameraOffset.y, entity.position.z - renderCameraOffset.z);
                entity.render(blendingEnabled, partialTicks);
                matrixStack.popPose();
            }
            collectEmissiveVertices = false;
            DynamicLightShadowAtlas.setCapturing(false);

            //Now do the actual render.  The solid pass's buffers are also the bodies dynamic light shadows draw.
            if (!queuedRenders.isEmpty()) {
                world.beginProfiling("MTSRendering_Batch", false);
                DynamicLightShadowAtlas.setCapturing(captureBodies);
                renderBuffers(partialTicks, blendingEnabled);
                DynamicLightShadowAtlas.setCapturing(false);
                world.endProfiling();
            }
        }
    }

    /**
     * Draws the queued cached buffers.  Removed buffers are closed only after the blended pass, since the dynamic
     * light shadows between the passes may still draw a buffer captured in the solid pass.
     */
    private static void renderBuffers(float partialTicks, boolean closeRemoved) {
        //Call order is CRITICAL and will lead to random JME faults with no stacktrace if modified!
        List<Entry<RenderType, List<RenderData>>> orderedRenderEntries = new ArrayList<>(queuedRenders.entrySet());
        orderedRenderEntries.sort((entry1, entry2) -> Integer.compare(renderTypeOrders.getOrDefault(entry1.getKey(), 0), renderTypeOrders.getOrDefault(entry2.getKey(), 0)));
        for (Entry<RenderType, List<RenderData>> renderEntry : orderedRenderEntries) {
            RenderType renderType = renderEntry.getKey();
            List<RenderData> datas = renderEntry.getValue();
            //The texture its bodies cast dynamic light shadows through, -1 for none.
            int shadowTexture = DynamicLightShadowAtlas.isCapturing() && !datas.isEmpty() ? InterfaceDynamicLightingGL.shadowTexture(renderType) : -1;
            if (!datas.isEmpty() && ConfigSystem.client.renderingSettings.renderingMode.value == 0) {
                //Setup common render states.
                renderType.setupRenderState();

                //Shader is set now, get it and set values.
                ShaderInstance shaderInstance = RenderSystem.getShader();
                for (int k = 0; k < 12; ++k) {
                    int i = RenderSystem.getShaderTexture(k);
                    shaderInstance.setSampler("Sampler" + k, i);
                }
                if (shaderInstance.PROJECTION_MATRIX != null) {
                    shaderInstance.PROJECTION_MATRIX.set(projectionMatrix);
                }
                if (shaderInstance.COLOR_MODULATOR != null) {
                    shaderInstance.COLOR_MODULATOR.set(RenderSystem.getShaderColor());
                }
                if (shaderInstance.FOG_START != null) {
                    shaderInstance.FOG_START.set(RenderSystem.getShaderFogStart());
                }
                if (shaderInstance.FOG_END != null) {
                    shaderInstance.FOG_END.set(RenderSystem.getShaderFogEnd());
                }
                if (shaderInstance.FOG_COLOR != null) {
                    shaderInstance.FOG_COLOR.set(RenderSystem.getShaderFogColor());
                }
                if (shaderInstance.FOG_SHAPE != null) {
                    shaderInstance.FOG_SHAPE.set(RenderSystem.getShaderFogShape().getIndex());
                }
                RenderSystem.setupShaderLights(shaderInstance);

                //Now render vertices, setting only the states required each render.
                for (RenderData data : datas) {
                    //In 1.21+, the view matrix is in RenderSystem's model-view stack, not in our PoseStack.
                    //We need to combine it with our model matrix for the shader.
                    Matrix4f combinedMatrix = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(data.matrix);
                    if (shaderInstance.MODEL_VIEW_MATRIX != null) {
                        shaderInstance.MODEL_VIEW_MATRIX.set(combinedMatrix);
                    }
                    shaderInstance.apply();
                    data.bufferData.buffer.bind();
                    data.bufferData.buffer.draw();
                    if (shadowTexture >= 0) {
                        DynamicLightShadowAtlas.captureBody(data.bufferData.buffer, combinedMatrix.get(dynamicLightPose), data.bufferData.radius, shadowTexture);
                    }
                }
                VertexBuffer.unbind();
                shaderInstance.clear();
                renderType.clearRenderState();
                datas.clear();
            }

            if (!datas.isEmpty()) {
                renderType.setupRenderState();
                for (RenderData data : datas) {
                    //In 1.21+, drawWithShader sets MODEL_VIEW_MATRIX from the passed matrix,
                    //but the view matrix lives in RenderSystem's model-view stack.
                    //We must combine them, just like mode 0 does.
                    Matrix4f combinedMatrix = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(data.matrix);
                    data.bufferData.buffer.bind();
                    data.bufferData.buffer.drawWithShader(combinedMatrix, projectionMatrix, RenderSystem.getShader());
                    if (shadowTexture >= 0) {
                        DynamicLightShadowAtlas.captureBody(data.bufferData.buffer, combinedMatrix.get(dynamicLightPose), data.bufferData.radius, shadowTexture);
                    }
                }
                VertexBuffer.unbind();
                renderType.clearRenderState();
                datas.clear();
            }
        }

        if (closeRemoved && !removedRenders.isEmpty()) {
            removedRenders.forEach(render -> render.close());
            removedRenders.clear();
        }
    }

    private static ShaderInstance getShader(boolean noShadows, boolean fullBright, boolean translucent, boolean writeDepth, boolean particles, boolean useShaderPack) {
        if (useShaderPack) {
            //Keep solid geometry and depth-writing instruments in the pack's entity pass.
            //Particles and translucent effects retain their own emissive and blend handling.
            if (!particles && (!translucent || writeDepth)) {
                return translucent ? GameRenderer.getRendertypeEntityTranslucentShader() : GameRenderer.getRendertypeEntityCutoutShader();
            }
            ShaderInstance shader;
            //Depth-writing translucent surfaces use alpha blending with shader packs, even when lit.
            if (noShadows && fullBright && !(translucent && writeDepth)) {
                shader = translucent ? GameRenderer.getRendertypeEntityTranslucentEmissiveShader() : GameRenderer.getRendertypeEyesShader();
            } else if (translucent) {
                //Shader packs give translucent geometry its own fog and compositing pass.
                shader = GameRenderer.getRendertypeEntityTranslucentShader();
            } else {
                shader = noShadows ? GameRenderer.getRendertypeEnergySwirlShader() : GameRenderer.getRendertypeEntityCutoutShader();
            }
            //Iris/Oculus provide replacement ShaderInstance subclasses and suppress
            //ordinary custom shaders.  Vanilla retains the MTS lighting and alpha cutoff.
            if (shader.getClass() != ShaderInstance.class) {
                return shader;
            }
        }
        //A transparent texel must be discarded before it can write depth.
        return noShadows ? (fullBright ? entityLightsShader : entityCutoutNoshadowsShader) : (translucent && !writeDepth ? GameRenderer.getRendertypeEntitySolidShader() : GameRenderer.getRendertypeEntityCutoutShader());
    }

    private static class CustomRenderType extends RenderType {
        private CustomRenderType(String name, VertexFormat fmt, Mode glMode, int size, boolean doCrumbling, boolean depthSorting, Runnable onEnable, Runnable onDisable) {
            super(name, fmt, glMode, size, doCrumbling, depthSorting, onEnable, onDisable);
            throw new IllegalStateException("This class must not be instantiated, this is only here to gain access to the rendering constants.");
        }

        private static RenderType createEmissive(RenderableData data) {
            //The solid draw already supplies depth. This only restores the self-lit color after compositing.
            return create("mts_emissive", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.TRIANGLES, 256, false, false,
                createForObject(data, false).setWriteMaskState(COLOR_WRITE).createCompositeState(false));
        }

        private static RenderType.CompositeState.CompositeStateBuilder createForObject(RenderableData data, boolean useShaderPack) {
            //Create the state builder.  Changed states are active, default states are commented to save processing but still show the state.
            RenderType.CompositeState.CompositeStateBuilder stateBuilder = RenderType.CompositeState.builder();

            //Resolve each draw so lights, holoboxes, models and particles all follow the
            //active shader pack.  GUI render types keep their separate vanilla shaders.
            final boolean noShadows = data.lightingMode.disableTextureShadows;
            final boolean fullBright = data.lightingMode.disableWorldLighting;
            final boolean translucent = data.isTranslucent || data.enableBrightBlending;
            final boolean writeDepth = data.writeDepth;
            final boolean particles = renderingParticles;
            stateBuilder.setShaderState(new RenderStateShard.ShaderStateShard(() -> getShader(noShadows, fullBright, translucent, writeDepth, particles, useShaderPack)));

            //Set transparency.
            if (data.enableBrightBlending) {
                stateBuilder.setTransparencyState(BRIGHTNESS_TRANSPARENCY);
            } else if (data.isTranslucent) {
                //The particle target needs accumulated coverage alpha for Fabulous compositing.
                stateBuilder.setTransparencyState(renderingParticles ? TRANSLUCENT_TRANSPARENCY : data.writeDepth ? DEPTH_WRITING_TRANSLUCENT_TRANSPARENCY : PROPER_TRANSLUCENT_TRANSPARENCY);
            } else {
                stateBuilder.setTransparencyState(NO_TRANSPARENCY);
            }

            //Entity shaders always sample Sampler0, so color-only primitives use a solid white texture.
            stateBuilder.setTextureState(getTexture(data.texture != null ? data.texture : WHITE_TEXTURE_NAME));
            //Particles use their native target; entities and GUI use the main target.
            stateBuilder.setOutputState(renderingParticles ? PARTICLES_TARGET : MAIN_TARGET);
            if (renderingGUI) {
                //Keep GUI lighting separate while preserving the Z order of markers and tooltips.
                stateBuilder.setLightmapState(data.lightingMode.disableWorldLighting ? NO_LIGHTMAP : LIGHTMAP);
                stateBuilder.setOverlayState(OVERLAY);
                stateBuilder.setCullState(NO_CULL);
                stateBuilder.setDepthTestState(LEQUAL_DEPTH_TEST);
                stateBuilder.setWriteMaskState(data.isTranslucent && !data.writeDepth ? COLOR_WRITE : COLOR_DEPTH_WRITE);
            } else {
                //Always need lightmaps for entities per their vertex format.
                stateBuilder.setLightmapState(LIGHTMAP);
                //All entity shaders require overlays, so we use those here.
                stateBuilder.setOverlayState(OVERLAY);
                //Culling is required for textured surfaces since they have normals and this saves FPS.
                stateBuilder.setCullState(CULL);
                //Depth test is fine, it ensures translucent things don't render in front of everything.
                //stateBuilder.setDepthTestState(LEQUAL_DEPTH_TEST);
                if (data.renderingOrder > 0) {
                    final float depthOffset = -10.0F * data.renderingOrder;
                    stateBuilder.setLayeringState(new RenderStateShard.LayeringStateShard("mts_texture_overlay_depth_" + data.renderingOrder, () -> {
                        RenderSystem.polygonOffset(-1.0F, depthOffset);
                        RenderSystem.enablePolygonOffset();
                    }, () -> {
                        RenderSystem.polygonOffset(0.0F, 0.0F);
                        RenderSystem.disablePolygonOffset();
                    }));
                }
            }
            if (data.textureClampToTransparent) {
                stateBuilder.setTexturingState(TRANSPARENT_BORDER_TEXTURING);
            }
            //Not sure what this does, but it should be fine as-is?  I think this is for the Z-buffer.
            if (renderingParticles && (data.isTranslucent || data.enableBrightBlending)) {
                stateBuilder.setWriteMaskState(COLOR_WRITE);
            }
            //Don't need to poke lines, there's only one state and we don't change lines for non-line renders.
            //stateBuilder.setLineState(DEFAULT_LINE);

            //Return.
            return stateBuilder;
        }
    }

    private static void setTransparentTextureBorder() {
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        RenderSystem.bindTexture(RenderSystem.getShaderTexture(0));
        priorTextureWrapS = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S);
        priorTextureWrapT = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL13.GL_CLAMP_TO_BORDER);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL13.GL_CLAMP_TO_BORDER);
    }

    private static void restoreTextureWrapping() {
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        RenderSystem.bindTexture(RenderSystem.getShaderTexture(0));
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, priorTextureWrapS);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, priorTextureWrapT);
    }

    @Override
    public void deleteVertices(RenderableData data) {
        if (data.vertexObject.cacheVertices) {
	    	//Add to removed render list, we should only remove renders AFTER they are rendered.
	    	//This ensures they are un-bound, if the were bound prior.
            //Make sure we actually bound a buffer; just because the main system asks for a bound buffer,
    	    //doesn't mean we actually can give it one.  GUI models are one such case, as they don't work right
            //with bound buffers due to matrix differences.
            BufferData buffer = buffers.remove(data);
            if (buffer != null) {
                removedRenders.add(buffer);
            }
    	}
    }

    @Override
    public int getLightingAtPosition(Point3D position) {
        BlockPos pos = BlockPos.containing(position.x, position.y, position.z);
        //Under a shader pack, dynamic lights raise block light: IV models take it like the world's meshes do.
        int blockLight = Math.max(Minecraft.getInstance().level.getBrightness(LightLayer.BLOCK, pos), DynamicLightSystem.blockLightAt(pos.getX(), pos.getY(), pos.getZ()));
        return LightTexture.pack(blockLight, Minecraft.getInstance().level.getBrightness(LightLayer.SKY, pos));
    }

    /**
     * Called at the start of the world render: forgets the last frame's shadow body captures, which a frame without
     * a light pass never consumed.
     */
    public static void startDynamicLightFrame() {
        shaderPackActive = DynamicLightSystem.isShaderPackActive();
        DynamicLightShadowAtlas.frameEnd();
    }

    /**
     * Builds and draws this frame's dynamic lights; call after the solid passes and before IV's blended pass.
     * {@code view} is the world render's camera rotation (the {@code frustumMatrix}), {@code projection} its projection.
     */
    public static void renderDynamicLightFrame(Matrix4f view, Matrix4f projection, Frustum frustum, Camera camera, float partialTicks) {
        DynamicLightFrustum test = frustum == null ? DynamicLightFrustum.ACCEPT_ALL : (minX, minY, minZ, maxX, maxY, maxZ) -> frustum.isVisible(new AABB(minX, minY, minZ, maxX, maxY, maxZ));
        Vec3 position = camera.getPosition();
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();
        dynamicLightLeft[0] = left.x();
        dynamicLightLeft[1] = left.y();
        dynamicLightLeft[2] = left.z();
        dynamicLightUp[0] = up.x();
        dynamicLightUp[1] = up.y();
        dynamicLightUp[2] = up.z();
        DynamicLightSystem.renderFrame(partialTicks, test, position.x, position.y, position.z, dynamicLightLeft, dynamicLightUp, view.get(dynamicLightView), projection.get(dynamicLightProjection));
    }

    private static final float[] dynamicLightLeft = new float[3];
    private static final float[] dynamicLightUp = new float[3];
    private static final float[] dynamicLightView = new float[16];
    private static final float[] dynamicLightProjection = new float[16];
    /** A drawn buffer's full model-view (RenderSystem's view x its model matrix) for {@code DynamicLightShadowAtlas.captureBody}, which copies it. */
    private static final float[] dynamicLightPose = new float[16];

    @Override
    public IInterfaceDynamicLightingGL getDynamicLightGL() {
        return InterfaceDynamicLightingGL.INSTANCE;
    }

    @Override
    public float getDaylight(AWrapperWorld world, Point3D position) {
        Level level = ((WrapperWorld) world).world;
        if (!(level instanceof ClientLevel)) {
            return Math.max(0F, Math.min(1F, world.getLightBrightness(position, false)));
        }
        float open = level.getBrightness(LightLayer.SKY, BlockPos.containing(position.x, position.y, position.z)) / 15F;
        //getSkyDarken(partial) runs 0.2 (night) .. 1 (clear noon); sky light alone is 15 at midnight too.
        float sun = Mth.clamp((((ClientLevel) level).getSkyDarken(1F) - 0.2F) / 0.8F, 0F, 1F);
        return open * sun;
    }

    @Override
    public float getRainLevel(AWrapperWorld world, float partialTicks) {
        return ((WrapperWorld) world).world.getRainLevel(partialTicks);
    }

    @Override
    public boolean readDynamicLightSection(AWrapperWorld world, int sx, int sy, int sz, DynamicLightVoxelWindow window) {
        Level level = ((WrapperWorld) world).world;
        LevelChunkSection section = null;
        LevelChunk chunk = level.getChunkSource().getChunk(sx, sz, false);
        if (chunk != null) {
            int index = level.getSectionIndexFromSectionY(sy);
            if (index >= 0 && index < chunk.getSections().length) {
                section = chunk.getSections()[index];
            }
        }
        int x0 = sx << 4;
        int y0 = sy << 4;
        int z0 = sz << 4;
        lightProbe.set(x0, y0, z0);
        //A section of one kind (air, stone) is filled whole from its palette.
        if (section == null || section.hasOnlyAir() || !section.maybeHas(state -> shadowByte(level, state, window) != 0)) {
            window.fillSection(sx, sy, sz, false);
            return true;
        }
        if (!section.maybeHas(state -> shadowByte(level, state, window) != FULL_SHADOW)) {
            window.fillSection(sx, sy, sz, true);
            return true;
        }
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    lightProbe.set(x0 + x, y0 + y, z0 + z);
                    window.setShape(x0 + x, y0 + y, z0 + z, shadowByte(level, section.getBlockState(x, y, z), window));
                }
            }
        }
        return true;
    }

    /**
     * {@code state}'s byte in the dynamic light grid, worked out once per state at {@link #lightProbe}: a full block
     * casts a full shadow; one that is not (slabs, stairs, fences, doors, hoppers, bells, banners, signs, mob heads,
     * candles) casts its outline shape's; none for air, IV's own blocks, blocks without a block model and without a
     * block entity to draw them (liquids, barriers), see-through blocks (glass, leaves, bars and panes, the translucent
     * layer, ladders, scaffolding and other climbables, spawners), blocks with neither a collision shape nor a solid
     * layer (plants, torches, rails) and blocks drawn at a random offset.
     */
    private int shadowByte(Level level, BlockState state, DynamicLightVoxelWindow window) {
        DynamicLightBlockShapes shapes = window.shapes();
        int value = shapes.byteOf(state);
        if (value < 0) {
            shapes.begin();
            if (state.isAir() || state.getBlock() instanceof BuilderBlock || (state.getRenderShape() == RenderShape.INVISIBLE && !(state.getBlock() instanceof EntityBlock))) {
                //No boxes: IV's own blocks are drawn by the entity renderer, whose bodies cast the shadow; liquids,
                //barriers and other blocks without a block model, even full ones, show nothing to shade with.  A block
                //entity block (sign, mob head, banner, decorated pot) is invisible to the chunk mesh too, but its block
                //entity renderer draws it, so it goes on to cast its outline.
            } else if (state.isSolidRender(level, lightProbe)) {
                shapes.box(0, 0, 0, 1, 1, 1);
            } else if (castsShapedShadow(level, state)) {
                for (AABB box : state.getShape(level, lightProbe).toAabbs()) {
                    shapes.box(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
                }
            }
            value = window.endShape(state);
        }
        return value;
    }

    /** Whether {@code state}, visible but not a full block, casts its shape's shadow: see {@link #shadowByte}. */
    private boolean castsShapedShadow(Level level, BlockState state) {
        //Climbables and spawners are mostly holes, which the grid cannot see: their box would shade as a wall.
        if (state.hasOffsetFunction() || state.is(BlockTags.IMPERMEABLE) || state.is(BlockTags.LEAVES) || state.is(BlockTags.CLIMBABLE) || state.is(Blocks.SPAWNER) || state.is(Blocks.TRIAL_SPAWNER)) {
            return false;
        }
        if (state.getRenderShape() == RenderShape.ENTITYBLOCK_ANIMATED) {
            return true;
        }
        //Bars and panes (glass panes, stained or not) are mostly holes; they share the cutout mipped layer with solid
        //things like hoppers, so the layer cannot tell them apart.
        if (state.getBlock() instanceof IronBarsBlock) {
            return false;
        }
        ChunkRenderTypeSet layers = Minecraft.getInstance().getBlockRenderer().getBlockModel(state).getRenderTypes(state, lightRandom, ModelData.EMPTY);
        if (layers.contains(RenderType.translucent())) {
            return false;
        }
        return layers.contains(RenderType.solid()) || !state.getCollisionShape(level, lightProbe).isEmpty();
    }

    /** {@link #shadowByte} of a full block. */
    private static final int FULL_SHADOW = DynamicLightVoxelWindow.SOLID & 0xFF;
    private final BlockPos.MutableBlockPos lightProbe = new BlockPos.MutableBlockPos();
    private final RandomSource lightRandom = RandomSource.create(42L);

    @Override
    public void markLightSectionsDirty(int[] boxes, int count) {
        if (Minecraft.getInstance().level == null) {
            return;
        }
        //Grown by one block: a face takes the light of the block beside it.
        for (int i = 0, o = 0; i < count; i++, o += 6) {
            int x0 = SectionPos.blockToSectionCoord(boxes[o] - 1), x1 = SectionPos.blockToSectionCoord(boxes[o + 3] + 1);
            int y0 = SectionPos.blockToSectionCoord(boxes[o + 1] - 1), y1 = SectionPos.blockToSectionCoord(boxes[o + 4] + 1);
            int z0 = SectionPos.blockToSectionCoord(boxes[o + 2] - 1), z1 = SectionPos.blockToSectionCoord(boxes[o + 5] + 1);
            for (int sx = x0; sx <= x1; sx++) {
                for (int sy = y0; sy <= y1; sy++) {
                    for (int sz = z0; sz <= z1; sz++) {
                        Minecraft.getInstance().levelRenderer.setSectionDirty(sx, sy, sz);
                    }
                }
            }
        }
    }

    @Override
    public boolean shouldRenderBoundingBoxes() {
        return Minecraft.getInstance().getEntityRenderDispatcher().shouldRenderHitBoxes();
    }

    @Override
    public boolean bindURLTexture(String textureURL, InputStream stream) {
        if (stream != null) {
            try {
                NativeImage image = NativeImage.read(NativeImage.Format.RGB, stream);
                DynamicTexture texture = new DynamicTexture(image);
                ResourceLocation textureLocation = Minecraft.getInstance().getTextureManager().register("mts-url", texture);
                onlineTextures.put(textureURL, textureLocation);
                return true;
            } catch (Exception e) {
                return false;
            }
        } else {
            onlineTextures.put(textureURL, null);
            return true;
        }
    }

    @Override
    public boolean bindURLGIF(String textureURL, ParsedGIF gif) {
        Map<GIFImageFrame, ResourceLocation> gifFrameIndexes = new HashMap<>();
        for (GIFImageFrame frame : gif.frames.values()) {
            try {
                BufferedImage frameBuffer = frame.getImage();
                ByteArrayOutputStream frameArrayStream = new ByteArrayOutputStream();
                ImageIO.write(frameBuffer, "gif", frameArrayStream);
                InputStream frameStream = new ByteArrayInputStream(frameArrayStream.toByteArray());

                NativeImage image = NativeImage.read(NativeImage.Format.RGB, frameStream);
                DynamicTexture texture = new DynamicTexture(image);
                ResourceLocation textureLocation = Minecraft.getInstance().getTextureManager().register("mts-gif", texture);
                gifFrameIndexes.put(frame, textureLocation);
            } catch (Exception e) {
                return false;
            }
        }
        animatedGIFs.put(textureURL, gif);
        animatedGIFFrames.put(gif, gifFrameIndexes);
        return true;
    }

    /**
     * Helper function to create a new texture state for the specified texture location.
     */
    private static RenderStateShard.TextureStateShard getTexture(String textureLocation) {
        //Check to make sure textures exist.  We delay creating because some mods screw up this stuff in boot.  Cray, looking at you buddy.
        if (MISSING_STATE == null) {
            MISSING_STATE = new RenderStateShard.TextureStateShard(ResourceLocation.parse("mts:textures/rendering/missing.png"), false, false);
            BLOCK_STATE = new RenderStateShard.TextureStateShard(BLOCK_TEXTURE_LOCATION, false, false);
        }

        if (animatedGIFs.containsKey(textureLocation)) {
            //Special case for GIFs — these change frames, so no caching.
            ParsedGIF parsedGIF = animatedGIFs.get(textureLocation);
            return new RenderStateShard.TextureStateShard(animatedGIFFrames.get(parsedGIF).get(parsedGIF.getCurrentFrame()), false, false);
        } else if (onlineTextures.containsKey(textureLocation)) {
            //Online texture.
            ResourceLocation onlineTexture = onlineTextures.get(textureLocation);
            return onlineTexture != null ? new RenderStateShard.TextureStateShard(onlineTextures.get(textureLocation), false, false) : MISSING_STATE;
        } else if (textureLocation.equals(RenderableData.GLOBAL_TEXTURE_NAME)) {
            //Default texture.
            return BLOCK_STATE;
        } else {
            //Check the cache first to avoid repeated classpath lookups.
            RenderStateShard.TextureStateShard cached = textureStateCache.get(textureLocation);
            if (cached != null) {
                return cached;
            }

            //If the texture has a colon, it's a short-hand form that needs to be converted.
            String formattedLocation = textureLocation;
            if (textureLocation.contains(":")) {
                formattedLocation = "/assets/" + textureLocation.replace(":", "/");
            }

            //Check if the texture exists.  Close the stream immediately — we only need to verify existence.
            RenderStateShard.TextureStateShard result;
            InputStream testStream = InterfaceManager.coreInterface.getPackResource(formattedLocation);
            if (testStream != null) {
                try { testStream.close(); } catch (Exception ignored) {}
                //Convert the classpath-location to a domain-location path for MC.
                String domain = formattedLocation.substring("/assets/".length(), formattedLocation.indexOf("/", "/assets/".length()));
                String location = formattedLocation.substring("/assets/".length() + domain.length() + 1);
                result = new RenderStateShard.TextureStateShard(ResourceLocation.fromNamespaceAndPath(domain, location), false, false);
            } else {
                InterfaceManager.coreInterface.logError("Could not find texture: " + formattedLocation + " Reverting to fallback texture.");
                result = MISSING_STATE;
            }
            textureStateCache.put(textureLocation, result);
            return result;
        }
    }

    /**
     * Renders the main GUI, setting up any transforms or operations as required.
     */
    private static final ByteBufferBuilder guiByteBuffer = new ByteBufferBuilder(786432);

    protected static void renderGUI(GuiGraphics mcGUI, int mouseX, int mouseY, int screenWidth, int screenHeight, float partialTicks, boolean updateGUIs) {
        //Get the buffer for GUI rendering.
        //Use a dedicated buffer source to avoid interfering with the shared game render buffer.
        //In MC 1.20.1 this was MultiBufferSource.immediate(Tesselator.getInstance().getBuilder()),
        //but in 1.21+ Tesselator no longer exposes getBuilder(), so we use a ByteBufferBuilder instead.
        matrixStack = mcGUI.pose();
        matrixStack.pushPose();
        renderingGUI = true;
        MultiBufferSource.BufferSource guiBuffer = MultiBufferSource.immediate(guiByteBuffer);
        renderBuffer = guiBuffer;

        //Render GUIs, re-creating their components if needed.
        //Set Y-axis to inverted to have correct orientation.
        matrixStack.scale(1.0F, -1.0F, 1.0F);
        
        //Render main pass, then blended pass.
        int displayGUIIndex = 0;
        for (AGUIBase gui : AGUIBase.activeGUIs) {
            if (updateGUIs || gui.components.isEmpty()) {
                gui.setupComponentsInit(screenWidth, screenHeight);
            }
            matrixStack.pushPose();
            if (gui.capturesPlayer()) {
                //Translate in front of the main GUI components.
                matrixStack.translate(0, 0, 250);
            } else {
                //Translate far enough to render behind the chat window.
                matrixStack.translate(0, 0, -500 + 250 * displayGUIIndex++);
            }
            gui.render(mouseX, mouseY, false, partialTicks);
            guiBuffer.endBatch();
            //Not needed, since we can't draw to custom buffers with GUIs.
            //renderBuffers();

            //Need to use RenderSystem here, since this is a direct buffer.
            RenderSystem.enableBlend();
            gui.render(mouseX, mouseY, true, partialTicks);
            guiBuffer.endBatch();
            //renderBuffers();
            RenderSystem.disableBlend();
        
            //Render all stacks.  These have to be in the standard GUI reference frame or they won't render.
            matrixStack.scale(1.0F, -1.0F, 1.0F);

            for (GUIComponentItem component : stacksToRender) {
                //Double-check the stack is still present, it might have been un-set since this call.
                if ((WrapperItemStack) component.stackToRender != null) {
                    //Apply existing transform.
                    //Need to use RenderSystem here, since we can't access the stack directly for rendering scaling.
                    Matrix4fStack posestack = RenderSystem.getModelViewStack();
                    posestack.pushMatrix();
                    //Need to translate the z-offset to our value, which includes a -100 for the default added value.
                    posestack.translate(0, 0, (float) (component.translation.z - 100));
                    if (component.scale != 1.0) {
                        posestack.scale(component.scale, component.scale, 1.0F);
						RenderSystem.applyModelViewMatrix();
                        mcGUI.renderItem(((WrapperItemStack) component.stackToRender).stack, (int) (component.translation.x / component.scale), (int) (-component.translation.y / component.scale) + 1);
                    } else {
						RenderSystem.applyModelViewMatrix();
                        mcGUI.renderItem(((WrapperItemStack) component.stackToRender).stack, (int) component.translation.x, (int) -component.translation.y);
                    }
                    posestack.popMatrix();
					RenderSystem.applyModelViewMatrix();
                }
            }
            stacksToRender.clear();
        
            matrixStack.popPose();
        }
        matrixStack.popPose();
        renderingGUI = false;
    }

    /**
     * Converts internal matrix to new external matrix.
     * Note that MC does multiplication operations backwards of us in this version of the game
     * so this is actually the transpose of the passed-in matrix.
     */
    public static Matrix4f convertMatrix4f(TransformationMatrix transform) {
        return new Matrix4f((float) transform.m00, (float) transform.m10, (float) transform.m20, (float) transform.m30, (float) transform.m01, (float) transform.m11, (float) transform.m21, (float) transform.m31, (float) transform.m02, (float) transform.m12, (float) transform.m22, (float) transform.m32, (float) transform.m03, (float) transform.m13, (float) transform.m23, (float) transform.m33);
    }
    

    /** Blank render class used to bypass rendering for all other builders.**/
    private static class BlankRender<T extends ABuilderEntityBase> extends EntityRenderer<T> {

        protected BlankRender(EntityRendererProvider.Context p_i46179_1_) {
            super(p_i46179_1_);
        }

        @Override
        public ResourceLocation getTextureLocation(T pEntity) {
            return null;
        }

        @Override
        public boolean shouldRender(T builder, Frustum camera, double camX, double camY, double camZ) {
            return false;
        }
    }

    private static class RenderData {
        private final Matrix4f matrix;
        private final BufferData bufferData;

        private RenderData(Matrix4f matrix, BufferData bufferData) {
            this.matrix = new Matrix4f(matrix);
            this.bufferData = bufferData;
        }
    }

    private static class BufferData {
        final ByteBufferBuilder byteBufferBuilder;
        final VertexBuffer buffer;
        VertexFormat shaderFormat;
        boolean isReady;
        boolean shaderPackActive;
        /** Bounding radius of the vertices around their origin; the squared radius while uploading. */
        float radius;

        private BufferData() {
            byteBufferBuilder = null;
            buffer = null;
        }

        private BufferData(RenderType type, RenderableData data) {
            int vertices = data.vertexObject.vertices.limit() / 8;
            //Convert verts to faces, then back to quad-verts for MC rendering.
            //Add one face extra, since MC will want to increase the buffer if sees it can't handle another vert.
            vertices = ((vertices / 3) + 1) * 3;
            int estimatedBytes = type.format().getVertexSize() * vertices;
            this.byteBufferBuilder = new ByteBufferBuilder(estimatedBytes);
            this.buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        }

        /**Close both the GPU VertexBuffer and the off-heap ByteBufferBuilder to prevent native memory leaks.*/
        private void close() {
            buffer.close();
            byteBufferBuilder.close();
        }
    }

    /**Translucent transparency that retains depth writes for depth-positioned overlays.*/
    private static final RenderStateShard.TransparencyStateShard DEPTH_WRITING_TRANSLUCENT_TRANSPARENCY = new RenderStateShard.TransparencyStateShard("depth_writing_translucent_transparency", () -> {
        RenderSystem.enableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
    }, () -> {
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
    });

    /**
     * Proper translucent transparency.  MC's one has the wrong blending function.
     */
    private static final RenderStateShard.TransparencyStateShard PROPER_TRANSLUCENT_TRANSPARENCY = new RenderStateShard.TransparencyStateShard("proper_translucent_transparency", () -> {
        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
    }, () -> {
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
    });

    /**
     * Brightness transparency.  Does a special blending operation to make things behind
     * the object brighter based on the object's alpha value.  More alpha means more bright.
     */
    private static final RenderStateShard.TransparencyStateShard BRIGHTNESS_TRANSPARENCY = new RenderStateShard.TransparencyStateShard("brightness_transparency", () -> {
        BrightnessBlending.setActive(!renderingGUI && DynamicLightSystem.isShaderPackColorPass());
        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
        RenderSystem.blendFunc(GlStateManager.SourceFactor.DST_COLOR, GlStateManager.DestFactor.SRC_ALPHA);
    }, () -> {
        BrightnessBlending.setActive(false);
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
    });
}
